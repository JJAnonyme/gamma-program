package trainer.app.ui

import trainer.app.climbingOn
import trainer.app.activitiesOn
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import trainer.app.AppState
import trainer.app.Repository
import trainer.app.RestTimer
import trainer.core.ActiveSession
import trainer.core.LoadType
import trainer.core.Planner
import trainer.core.SetLog
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.asImageBitmap
import trainer.core.SessionStatus
import trainer.core.Plates
import trainer.core.Records
import trainer.core.SetPlan
import trainer.core.fmtNum
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.LocalDateTime
import java.time.LocalTime

private data class EditTarget(val itemIndex: Int, val set: Int, val field: String)

/** Column widths of the set table, shared by the header and every row so they line up. */
private object Cols {
    val Set = 30.dp
    val Weight = 84.dp
    val Reps = 68.dp
    val Check = 44.dp
    val Gap = 8.dp
}

@Composable
fun WorkoutScreen(repo: Repository, state: AppState, onLeave: () -> Unit) {
    val active = state.active ?: return
    val data = state.data
    val context = LocalContext.current
    BackHandler { onLeave() }

    // Values the user changed on sets not yet logged, keyed "item:set".
    val drafts = remember { mutableStateMapOf<String, SetPlan>() }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var picking by remember { mutableStateOf<Int?>(null) } // -1 = add, otherwise swap item index
    var finishing by remember { mutableStateOf(false) }
    var logEdit by remember { mutableStateOf<SetLog?>(null) }
    var prToast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(prToast) { if (prToast != null) { delay(3500); prToast = null } }

    val logs = data.logs
    val mine = logs.filter { it.sessionId == active.sessionId }
    val prefills = active.items.map { item -> Planner.prefill(data.exercise(item.exercise), item, logs, active.sessionId) }
    val previous = active.items.map { item -> Planner.lastSets(item.exercise, logs, active.sessionId) }

    fun loggedOf(name: String) = mine.filter { it.exercise.equals(name, ignoreCase = true) }.associateBy { it.set }

    // One exercise on screen at a time; the tiles at the top switch between them.
    // -1 = warm-up. Starts on the first exercise with sets left.
    var current by remember { mutableIntStateOf(Int.MIN_VALUE) }
    val firstOpen = active.items.indices.firstOrNull { loggedOf(active.items[it].exercise).size < active.items[it].sets } ?: 0
    val sel = if (current == Int.MIN_VALUE || current >= active.items.size) firstOpen else current

    /** Pre-filled values for a set not logged yet: user's edit, else carry the weight from the previous set. */
    fun planFor(i: Int, set: Int): SetPlan {
        drafts["$i:$set"]?.let { return it }
        val base = prefills[i].sets.getOrNull(set - 1) ?: prefills[i].sets.lastOrNull() ?: SetPlan(null, active.items[i].repMin)
        val prev = loggedOf(active.items[i].exercise).filterKeys { it < set }.maxByOrNull { it.key }?.value
        return if (prev != null) base.copy(weightLb = prev.weightLb) else base
    }

    /** "DB RDL · set 2" for the timer notification. */
    fun nextLabel(afterItem: Int, afterSet: Int): String {
        val item = active.items[afterItem]
        if (afterSet < item.sets) return "${item.exercise} · set ${afterSet + 1}"
        val next = active.items.drop(afterItem + 1).firstOrNull { loggedOf(it.exercise).size < it.sets }
        return next?.exercise ?: "done"
    }

    /** A changed weight or rep count applies to the later sets not logged yet (only the part that changed). */
    fun carryForward(i: Int, fromSet: Int, before: SetPlan, w: Double?, r: Int?) {
        if (w == before.weightLb && r == before.reps) return
        val logged = loggedOf(active.items[i].exercise)
        for (s in fromSet + 1..active.items[i].sets) {
            if (s in logged) continue
            val k = "$i:$s"
            var plan = drafts[k] ?: planFor(i, s)
            if (w != before.weightLb) plan = plan.copy(weightLb = w)
            if (r != before.reps) plan = plan.copy(reps = r)
            drafts[k] = plan
        }
    }

    fun complete(i: Int, set: Int) {
        val item = active.items[i]
        val p = planFor(i, set)
        val newSet = SetLog(active.sessionId, active.date, item.exercise, set, p.weightLb, p.reps)
        Records.of(newSet, logs + newSet).firstOrNull()?.let { kind ->
            prToast = "${item.exercise}  ·  " + (p.weightLb?.let { fmtNum(it) + " × " } ?: "") + (p.reps ?: "") + "  ·  " + kind.label
        }
        repo.logSet(item.exercise, set, p.weightLb, p.reps)
        drafts.remove("$i:$set")
        val label = nextLabel(i, set)
        val allDone = active.items.withIndex().all { (j, it) -> loggedOf(it.exercise).size + (if (j == i) 1 else 0) >= it.sets }
        // Finished this exercise: move on to the next one with sets left.
        if (loggedOf(item.exercise).size + 1 >= item.sets && !allDone) {
            val n = active.items.size
            current = (1..n).map { (i + it) % n }.firstOrNull { j -> j != i && loggedOf(active.items[j].exercise).size < active.items[j].sets } ?: i
        }
        if (!allDone) RestTimer.start(context, Planner.restSeconds(item, data.exercise(item.exercise)), label)
    }

    val rest by RestTimer.state.collectAsStateWithLifecycle()
    val doneSets = mine.size
    val totalSets = active.items.sumOf { it.sets }

    Box(Modifier.fillMaxSize().background(Ink.Black)) {
        Column(Modifier.fillMaxSize()) {
            // Top: only things to read (the clock). Everything you tap lives at the bottom, in thumb reach.
            Box(Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 12.dp)) {
                WorkoutClock(active, doneSets, totalSets, { repo.togglePause() }, Modifier.align(Alignment.Center))
            }
            val warmupsAll = Planner.warmups(data.program, active.date)
            val tiles = (if (warmupsAll.isNotEmpty()) listOf(ExTile(-1, "Warm-up", 0, 0)) else emptyList()) +
                active.items.mapIndexed { i, it -> ExTile(i, it.exercise, loggedOf(it.exercise).size, it.sets) }
            ExerciseStrip(tiles, sel, onSelect = { current = it }, onAdd = { picking = -1 })
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hairline))

            // Swipe left/right on the exercise to go to the next/previous one.
            val order = tiles.map { it.index }
            LazyColumn(
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier.weight(1f).pointerInput(order, sel) {
                    var dx = 0f
                    detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                        val pos = order.indexOf(sel)
                        if (dx < -120f && pos < order.lastIndex) current = order[pos + 1]
                        if (dx > 120f && pos > 0) current = order[pos - 1]
                    }) { _, d -> dx += d }
                },
                contentPadding = PaddingValues(start = Margin, end = Margin, top = 8.dp, bottom = 24.dp),
            ) {
                // How the session is going, above the exercise (the exercise sits at the bottom, nearest the thumb).
                item {
                    val volume = mine.sumOf { (it.weightLb ?: 0.0) * (it.reps ?: 0) }
                    val exercisesDone = active.items.count { loggedOf(it.exercise).size >= it.sets }
                    SessionSummary(doneSets, totalSets, volume, exercisesDone, active.items.size, lastWorkoutLine(data, active))
                }
                val warmups = Planner.warmups(data.program, active.date)
                if (warmups.isNotEmpty() && sel == -1) item {
                    WarmupBlock(warmups.map { w -> w.exercise to listOfNotNull((w.repMax ?: w.repMin)?.let { "$it reps" }, w.notes.ifBlank { null }).joinToString(" · ") })
                }

                itemsIndexed(active.items, key = { i, it -> "$i-${it.exercise}" }) { i, item ->
                    if (i != sel) return@itemsIndexed
                    val ex = data.exercise(item.exercise)
                    val loadType = ex?.loadType ?: LoadType.WEIGHT
                    val logged = loggedOf(item.exercise)
                    val pre = prefills[i]
                    val unit = if (loadType == LoadType.TIME) " s" else ""
                    val range = if (item.repMin != null && item.repMax != null && item.repMin != item.repMax) "${item.repMin}–${item.repMax}$unit" else "${item.repMax ?: item.repMin ?: "?"}$unit"
                    ExerciseBlock(
                        title = item.exercise,
                        muscles = ex?.muscleGroup?.takeIf { it.isNotBlank() }?.let { trainer.core.Muscles.primary(it) to trainer.core.Muscles.secondary(it) },
                        meta = "${item.sets} × $range  ·  Rest ${mmss(Planner.restSeconds(item, ex).toLong())}",
                        tag = when {
                            !pre.progressed -> null
                            loadType == LoadType.WEIGHT -> "↑ +${fmtNum(ex?.incrementLb ?: Planner.DEFAULT_INCREMENT_LB)} lb"
                            else -> "↑ harder"
                        },
                        lastTime = previous[i].takeIf { it.isNotEmpty() }?.let { l ->
                            "Last time, " + l.first().date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")) + ":  " +
                                l.joinToString("  ·  ") { s -> (s.weightLb?.let { fmtNum(it) + " × " } ?: "") + (s.reps ?: "—") + unit }
                        },
                        canRemove = logged.isEmpty(),
                        weightHeader = if (loadType == LoadType.WEIGHT) "LB" else "",
                        repsHeader = if (loadType == LoadType.TIME) "SEC" else "REPS",
                        onMenu = { action ->
                            when (action) {
                                "add_set" -> repo.updateActive { it.replaceItem(i, item.copy(sets = item.sets + 1)) }
                                "remove_set" -> if (item.sets > 1 && logged[item.sets] == null) repo.updateActive { it.replaceItem(i, item.copy(sets = item.sets - 1)) }
                                "swap" -> picking = i
                                "up" -> repo.updateActive { it.moveItem(i, i - 1) }
                                "down" -> repo.updateActive { it.moveItem(i, i + 1) }
                                "remove" -> if (logged.isEmpty()) repo.updateActive { it.removeItem(i) }
                            }
                        },
                        onAddSet = { repo.updateActive { it.replaceItem(i, item.copy(sets = item.sets + 1)) } },
                    ) {
                        for (set in 1..maxOf(item.sets, logged.keys.maxOrNull() ?: 0)) {
                            val done = logged[set]
                            val p = done?.let { SetPlan(it.weightLb, it.reps) } ?: planFor(i, set)
                            val prev = previous[i].firstOrNull { it.set == set }
                            SetRow(
                                badge = done?.let { d -> Records.of(d, logs).firstOrNull()?.let { "PR" } },
                                set = set,
                                previous = prev?.let { s -> (s.weightLb?.let { fmtNum(it) + " × " } ?: "") + (s.reps ?: "—") + unit } ?: "—",
                                weight = p.weightLb,
                                reps = p.reps,
                                loadType = loadType,
                                done = done != null,
                                isNext = done == null && (1 until set).all { logged[it] != null },
                                onWeight = { if (done != null) logEdit = done else editing = EditTarget(i, set, "weight") },
                                onReps = { if (done != null) logEdit = done else editing = EditTarget(i, set, "reps") },
                                onCheck = { if (done != null) logEdit = done else complete(i, set) },
                            )
                        }
                    }
                }
            }

            // Bottom bar: back, the one big action (log the next set / go to the next exercise / finish), Finish.
            val selItem = active.items.getOrNull(sel)
            val nextSet = selItem?.let { it -> (1..it.sets).firstOrNull { s -> loggedOf(it.exercise)[s] == null } }
            val nextOpen = active.items.indices.firstOrNull { j -> j != sel && loggedOf(active.items[j].exercise).size < active.items[j].sets }
            val (mainLabel, mainAction) = when {
                sel == -1 && active.items.isNotEmpty() -> "Start ${active.items[firstOpen].exercise}" to { current = firstOpen }
                selItem != null && nextSet != null -> {
                    val p = planFor(sel, nextSet)
                    val what = listOfNotNull(p.weightLb?.let { fmtNum(it) }, p.reps?.toString()).joinToString(" × ")
                    ("Log set $nextSet" + if (what.isNotEmpty()) "  ·  $what" else "") to { complete(sel, nextSet) }
                }
                nextOpen != null -> "Next: ${active.items[nextOpen].exercise}" to { current = nextOpen }
                else -> "Finish workout" to { finishing = true }
            }
            rest?.let { r -> RestBar(r.endsAt, r.totalSec, r.label, Modifier, insetForNavBar = false) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hairline))
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pressable(onLeave, Modifier.size(52.dp), shape = CircleShape) { Text("‹", style = T.Title2, color = Ink.Text) }
                PillButton(mainLabel, mainAction, Modifier.weight(1f), style = Btn.Primary, height = 52.dp)
                if (mainLabel != "Finish workout") PillButton("Finish", { finishing = true }, Modifier, height = 52.dp)
            }
        }



        prToast?.let { msg ->
            Row(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 70.dp, start = 16.dp, end = 16.dp)
                    .background(Ink.SurfaceHi, Pill).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PrBadge()
                Spacer(Modifier.width(10.dp))
                Text("New record  ·  $msg", style = T.Subhead, color = Ink.Text, maxLines = 2)
            }
        }

        // The keypad panel sits over everything, including the rest bar.
        editing?.let { e ->
            val item = active.items[e.itemIndex]
            val ex = data.exercise(item.exercise)
            val p = planFor(e.itemIndex, e.set)
            SetEditor(
                title = "${item.exercise} · Set ${e.set}",
                weight = p.weightLb,
                reps = p.reps,
                startOnReps = e.field == "reps",
                weightStep = ex?.incrementLb ?: Planner.DEFAULT_INCREMENT_LB,
                showWeight = ex?.loadType != LoadType.TIME,
                repsUnit = if (ex?.loadType == LoadType.TIME) "s" else "reps",
                barbell = Plates.isBarbell(ex),
                onDismiss = { editing = null },
                onDone = { w, r ->
                    drafts["${e.itemIndex}:${e.set}"] = SetPlan(w, r)
                    carryForward(e.itemIndex, e.set, p, w, r)
                    editing = null
                },
            )
        }
    }

    logEdit?.let { log ->
        LoggedSetDialog(
            log = log,
            loadType = data.exercise(log.exercise)?.loadType ?: LoadType.WEIGHT,
            step = data.exercise(log.exercise)?.incrementLb ?: Planner.DEFAULT_INCREMENT_LB,
            onDismiss = { logEdit = null },
            onSave = { w, r ->
                repo.logSet(log.exercise, log.set, w, r, log.notes)
                val i = active.items.indexOfFirst { it.exercise.equals(log.exercise, ignoreCase = true) }
                if (i >= 0) carryForward(i, log.set, SetPlan(log.weightLb, log.reps), w, r)
                logEdit = null
            },
            onDelete = {
                // Undoing the latest set also cancels the rest it started; undoing an older one doesn't.
                val latest = mine.maxByOrNull { it.loggedAt }
                repo.unlogSet(log.exercise, log.set)
                if (latest != null && latest.exercise == log.exercise && latest.set == log.set) RestTimer.skip(context)
                logEdit = null
            },
        )
    }

    picking?.let { target ->
        ExercisePicker(
            data = data,
            title = if (target < 0) "Add exercise" else "Swap ${active.items[target].exercise}",
            onDismiss = { picking = null },
            onPick = { name ->
                val ex = data.exercise(name)
                repo.updateActive { a ->
                    if (target < 0) a.addItem(ActiveSession.itemFor(ex, name))
                    else a.replaceItem(target, ActiveSession.itemFor(ex, name, a.items[target]))
                }
                picking = null
            },
        )
    }

    if (finishing) {
        FinishDialog(
            nothingLogged = mine.isEmpty(),
            status = active.status(logs),
            climbGyms = data.gyms.filter { it.forClimbing }.map { it.name },
            defaultClimbGym = data.gyms.firstOrNull { it.name == active.gym && it.forClimbing }?.name ?: state.settings.lastClimbGym,
            showClimbing = state.climbingOn,
            stravaConnected = state.strava?.connected == true,
            stravaDefault = state.settings.postToStrava,
            onDismiss = { finishing = false },
            onFinish = { climbing, notes, climbGym, photo, strava ->
                RestTimer.skip(context)
                val id = repo.finishSession(climbing, notes, climbGym, strava)
                if (id != null && photo != null) repo.addPhoto("Sessions", id, photo)
                finishing = false
                onLeave()
            },
            onDiscard = {
                RestTimer.skip(context)
                repo.discardSession()
                finishing = false
                onLeave()
            },
        )
    }
}

