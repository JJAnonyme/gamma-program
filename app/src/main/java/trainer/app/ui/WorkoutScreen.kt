package trainer.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import trainer.app.AppState
import trainer.app.RestTimer
import trainer.app.Repository
import trainer.core.ActiveSession
import trainer.core.LoadType
import trainer.core.Planner
import trainer.core.SetLog
import trainer.core.SetPlan
import trainer.core.fmtNum

private data class EditTarget(val itemIndex: Int, val set: Int, val field: String)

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

    val logs = data.logs
    val mine = logs.filter { it.sessionId == active.sessionId }
    val prefills = active.items.map { item -> Planner.prefill(data.exercise(item.exercise), item, logs, active.sessionId) }

    fun loggedOf(name: String) = mine.filter { it.exercise.equals(name, ignoreCase = true) }.associateBy { it.set }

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

    fun complete(i: Int, set: Int) {
        val item = active.items[i]
        val p = planFor(i, set)
        repo.logSet(item.exercise, set, p.weightLb, p.reps)
        drafts.remove("$i:$set")
        val label = nextLabel(i, set)
        val allDone = active.items.withIndex().all { (j, it) -> loggedOf(it.exercise).size + (if (j == i) 1 else 0) >= it.sets }
        if (!allDone) RestTimer.start(context, Planner.restSeconds(item, data.exercise(item.exercise)), label)
    }

    val rest by RestTimer.state.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().background(Ink.Black)) {
        Column(Modifier.fillMaxSize()) {
            // Header
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Pressable(onLeave, Modifier.size(44.dp)) { Text("‹", fontSize = 24.sp, color = Ink.Text) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Workout ${active.workout}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Ink.Text)
                    val sub = listOfNotNull(active.gym.ifBlank { null }, "started ${active.startTime}").joinToString(" · ")
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = Ink.TextDim)
                }
                RedButton("Finish", { finishing = true }, height = 44.dp)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.RedFaint))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, if (rest != null) 140.dp else 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val warmups = Planner.warmups(data.program, active.date)
                if (warmups.isNotEmpty()) item { WarmupCard(warmups.map { w -> "${w.exercise} · ${w.repMax ?: w.repMin ?: ""}" + if (w.notes.isNotBlank()) " — ${w.notes}" else "" }) }

                itemsIndexed(active.items, key = { i, it -> "$i-${it.exercise}" }) { i, item ->
                    val ex = data.exercise(item.exercise)
                    val logged = loggedOf(item.exercise)
                    val pre = prefills[i]
                    ExerciseCard(
                        title = item.exercise,
                        target = buildString {
                            append("${item.sets} × ")
                            val unit = if (ex?.loadType == LoadType.TIME) " s" else ""
                            append(if (item.repMin != null && item.repMax != null && item.repMin != item.repMax) "${item.repMin}–${item.repMax}$unit" else "${item.repMax ?: item.repMin ?: "?"}$unit")
                            append(" · rest ${mmss(Planner.restSeconds(item, ex).toLong())}")
                        },
                        cue = listOf(item.notes, ex?.cues.orEmpty()).filter { it.isNotBlank() }.distinct().joinToString(" "),
                        lastTime = pre.lastTime,
                        progressed = pre.progressed,
                        bodyweight = ex?.loadType != LoadType.WEIGHT && ex != null,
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
                        canRemove = logged.isEmpty(),
                    ) {
                        for (set in 1..maxOf(item.sets, logged.keys.maxOrNull() ?: 0)) {
                            val done = logged[set]
                            val p = done?.let { SetPlan(it.weightLb, it.reps) } ?: planFor(i, set)
                            SetRow(
                                set = set,
                                weight = p.weightLb,
                                reps = p.reps,
                                loadType = ex?.loadType ?: LoadType.WEIGHT,
                                done = done != null,
                                isNext = done == null && (1 until set).all { logged[it] != null },
                                onWeight = { if (done != null) logEdit = done else editing = EditTarget(i, set, "weight") },
                                onReps = { if (done != null) logEdit = done else editing = EditTarget(i, set, "reps") },
                                onCheck = { if (done != null) logEdit = done else complete(i, set) },
                            )
                        }
                    }
                }
                item {
                    RedButton("+  Add exercise", { picking = -1 }, Modifier.fillMaxWidth(), height = 52.dp)
                }
            }
        }

        rest?.let { r ->
            RestBar(r.endsAt, r.totalSec, r.label, Modifier.align(Alignment.BottomCenter))
        }

        // The keypad panel sits over everything, including the rest bar.
        editing?.let { e ->
            val item = active.items[e.itemIndex]
            val ex = data.exercise(item.exercise)
            val p = planFor(e.itemIndex, e.set)
            SetEditor(
                title = "${item.exercise} · set ${e.set}",
                weight = p.weightLb,
                reps = p.reps,
                startOnReps = e.field == "reps",
                weightStep = ex?.incrementLb ?: Planner.DEFAULT_INCREMENT_LB,
                showWeight = ex?.loadType != LoadType.TIME,
                repsUnit = if (ex?.loadType == LoadType.TIME) "s" else "reps",
                onDismiss = { editing = null },
                onDone = { w, r ->
                    drafts["${e.itemIndex}:${e.set}"] = SetPlan(w, r)
                    // A new weight usually applies to the remaining sets too.
                    if (w != p.weightLb) for (s in e.set + 1..item.sets) {
                        val k = "${e.itemIndex}:$s"
                        drafts[k] = (drafts[k] ?: planFor(e.itemIndex, s)).copy(weightLb = w)
                    }
                    editing = null
                },
            )
        }
    }

    // ---------------------------------------------------------------- dialogs

    logEdit?.let { log ->
        LoggedSetDialog(
            log = log,
            loadType = data.exercise(log.exercise)?.loadType ?: LoadType.WEIGHT,
            step = data.exercise(log.exercise)?.incrementLb ?: Planner.DEFAULT_INCREMENT_LB,
            onDismiss = { logEdit = null },
            onSave = { w, r -> repo.logSet(log.exercise, log.set, w, r, log.notes); logEdit = null },
            onDelete = { repo.unlogSet(log.exercise, log.set); logEdit = null },
        )
    }

    picking?.let { target ->
        ExercisePicker(
            data = data,
            title = if (target < 0) "Add exercise" else "Swap ${active.items[target].exercise} for…",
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
            onDismiss = { finishing = false },
            onFinish = { climbing, notes ->
                RestTimer.skip(context)
                repo.finishSession(climbing, notes)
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

@Composable
private fun WarmupCard(lines: List<String>) {
    var open by remember { mutableStateOf(false) }
    val checked = remember { mutableStateMapOf<Int, Boolean>() }
    Panel(onClick = { open = !open }) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Warm-up", style = MaterialTheme.typography.titleMedium, color = Ink.Text, modifier = Modifier.weight(1f))
                Text("${checked.values.count { it }}/${lines.size}  ${if (open) "▴" else "▾"}", color = Ink.TextMid)
            }
            if (open) lines.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                    val on = checked[i] == true
                    Pressable({ checked[i] = !on }, Modifier.size(30.dp), shape = RoundedCornerShape(8.dp), border = if (on) Ink.RedBright else Ink.Red) {
                        if (on) Text("✓", color = Ink.Text, fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(l, style = MaterialTheme.typography.bodyMedium, color = if (on) Ink.TextDim else Ink.TextMid)
                }
            }
        }
    }
}

