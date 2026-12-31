package trainer.app.ui

import trainer.app.climbingOn
import trainer.app.activitiesOn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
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
import kotlinx.coroutines.launch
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

    // "New gym" chip: name it here; it saves where you're standing, if location is allowed.
    var newGym by remember { mutableStateOf<trainer.core.Gym?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    newGym?.let { g ->
        GymDialog(
            gym = g, isNew = true,
            onDismiss = { newGym = null },
            onSave = { named ->
                newGym = null
                gym = named.name
                scope.launch {
                    val here = if (preview) null else trainer.app.Here.now(context)
                    repo.saveGym(if (here != null) named.copy(lat = here.latitude, lng = here.longitude) else named)
                }
            },
            onDelete = { newGym = null },
            onUpdateLocation = {},
        )
    }

    fun start(workout: String) {
        repo.startSession(workout, gym)
        onOpenWorkout()
    }

    val signIn = rememberGoogleSignIn(repo)
    val signInStatus by (repo?.signIn ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null)).collectAsState()
    // The main button sits at the bottom, in thumb reach, and stays there while the page scrolls.
    val sticky: Pair<String, () -> Unit>? = when {
        !state.settings.connected && data.program.isEmpty() -> "Sign in with Google" to signIn
        state.active != null -> "Resume workout ${state.active.workout}" to onOpenWorkout
        data.program.isNotEmpty() && suggestion.workout != null -> suggestion.workout!!.let { sw -> "Start workout $sw" to { start(sw) } }
        else -> null
    }
    if (!state.settings.connected && data.program.isEmpty()) {
        Welcome(signIn, signInStatus)
        return
    }
    Box(Modifier.fillMaxSize().background(Ink.Black)) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = if (sticky != null) 96.dp else 32.dp)) {
        // Compact header: the date, and the sync state (tap to sync). The workout below is the headline.
        TodayHeader(today, repo, state)

        UpdateBanner(state)

        if (data.program.isEmpty()) {
            SectionHeader("Almost there")
            Group { GroupRow("Your sheet is connected", "Your program shows up here after the first sync.") }
        }

        val active = state.active
        if (active != null) {
            Hero(
                kicker = "In progress",
                title = "Workout ${active.workout}",
                detail = "${data.logs.count { it.sessionId == active.sessionId }} of ${active.items.sumOf { it.sets }} sets done",
                preview = null,
                button = null,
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
                    button = null,
                )
            } else {
                Hero(kicker = suggestion.reason, title = if (suggestion.reason == "Rest day") "Rest day" else "All done", detail = suggestion.nextUp?.let { "Next up: $it" } ?: "Nothing left this week.", preview = null, button = null)
            }

            val liftGyms = data.gyms.filter { it.forLifting }
            run {
                SectionHeader("Gym")
                Box(Modifier.padding(start = Margin)) {
                    GymPills(liftGyms.map { it.name } + NEW_GYM, gym, { picked ->
                        if (picked == NEW_GYM) newGym = trainer.core.Gym("", "gym")
                        else { gym = if (gym == picked) "" else picked; located = false }
                    }, oneLine = true)
                }
                if (located) SectionFooter("Picked from your location")
            }

            SectionHeader("Other workouts")
            // Side by side, so they take one row instead of a list.
            Row(Modifier.padding(horizontal = Margin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                data.workoutNames.filter { it != w }.forEach { name ->
                    val rows = Planner.workoutRows(data.program, name, today)
                    Tile(name, "${estimateMinutes(rows, data)} min", Modifier.weight(1f)) { start(name) }
                }
                Tile("+", "Empty", Modifier.weight(1f)) { start("Other") }
            }
        }

        if (data.program.isNotEmpty() || data.sessions.isNotEmpty()) {
            SectionHeader("This week")
            WeekGroup(state, today)
        }

        if (state.climbingOn || state.activitiesOn) {
            Row(Modifier.padding(horizontal = Margin).padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.climbingOn) PillButton("Log a climb", { logging = "climbing" }, Modifier.weight(1f), height = 46.dp)
                if (state.activitiesOn) PillButton("Log activity", { logging = "activity" }, Modifier.weight(1f), height = 46.dp)
            }
        }

        // Sync lives in the header; a problem still shows here, where it's noticed.
        if (state.settings.connected && state.sync.error != null) SyncFooter(repo, state)
    }
    sticky?.let { (label, action) ->
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Ink.Black.copy(alpha = 0f), Ink.Black, Ink.Black)))
                .padding(start = Margin, end = Margin, top = 20.dp, bottom = 24.dp),
        ) { PillButton(label, action, Modifier.fillMaxWidth(), style = Btn.Primary, height = 56.dp) }
    }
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
        if (preview != null) Text(preview, style = T.Footnote, color = Ink.TextDim, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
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
    // One row of seven days: the plan as a small label, red when done, a ring around today.
    val data = state.data
    // Sunday to Saturday, like the History calendar.
    val start = today.minusDays((today.dayOfWeek.value % 7).toLong())
    Row(Modifier.padding(horizontal = Margin).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (k in 0..6) {
            val date = start.plusDays(k.toLong())
            val d = date.dayOfWeek
            val plan = data.schedule.filter { it.day == d }
            val sessions = data.sessions.filter { it.date == date }
            val acts = data.activities.filter { it.date == date }
            val lift = plan.firstOrNull { it.activity == "lift" }
            val liftDone = sessions.isNotEmpty()
            val other = plan.firstOrNull { it.activity != "lift" && it.activity != "rest" }
            val label = sessions.firstOrNull()?.workout?.take(1) ?: lift?.workout ?: ""
            val isToday = date == today
            val missed = lift != null && !liftDone && date.isBefore(today)
            val climbed = acts.any { it.sport == "climbing" } || sessions.any { it.climbing == "before" || it.climbing == "after" }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.name.take(1), style = T.Caption, color = if (isToday) Ink.Text else Ink.TextDim)
                Spacer(Modifier.height(6.dp))
                var m = Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape)
                m = when {
                    liftDone -> m.background(Ink.Accent)
                    label.isNotEmpty() -> m.background(Ink.Surface)
                    else -> m
                }
                if (isToday) m = m.border(1.5.dp, Ink.Text, androidx.compose.foundation.shape.CircleShape)
                else if (climbed && state.climbingOn) m = m.border(2.dp, Ink.Blue, androidx.compose.foundation.shape.CircleShape)
                Box(m, contentAlignment = Alignment.Center) {
                    Text(
                        label, style = T.Subhead.copy(fontWeight = FontWeight.SemiBold),
                        color = when { liftDone -> androidx.compose.ui.graphics.Color.White; missed -> Ink.TextDim; lift != null -> Ink.Text; else -> Ink.TextMid },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when { missed -> "missed"; lift == null && other != null -> other.activity.lowercase().take(8); else -> "" },
                    style = T.Caption.copy(fontSize = 10.sp), color = Ink.TextDim, maxLines = 1,
                )
            }
        }
    }
}