/** Big workout clock in the middle of the bar. Tap to pause or resume. */
@Composable
private fun WorkoutClock(active: ActiveSession, done: Int, total: Int, onToggle: () -> Unit, modifier: Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active.paused) {
        while (!active.paused) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val sec = active.elapsedMs(now) / 1000
    val clock = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
    // Blink gently while paused, so it's obvious the clock isn't running.
    val blink by androidx.compose.animation.core.rememberInfiniteTransition(label = "pause").animateFloat(
        1f, 0.35f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(700), androidx.compose.animation.core.RepeatMode.Reverse), label = "a",
    )
    Column(
        modifier.clip(Rounded).clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            clock, style = T.Title2.copy(fontWeight = FontWeight.Medium),
            color = if (active.paused) Ink.RedBright.copy(alpha = blink) else Ink.Text,
        )
        Text(
            if (active.paused) "Paused · tap to resume" else "Workout ${active.workout}  ·  $done/$total sets",
            style = T.Caption, color = if (active.paused) Ink.RedBright else Ink.TextDim,
        )
    }
}

/** "Last Workout B: Tue 9 Dec · 42 min · 9 sets" */
private fun lastWorkoutLine(data: trainer.core.TrainingData, active: ActiveSession): String? {
    val last = data.sessions.filter { it.workout == active.workout && it.id != active.sessionId && it.status != SessionStatus.IN_PROGRESS }
        .maxWithOrNull(compareBy({ it.date }, { it.id })) ?: return null
    val sets = data.logs.count { it.sessionId == last.id }
    val mins = last.durationMin ?: runCatching {
        Duration.between(LocalTime.parse(last.startTime), LocalTime.parse(last.endTime)).toMinutes().toInt().takeIf { it > 0 }
    }.getOrNull()
    return "Last Workout ${last.workout}: " + listOfNotNull(
        last.date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")),
        mins?.let { "$it min" },
        plural(sets, "set"),
    ).joinToString("  ·  ")
}