@Composable
private fun ExerciseCard(
    title: String,
    target: String,
    cue: String,
    lastTime: String,
    progressed: Boolean,
    bodyweight: Boolean,
    canRemove: Boolean,
    onMenu: (String) -> Unit,
    sets: @Composable () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Panel {
        Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Ink.Text)
                    Text(target, style = MaterialTheme.typography.bodySmall, color = Ink.TextMid)
                }
                Box {
                    Pressable({ menu = true }, Modifier.size(40.dp), border = Ink.RedFaint) { Text("⋯", color = Ink.TextMid, fontSize = 18.sp) }
                    DropdownMenu(
                        expanded = menu,
                        onDismissRequest = { menu = false },
                        modifier = Modifier.background(Ink.Black).border(1.dp, Ink.Red, Rounded),
                        shape = Rounded,
                        containerColor = Ink.Black,
                    ) {
                        val entries = listOf("swap" to "Swap exercise", "add_set" to "Add a set", "remove_set" to "Remove last set", "up" to "Move up", "down" to "Move down") +
                            (if (canRemove) listOf("remove" to "Remove exercise") else emptyList())
                        entries.forEach { (k, label) ->
                            DropdownMenuItem(text = { Text(label, color = Ink.Text) }, onClick = { menu = false; onMenu(k) })
                        }
                    }
                }
            }
            if (lastTime.isNotBlank() || progressed) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                    Text(if (lastTime.isNotBlank()) "Last  $lastTime" else "", style = MaterialTheme.typography.bodySmall, color = Ink.TextDim, modifier = Modifier.weight(1f))
                    if (progressed) Tag(if (bodyweight) "↑ harder" else "↑ weight up")
                }
            }
            if (cue.isNotBlank()) Text(cue, style = MaterialTheme.typography.bodySmall, color = Ink.TextDim, modifier = Modifier.padding(top = 4.dp, end = 4.dp))
            Spacer(Modifier.height(6.dp))
            sets()
        }
    }
}

