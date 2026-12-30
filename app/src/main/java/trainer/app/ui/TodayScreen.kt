package trainer.app.ui

import trainer.app.climbingOn
import trainer.app.activitiesOn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import trainer.app.AppState
import trainer.app.Repository
import trainer.app.Updater
import trainer.core.Planner
import trainer.core.ProgramRow
import trainer.core.TrainingData
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Rough length of a workout: each set ~40 s of work plus its rest. */
private fun estimateMinutes(rows: List<ProgramRow>, data: TrainingData): Int {
    val sec = rows.sumOf { r -> r.sets * (40 + (r.restSec ?: data.exercise(r.exercise)?.defaultRestSec ?: Planner.DEFAULT_REST_SEC)) }
    return ((sec / 60.0) / 5).let { Math.round(it).toInt() * 5 }.coerceAtLeast(5)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(repo: Repository, state: AppState, onOpenWorkout: () -> Unit) {
    val data = state.data
    val today = LocalDate.now()
    val suggestion = Planner.suggest(data, today)
    var gym by remember(state.settings.lastGym) { mutableStateOf(state.settings.lastGym) }
    var logging by remember { mutableStateOf<String?>(null) } // sport to start the dialog on
    var located by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val preview = androidx.compose.ui.platform.LocalInspectionMode.current
    // Pick the gym you're standing in (if location is allowed and the gym has a saved location).
    LaunchedEffect(data.gyms.size) {
        if (preview || data.gyms.none { it.lat != null }) return@LaunchedEffect
        val here = trainer.app.Here.now(context) ?: return@LaunchedEffect
        trainer.core.Geo.nearest(data.gyms, here.latitude, here.longitude) { it.forLifting }?.let {
            gym = it.name
            located = true
        }
    }

    fun start(workout: String) {
        repo.startSession(workout, gym)
        onOpenWorkout()
    }

    Column(Modifier.fillMaxSize().background(Ink.Black).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        LargeTitle("Today", today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")))

        UpdateBanner(state)

        if (data.program.isEmpty()) {
            SectionHeader("Get started")
            Group { GroupRow("Connect your sheet", "Settings → Google Sheet, then sync.") }
        }

        val active = state.active
        if (active != null) {
            Hero(
                kicker = "In progress",
                title = "Workout ${active.workout}",
                detail = "${data.logs.count { it.sessionId == active.sessionId }} of ${active.items.sumOf { it.sets }} sets done",
                preview = null,
                button = "Resume" to onOpenWorkout,
            )
        } else if (data.program.isNotEmpty()) {
            val w = suggestion.workout
            if (w != null) {
                val rows = Planner.workoutRows(data.program, w, today)
                Hero(
                    kicker = suggestion.reason,
                    title = "Workout $w",
                    detail = "${plural(rows.size, "exercise")}  ·  about ${estimateMinutes(rows, data)} min",
                    preview = rows.joinToString("  ·  ") { it.exercise },
                    button = "Start workout" to { start(w) },
                )
            } else {
                Hero(kicker = suggestion.reason, title = if (suggestion.reason == "Rest day") "Rest day" else "All done", detail = suggestion.nextUp?.let { "Next up: $it" } ?: "Nothing left this week.", preview = null, button = null)
            }

            val liftGyms = data.gyms.filter { it.forLifting }
            if (liftGyms.isNotEmpty()) {
                SectionHeader("Gym")
                Box(Modifier.padding(horizontal = Margin)) {
                    GymPills(liftGyms.map { it.name }, gym, { gym = if (gym == it) "" else it; located = false })
                }
                if (located) SectionFooter("Picked from your location")
            }

            SectionHeader("Other workouts")
            Group {
                data.workoutNames.filter { it != w }.forEach { name ->
                    val rows = Planner.workoutRows(data.program, name, today)
                    GroupRow("Workout $name", "${plural(rows.size, "exercise")} · about ${estimateMinutes(rows, data)} min", chevron = true, onClick = { start(name) })
                }
                GroupRow("Empty workout", "Add exercises as you go", chevron = true, onClick = { start("Other") })
            }
        }

        SectionHeader("This week")
        WeekGroup(state, today)

        if (state.climbingOn || state.activitiesOn) {
            SectionHeader("Activity")
            Group {
                if (state.climbingOn) GroupRow("Log a climb", chevron = true, leading = { Dot(Ink.Blue) }, onClick = { logging = "climbing" })
                if (state.activitiesOn) GroupRow("Log an activity", chevron = true, leading = { Dot(Ink.TextMid) }, onClick = { logging = "activity" })
            }
        }

        SyncFooter(repo, state)
    }

    logging?.let { first ->
        ActivityDialog(
            firstSport = first,
            sports = activitySports(data),
            climbGyms = data.gyms.filter { it.forClimbing }.map { it.name },
            defaultClimbGym = state.settings.lastClimbGym,
            onDismiss = { logging = null },
            onSave = { sport, min, intensity, notes, g, photo ->
                val id = repo.logActivity(today, sport, min, intensity, notes, g)
                if (photo != null) repo.addPhoto("Activities", id, photo)
                logging = null
            },
        )
    }
}

/** The main card: what to do now, with one primary button. */
@Composable
private fun Hero(kicker: String, title: String, detail: String, preview: String?, button: Pair<String, () -> Unit>?) {
    Column(
        Modifier.padding(horizontal = Margin).padding(top = 12.dp).fillMaxWidth(),
    ) {
        Text(kicker.uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim)
        Spacer(Modifier.height(4.dp))
        Text(title, style = T.Title.copy(fontWeight = FontWeight.Bold), color = Ink.Text)
        Text(detail, style = T.Subhead, color = Ink.TextMid, modifier = Modifier.padding(top = 2.dp))
        if (preview != null) Text(preview, style = T.Footnote, color = Ink.TextDim, modifier = Modifier.padding(top = 10.dp))
        if (button != null) {
            Spacer(Modifier.height(20.dp))
            PillButton(button.first, button.second, Modifier.fillMaxWidth(), style = Btn.Primary, height = 56.dp)
        }
    }
}

@Composable
private fun UpdateBanner(state: AppState) {
    val u = state.update ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    SectionHeader("Update")
    Group {
        GroupRow(
            "New version available",
            if (u.downloading) "Downloading…" else "Version ${u.versionName} · tap to install",
            chevron = !u.downloading,
            onClick = if (u.downloading) null else ({ Updater.install(context) }),
        )
    }
}

@Composable
private fun WeekGroup(state: AppState, today: LocalDate) {
    val data = state.data
    val start = Planner.weekStart(today)
    val slots = Planner.week(today, data.schedule, data.sessions)
    Group {
        for (d in DayOfWeek.entries) {
            val date = start.plusDays((d.value - 1).toLong())
            val plan = data.schedule.filter { it.day == d }
            val sessions = data.sessions.filter { it.date == date }
            val acts = data.activities.filter { it.date == date }
            if (plan.isEmpty() && sessions.isEmpty() && acts.isEmpty()) continue
            val planned = plan.joinToString(" + ") { p ->
                val label = if (p.activity == "lift") "Workout ${p.workout}" else p.activity.replaceFirstChar { it.uppercase() }
                label + if (p.optional) " (optional)" else ""
            }
            val doneBits = sessions.map { "Workout ${it.workout}" } + acts.map { it.sport.replaceFirstChar { c -> c.uppercase() } }
            val liftDone = plan.any { p -> p.activity == "lift" && slots.any { it.day == d && it.workout == p.workout && it.done } }
            val isToday = date == today
            GroupRow(
                title = planned.ifBlank { doneBits.joinToString(" + ") },
                subtitle = if (doneBits.isNotEmpty() && planned.isNotBlank()) "Done: " + doneBits.joinToString(", ") else null,
                value = when {
                    liftDone || (plan.isEmpty() && doneBits.isNotEmpty()) -> "✓"
                    isToday -> "Today"
                    date.isBefore(today) && plan.any { it.activity == "lift" } -> "Missed"
                    else -> null
                },
                titleColor = if (isToday) Ink.Text else Ink.TextMid,
                leading = {
                    Text(
                        Planner.dayShort(d),
                        style = T.Body.copy(fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (isToday) Ink.Text else Ink.TextDim,
                        modifier = Modifier.width(40.dp),
                    )
                },
            )
        }
    }
}

@Composable
fun SyncFooter(repo: Repository, state: AppState) {
    val s = state.sync
    val pending = state.data.pending.size
    val text = when {
        !state.settings.connected -> "Not connected to the sheet. Data stays on this phone."
        s.running -> "Syncing…"
        s.error != null -> "Sync problem: ${s.error}"
        pending > 0 -> "$pending change(s) waiting to sync"
        s.lastOkAt != null -> "Synced at " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(s.lastOkAt))
        else -> "Not synced yet"
    }
    Row(Modifier.fillMaxWidth().padding(start = Margin + 16.dp, end = Margin, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = T.Footnote, color = if (s.error != null && state.settings.connected) Ink.RedBright else Ink.TextDim, modifier = Modifier.weight(1f))
        if (state.settings.connected) PillButton("Sync now", { repo.requestSync(0) }, style = Btn.Quiet)
    }
}

@Composable
private fun Dot(c: androidx.compose.ui.graphics.Color) =
    Box(Modifier.size(10.dp).background(c, androidx.compose.foundation.shape.CircleShape))

@Composable
private fun ActivityDialog(
    firstSport: String,
    sports: List<String>,
    climbGyms: List<String>,
    defaultClimbGym: String,
    onDismiss: () -> Unit,
    onSave: (String, Int?, String, String, String, ByteArray?) -> Unit,
) {
    var sport by remember { mutableStateOf(if (firstSport == "climbing") "climbing" else sports.firstOrNull() ?: "") }
    var otherName by remember { mutableStateOf("") }
    var other by remember { mutableStateOf(firstSport != "climbing" && sports.isEmpty()) }
    var climbGym by remember { mutableStateOf(defaultClimbGym.ifBlank { climbGyms.firstOrNull().orEmpty() }) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Climbing: start on the climbing gym you're in, if location knows it.
    LaunchedEffect(Unit) {
        val gyms = (context.applicationContext as? trainer.app.TrainingApp)?.repo?.state?.value?.data?.gyms ?: return@LaunchedEffect
        if (gyms.none { it.lat != null }) return@LaunchedEffect
        val here = trainer.app.Here.now(context) ?: return@LaunchedEffect
        trainer.core.Geo.nearest(gyms, here.latitude, here.longitude) { it.forClimbing }?.let { climbGym = it.name }
    }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photo = runCatching { trainer.app.Photos.load(context, uri) }.getOrNull()
    }
    var minutes by remember { mutableStateOf("") }
    var intensity by remember { mutableStateOf("moderate") }
    var notes by remember { mutableStateOf("") }
    var askMinutes by remember { mutableStateOf(false) }
    if (askMinutes) {
        NumberDialog("Minutes", minutes.toDoubleOrNull(), 5.0, "min", false, { askMinutes = false }) { v ->
            minutes = v?.toInt()?.toString() ?: ""
            askMinutes = false
        }
    }
    BlackDialog(
        title = if (sport == "climbing") "Log a climb" else "Log activity",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Cancel", onDismiss, Modifier.weight(1f), height = 46.dp)
            val name = if (other) otherName.trim().lowercase() else sport
            PillButton("Save", { onSave(name, minutes.toIntOrNull(), intensity, notes.trim(), if (name == "climbing") climbGym else "", photo) }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp, enabled = name.isNotBlank())
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (sport != "climbing") {
                // Your sports: from the Schedule tab and what you've logged before, plus "Other" for anything new.
                val labels = sports.map { it.replaceFirstChar { c -> c.uppercase() } } + "Other"
                val selected = if (other) "Other" else sport.replaceFirstChar { it.uppercase() }
                GymPills(labels, selected, { l -> if (l == "Other") other = true else { other = false; sport = l.lowercase() } })
                if (other) Field(otherName, { otherName = it }, Modifier.fillMaxWidth(), label = "Activity (e.g. run, swim, soccer)")
            }
            if (sport == "climbing" && climbGyms.isNotEmpty()) GymPills(climbGyms, climbGym, { climbGym = it }, climbing = true)
            Segmented(listOf("easy" to "Easy", "moderate" to "Moderate", "hard" to "Hard"), intensity, { intensity = it })
            ValueReadout("Duration (optional)", minutes, "min", false, { askMinutes = true }, Modifier.fillMaxWidth())
            Field(notes, { notes = it }, Modifier.fillMaxWidth(), label = "Notes")
            PhotoPicker(photo, onPick = {
                pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, onClear = { photo = null })
            Text("Logged for today.", style = T.Footnote, color = Ink.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Activities to offer when logging: the Schedule's non-lifting ones, then past ones, most frequent first. */
private fun activitySports(data: trainer.core.TrainingData): List<String> {
    val skip = setOf("lift", "climb", "climbing", "rest", "")
    val scheduled = data.schedule.map { it.activity.lowercase().trim() }
    val logged = data.activities.map { it.sport.lowercase().trim() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    return (scheduled + logged).filter { it !in skip }.distinct().take(6)
}
