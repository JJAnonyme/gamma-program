package trainer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import trainer.app.AppState
import trainer.app.Repository
import trainer.core.Planner
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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

    Column(
        Modifier.fillMaxSize().background(Ink.Black).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Light, color = Ink.Text)
        val todays = data.schedule.filter { it.day == today.dayOfWeek }
        Text(
            if (todays.isEmpty()) "Nothing planned today." else "Planned: " + todays.joinToString(" + ") { it.workout.ifBlank { it.activity } + if (it.optional) " (optional)" else "" },
            style = MaterialTheme.typography.bodyMedium,
            color = Ink.TextMid,
        )

        if (data.program.isEmpty()) {
            Panel {
                Text("No program loaded yet. Connect the sheet in Settings and sync.", Modifier.padding(16.dp), color = Ink.TextMid)
            }
        }

        val active = state.active
        if (active != null) {
            Panel {
                Column(Modifier.padding(16.dp)) {
                    Text("Workout ${active.workout} in progress", style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                    RedButton("Resume", onOpenWorkout, Modifier.fillMaxWidth().padding(top = 12.dp), strong = true, height = 60.dp)
                }
            }
        } else if (data.program.isNotEmpty()) {
            Panel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val w = suggestion.workout
                    if (w != null) {
                        Text(suggestion.reason, style = MaterialTheme.typography.labelLarge, color = Ink.TextMid)
                        RedButton("Start workout $w", { start(w) }, Modifier.fillMaxWidth(), strong = true, height = 68.dp)
                    } else {
                        Text(suggestion.reason, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
                        suggestion.nextUp?.let { Text("Next: $it", style = MaterialTheme.typography.bodyMedium, color = Ink.TextMid) }
                    }
                    SectionTitle("Or start")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.workoutNames.filter { it != w }.forEach { name -> RedButton(name, { start(name) }, Modifier.padding(bottom = 8.dp)) }
                        RedButton("Other (empty)", { start("Other") }, Modifier.padding(bottom = 8.dp))
                    }
                    if (data.gyms.isNotEmpty()) {
                        SectionTitle("Gym")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            data.gyms.forEach { g -> Choice(g.name, gym == g.name, { gym = if (gym == g.name) "" else g.name }, Modifier.padding(bottom = 8.dp)) }
                        }
                    }
                }
            }
        }

        SectionTitle("This week")
        WeekView(state, today)

        RedButton("Log ultimate, climbing or cardio", { logging = true }, Modifier.fillMaxWidth(), height = 52.dp)

        SyncLine(repo, state)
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

@Composable
private fun WeekView(state: AppState, today: LocalDate) {
    val data = state.data
    val start = Planner.weekStart(today)
    val slots = Planner.week(today, data.schedule, data.sessions)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (d in DayOfWeek.entries) {
            val date = start.plusDays((d.value - 1).toLong())
            val plan = data.schedule.filter { it.day == d }
            val done = data.sessions.filter { it.date == date }.map { "${it.workout} ✓" } +
                data.activities.filter { it.date == date }.map { "${it.sport} ✓" }
            if (plan.isEmpty() && done.isEmpty()) continue
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    Planner.dayShort(d),
                    Modifier.width(44.dp),
                    fontWeight = if (date == today) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (date == today) Ink.Text else Ink.TextDim,
                )
                Column {
                    val planned = plan.joinToString(" + ") { p ->
                        val label = p.workout.ifBlank { p.activity }
                        val ok = p.activity == "lift" && slots.any { it.day == d && it.workout == p.workout && it.done }
                        label + (if (ok) " ✓" else "") + (if (p.optional) " (opt)" else "")
                    }
                    if (planned.isNotBlank()) Text(planned, style = MaterialTheme.typography.bodyMedium, color = if (date == today) Ink.Text else Ink.TextMid)
                    val off = done.filter { !planned.contains(it) }
                    if (off.isNotEmpty()) Text("Done: " + off.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = Ink.TextMid)
                }
            }
        }
    }
}

@Composable
fun SyncLine(repo: Repository, state: AppState) {
    val s = state.sync
    val pending = state.data.pending.size
    val text = when {
        !state.settings.connected -> "Not connected to the sheet. Data stays on this phone."
        s.running -> "Syncing…"
        s.error != null -> "Sync problem: ${s.error}"
        pending > 0 -> "$pending change(s) waiting to sync"
        s.lastOkAt != null -> "Synced " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(s.lastOkAt))
        else -> "Not synced yet"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (s.error != null && state.settings.connected) Ink.RedBright else Ink.TextDim, modifier = Modifier.weight(1f))
        if (state.settings.connected) RedButton("Sync", { repo.requestSync(0) }, height = 36.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
        title = "Log activity (today)",
        onDismiss = onDismiss,
        buttons = {
            RedButton("Cancel", onDismiss)
            RedButton("Save", { onSave(sport, minutes.toIntOrNull(), intensity, notes.trim()) }, strong = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ultimate", "climbing", "conditioning", "other").forEach { s -> Choice(s, sport == s, { sport = s }, Modifier.padding(bottom = 8.dp)) }
            }
            RedButton(if (minutes.isEmpty()) "Minutes: tap to set" else "$minutes min", { askMinutes = true }, Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("easy", "moderate", "hard").forEach { s -> Choice(s, intensity == s, { intensity = s }, Modifier.padding(bottom = 8.dp)) }
            }
            Field(notes, { notes = it }, Modifier.fillMaxWidth(), label = "Notes")
        }
    }
}