@Composable
private fun SetRow(
    set: Int,
    weight: Double?,
    reps: Int?,
    loadType: LoadType,
    done: Boolean,
    isNext: Boolean,
    onWeight: () -> Unit,
    onReps: () -> Unit,
    onCheck: () -> Unit,
) {
    val textColor = when {
        done -> Ink.TextMid
        isNext -> Ink.Text
        else -> Ink.TextMid
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$set", modifier = Modifier.width(24.dp), style = MaterialTheme.typography.titleMedium, color = Ink.TextDim)
        val wText = when {
            weight != null -> "${fmtNum(weight)} lb"
            loadType == LoadType.WEIGHT -> "— lb"
            else -> "BW"
        }
        val boxBorder = if (done) Ink.RedFaint else Ink.Red
        Pressable(onWeight, Modifier.weight(1f).height(48.dp), border = boxBorder) { Text(wText, style = MaterialTheme.typography.titleMedium, color = textColor) }
        Spacer(Modifier.width(8.dp))
        val rText = (reps?.toString() ?: "—") + if (loadType == LoadType.TIME) " s" else " reps"
        Pressable(onReps, Modifier.weight(1f).height(48.dp), border = boxBorder) { Text(rText, style = MaterialTheme.typography.titleMedium, color = textColor) }
        Spacer(Modifier.width(12.dp))
        // Done: bright thick ring. Next: normal ring. Later: faint ring.
        Pressable(
            onCheck,
            Modifier.size(54.dp),
            shape = CircleShape,
            border = when {
                done -> Ink.RedBright
                isNext -> Ink.Red
                else -> Ink.RedFaint
            },
            borderWidth = if (done) 2.5.dp else 1.dp,
        ) {
            Icon(
                Icons.Default.Check,
                if (done) "Done" else "Mark done",
                tint = when {
                    done -> Ink.Text
                    isNext -> Ink.TextMid
                    else -> Ink.TextDim
                },
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun RestBar(endsAt: Long, totalSec: Int, label: String, modifier: Modifier) {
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
    Column(
        modifier.fillMaxWidth().background(Ink.Black).navigationBarsPadding(),
    ) {
        // Thin red line that drains as the rest runs out.
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.RedFaint)) {
            Box(Modifier.fillMaxWidth(frac).height(1.dp).background(Ink.RedBright))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(mmss(left), fontSize = 40.sp, fontWeight = FontWeight.Light, color = Ink.Text)
                Text("next  $label", style = MaterialTheme.typography.bodySmall, color = Ink.TextDim)
            }
            RedButton("−15", { RestTimer.addSeconds(context, -15) }, height = 44.dp)
            Spacer(Modifier.width(6.dp))
            RedButton("+15", { RestTimer.addSeconds(context, 15) }, height = 44.dp)
            Spacer(Modifier.width(6.dp))
            RedButton("Skip", { RestTimer.skip(context) }, strong = true, height = 44.dp)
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
        title = "${log.exercise} · set ${log.set}",
        onDismiss = onDismiss,
        buttons = {
            RedButton("Undo set", onDelete)
            RedButton("Save", { onSave(weight, reps) }, strong = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Already logged. Change it or undo it.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RedButton(weight?.let { "${fmtNum(it)} lb" } ?: "BW", { field = "w" }, Modifier.weight(1f))
                RedButton("${reps ?: "—"} ${if (loadType == LoadType.TIME) "s" else "reps"}", { field = "r" }, Modifier.weight(1f))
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
    val rank = mapOf("active" to 0, "alternative" to 1, "later" to 2, "dropped" to 3)
    val list = data.exercises
        .filter { query.isBlank() || it.name.contains(query, true) || it.muscleGroup.contains(query, true) || it.fullName.contains(query, true) }
        .sortedWith(compareBy({ rank[it.status] ?: 1 }, { it.muscleGroup }, { it.name }))
    BlackDialog(title = title, onDismiss = onDismiss, buttons = { RedButton("Close", onDismiss) }) {
        Column {
            Field(query, { query = it }, Modifier.fillMaxWidth(), placeholder = "Search name or muscle")
            LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
                if (query.isNotBlank() && list.none { it.name.equals(query.trim(), true) }) {
                    item {
                        Text("+ New: \"${query.trim()}\"", Modifier.fillMaxWidth().clickable { onPick(query.trim()) }.padding(vertical = 12.dp), color = Ink.Text)
                    }
                }
                itemsIndexed(list) { _, ex ->
                    Column(Modifier.fillMaxWidth().clickable { onPick(ex.name) }.padding(vertical = 10.dp)) {
                        Text(ex.name, style = MaterialTheme.typography.bodyLarge, color = if (ex.status == "dropped") Ink.TextDim else Ink.Text)
                        Text(
                            listOf(ex.muscleGroup, ex.status.takeIf { it != "active" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = Ink.TextDim,
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.RedFaint))
                }
            }
        }
    }
}

@Composable
private fun FinishDialog(
    nothingLogged: Boolean,
    status: String,
    onDismiss: () -> Unit,
    onFinish: (String, String) -> Unit,
    onDiscard: () -> Unit,
) {
    var climbing by remember { mutableStateOf("none") }
    var notes by remember { mutableStateOf("") }
    BlackDialog(
        title = if (nothingLogged) "Nothing logged yet" else "Finish workout",
        onDismiss = onDismiss,
        buttons = {
            RedButton("Keep going", onDismiss)
            if (nothingLogged) RedButton("Discard", onDiscard, strong = true)
            else RedButton("Save", { onFinish(climbing, notes.trim()) }, strong = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!nothingLogged && status == "partial") Text("Some sets weren't done. It'll be saved as a partial session, which is fine.")
            if (!nothingLogged) {
                Text("Climbing today?", color = Ink.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("none" to "No", "before" to "Before", "after" to "After").forEach { (k, l) ->
                        Choice(l, climbing == k, { climbing = k })
                    }
                }
                Field(notes, { notes = it }, Modifier.fillMaxWidth(), label = "Notes (energy, pain, anything)", singleLine = false, minLines = 2)
            }
        }
    }
}
