package trainer.app

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import trainer.core.ActiveSession
import trainer.core.Activity
import trainer.core.Op
import trainer.core.Row
import trainer.core.Session
import trainer.core.SessionItem
import trainer.core.SessionStatus
import trainer.core.SetLog
import trainer.core.Tabs
import trainer.core.TrainingData
import trainer.core.tableToRows
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

data class Settings(
    val scriptUrl: String = "",
    val token: String = "",
    val lastGym: String = "",
    /** Optional read-only GitHub token; only needed while the app's repository is private. */
    val githubToken: String = "",
    val lastClimbGym: String = "",
    /** Default for the "Post to Strava" switch when finishing a workout. */
    val postToStrava: Boolean = true,
    /** Settings toggles; null = automatic (on when the sheet already has climbing / other activities). */
    val showClimbing: Boolean? = null,
    val showActivities: Boolean? = null,
    /** Sign in with Google: the account and the sheet the app made in its Drive. */
    val googleAccount: String = "",
    val sheetId: String = "",
) {
    val viaGoogle get() = sheetId.isNotBlank() && googleAccount.isNotBlank()
    val viaScript get() = scriptUrl.isNotBlank() && token.isNotBlank()
    val connected get() = viaGoogle || viaScript
}

data class SyncStatus(val running: Boolean = false, val lastOkAt: Long? = null, val error: String? = null)

/** A photo waiting to go to Drive. [file] is the local copy, which also serves as the thumbnail. */
data class PhotoJob(val tab: String, val key: String, val file: String)

data class AppState(
    val data: TrainingData = TrainingData(),
    val active: ActiveSession? = null,
    val settings: Settings = Settings(),
    val sync: SyncStatus = SyncStatus(),
    val nextOpId: Long = 1,
    /** A newer build waiting on GitHub, if the last check found one. Not saved. */
    val update: UpdateInfo? = null,
    val updateCheck: String? = null,
    val photos: List<PhotoJob> = emptyList(),
    val strava: StravaStatus? = null,
    /** Bumped when a workout is finished, to play the celebration. Not saved. */
    val celebrate: Long = 0L,
)

/** Non-lifting activities that aren't climbing: ultimate, runs, cardio… */
private val NOT_ACTIVITY = setOf("lift", "climb", "climbing", "rest", "")

val AppState.climbingOn: Boolean
    get() = settings.showClimbing ?: data.sheetSwitch("show_climbing") ?: (
        data.activities.any { it.sport == "climbing" } || data.schedule.any { it.activity.startsWith("climb") } ||
            data.sessions.any { it.climbing == "before" || it.climbing == "after" }
        )

val AppState.activitiesOn: Boolean
    get() = settings.showActivities ?: data.sheetSwitch("show_activities") ?: (
        data.activities.any { it.sport !in NOT_ACTIVITY } || data.schedule.any { it.activity.lowercase() !in NOT_ACTIVITY }
        )

/**
 * Single source of truth on the phone. Everything is saved locally first; changes are queued as ops
 * and pushed to the sheet in the background, so a dropped connection never loses a set.
 */
class Repository(context: Context) {
    private val appContext: Context = context.applicationContext ?: context
    private val file = File(context.filesDir, "state.json")
    val photoDir = File(context.filesDir, "photos").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveLock = Mutex()
    private val syncLock = Mutex()
    private var pendingSync: Job? = null

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state

    private val hhmm = DateTimeFormatter.ofPattern("HH:mm")
    private val hhmmss = DateTimeFormatter.ofPattern("HH:mm:ss")

    // ---------------------------------------------------------------- state plumbing

    @Synchronized
    private fun update(f: (AppState) -> AppState) {
        _state.value = f(_state.value)
        val snapshot = _state.value
        scope.launch { saveLock.withLock { write(snapshot) } }
    }

    private fun queue(tab: String, kind: String, row: Row) {
        update { s -> s.copy(data = s.data.withOp(Op(s.nextOpId, tab, kind, row)), nextOpId = s.nextOpId + 1) }
        requestSync()
    }

