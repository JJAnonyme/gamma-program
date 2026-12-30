package trainer.app

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import trainer.core.Keys
import trainer.core.Op
import trainer.core.SheetPlan
import trainer.core.Starter
import trainer.core.Tabs
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The two ways the app can reach its sheet: the Apps Script web app, or the Google APIs after Sign in with Google. */
interface SheetBackend {
    fun sync(ops: List<Op>): SyncResult
    fun uploadPhoto(tab: String, key: String, jpeg: ByteArray)
}

/**
 * Sign in with Google. Only the drive.file scope: the app can see and change the files it made itself
 * (its sheet and photo folder), nothing else in the person's Drive.
 */
object GoogleAuth {
    const val DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"

    fun request(email: String?): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE)))
        .apply { if (!email.isNullOrBlank()) setAccount(Account(email, "com.google")) }
        .build()

    suspend fun authorize(context: Context, email: String?): AuthorizationResult = suspendCancellableCoroutine { cont ->
        Identity.getAuthorizationClient(context).authorize(request(email))
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    /** A fresh access token without showing anything, or an error asking to sign in again. */
    suspend fun token(context: Context, email: String): String {
        val r = try {
            authorize(context, email)
        } catch (e: Exception) {
            throw SyncException("Google sign-in failed: ${e.message}")
        }
        if (r.hasResolution() || r.accessToken == null) throw SyncException("Google needs you to sign in again: Settings → Sign in with Google.")
        return r.accessToken!!
    }
}

/** Small JSON-over-HTTPS helper for the Google APIs. */
private class Google(private val token: String) {
    fun call(method: String, url: String, body: Any? = null, contentType: String = "application/json; charset=utf-8"): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", contentType)
            }
        }
        if (body != null) conn.outputStream.use { it.write(if (body is ByteArray) body else body.toString().toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull() ?: "HTTP $code"
            throw SyncException(if (code == 401) "Google sign-in expired; it renews on the next sync." else "Google: $msg")
        }
        return if (text.isBlank()) JSONObject() else JSONObject(text)
    }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/** Reads and writes the person's own sheet with the Sheets API, following the same rules as Code.gs. */
class GoogleSheetClient(token: String, private val sheetId: String) : SheetBackend {
    private val g = Google(token)
    private val base = "https://sheets.googleapis.com/v4/spreadsheets/$sheetId"

    /** Tab title -> numeric sheetId. */
    private fun tabs(): Map<String, Int> {
        val o = g.call("GET", "$base?fields=sheets.properties(sheetId,title)")
        val arr = o.optJSONArray("sheets") ?: JSONArray()
        return (0 until arr.length()).associate { arr.getJSONObject(it).getJSONObject("properties").let { p -> p.getString("title") to p.getInt("sheetId") } }
    }

    private fun read(titles: List<String>): Map<String, List<List<String>>> {
        if (titles.isEmpty()) return emptyMap()
        val q = titles.joinToString("&") { "ranges=" + enc("'" + it.replace("'", "''") + "'") }
        val o = g.call("GET", "$base/values:batchGet?$q&valueRenderOption=UNFORMATTED_VALUE&dateTimeRenderOption=SERIAL_NUMBER&majorDimension=ROWS")
        val ranges = o.optJSONArray("valueRanges") ?: JSONArray()
        return titles.indices.associate { i ->
            val values = ranges.optJSONObject(i)?.optJSONArray("values") ?: JSONArray()
            val header = values.optJSONArray(0)?.let { h -> (0 until h.length()).map { h.opt(it)?.toString()?.trim()?.lowercase() ?: "" } } ?: emptyList()
            titles[i] to (0 until values.length()).map { r ->
                val row = values.getJSONArray(r)
                (0 until row.length()).map { c -> if (r == 0) row.opt(c)?.toString()?.trim() ?: "" else SheetPlan.cellText(header.getOrElse(c) { "" }, row.opt(c).takeUnless { it == JSONObject.NULL }) }
            }
        }
    }