@Composable
fun PrBadge() {
    Box(Modifier.background(Ink.RedBright, Pill).padding(horizontal = 7.dp, vertical = 1.dp)) {
        Text("PR", style = T.Caption.copy(fontWeight = FontWeight.Bold), color = Color.White)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun GymPills(names: List<String>, selected: String, onSelect: (String) -> Unit, climbing: Boolean = false, oneLine: Boolean = false) {
    // oneLine: a single row that scrolls sideways, to save height (Today).
    val pills: @Composable () -> Unit = { names.forEach { n ->
            val on = n == selected
            // "+" is an action (add a gym): grey outline, nothing inside.
            val action = n.startsWith("+")
            Pressable(
                { onSelect(n) }, if (action) Modifier.size(36.dp) else Modifier.height(36.dp), shape = Pill,
                fill = if (action) Color.Transparent else if (on) (if (climbing) Ink.Blue else Ink.Text) else Ink.Surface,
                border = if (action) Ink.TextDim else Color.Transparent,
            ) {
                if (action) Text("+", style = T.Headline, color = Ink.TextMid)
                else Text(n, style = T.Subhead.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) Ink.Black else Ink.TextMid, modifier = Modifier.padding(horizontal = 14.dp))
            }
        } }
    if (oneLine) Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { pills() }
    else androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { pills() }
}

@Composable
fun PhotoPicker(photo: ByteArray?, onPick: () -> Unit, onClear: () -> Unit) {
    if (photo == null) {
        PillButton("Add photo", onPick, Modifier.fillMaxWidth(), height = 44.dp)
    } else {
        val bmp = remember(photo) { android.graphics.BitmapFactory.decodeByteArray(photo, 0, photo.size)?.asImageBitmap() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (bmp != null) androidx.compose.foundation.Image(
                bmp, null, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
            Spacer(Modifier.width(12.dp))
            Text("Photo added", style = T.Subhead, color = Ink.TextMid, modifier = Modifier.weight(1f))
            PillButton("Remove", onClear, style = Btn.Quiet)
        }
    }
}

/** "24 min · 7/18 sets", ticking once a minute. */
@Composable
private fun ElapsedLine(active: ActiveSession, done: Int, total: Int) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    val start = runCatching { LocalDateTime.of(active.date, LocalTime.parse(active.startTime)) }.getOrNull()
    val nowDt = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
    val mins = start?.let { Duration.between(it, nowDt).toMinutes().coerceAtLeast(0) }
    Text(listOfNotNull(mins?.let { "$it min" }, "$done/$total sets").joinToString("  ·  "), style = T.Caption, color = Ink.TextDim)
}

@Composable
private fun WarmupBlock(lines: List<Pair<String, String>>) {
    var open by remember { mutableStateOf(true) }
    val checked = remember { mutableStateMapOf<Int, Boolean>() }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Warm-up", style = T.Headline, color = Ink.Text, modifier = Modifier.weight(1f))
            Text("${checked.values.count { it }} of ${lines.size}", style = T.Subhead, color = Ink.TextDim)
            Text(if (open) "  ˄" else "  ˅", style = T.Subhead, color = Ink.TextDim)
        }
        if (open) lines.forEachIndexed { i, (name, detail) ->
            val on = checked[i] == true
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = T.Body, color = if (on) Ink.TextDim else Ink.Text)
                    if (detail.isNotBlank()) Text(detail, style = T.Footnote, color = Ink.TextDim)
                }
                CheckCircle(done = on, active = !on, onClick = { checked[i] = !on })
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(1.dp).background(Ink.Hairline))
    }
}

