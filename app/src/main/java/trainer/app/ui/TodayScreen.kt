package trainer.app.ui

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
    val suggestion = Planner.suggest(today, data.schedule, data.sessions)
    var gym by remember(state.settings.lastGym) { mutableStateOf(state.settings.lastGym) }
    var logging by remember { mutableStateOf(false) }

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

            if (data.gyms.isNotEmpty()) {
                SectionHeader("Gym")
                FlowRow(Modifier.padding(horizontal = Margin), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    data.gyms.forEach { g ->
                        val on = gym == g.name
                        Pressable(
                            { gym = if (on) "" else g.name }, Modifier.height(36.dp), shape = Pill,
                            border = if (on) Ink.RedBright else Ink.RedFaint, borderWidth = if (on) 1.5.dp else 1.dp,
                        ) { Text(g.name, style = T.Subhead.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) Ink.Text else Ink.TextMid, modifier = Modifier.padding(horizontal = 16.dp)) }
                    }
                }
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

        SectionHeader("Activity")
        Group { GroupRow("Log ultimate, climbing or cardio", chevron = true, onClick = { logging = true }) }

        SyncFooter(repo, state)
    }

    if (logging) {
        ActivityDialog(
            onDismiss = { logging = false },
            onSave = { sport, min, intensity, notes ->
                repo.logActivity(today, sport, min, intensity, notes)
                logging = false
            },
        )
    }
}

/** The main card: what to do now, with one primary button. */
@Composable
private fun Hero(kicker: String, title: String, detail: String, preview: String?, button: Pair<String, () -> Unit>?) {
    Column(
        Modifier.padding(horizontal = Margin).padding(top = 8.dp).fillMaxWidth()
            .border(1.dp, Ink.RedFaint, Rounded).padding(20.dp),
    ) {
        Text(kicker.uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim)
        Spacer(Modifier.height(4.dp))
        Text(title, style = T.Title, color = Ink.Text)
        Text(detail, style = T.Subhead, color = Ink.TextMid, modifier = Modifier.padding(top = 2.dp))
        if (preview != null) Text(preview, style = T.Footnote, color = Ink.TextDim, modifier = Modifier.padding(top = 10.dp))
        if (button != null) {
            Spacer(Modifier.height(18.dp))
            PillButton(button.first, button.second, Modifier.fillMaxWidth(), style = Btn.Primary, height = 54.dp)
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
private fun ActivityDialog(onDismiss: () -> Unit, onSave: (String, Int?, String, String) -> Unit) {
    var sport by remember { mutableStateOf("ultimate") }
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
        title = "Log activity",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Cancel", onDismiss, Modifier.weight(1f), height = 46.dp)
            PillButton("Save", { onSave(sport, minutes.toIntOrNull(), intensity, notes.trim()) }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Segmented(listOf("ultimate" to "Ultimate", "climbing" to "Climb", "conditioning" to "Cardio", "other" to "Other"), sport, { sport = it })
            Segmented(listOf("easy" to "Easy", "moderate" to "Moderate", "hard" to "Hard"), intensity, { intensity = it })
            ValueReadout("Duration", minutes, "min", false, { askMinutes = true }, Modifier.fillMaxWidth())
            Field(notes, { notes = it }, Modifier.fillMaxWidth(), label = "Notes")
            Text("Logged for today.", style = T.Footnote, color = Ink.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}