    /** Push and pull soon; repeated calls within the delay collapse into one request. */
    fun requestSync(delayMs: Long = 1200) {
        pendingSync?.cancel()
        pendingSync = scope.launch {
            delay(delayMs)
            syncNow()
        }
    }

    suspend fun syncNow() {
        val settings = _state.value.settings
        if (!settings.connected) {
            update { it.copy(sync = it.sync.copy(error = "Not signed in yet (Settings).")) }
            return
        }
        syncLock.withLock {
            update { it.copy(sync = it.sync.copy(running = true)) }
            val ops = _state.value.data.pending
            try {
                val client: SheetBackend =
                    if (settings.viaGoogle) GoogleSheetClient(GoogleAuth.token(appContext, settings.googleAccount), settings.sheetId)
                    else SheetClient(settings.scriptUrl.trim(), settings.token.trim())
                val result = client.sync(ops)
                val done = result.applied + result.failed.keys
                update { s ->
                    s.copy(
                        data = TrainingData(
                            tables = result.tables.mapValues { (_, grid) -> tableToRows(grid) },
                            pending = s.data.pending.filter { it.id !in done },
                        ),
                        sync = SyncStatus(
                            running = false,
                            lastOkAt = System.currentTimeMillis(),
                            error = result.failed.values.firstOrNull()?.let { "Sheet rejected a change: $it" },
                        ),
                        strava = if (settings.viaGoogle) s.strava else result.strava,
                    )
                }
                uploadPhotos(client)
            } catch (e: Exception) {
                update { it.copy(sync = it.sync.copy(running = false, error = e.message ?: e.javaClass.simpleName)) }
            }
        }
    }

    /** Photos go after the rows they belong to exist in the sheet; failures stay queued for next time. */
    private fun uploadPhotos(client: SheetBackend) {
        for (job in _state.value.photos) {
            val f = File(job.file)
            if (!f.exists()) { update { s -> s.copy(photos = s.photos - job) }; continue }
            try {
                client.uploadPhoto(job.tab, job.key, f.readBytes())
                update { s -> s.copy(photos = s.photos - job) }
            } catch (e: Exception) {
                update { it.copy(sync = it.sync.copy(error = "Photo not uploaded yet: ${e.message}")) }
                return
            }
        }
    }

    /** Local photo for a workout or activity, if one was added on this phone. */
    fun photoFile(key: String): File? = File(photoDir, safeName(key) + ".jpg").takeIf { it.exists() }

    fun addPhoto(tab: String, key: String, jpeg: ByteArray) {
        val f = File(photoDir, safeName(key) + ".jpg")
        f.writeBytes(jpeg)
        update { s -> s.copy(photos = s.photos.filterNot { it.key == key && it.tab == tab } + PhotoJob(tab, key, f.path)) }
        requestSync(0)
    }

    private fun safeName(k: String) = k.replace(Regex("[^A-Za-z0-9._-]"), "_")

    // ---------------------------------------------------------------- gyms

    fun saveGym(gym: trainer.core.Gym) = queue(Tabs.GYMS, Op.UPSERT, gym.toRow())

    fun deleteGym(name: String) = queue(Tabs.GYMS, Op.DELETE, mapOf("gym" to name))

    fun logWeight(entry: trainer.core.BodyWeight) = queue(Tabs.BODY_WEIGHT, Op.UPSERT, entry.toRow())

    fun deleteWeight(date: LocalDate) = queue(Tabs.BODY_WEIGHT, Op.DELETE, mapOf("date" to date.toString()))

    fun setPostToStrava(on: Boolean) = update { it.copy(settings = it.settings.copy(postToStrava = on)) }

    fun setShowClimbing(on: Boolean) = update { it.copy(settings = it.settings.copy(showClimbing = on)) }

    fun setShowActivities(on: Boolean) = update { it.copy(settings = it.settings.copy(showActivities = on)) }

    fun setLastGym(name: String) = update { it.copy(settings = it.settings.copy(lastGym = name)) }

    // ---------------------------------------------------------------- settings

    fun saveSettings(url: String, token: String) {
        update { it.copy(settings = it.settings.copy(scriptUrl = url.trim(), token = token.trim())) }
        requestSync(0)
    }

