package trainer.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import trainer.app.AppState
import trainer.core.Activity
import trainer.core.Session
import trainer.core.fmtNum
import java.time.format.DateTimeFormatter

private sealed interface Entry {
    val sortKey: String

    data class S(val s: Session) : Entry {
        override val sortKey = s.date.toString() + "1" + s.id
    }

    data class A(val a: Activity) : Entry {
        override val sortKey = a.date.toString() + "0" + a.id
    }
}

@Composable
fun HistoryScreen(state: AppState) {
    val data = state.data
    val entries = (data.sessions.map { Entry.S(it) } + data.activities.map { Entry.A(it) }).sortedByDescending { it.sortKey }
    val fmt = DateTimeFormatter.ofPattern("EEE d MMM")
    LazyColumn(Modifier.fillMaxSize().background(Ink.Black), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("History", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Light, color = Ink.Text) }
        if (entries.isEmpty()) item { Text("Nothing yet. Connect the sheet in Settings to load your history.", color = Ink.TextMid) }
        items(entries, key = { it.sortKey }) { e ->
            when (e) {
                is Entry.A -> Panel {
                    Column(Modifier.padding(12.dp)) {
                        Text("${e.a.date.format(fmt)} · ${e.a.sport.replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.titleSmall, color = Ink.Text)
                        val bits = listOfNotNull(e.a.durationMin?.let { "$it min" }, e.a.intensity.ifBlank { null }, e.a.notes.ifBlank { null })
                        if (bits.isNotEmpty()) Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Ink.TextMid)
                    }
                }
                is Entry.S -> {
                    var open by remember { mutableStateOf(false) }
                    val sets = data.logs.filter { it.sessionId == e.s.id }
                    Panel(onClick = { open = !open }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "${e.s.date.format(fmt)} · Workout ${e.s.workout}" + if (e.s.status != "done") " (${e.s.status.replace('_', ' ')})" else "",
                                style = MaterialTheme.typography.titleSmall,
                                color = Ink.Text,
                            )
                            val vol = sets.sumOf { (it.weightLb ?: 0.0) * (it.reps ?: 0) }
                            Text(
                                listOfNotNull(
                                    "${sets.map { it.exercise }.distinct().size} exercises, ${sets.size} sets",
                                    if (vol > 0) "${fmtNum(vol)} lb volume" else null,
                                    e.s.gym.ifBlank { null },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = Ink.TextMid,
                            )
                            if (e.s.notes.isNotBlank()) Text(e.s.notes, style = MaterialTheme.typography.bodySmall, color = Ink.TextDim)
                            if (open) {
                                sets.groupBy { it.exercise }.forEach { (ex, list) ->
                                    Row(Modifier.padding(top = 6.dp)) {
                                        Text(ex, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Ink.TextMid)
                                        Text(
                                            list.sortedBy { it.set }.joinToString(", ") { s -> (s.weightLb?.let { fmtNum(it) + "×" } ?: "") + (s.reps ?: "—") },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Ink.Text,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