@Composable
private fun ExerciseBlock(
    title: String,
    meta: String,
    muscles: Pair<List<String>, List<String>>?,
    tag: String?,
    lastTime: String?,
    canRemove: Boolean,
    weightHeader: String,
    repsHeader: String,
    onMenu: (String) -> Unit,
    onAddSet: () -> Unit,
    sets: @Composable () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 2.dp)) {
                Text(title, style = T.Title3, color = Ink.Text)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Text(meta, style = T.Subhead, color = Ink.TextMid)
                    if (tag != null) {
                        Spacer(Modifier.width(8.dp))
                        Tag(tag)
                    }
                }
                // Main muscles in grey, helpers dimmer.
                if (muscles != null && muscles.first.isNotEmpty()) Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = Ink.TextMid)) { append(muscles.first.joinToString(", ")) }
                        if (muscles.second.isNotEmpty()) withStyle(androidx.compose.ui.text.SpanStyle(color = Ink.TextDim)) {
                            append("   +  " + muscles.second.joinToString(", "))
                        }
                    },
                    style = T.Footnote, modifier = Modifier.padding(top = 4.dp),
                )
            }
            Box {
                Pressable({ menu = true }, Modifier.size(36.dp), shape = CircleShape, fill = Color.Transparent) {
                    Text("···", style = T.Headline, color = Ink.TextMid)
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    modifier = Modifier.background(Ink.Surface),
                    shape = Rounded,
                    containerColor = Ink.Surface,
                ) {
                    val entries = listOf("swap" to "Swap exercise", "add_set" to "Add set", "remove_set" to "Remove last set", "up" to "Move up", "down" to "Move down") +
                        (if (canRemove) listOf("remove" to "Remove exercise") else emptyList())
                    entries.forEach { (k, label) ->
                        DropdownMenuItem(text = { Text(label, style = T.Body, color = Ink.Text) }, onClick = { menu = false; onMenu(k) })
                    }
                }
            }
        }
        if (lastTime != null) {
            Text(lastTime, style = T.Footnote.copy(fontWeight = FontWeight.Medium), color = Ink.TextMid, modifier = Modifier.padding(top = 6.dp))
        }
        // Table header, same columns as the rows.
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderCell("SET", Modifier.width(Cols.Set), TextAlign.Start)
            HeaderCell("PREVIOUS", Modifier.weight(1f), TextAlign.Start)
            HeaderCell(weightHeader, Modifier.width(Cols.Weight), TextAlign.Center)
            Spacer(Modifier.width(Cols.Gap))
            HeaderCell(repsHeader, Modifier.width(Cols.Reps), TextAlign.Center)
            Spacer(Modifier.width(Cols.Gap))
            Spacer(Modifier.width(Cols.Check))
        }
        sets()
        PillButton("+ Add set", onAddSet, Modifier.padding(top = 2.dp), style = Btn.Quiet)
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(1.dp).background(Ink.Hairline))
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier, align: TextAlign) {
    Text(text, style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim, textAlign = align, modifier = modifier)
}