    /** Signing in: a status line for the screen while the sheet is found or made. */
    private val _signIn = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val signIn: kotlinx.coroutines.flow.StateFlow<String?> = _signIn

    /** After the Google consent screen: find or make the sheet, remember it, sync. */
    fun finishGoogleSignIn(accessToken: String, email: String?) {
        scope.launch {
            _signIn.value = "Setting up your sheet…"
            try {
                val mail = email?.takeIf { it.isNotBlank() } ?: GoogleSheetClient.email(accessToken)
                val id = GoogleSheetClient.findOrCreate(accessToken, LocalDate.now().toString())
                update { it.copy(settings = it.settings.copy(googleAccount = mail, sheetId = id, scriptUrl = "", token = "")) }
                _signIn.value = null
                syncNow()
            } catch (e: Exception) {
                _signIn.value = "Couldn't set up the sheet: ${e.message}"
            }
        }
    }

    fun signInFailed(message: String) { _signIn.value = message }

    /** Disconnects the Google account. What's on this phone stays. */
    fun signOut() = update { it.copy(settings = it.settings.copy(googleAccount = "", sheetId = ""), strava = null) }

    fun saveGithubToken(token: String) {
        update { it.copy(settings = it.settings.copy(githubToken = token.trim())) }
    }

    fun setUpdate(info: UpdateInfo?, message: String? = null) {
        update { it.copy(update = info, updateCheck = message) }
    }

    // ---------------------------------------------------------------- workouts

    fun startSession(workout: String, gym: String) {
        val now = LocalTime.now().format(hhmm)
        val s0 = _state.value
        val active = ActiveSession.start(s0.data, workout, LocalDate.now(), gym, now)
        update { it.copy(active = active, settings = it.settings.copy(lastGym = gym)) }
        queue(
            Tabs.SESSIONS, Op.UPSERT,
            Session(active.sessionId, active.date, workout, SessionStatus.IN_PROGRESS, gym, "", now).toRow(),
        )
    }

    fun togglePause() = updateActive { it.togglePause(System.currentTimeMillis()) }

    fun updateActive(f: (ActiveSession) -> ActiveSession) {
        update { s -> s.copy(active = s.active?.let(f)) }
    }

    fun logSet(exercise: String, setNumber: Int, weightLb: Double?, reps: Int?, notes: String = "") {
        val a = _state.value.active ?: return
        val log = SetLog(a.sessionId, a.date, exercise, setNumber, weightLb, reps, notes, LocalTime.now().format(hhmmss))
        queue(Tabs.LOG, Op.UPSERT, log.toRow())
    }

    fun unlogSet(exercise: String, setNumber: Int) {
        val a = _state.value.active ?: return
        queue(Tabs.LOG, Op.DELETE, mapOf("session_id" to a.sessionId, "exercise" to exercise, "set" to setNumber.toString()))
    }

    /** Returns the session id, so a photo picked in the finish dialog can be attached to it. */
    fun finishSession(climbing: String, notes: String, climbGym: String = "", postToStrava: Boolean = false): String? {
        val s = _state.value
        val a = s.active ?: return null
        val status = a.status(s.data.logs)
        val end = LocalTime.now().format(hhmm)
        val minutes = (a.elapsedMs(System.currentTimeMillis()) / 60_000).toInt().takeIf { a.startedAtMs > 0 }
        update { it.copy(active = null, celebrate = System.currentTimeMillis()) }
        queue(
            Tabs.SESSIONS, Op.UPSERT,
            Session(a.sessionId, a.date, a.workout, status, a.gym, climbing, a.startTime, end, notes, minutes, if (postToStrava) "yes" else "no").toRow(),
        )
        if (climbing == "before" || climbing == "after") {
            logActivity(a.date, "climbing", null, "", "${climbing.replaceFirstChar { it.uppercase() }} workout ${a.workout}.", climbGym.ifBlank { a.gym })
        }
        return a.sessionId
    }

