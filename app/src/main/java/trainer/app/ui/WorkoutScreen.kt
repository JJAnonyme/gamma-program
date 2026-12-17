package trainer.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Header
            Surface(tonalElevation = 2.dp) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onLeave) { Text("‹ Today") }
                    Column(Modifier.weight(1f)) {
                        Text("Workout ${active.workout}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        val sub = listOfNotNull(active.gym.ifBlank { null }, "started ${active.startTime}").joinToString(" · ")
                        Text(sub, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { finishing = true }) { Text("Finish") }
                }
            }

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
                    OutlinedButton(onClick = { picking = -1 }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add exercise")
                    }
                }
            }
        }

        rest?.let { r ->
            RestBar(r.endsAt, r.totalSec, r.label, Modifier.align(Alignment.BottomCenter))
        }
    }

    // ---------------------------------------------------------------- dialogs

    editing?.let { e ->
        val item = active.items[e.itemIndex]
        val ex = data.exercise(item.exercise)
        val p = planFor(e.itemIndex, e.set)
        val isWeight = e.field == "weight"
        NumberDialog(
            title = "${item.exercise} · set ${e.set}",
            initial = if (isWeight) p.weightLb else p.reps?.toDouble(),
            step = if (isWeight) ex?.incrementLb ?: Planner.DEFAULT_INCREMENT_LB else 1.0,
            unit = if (isWeight) "lb" else if (ex?.loadType == LoadType.TIME) "s" else "reps",
            allowBlank = isWeight,
            onDismiss = { editing = null },
            onConfirm = { v ->
                val newPlan = if (isWeight) p.copy(weightLb = v) else p.copy(reps = v?.toInt())
                drafts["${e.itemIndex}:${e.set}"] = newPlan
                // A new weight usually applies to the remaining sets too.
                if (isWeight) for (s in e.set + 1..item.sets) {
                    val k = "${e.itemIndex}:$s"
                    drafts[k] = (drafts[k] ?: planFor(e.itemIndex, s)).copy(weightLb = v)
                }
                editing = null
            },
        )
    }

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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Text("Warm-up", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("${checked.values.count { it }}/${lines.size}  ${if (open) "▲" else "▼"}")
            }
            if (open) lines.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked[i] == true, onCheckedChange = { checked[i] = it })
                    Text(l, style = MaterialTheme.typography.bodyMedium)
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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(target, style = MaterialTheme.typography.bodySmall)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        listOf("swap" to "Swap exercise", "add_set" to "Add a set", "remove_set" to "Remove last set", "up" to "Move up", "down" to "Move down")
                            .forEach { (k, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; onMenu(k) }) }
                        if (canRemove) DropdownMenuItem(text = { Text("Remove exercise") }, onClick = { menu = false; onMenu("remove") })
                    }
                }
            }
            if (lastTime.isNotBlank() || progressed) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
                    if (lastTime.isNotBlank()) Text("Last: $lastTime", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    if (progressed) {
                        Text(
                            if (bodyweight) "↑ make it harder" else "↑ weight up",
                            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Green).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (cue.isNotBlank()) Text(cue, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, end = 8.dp))
            Spacer(Modifier.height(4.dp))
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
    val faded = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$set", modifier = Modifier.width(28.dp), style = MaterialTheme.typography.titleMedium, color = faded)
        val wText = when {
            weight != null -> "${fmtNum(weight)} lb"
            loadType == LoadType.WEIGHT -> "— lb"
            else -> "BW"
        }
        ValueBox(wText, Modifier.weight(1f), faded, onWeight)
        Spacer(Modifier.width(8.dp))
        val rText = (reps?.toString() ?: "—") + if (loadType == LoadType.TIME) " s" else " reps"
        ValueBox(rText, Modifier.weight(1f), faded, onReps)
        Spacer(Modifier.width(12.dp))
        val bg = when {
            done -> Green
            isNext -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        }
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(bg).clickable(onClick = onCheck),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Check, if (done) "Done" else "Mark done", tint = if (done) Color.White else MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun ValueBox(text: String, modifier: Modifier, color: Color, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleMedium, color = color) }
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
    Surface(modifier.fillMaxWidth(), tonalElevation = 6.dp, shadowElevation = 8.dp) {
        Column(Modifier.navigationBarsPadding().padding(12.dp)) {
            LinearProgressIndicator(progress = { (left.toFloat() / totalSec).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(mmss(left), fontSize = 36.sp, fontWeight = FontWeight.Bold)
                    Text("Next: $label", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = { RestTimer.addSeconds(context, -15) }) { Text("−15") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { RestTimer.addSeconds(context, 15) }) { Text("+15") }
                Spacer(Modifier.width(6.dp))
                Button(onClick = { RestTimer.skip(context) }) { Text("Skip") }
            }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${log.exercise} · set ${log.set}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Already logged. Change it or undo it.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { field = "w" }, modifier = Modifier.weight(1f)) { Text(weight?.let { "${fmtNum(it)} lb" } ?: "BW") }
                    OutlinedButton(onClick = { field = "r" }, modifier = Modifier.weight(1f)) { Text("${reps ?: "—"} ${if (loadType == LoadType.TIME) "s" else "reps"}") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(weight, reps) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Undo set", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search name or muscle") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
                    if (query.isNotBlank() && list.none { it.name.equals(query.trim(), true) }) {
                        item {
                            Text("+ New: \"${query.trim()}\"", Modifier.fillMaxWidth().clickable { onPick(query.trim()) }.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    itemsIndexed(list) { _, ex ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(ex.name) }.padding(vertical = 10.dp)) {
                            Text(ex.name, style = MaterialTheme.typography.bodyLarge)
                            Text(listOf(ex.muscleGroup, ex.status.takeIf { it != "active" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (nothingLogged) "Nothing logged yet" else "Finish workout") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!nothingLogged && status == "partial") Text("Some sets weren't done. It'll be saved as a partial session, which is fine.")
                Text("Climbing today?", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("none" to "No", "before" to "Before", "after" to "After").forEach { (k, l) ->
                        FilterChip(selected = climbing == k, onClick = { climbing = k }, label = { Text(l) })
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes (energy, pain, anything)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        },
        confirmButton = {
            if (nothingLogged) TextButton(onClick = onDiscard) { Text("Discard session") }
            else TextButton(onClick = { onFinish(climbing, notes.trim()) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep going") } },
    )
}
