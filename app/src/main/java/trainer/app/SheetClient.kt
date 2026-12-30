package trainer.app

import org.json.JSONArray
import org.json.JSONObject
import trainer.core.Op
import java.net.HttpURLConnection
import java.net.URL

/** [failed] ops were rejected by the sheet for good (bad data); they are dropped and reported. */
data class SyncResult(
    val applied: Set<Long>,
    val failed: Map<Long, String>,
    val tables: Map<String, List<List<String>>>,
    val strava: StravaStatus? = null,
)

/** Reported by the sheet's script; the Strava keys themselves stay in the script. */
data class StravaStatus(val connected: Boolean, val configured: Boolean, val athlete: String, val error: String?)

/**
 * Talks to the Apps Script web app bound to the sheet (apps-script/Code.gs).
 * One POST both writes pending ops and reads every tab back. No Google Cloud project is needed:
 * the script runs as the sheet's owner and checks a shared token.
 */
class SheetClient(private val url: String, private val token: String) : SheetBackend {

    override fun sync(ops: List<Op>): SyncResult {
        val body = JSONObject()
            .put("token", token)
            .put("ops", JSONArray(ops.map { op ->
                JSONObject()
                    .put("id", op.id)
                    .put("tab", op.tab)
                    .put("kind", op.kind)
                    .put("row", JSONObject(op.row))
            }))
        val json = JSONObject(post(body.toString()))
        if (!json.optBoolean("ok")) throw SyncException(json.optString("error", "The sheet refused the request."))
        val applied = json.optJSONArray("applied")?.let { a -> (0 until a.length()).map { a.getLong(it) }.toSet() } ?: emptySet()
        val failed = json.optJSONArray("errors")?.let { a ->
            (0 until a.length()).associate { a.getJSONObject(it).let { e -> e.optLong("id") to e.optString("error") } }
        } ?: emptyMap()
        val tablesJson = json.getJSONObject("tables")
        val tables = tablesJson.keys().asSequence().associateWith { name ->
            val grid = tablesJson.getJSONArray(name)
            (0 until grid.length()).map { r ->
                val row = grid.getJSONArray(r)
                (0 until row.length()).map { c -> row.optString(c, "") }
            }
        }
        val strava = json.optJSONObject("strava")?.let {
            StravaStatus(it.optBoolean("connected"), it.optBoolean("configured", it.optBoolean("connected")), it.optString("athlete"), it.optString("error").ifBlank { null })
        }
        return SyncResult(applied, failed, tables, strava)
    }

    /** Sends one photo; the script saves it to Drive and links it in the row's photo column. */
    override fun uploadPhoto(tab: String, key: String, jpeg: ByteArray) {
        val body = JSONObject().put("action", "photo").put("token", token).put("tab", tab).put("key", key)
            .put("mime", "image/jpeg").put("base64", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))
        val json = JSONObject(post(body.toString()))
        if (!json.optBoolean("ok")) throw SyncException(json.optString("error", "Photo upload failed."))
    }

    /**
     * Apps Script answers a POST with a 302 to a googleusercontent.com URL that holds the response;
     * that one is fetched with GET.
     */
    private fun post(body: String): String {
        var conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        var hops = 0
        while (conn.responseCode in 300..399 && hops < 5) {
            val next = conn.getHeaderField("Location") ?: break
            conn.disconnect()
            conn = (URL(next).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
            }
            hops++
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw SyncException("HTTP $code from the sheet script.")
        if (text.trimStart().startsWith("<")) {
            throw SyncException("The script answered with a web page, not data. Check the deployment: Execute as Me, access Anyone.")
        }
        return text
    }
}

class SyncException(message: String) : Exception(message)
