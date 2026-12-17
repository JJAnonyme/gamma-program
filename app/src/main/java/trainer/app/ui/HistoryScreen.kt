package trainer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import trainer.app.AppState
import trainer.app.Repository
import trainer.core.Activity
import trainer.core.Session
import trainer.core.fmtNum
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private sealed interface Entry {
    val date: LocalDate
    val key: String

    data class S(val s: Session) : Entry {
        override val date = s.date
        override val key = "s-" + s.id
    }

    data class A(val a: Activity) : Entry {
        override val date = a.date
        override val key = "a-" + a.id + a.date + a.sport
    }
}

@Composable
fun HistoryScreen(repo: Repository?, state: AppState) {
    val data = state.data
    val entries = (data.sessions.map { Entry.S(it) } + data.activities.map { Entry.A(it) })
        .sortedWith(compareByDescending<Entry> { it.date }.thenBy { if (it is Entry.S) 0 else 1 })
    val byMonth = entries.groupBy { it.date.withDayOfMonth(1) }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    var deleting by remember { mutableStateOf<Entry?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy")

    deleting?.let { e ->
        ConfirmDelete(e, onDismiss = { deleting = null }) {
            when (e) {
                is Entry.S -> repo?.deleteSession(e.s.id, context)
                is Entry.A -> repo?.deleteActivity(e.a.id)
            }
            open.remove(e.key)
            deleting = null
        }
    }

    LazyColumn(Modifier.fillMaxSize().background(Ink.Black), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { LargeTitle("History") }
        if (entries.isEmpty()) item {
            SectionFooter("Nothing yet. Connect the sheet in Settings to load your history.")
        }
        byMonth.forEach { (month, list) ->
            item(key = "h-$month") { SectionHeader(month.format(monthFmt)) }
            item(key = "g-$month") {
                Group {
                    list.forEach { e ->
                        when (e) {
                            is Entry.A -> {
                                val isOpen = open[e.key] == true
                                val canDelete = e.a.id.isNotBlank()
                                GroupRow(
                                    title = e.a.sport.replaceFirstChar { it.uppercase() },
                                    subtitle = listOfNotNull(e.a.durationMin?.let { "$it min" }, e.a.intensity.ifBlank { null }, e.a.notes.ifBlank { null }).joinToString(" · ").ifBlank { null },
                                    value = if (!canDelete) null else if (isOpen) "˄" else "˅",
                                    leading = { DateBadge(e.date) },
                                    onClick = if (canDelete) ({ open[e.key] = !isOpen }) else null,
                                    below = if (!isOpen) null else ({
                                        DeleteLink("Delete activity", Modifier.padding(start = 52.dp)) { deleting = e }
                                    }),
                                )
                            }
                            is Entry.S -> {
                                val sets = data.logs.filter { it.sessionId == e.s.id }
                                val vol = sets.sumOf { (it.weightLb ?: 0.0) * (it.reps ?: 0) }
                                val isOpen = open[e.key] == true
                                GroupRow(
                                    title = "Workout ${e.s.workout}" + if (e.s.status == "partial") " · partial" else if (e.s.status == "in_progress") " · in progress" else "",
                                    subtitle = listOfNotNull(
                                        plural(sets.map { it.exercise }.distinct().size, "exercise"),
                                        plural(sets.size, "set"),
                                        if (vol > 0) "${"%,d".format(vol.toLong())} lb" else null,
                                    ).joinToString(" · "),
                                    value = if (isOpen) "˄" else "˅",
                                    leading = { DateBadge(e.date) },
                                    onClick = { open[e.key] = !isOpen },
                                    below = if (!isOpen) null else ({
                                        Column(Modifier.padding(start = 52.dp)) {
                                            if (e.s.notes.isNotBlank()) Text(e.s.notes, style = T.Footnote, color = Ink.TextDim, modifier = Modifier.padding(bottom = 6.dp))
                                            sets.groupBy { it.exercise }.forEach { (ex, l) ->
                                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                                                    Text(ex, style = T.Subhead, color = Ink.TextMid, modifier = Modifier.weight(1f))
                                                    Text(
                                                        l.sortedBy { it.set }.joinToString("  ") { s -> (s.weightLb?.let { fmtNum(it) + "×" } ?: "") + (s.reps ?: "—") },
                                                        style = T.Subhead, color = Ink.Text, textAlign = TextAlign.End,
                                                    )
                                                }
                                            }
                                            DeleteLink("Delete workout", Modifier.padding(top = 6.dp)) { deleting = e }
                                        }
                                    }),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier) { PillButton(text, onClick, style = Btn.Quiet) }
}

@Composable
private fun ConfirmDelete(entry: Entry, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val what = when (entry) {
        is Entry.S -> "Workout ${entry.s.workout}"
        is Entry.A -> entry.a.sport.replaceFirstChar { it.uppercase() }
    }
    val date = entry.date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    BlackDialog(
        title = "Delete $what?",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Cancel", onDismiss, Modifier.weight(1f), height = 46.dp)
            PillButton("Delete", onConfirm, Modifier.weight(1f), style = Btn.Primary, height = 46.dp)
        },
    ) {
        Text(
            if (entry is Entry.S) "$date. This removes the workout and all its sets from the app and the sheet." else "$date. This removes it from the app and the sheet.",
            style = T.Subhead, color = Ink.TextMid, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Day number over weekday, fixed width so every row's text starts in the same place. */
@Composable
private fun DateBadge(date: LocalDate) {
    Column(Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(date.dayOfMonth.toString(), style = T.Title3.copy(fontWeight = FontWeight.Medium), color = Ink.Text)
        Text(date.format(DateTimeFormatter.ofPattern("EEE")).uppercase(), style = T.Caption, color = Ink.TextDim)
    }
}
