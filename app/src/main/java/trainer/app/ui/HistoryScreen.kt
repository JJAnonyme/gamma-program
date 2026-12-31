package trainer.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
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
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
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

internal sealed interface Entry {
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
fun HistoryScreen(repo: Repository?, state: AppState, today: java.time.LocalDate = java.time.LocalDate.now(), photoOf: (String) -> java.io.File? = { null }) {
    val data = state.data
    val entries = (data.sessions.map { Entry.S(it) } + data.activities.map { Entry.A(it) })
        .sortedWith(compareByDescending<Entry> { it.date }.thenBy { if (it is Entry.S) 0 else 1 })
    val byMonth = entries.groupBy { it.date.withDayOfMonth(1) }
    val open = remember { mutableStateMapOf<String, Boolean>() }
    var deleting by remember { mutableStateOf<Entry?>(null) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var photoFor by remember { mutableStateOf<Pair<String, String>?>(null) } // tab to key
    var photoVersion by remember { mutableStateOf(0) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = photoFor
        if (uri != null && target != null && repo != null) {
            runCatching { trainer.app.Photos.load(context, uri) }.getOrNull()?.let { repo.addPhoto(target.first, target.second, it); photoVersion++ }
        }
        photoFor = null
    }
    fun pickFor(tab: String, key: String) {
        photoFor = tab to key
        pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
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

    editing?.let { e ->
        EditEntryDialog(e, data, today, onDismiss = { editing = null }) { date, name, gym, minutes, intensity, notes ->
            when (e) {
                is Entry.S -> repo?.editSession(e.s.id, date, name, gym, minutes, notes)
                is Entry.A -> repo?.editActivity(e.a.id, date, name, minutes, intensity, gym, notes)
            }
            editing = null
        }
    }

    LazyColumn(Modifier.fillMaxSize().background(Ink.Black), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { LargeTitle("History") }
        item { HistoryCalendar(state, today, photoOf) }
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
                                    subtitle = listOfNotNull(
                                        e.a.gym.ifBlank { null }, e.a.durationMin?.let { "$it min" }, e.a.intensity.ifBlank { null }, e.a.notes.ifBlank { null },
                                        if (e.a.source == "strava") "from Strava" else null,
                                    ).joinToString(" · ").ifBlank { null },
                                    value = if (!canDelete) null else if (isOpen) "˄" else "˅",
                                    leading = { DateBadge(e.date, if (e.a.sport == "climbing") Ink.Blue else null) },
                                    onClick = if (canDelete) ({ open[e.key] = !isOpen }) else null,
                                    below = if (!isOpen) null else ({
                                        Column(Modifier.padding(start = 52.dp)) {
                                            PhotoRow(repo, e.a.id, e.a.photo, photoVersion) { pickFor("Activities", e.a.id) }
                                            EditDeleteRow(onEdit = { editing = e }, deleteText = "Delete activity") { deleting = e }
                                        }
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
                                            PhotoRow(repo, e.s.id, e.s.photo, photoVersion) { pickFor("Sessions", e.s.id) }
                                            if (e.s.stravaId.isNotBlank() && !e.s.stravaId.startsWith("error")) {
                                                Text("Posted to Strava", style = T.Footnote, color = Ink.TextDim, modifier = Modifier.padding(top = 4.dp))
                                            }
                                            EditDeleteRow(Modifier.padding(top = 6.dp), onEdit = { editing = e }, deleteText = "Delete workout") { deleting = e }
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

/** The local photo if this phone has it, else a link to Drive, else "Add photo". */
@Composable
private fun PhotoRow(repo: Repository?, key: String, driveUrl: String, version: Int, onAdd: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val local = remember(key, version) { repo?.photoFile(key)?.let { trainer.app.Photos.thumbnail(it.path)?.asImageBitmap() } }
    when {
        local != null -> androidx.compose.foundation.Image(
            local, null,
            Modifier.padding(top = 8.dp).fillMaxWidth().height(200.dp).clip(Rounded),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
        driveUrl.isNotBlank() -> PillButton("Open photo", {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(driveUrl)))
        }, style = Btn.Quiet)
        repo != null -> PillButton("Add photo", onAdd, style = Btn.Quiet)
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
private fun DateBadge(date: LocalDate, accent: androidx.compose.ui.graphics.Color? = null) {
    Column(Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(date.dayOfMonth.toString(), style = T.Title3.copy(fontWeight = FontWeight.Medium), color = accent ?: Ink.Text)
        Text(date.format(DateTimeFormatter.ofPattern("EEE")).uppercase(), style = T.Caption, color = Ink.TextDim)
    }
}

@Composable
private fun EditDeleteRow(modifier: Modifier = Modifier, onEdit: () -> Unit, deleteText: String, onDelete: () -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Edit", onEdit, height = 38.dp)
        PillButton(deleteText, onDelete, style = Btn.Quiet)
    }
}

/** Change the date (the main reason: logged on the wrong day), name, gym, minutes and notes. */
@Composable
internal fun EditEntryDialog(
    entry: Entry,
    data: trainer.core.TrainingData,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (date: LocalDate, name: String, gym: String, minutes: Int?, intensity: String, notes: String) -> Unit,
) {
    val isSession = entry is Entry.S
    var date by remember { mutableStateOf(entry.date) }
    var name by remember { mutableStateOf(when (entry) { is Entry.S -> entry.s.workout; is Entry.A -> entry.a.sport }) }
    var gym by remember { mutableStateOf(when (entry) { is Entry.S -> entry.s.gym; is Entry.A -> entry.a.gym }) }
    var minutes by remember { mutableStateOf((when (entry) { is Entry.S -> entry.s.durationMin; is Entry.A -> entry.a.durationMin })?.toString() ?: "") }
    var intensity by remember { mutableStateOf((entry as? Entry.A)?.a?.intensity ?: "") }
    var notes by remember { mutableStateOf(when (entry) { is Entry.S -> entry.s.notes; is Entry.A -> entry.a.notes }) }
    val climbing = (entry as? Entry.A)?.a?.sport == "climbing"
    val gyms = data.gyms.filter { if (climbing) it.forClimbing else it.forLifting }.map { it.name }
    val names = if (isSession) (data.workoutNames + data.sessions.map { it.workout }).distinct().filter { it.isNotBlank() } else emptyList()

    BlackDialog(
        title = if (isSession) "Edit workout" else "Edit activity",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Cancel", onDismiss, Modifier.weight(1f), height = 46.dp)
            PillButton("Save", { onSave(date, name, gym, minutes.trim().toIntOrNull(), intensity, notes) }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp)
        },
    ) {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
            // Date: one day back or forward per tap (never after today).
            Label("Date")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pressable({ date = date.minusDays(1) }, Modifier.size(44.dp), shape = CircleShape) { Text("‹", style = T.Title2, color = Ink.Text) }
                Text(
                    date.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy")), style = T.Headline, color = Ink.Text,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                Pressable({ if (date < today) date = date.plusDays(1) }, Modifier.size(44.dp), shape = CircleShape) {
                    Text("›", style = T.Title2, color = if (date < today) Ink.Text else Ink.TextDim)
                }
            }
            if (isSession && names.isNotEmpty()) {
                Label("Workout")
                GymPills(names, name, { name = it }, oneLine = true)
            } else if (!isSession) {
                Label("Sport")
                Field(name, { name = it }, Modifier.fillMaxWidth())
            }
            if (gyms.isNotEmpty()) {
                Label(if (climbing) "Climbing gym" else "Gym")
                GymPills(gyms, gym, { gym = if (gym == it) "" else it }, climbing = climbing, oneLine = true)
            }
            Label("Minutes")
            Field(minutes, { minutes = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
            if (!isSession) {
                Label("Intensity")
                GymPills(listOf("easy", "moderate", "hard"), intensity, { intensity = if (intensity == it) "" else it }, oneLine = true)
            }
            Label("Notes")
            Field(notes, { notes = it }, Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text.uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