    override fun sync(ops: List<Op>): SyncResult {
        var ids = tabs()
        // A tab the app writes to but the sheet lacks (e.g. added in a later version): create it with its headers.
        val missing = ops.map { it.tab }.distinct().filter { it !in ids && it in Keys.columns && it in Starter.headers }
        if (missing.isNotEmpty()) {
            g.call("POST", "$base:batchUpdate", JSONObject().put("requests", JSONArray(missing.map { t ->
                JSONObject().put("addSheet", JSONObject().put("properties", JSONObject().put("title", t).put("gridProperties", JSONObject().put("frozenRowCount", 1))))
            })))
            ids = tabs()
            g.call("POST", "$base:batchUpdate", JSONObject().put("requests", JSONArray(missing.map { t -> appendRow(ids.getValue(t), Starter.headers.getValue(t), Starter.headers.getValue(t), header = true) })))
        }
        val known = Starter.headers.keys.filter { it in ids } + ids.keys.filter { it !in Starter.headers }
        var grids = read(known)
        var applied = emptySet<Long>()
        var failed = emptyMap<Long, String>()
        if (ops.isNotEmpty()) {
            val plan = SheetPlan.plan(grids, ops)
            applied = plan.applied
            failed = plan.failed
            if (plan.edits.isNotEmpty()) {
                val requests = JSONArray(plan.edits.map { e ->
                    val sid = ids.getValue(e.tab)
                    when (e) {
                        is SheetPlan.Edit.SetCell -> JSONObject().put("updateCells", JSONObject()
                            .put("start", JSONObject().put("sheetId", sid).put("rowIndex", e.row).put("columnIndex", e.col))
                            .put("rows", JSONArray().put(JSONObject().put("values", JSONArray().put(cell(e.header, e.value)))))
                            .put("fields", fieldsFor(e.header)))
                        is SheetPlan.Edit.AppendRow -> appendRow(sid, e.headers, e.values)
                        is SheetPlan.Edit.DeleteRow -> JSONObject().put("deleteDimension", JSONObject().put("range",
                            JSONObject().put("sheetId", sid).put("dimension", "ROWS").put("startIndex", e.row).put("endIndex", e.row + 1)))
                    }
                })
                g.call("POST", "$base:batchUpdate", JSONObject().put("requests", requests))
                grids = read(known)
            }
        }
        return SyncResult(applied, failed, grids, strava = null)
    }

    override fun uploadPhoto(tab: String, key: String, jpeg: ByteArray) {
        if (tab !in setOf(Tabs.SESSIONS, Tabs.ACTIVITIES)) throw SyncException("Photos go on Sessions or Activities.")
        val grid = read(listOf(tab))[tab].orEmpty()
        val header = grid.firstOrNull()?.map { it.trim().lowercase() } ?: emptyList()
        val kc = header.indexOf(Keys.columns.getValue(tab).first())
        val pc = header.indexOf("photo")
        if (pc < 0) throw SyncException("No photo column in $tab.")
        val idx = grid.drop(1).indexOfFirst { SheetPlan.normalize(it.getOrElse(kc) { "" }) == SheetPlan.normalize(key) }
        if (idx < 0) throw SyncException("That workout is not in the sheet yet; it will go after the next sync.")
        val folder = Drive.folder(g)
        val link = Drive.upload(g, folder, key.replace(Regex("[^\\w.-]"), "_") + ".jpg", "image/jpeg", jpeg)
        val sid = tabs().getValue(tab)
        g.call("POST", "$base:batchUpdate", JSONObject().put("requests", JSONArray().put(JSONObject().put("updateCells", JSONObject()
            .put("start", JSONObject().put("sheetId", sid).put("rowIndex", idx + 1).put("columnIndex", pc))
            .put("rows", JSONArray().put(JSONObject().put("values", JSONArray().put(cell("photo", link)))))
            .put("fields", "userEnteredValue")))))
    }

