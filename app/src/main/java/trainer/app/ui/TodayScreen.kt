package trainer.app.ui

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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        val todays = data.schedule.filter { it.day == today.dayOfWeek }
        Text(
            if (todays.isEmpty()) "Nothing planned today." else "Planned: " + todays.joinToString(" + ") { it.workout.ifBlank { it.activity } + if (it.optional) " (optional)" else "" },
            style = MaterialTheme.typography.bodyMedium,
        )

        if (data.program.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "No program loaded yet. Connect the sheet in Settings and sync.",
                    Modifier.padding(16.dp),
                )
            }
        }

        val active = state.active
        if (active != null) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Workout ${active.workout} in progress", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = onOpenWorkout, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(56.dp)) { Text("Resume", fontSize = 18.sp) }
                }
            }
        } else if (data.program.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val w = suggestion.workout
                    if (w != null) {
                        Text(suggestion.reason, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Button(onClick = { start(w) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                            Text("Start workout $w", fontSize = 20.sp)
                        }
                    } else {
                        Text(suggestion.reason, style = MaterialTheme.typography.titleMedium)
                        suggestion.nextUp?.let { Text("Next: $it", style = MaterialTheme.typography.bodyMedium) }
                    }
                    Text("Or start:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.workoutNames.filter { it != w }.forEach { name -> OutlinedButton(onClick = { start(name) }) { Text(name) } }
                        OutlinedButton(onClick = { start("Other") }) { Text("Other (empty)") }
                    }
                    if (data.gyms.isNotEmpty()) {
                        Text("Gym", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            data.gyms.forEach { g -> FilterChip(selected = gym == g.name, onClick = { gym = if (gym == g.name) "" else g.name }, label = { Text(g.name) }) }
                        }
                    }
                }
            }
        }

        SectionTitle("This week")
        WeekView(state, today)

        OutlinedButton(onClick = { logging = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Log ultimate, climbing or cardio") }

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
                    fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                    color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Column {
                    val planned = plan.joinToString(" + ") { p ->
                        val label = p.workout.ifBlank { p.activity }
                        val ok = p.activity == "lift" && slots.any { it.day == d && it.workout == p.workout && it.done }
                        label + (if (ok) " ✓" else "") + (if (p.optional) " (opt)" else "")
                    }
                    if (planned.isNotBlank()) Text(planned, style = MaterialTheme.typography.bodyMedium)
                    val off = done.filter { !planned.contains(it) }
                    if (off.isNotEmpty()) Text("Done: " + off.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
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
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (state.settings.connected) TextButton(onClick = { repo.requestSync(0) }) { Text("Sync") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityDialog(onDismiss: () -> Unit, onSave: (String, Int?, String, String) -> Unit) {
    var sport by remember { mutableStateOf("ultimate") }
    var minutes by remember { mutableStateOf("") }
    var intensity by remember { mutableStateOf("moderate") }
    var notes by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log activity (today)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ultimate", "climbing", "conditioning", "other").forEach { s ->
                        FilterChip(selected = sport == s, onClick = { sport = s }, label = { Text(s) })
                    }
                }
                OutlinedTextField(minutes, { v -> minutes = v.filter(Char::isDigit) }, label = { Text("Minutes") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("easy", "moderate", "hard").forEach { s -> FilterChip(selected = intensity == s, onClick = { intensity = s }, label = { Text(s) }) }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(sport, minutes.toIntOrNull(), intensity, notes.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