    /** Throw the session away entirely (only offered when nothing worth keeping was logged). */
    fun discardSession() {
        val s = _state.value
        val a = s.active ?: return
        update { it.copy(active = null) }
        s.data.logs.filter { it.sessionId == a.sessionId }.forEach { unlogSetOf(a.sessionId, it.exercise, it.set) }
        queue(Tabs.SESSIONS, Op.DELETE, mapOf("session_id" to a.sessionId))
    }

    /** Remove a past workout and all its sets, here and in the sheet. */
    fun deleteSession(sessionId: String, context: Context? = null) {
        val s = _state.value
        if (s.active?.sessionId == sessionId) {
            update { it.copy(active = null) }
            context?.let { RestTimer.skip(it) }
        }
        s.data.logs.filter { it.sessionId == sessionId }.forEach { unlogSetOf(sessionId, it.exercise, it.set) }
        queue(Tabs.SESSIONS, Op.DELETE, mapOf("session_id" to sessionId))
    }

    /**
     * Fix a past workout: date, workout, gym, minutes, notes. Only those columns change (photo and Strava
     * stay). Moving the date moves its sets too; the session id stays the same.
     */
    fun editSession(sessionId: String, date: LocalDate, workout: String, gym: String, durationMin: Int?, notes: String) {
        val s = _state.value
        val old = s.data.sessions.firstOrNull { it.id == sessionId } ?: return
        queue(Tabs.SESSIONS, Op.UPSERT, mapOf(
            "session_id" to sessionId, "date" to date.toString(), "workout" to workout.trim(), "gym" to gym,
            "duration_min" to (durationMin?.toString() ?: ""), "notes" to notes.trim(),
        ))
        if (date != old.date) s.data.logs.filter { it.sessionId == sessionId }.forEach { l ->
            queue(Tabs.LOG, Op.UPSERT, mapOf("session_id" to sessionId, "exercise" to l.exercise, "set" to l.set.toString(), "date" to date.toString()))
        }
    }

    /** Fix a logged activity: date, sport, minutes, intensity, gym, notes. */
    fun editActivity(id: String, date: LocalDate, sport: String, minutes: Int?, intensity: String, gym: String, notes: String) {
        if (id.isBlank()) return
        queue(Tabs.ACTIVITIES, Op.UPSERT, mapOf(
            "id" to id, "date" to date.toString(), "sport" to sport.trim().lowercase(), "duration_min" to (minutes?.toString() ?: ""),
            "intensity" to intensity, "gym" to gym, "notes" to notes.trim(),
        ))
    }

    fun deleteActivity(id: String) {
        if (id.isBlank()) return
        queue(Tabs.ACTIVITIES, Op.DELETE, mapOf("id" to id))
    }

    private fun unlogSetOf(sessionId: String, exercise: String, set: Int) =
        queue(Tabs.LOG, Op.DELETE, mapOf("session_id" to sessionId, "exercise" to exercise, "set" to set.toString()))

    fun logActivity(date: LocalDate, sport: String, minutes: Int?, intensity: String, notes: String, gym: String = ""): String {
        val id = UUID.randomUUID().toString().take(8)
        queue(Tabs.ACTIVITIES, Op.UPSERT, Activity(id, date, sport, minutes, intensity, notes, "manual", gym = gym).toRow())
        if (gym.isNotBlank()) update { it.copy(settings = it.settings.copy(lastClimbGym = if (sport == "climbing") gym else it.settings.lastClimbGym)) }
        return id
    }

    // ---------------------------------------------------------------- persistence