@Composable
private fun SetRow(
    badge: String?,
    set: Int,
    previous: String,
    weight: Double?,
    reps: Int?,
    loadType: LoadType,
    done: Boolean,
    isNext: Boolean,
    onWeight: () -> Unit,
    onReps: () -> Unit,
    onCheck: () -> Unit,
) {
    val valueColor = when {
        done -> Ink.TextMid
        isNext -> Ink.Text
        else -> Ink.TextMid
    }
    // Values to fill in sit on grey; the next set's are a shade lighter; logged ones are plain text.
    val cellFill = when {
        done -> Color.Transparent
        isNext -> Ink.SurfaceHi
        else -> Ink.Surface
    }
    Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$set", style = T.Headline, color = if (isNext) Ink.Text else Ink.TextDim, modifier = Modifier.width(Cols.Set))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(previous, style = T.Subhead, color = Ink.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (badge != null) {
                Spacer(Modifier.width(6.dp))
                PrBadge()
            }
        }
        val wText = when {
            weight != null -> fmtNum(weight)
            loadType == LoadType.WEIGHT -> "—"
            loadType == LoadType.TIME -> ""
            else -> "BW"
        }
        if (loadType == LoadType.TIME) {
            Spacer(Modifier.width(Cols.Weight))
        } else {
            Pressable(onWeight, Modifier.width(Cols.Weight).height(46.dp), shape = RoundedCornerShape(10.dp), fill = cellFill) {
                Text(wText, style = T.Headline.copy(fontWeight = if (isNext) FontWeight.SemiBold else FontWeight.Medium), color = valueColor)
            }
        }
        Spacer(Modifier.width(Cols.Gap))
        Pressable(onReps, Modifier.width(Cols.Reps).height(46.dp), shape = RoundedCornerShape(10.dp), fill = cellFill) {
            Text(reps?.toString() ?: "—", style = T.Headline.copy(fontWeight = if (isNext) FontWeight.SemiBold else FontWeight.Medium), color = valueColor)
        }
        Spacer(Modifier.width(Cols.Gap))
        Box(Modifier.width(Cols.Check), contentAlignment = Alignment.CenterEnd) {
            CheckCircle(done = done, active = isNext, onClick = onCheck)
        }
    }
}