/** A small square-ish button: big label, small caption. */
@Composable
private fun Tile(label: String, caption: String, modifier: Modifier, onClick: () -> Unit) {
    Pressable(onClick, modifier.height(64.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = T.Title3.copy(fontWeight = FontWeight.SemiBold), color = Ink.Text)
            Text(caption, style = T.Caption, color = Ink.TextDim)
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

private const val NEW_GYM = "+"

/** First launch: the logo, one line about the app, and the sign-in button in thumb reach. */
@Composable
private fun Welcome(onSignIn: () -> Unit, status: String?) {
    Column(
        Modifier.fillMaxSize().background(Ink.Black).statusBarsPadding().padding(horizontal = Margin),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(trainer.app.R.drawable.ic_launcher_fg), null, Modifier.size(150.dp),
        )
        Text("Gamma Program", style = T.LargeTitle.copy(fontWeight = FontWeight.Bold), color = Ink.Text, modifier = Modifier.padding(top = 4.dp))
        Text(
            "Log workouts in a few taps.\nGet a plan that adapts to you.", style = T.Body, color = Ink.TextMid,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 10.dp),
        )
        Spacer(Modifier.weight(1.3f))
        PillButton("Sign in with Google", onSignIn, Modifier.fillMaxWidth(), style = Btn.Primary, height = 56.dp)
        Text(
            status ?: "Your data stays in your own Google Drive.", style = T.Footnote, color = Ink.TextDim,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 12.dp, bottom = 28.dp),
        )
    }
}

@Composable
private fun TodayHeader(today: LocalDate, repo: Repository?, state: AppState) {
    val s = state.sync
    val (label, color) = when {
        !state.settings.connected -> "Not synced" to Ink.TextDim
        s.running -> "Syncing…" to Ink.TextDim
        s.error != null -> "Sync problem" to Ink.RedBright
        state.data.pending.isNotEmpty() -> "Saving…" to Ink.TextDim
        else -> "Synced" to Ink.TextDim
    }
    Row(Modifier.fillMaxWidth().padding(start = Margin, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")).uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim, modifier = Modifier.weight(1f))
        Text(
            label, style = T.Caption, color = color,
            modifier = Modifier.clip(Pill).clickable(enabled = repo != null && state.settings.connected) { repo?.requestSync(0) }.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}