    companion object {
        fun cell(header: String, value: String): JSONObject = when (val c = SheetPlan.cellFor(header, value)) {
            is SheetPlan.Cell.Num -> JSONObject().put("userEnteredValue", JSONObject().put("numberValue", c.value)).apply {
                c.format?.let { f -> put("userEnteredFormat", JSONObject().put("numberFormat", JSONObject().put("type", if (f.startsWith("y")) "DATE" else "TIME").put("pattern", f))) }
            }
            is SheetPlan.Cell.Text -> if (c.value.isEmpty()) JSONObject() else JSONObject().put("userEnteredValue", JSONObject().put("stringValue", c.value))
        }

        private fun fieldsFor(header: String) =
            if (header in SheetPlan.DATE_COLUMNS || header in SheetPlan.TIME_COLUMNS) "userEnteredValue,userEnteredFormat.numberFormat" else "userEnteredValue"

        private fun appendRow(sheetId: Int, headers: List<String>, values: List<String>, header: Boolean = false) =
            JSONObject().put("appendCells", JSONObject().put("sheetId", sheetId)
                .put("rows", JSONArray().put(rowData(headers, values, header)))
                .put("fields", "userEnteredValue,userEnteredFormat.numberFormat,userEnteredFormat.textFormat"))

        fun rowData(headers: List<String>, values: List<String>, header: Boolean): JSONObject =
            JSONObject().put("values", JSONArray(values.mapIndexed { i, v ->
                if (header) JSONObject().put("userEnteredValue", JSONObject().put("stringValue", v))
                    .put("userEnteredFormat", JSONObject().put("textFormat", JSONObject().put("bold", true)))
                else cell(headers.getOrElse(i) { "" }, v)
            }))

        /** Finds the sheet this app made earlier (e.g. after a reinstall), or makes a new one with the starter program. */
        fun findOrCreate(token: String, today: String): String {
            val g = Google(token)
            val q = enc("name='${Starter.TITLE}' and mimeType='application/vnd.google-apps.spreadsheet' and trashed=false")
            val found = g.call("GET", "https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id)&orderBy=createdTime").optJSONArray("files")
            if (found != null && found.length() > 0) return found.getJSONObject(0).getString("id")
            val sheets = JSONArray(Starter.grids(today).map { (title, grid) ->
                val h = grid.first()
                JSONObject()
                    .put("properties", JSONObject().put("title", title).put("gridProperties", JSONObject().put("frozenRowCount", 1)))
                    .put("data", JSONArray().put(JSONObject().put("startRow", 0).put("startColumn", 0)
                        .put("rowData", JSONArray(grid.mapIndexed { r, row -> rowData(h.map { it.lowercase() }, row, header = r == 0) }))))
            })
            val made = g.call("POST", "https://sheets.googleapis.com/v4/spreadsheets",
                JSONObject().put("properties", JSONObject().put("title", Starter.TITLE)).put("sheets", sheets))
            return made.getString("spreadsheetId")
        }

        /** The signed-in address, for showing in Settings. */
        fun email(token: String): String =
            Google(token).call("GET", "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)").optJSONObject("user")?.optString("emailAddress") ?: ""
    }
}

/** The photo folder ("Gamma Program Photos") and uploads, in the person's Drive. */
private object Drive {
    private const val FOLDER = "Gamma Program Photos"

    fun folder(g: Google): String {
        val q = enc("name='$FOLDER' and mimeType='application/vnd.google-apps.folder' and trashed=false")
        g.call("GET", "https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id)").optJSONArray("files")?.let {
            if (it.length() > 0) return it.getJSONObject(0).getString("id")
        }
        return g.call("POST", "https://www.googleapis.com/drive/v3/files?fields=id",
            JSONObject().put("name", FOLDER).put("mimeType", "application/vnd.google-apps.folder")).getString("id")
    }

    fun upload(g: Google, folder: String, name: String, mime: String, bytes: ByteArray): String {
        val boundary = "gamma" + System.nanoTime()
        val meta = JSONObject().put("name", name).put("parents", JSONArray().put(folder)).toString()
        val body = java.io.ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: $mime\r\n\r\n".toByteArray())
            write(bytes)
            write("\r\n--$boundary--".toByteArray())
        }.toByteArray()
        val o = g.call("POST", "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,webViewLink", body, "multipart/related; boundary=$boundary")
        return o.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/${o.getString("id")}/view" }
    }
}