/** Done: filled red with a white tick. Next: light grey. Later: dark grey. */
@Composable
private fun CheckCircle(done: Boolean, active: Boolean, onClick: () -> Unit) {
    Pressable(
        onClick,
        Modifier.size(44.dp),
        shape = CircleShape,
        fill = when {
            done -> Ink.Accent
            active -> Ink.SurfaceHi
            else -> Ink.Surface
        },
    ) {
        Icon(
            Icons.Default.Check,
            if (done) "Done" else "Mark done",
            tint = when {
                done -> Color.White
                active -> Ink.Text
                else -> Ink.TextDim
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun RestBar(endsAt: Long, totalSec: Int, label: String, modifier: Modifier, insetForNavBar: Boolean = true, onOpen: (() -> Unit)? = null) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val left = ((endsAt - now + 999) / 1000).coerceAtLeast(0)
    val frac = (left.toFloat() / totalSec).coerceIn(0f, 1f)
    val shape = RoundedCornerShape(22.dp)
    // Floating card above the content, like an iOS mini player.
    Column(
        (if (insetForNavBar) modifier.navigationBarsPadding() else modifier).padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth()
            .background(Color(0xFF141414), shape)
            .let { m -> if (onOpen != null) m.clip(shape).clickable(onClick = onOpen) else m },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("REST", style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim)
                Text(mmss(left), style = T.Timer, color = Ink.Text)
                Text("Next: $label", style = T.Footnote, color = Ink.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            PillButton("−15", { RestTimer.addSeconds(context, -15) }, height = 40.dp)
            Spacer(Modifier.width(6.dp))
            PillButton("+15", { RestTimer.addSeconds(context, 15) }, height = 40.dp)
            Spacer(Modifier.width(6.dp))
            PillButton("Skip", { RestTimer.skip(context) }, style = Btn.Primary, height = 40.dp)
        }
        // Thin line that drains as the rest runs out.
        Box(Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp).fillMaxWidth().height(2.dp).background(Ink.Hairline, Pill)) {
            Box(Modifier.fillMaxWidth(frac).height(2.dp).background(Ink.RedBright, Pill))
        }
    }
}

@Composable
private fun LoggedSetDialog(
    log: SetLog,
    loadType: LoadType,
    step: Double,
    onDismiss: () -> Unit,
    onSave: (Double?, Int?) -> Unit,
    onDelete: () -> Unit,
) {
    var weight by remember { mutableStateOf(log.weightLb) }
    var reps by remember { mutableStateOf(log.reps) }
    var field by remember { mutableStateOf<String?>(null) }
    BlackDialog(
        title = "${log.exercise} · Set ${log.set}",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Undo set", onDelete, Modifier.weight(1f), height = 46.dp)
            PillButton("Save", { onSave(weight, reps) }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Already logged. Change it or undo it.", style = T.Subhead, color = Ink.TextMid, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (loadType != LoadType.TIME) {
                    ValueReadout("Weight", weight?.let { fmtNum(it) } ?: "BW", if (weight != null) "lb" else "", false, { field = "w" }, Modifier.weight(1f))
                }
                ValueReadout(if (loadType == LoadType.TIME) "Seconds" else "Reps", reps?.toString() ?: "", if (loadType == LoadType.TIME) "s" else "", false, { field = "r" }, Modifier.weight(1f))
            }
        }
    }
    when (field) {
        "w" -> NumberDialog("Weight", weight, step, "lb", true, { field = null }) { weight = it; field = null }
        "r" -> NumberDialog(if (loadType == LoadType.TIME) "Seconds" else "Reps", reps?.toDouble(), 1.0, if (loadType == LoadType.TIME) "s" else "reps", false, { field = null }) { reps = it?.toInt(); field = null }
    }
}