    private fun write(s: AppState) {
        val o = JSONObject()
        o.put("version", 1)
        o.put("settings", JSONObject().put("scriptUrl", s.settings.scriptUrl).put("token", s.settings.token).put("lastGym", s.settings.lastGym).put("githubToken", s.settings.githubToken).put("lastClimbGym", s.settings.lastClimbGym).put("postToStrava", s.settings.postToStrava)
            .put("showClimbing", s.settings.showClimbing?.toString() ?: "").put("showActivities", s.settings.showActivities?.toString() ?: "")
            .put("googleAccount", s.settings.googleAccount).put("sheetId", s.settings.sheetId))
        o.put("nextOpId", s.nextOpId)
        o.put("photos", JSONArray(s.photos.map { JSONObject().put("tab", it.tab).put("key", it.key).put("file", it.file) }))
        o.put("tables", JSONObject().also { t -> s.data.tables.forEach { (name, rows) -> t.put(name, JSONArray(rows.map { JSONObject(it) })) } })
        o.put("pending", JSONArray(s.data.pending.map { JSONObject().put("id", it.id).put("tab", it.tab).put("kind", it.kind).put("row", JSONObject(it.row)) }))
        s.active?.let { a ->
            o.put(
                "active",
                JSONObject().put("sessionId", a.sessionId).put("date", a.date.toString()).put("workout", a.workout)
                    .put("gym", a.gym).put("startTime", a.startTime)
                    .put("startedAtMs", a.startedAtMs).put("pausedAtMs", a.pausedAtMs ?: JSONObject.NULL).put("pausedMs", a.pausedMs)
                    .put("items", JSONArray(a.items.map { i ->
                        JSONObject().put("exercise", i.exercise).put("sets", i.sets)
                            .put("repMin", i.repMin ?: JSONObject.NULL).put("repMax", i.repMax ?: JSONObject.NULL)
                            .put("restSec", i.restSec ?: JSONObject.NULL).put("notes", i.notes)
                    })),
            )
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
    }

    private fun load(): AppState {
        if (!file.exists()) return AppState()
        return try {
            val o = JSONObject(file.readText())
            val st = o.optJSONObject("settings") ?: JSONObject()
            val tables = o.optJSONObject("tables")?.let { t ->
                t.keys().asSequence().associateWith { name -> t.getJSONArray(name).let { a -> (0 until a.length()).map { rowOf(a.getJSONObject(it)) } } }
            } ?: emptyMap()
            val pending = o.optJSONArray("pending")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { Op(it.getLong("id"), it.getString("tab"), it.getString("kind"), rowOf(it.getJSONObject("row"))) }
            } ?: emptyList()
            val active = o.optJSONObject("active")?.let { a ->
                val items = a.getJSONArray("items").let { arr ->
                    (0 until arr.length()).map { arr.getJSONObject(it) }.map { i ->
                        SessionItem(i.getString("exercise"), i.getInt("sets"), i.optIntOrNull("repMin"), i.optIntOrNull("repMax"), i.optIntOrNull("restSec"), i.optString("notes"))
                    }
                }
                ActiveSession(
                    a.getString("sessionId"), LocalDate.parse(a.getString("date")), a.getString("workout"), a.optString("gym"), a.optString("startTime"), items,
                    startedAtMs = a.optLong("startedAtMs", 0L), pausedAtMs = if (a.isNull("pausedAtMs") || !a.has("pausedAtMs")) null else a.getLong("pausedAtMs"),
                    pausedMs = a.optLong("pausedMs", 0L),
                )
            }
            AppState(
                data = TrainingData(tables, pending),
                active = active,
                settings = Settings(st.optString("scriptUrl"), st.optString("token"), st.optString("lastGym"), st.optString("githubToken"), st.optString("lastClimbGym"), st.optBoolean("postToStrava", true),
                    st.optString("showClimbing").toBooleanStrictOrNull(), st.optString("showActivities").toBooleanStrictOrNull(),
                    st.optString("googleAccount"), st.optString("sheetId")),
                nextOpId = o.optLong("nextOpId", (pending.maxOfOrNull { it.id } ?: 0) + 1),
                photos = o.optJSONArray("photos")?.let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.map { PhotoJob(it.getString("tab"), it.getString("key"), it.getString("file")) }
                } ?: emptyList(),
            )
        } catch (e: Exception) {
            // Keep the broken file for inspection rather than overwriting it silently.
            file.copyTo(File(file.parentFile, "state.broken.json"), overwrite = true)
            AppState(sync = SyncStatus(error = "Saved data could not be read: ${e.message}"))
        }
    }

    private fun rowOf(o: JSONObject): Row = o.keys().asSequence().associateWith { o.optString(it, "") }

    private fun JSONObject.optIntOrNull(key: String): Int? = if (isNull(key) || !has(key)) null else optInt(key)
}