@Composable
fun ExercisePicker(data: trainer.core.TrainingData, title: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("All") }
    val rank = mapOf("active" to 0, "alternative" to 1, "later" to 2, "library" to 3, "dropped" to 4)
    val all = data.exercises.map { it to trainer.core.Muscles.category(it.muscleGroup) }
    val cats = listOf("All") + trainer.core.Muscles.CATEGORIES.filter { c -> all.any { it.second == c } }
    val list = all
        .filter { (ex, c) -> (cat == "All" || c == cat) && (query.isBlank() || ex.name.contains(query, true) || ex.muscleGroup.contains(query, true) || ex.fullName.contains(query, true) || ex.equipment.contains(query, true)) }
        .sortedWith(compareBy({ trainer.core.Muscles.CATEGORIES.indexOf(it.second) }, { rank[it.first.status] ?: 1 }, { it.first.name.lowercase() }))
    BlackDialog(title = title, onDismiss = onDismiss, buttons = { PillButton("Close", onDismiss, Modifier.weight(1f), height = 46.dp) }) {
        Column {
            Field(query, { query = it }, Modifier.fillMaxWidth(), placeholder = "Search exercises")
            // Muscle groups: tap one to see only those exercises.
            Row(Modifier.padding(top = 10.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                cats.forEach { c ->
                    val on = c == cat
                    Pressable({ cat = c }, Modifier.height(34.dp), shape = Pill, fill = if (on) Ink.Text else Ink.Surface) {
                        Text(c, style = T.Subhead.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) Ink.Black else Ink.TextMid, modifier = Modifier.padding(horizontal = 14.dp))
                    }
                }
            }
            LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 4.dp)) {
                if (query.isNotBlank() && list.none { it.first.name.equals(query.trim(), true) }) {
                    item {
                        Text("New exercise: “${query.trim()}”", style = T.Body, color = Ink.Text, modifier = Modifier.fillMaxWidth().clickable { onPick(query.trim()) }.padding(vertical = 14.dp))
                    }
                }
                itemsIndexed(list) { i, (ex, c) ->
                    // A heading at the start of each muscle group.
                    if (i == 0 || list[i - 1].second != c) {
                        Text(c.uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim, modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
                    } else Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hairline))
                    Column(Modifier.fillMaxWidth().clickable { onPick(ex.name) }.padding(vertical = 10.dp)) {
                        Text(ex.name, style = T.Body, color = if (ex.status == "dropped") Ink.TextDim else Ink.Text)
                        Text(
                            listOf(ex.muscleGroup.replace(" / ", "  +  "), ex.equipment, ex.status.takeIf { it != "active" && it != "library" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                            style = T.Footnote, color = Ink.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishDialog(
    nothingLogged: Boolean,
    status: String,
    climbGyms: List<String>,
    defaultClimbGym: String,
    showClimbing: Boolean,
    stravaConnected: Boolean,
    stravaDefault: Boolean,
    onDismiss: () -> Unit,
    onFinish: (String, String, String, ByteArray?, Boolean) -> Unit,
    onDiscard: () -> Unit,
) {
    var climbing by remember { mutableStateOf("none") }
    var notes by remember { mutableStateOf("") }
    var climbGym by remember { mutableStateOf(defaultClimbGym.ifBlank { climbGyms.firstOrNull().orEmpty() }) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var strava by remember { mutableStateOf(stravaDefault) }
    val context = LocalContext.current
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photo = runCatching { trainer.app.Photos.load(context, uri) }.getOrNull()
    }
    BlackDialog(
        title = if (nothingLogged) "Nothing logged yet" else "Finish workout?",
        onDismiss = onDismiss,
        buttons = {
            PillButton("Keep going", onDismiss, Modifier.weight(1f), height = 46.dp)
            if (nothingLogged) PillButton("Discard", onDiscard, Modifier.weight(1f), style = Btn.Primary, height = 46.dp)
            else PillButton("Save", { onFinish(climbing, notes.trim(), if (climbing == "none") "" else climbGym, photo, stravaConnected && strava) }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (nothingLogged) {
                Text("Discard this empty session?", style = T.Subhead, color = Ink.TextMid, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            } else {
                if (status == "partial") Text("Some sets weren't done. It'll be saved as a partial session.", style = T.Subhead, color = Ink.TextMid, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (showClimbing) {
                    Text("Climbing today", style = T.Footnote, color = Ink.TextDim)
                    Segmented(listOf("none" to "No", "before" to "Before", "after" to "After"), climbing, { climbing = it })
                    if (climbing != "none" && climbGyms.isNotEmpty()) {
                        GymPills(climbGyms, climbGym, { climbGym = it }, climbing = true)
                    }
                }
                Field(notes, { notes = it }, Modifier.fillMaxWidth(), label = "Notes: energy, pain, anything", singleLine = false, minLines = 2)
                PhotoPicker(photo, onPick = {
                    pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, onClear = { photo = null })
                if (stravaConnected) SwitchRow("Post to Strava", strava) { strava = it }
            }
        }
    }
}

@Composable
fun SwitchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = T.Body, color = Ink.Text, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(
            checked = on, onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = Ink.Text, checkedTrackColor = Ink.RedBright, checkedBorderColor = Ink.RedBright,
                uncheckedThumbColor = Ink.TextDim, uncheckedTrackColor = Ink.Surface, uncheckedBorderColor = Ink.Line,
            ),
        )
    }
}

/** Under the exercises: sets, volume and exercises done so far, and how last time compares. */
@Composable
private fun SessionSummary(sets: Int, totalSets: Int, volumeLb: Double, exDone: Int, exTotal: Int, lastLine: String?) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
        Text("THIS SESSION", style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            listOf("$sets/$totalSets" to "Sets", "%,d".format(Math.round(volumeLb)) + " lb" to "Volume", "$exDone/$exTotal" to "Exercises").forEach { (v, l) ->
                Column(Modifier.weight(1f)) {
                    Text(v, style = T.Title2.copy(fontWeight = FontWeight.SemiBold), color = Ink.Text)
                    Text(l, style = T.Footnote, color = Ink.TextDim)
                }
            }
        }
        if (lastLine != null) Text(lastLine, style = T.Footnote, color = Ink.TextDim, modifier = Modifier.padding(top = 12.dp))
    }
}

private data class ExTile(val index: Int, val name: String, val done: Int, val total: Int)

/**
 * Exercises in one row that scrolls sideways (MacroFactor/Hevy style). Each card has its number inside
 * a ring that fills red as sets are logged; the open one is lighter with a white outline. "+" adds one.
 */
@Composable
private fun ExerciseStrip(tiles: List<ExTile>, selected: Int, onSelect: (Int) -> Unit, onAdd: () -> Unit) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(selected) {
        val pos = tiles.indexOfFirst { it.index == selected }
        if (pos >= 0) listState.animateScrollToItem((pos - 1).coerceAtLeast(0))
    }
    androidx.compose.foundation.lazy.LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tiles.size) { k ->
            val t = tiles[k]
            val on = t.index == selected
            val complete = t.total > 0 && t.done >= t.total
            Pressable(
                { onSelect(t.index) }, Modifier.width(132.dp).height(58.dp),
                fill = if (on) Ink.SurfaceHi else Ink.Surface, border = if (on) Ink.Text else Color.Transparent, borderWidth = 1.5.dp,
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 2.5.dp.toPx()
                            drawCircle(Ink.Line, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                            if (t.total > 0 && t.done > 0) drawArc(
                                if (complete) Ink.Accent else Ink.Accent, -90f, 360f * t.done / t.total, false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round),
                                topLeft = Offset(stroke / 2, stroke / 2), size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                            )
                        }
                        if (complete) Icon(Icons.Default.Check, null, tint = Ink.Accent, modifier = Modifier.size(16.dp))
                        else Text(if (t.index < 0) "W" else "${t.index + 1}", style = T.Caption.copy(fontWeight = FontWeight.SemiBold), color = if (on) Ink.Text else Ink.TextMid)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        t.name, style = T.Caption.copy(fontSize = 12.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, lineHeight = 14.sp),
                        color = if (on) Ink.Text else if (complete) Ink.TextDim else Ink.TextMid, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item {
            Pressable(onAdd, Modifier.width(58.dp).height(58.dp), fill = Color.Transparent, border = Ink.Line) {
                Text("+", style = T.Title2, color = Ink.TextMid)
            }
        }
    }
}

/** Shown above the tabs while a workout is open in the background: tap to go back to it. */
@Composable
fun MiniWorkoutBar(active: ActiveSession, onOpen: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active.paused) {
        while (!active.paused) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val sec = active.elapsedMs(now) / 1000
    val clock = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)
    Pressable(onOpen, Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().height(52.dp), shape = Pill, contentAlignment = Alignment.CenterStart) {
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Ink.Accent))
            Text("Workout ${active.workout}", style = T.Headline, color = Ink.Text, modifier = Modifier.padding(start = 10.dp).weight(1f))
            Text(clock, style = T.Headline.copy(fontWeight = FontWeight.Normal), color = Ink.TextMid)
            Text("   Resume ›", style = T.Subhead, color = Ink.Text)
        }
    }
}
