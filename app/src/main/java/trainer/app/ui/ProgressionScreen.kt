package trainer.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import trainer.app.AppState
import trainer.core.Climbing
import androidx.compose.ui.graphics.asImageBitmap
import trainer.core.DayMark
import trainer.core.Muscles
import trainer.core.Planner
import trainer.core.Progress
import java.time.DayOfWeek
import trainer.core.BodyWeight
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import androidx.compose.ui.text.input.KeyboardType
import trainer.core.fmtNum
import kotlin.math.abs

private val dayMonth = DateTimeFormatter.ofPattern("d MMM")
private fun lb(v: Double) = "%,d lb".format(Math.round(v))
private fun pct(p: Int?) = when {
    p == null -> null
    p > 0 -> "↑ $p%"
    p < 0 -> "↓ ${abs(p)}%"
    else -> "No change"
}

@Composable
fun ProgressionScreen(
    state: AppState,
    today: LocalDate = LocalDate.now(),
    photoOf: (String) -> java.io.File? = { null },
    onLogWeight: (BodyWeight) -> Unit = {},
    onDeleteWeight: (LocalDate) -> Unit = {},
) {
    val data = state.data
    val sessions = data.sessions
    val thisWeek = sessions.count { Planner.weekStart(it.date) == Planner.weekStart(today) }
    val planned = data.schedule.count { it.activity == "lift" && !it.optional }.coerceAtLeast(1)
    val streak = Progress.weekStreak(sessions, today)
    val thisMonth = sessions.count { YearMonth.from(it.date) == YearMonth.from(today) }

    Column(Modifier.fillMaxSize().background(Ink.Black).verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
        LargeTitle("Progression")

        Row(Modifier.padding(horizontal = Margin).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("$thisWeek/$planned", "This week", Modifier.weight(1f))
            StatTile(streak.toString(), "Week streak", Modifier.weight(1f))
            StatTile(thisMonth.toString(), "This month", Modifier.weight(1f))
        }

        SectionHeader("Consistency")
        CalendarCard(state, today, photoOf)

        SectionHeader("Weekly volume")
        WeeklyVolumeCard(state, today)

        SectionHeader("Volume by workout")
        WorkoutTrendCard(state)
        SectionFooter("Volume is weight × reps for every logged set. Bodyweight sets aren't counted.")

        SectionHeader("Muscles")
        MusclesCard(state, today)

        SectionHeader("Climbing")
        ClimbingCard(state, today)

        SectionHeader("Body weight")
        BodyWeightCard(state, today, onLogWeight, onDeleteWeight)
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier, accent: androidx.compose.ui.graphics.Color = Ink.RedFaint) {
    Column(modifier.border(1.dp, accent, Rounded).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(value, style = T.Title2.copy(fontWeight = FontWeight.SemiBold), color = Ink.Text, maxLines = 1)
        Text(label, style = T.Footnote, color = Ink.TextDim, maxLines = 1)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = Margin).fillMaxWidth().border(1.dp, Ink.RedFaint, Rounded).padding(16.dp)) { content() }
}

// ------------------------------------------------------------------ calendar

@Composable
private fun CalendarCard(state: AppState, today: LocalDate, photoOf: (String) -> java.io.File?) {
    // Diary photos: the first photo of each day, from its workouts and activities.
    val keysByDay = remember(state.data) {
        (state.data.sessions.map { it.date to it.id } + state.data.activities.map { it.date to it.id }).groupBy({ it.first }, { it.second })
    }
    fun photoFile(d: LocalDate) = keysByDay[d]?.firstNotNullOfOrNull { photoOf(it) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    val climbDays = Climbing.days(state.data.activities, state.data.sessions).map { it.date }.toSet()
    val marks = Progress.calendar(month, state.data.sessions, state.data.activities).toMutableMap().also { m ->
        climbDays.filter { YearMonth.from(it) == month }.forEach { d ->
            val cur = m[d] ?: DayMark(false, emptyList())
            if ("climbing" !in cur.activities) m[d] = cur.copy(activities = cur.activities + "climbing")
        }
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = T.Headline, color = Ink.Text, modifier = Modifier.weight(1f))
            MonthArrow("‹", true) { month = month.minusMonths(1); picked = null }
            MonthArrow("›", month < YearMonth.from(today)) { month = month.plusMonths(1); picked = null }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            // Sunday-first, like a wall calendar.
            for (d in listOf(DayOfWeek.SUNDAY) + DayOfWeek.entries.dropLast(1)) {
                Text(d.name.take(1), style = T.Caption, color = Ink.TextDim, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value % 7  // Sunday = 0
        val cells = lead + month.lengthOfMonth()
        for (week in 0 until (cells + 6) / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val i = week * 7 + col - lead
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (i in 0 until month.lengthOfMonth()) {
                            val date = first.plusDays(i.toLong())
                            DayCell(date, marks[date], date == today, date.isAfter(today), date == picked, photoFile(date)) { picked = if (picked == date) null else date }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val p = picked
        if (p != null) {
            val bits = state.data.sessions.filter { it.date == p }.map { "Workout ${it.workout}" } +
                state.data.activities.filter { it.date == p }.map { a -> a.sport.replaceFirstChar { it.uppercase() } + (a.durationMin?.let { " $it min" } ?: "") }
            Text(
                p.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) + " · " + (bits.joinToString(", ").ifBlank { "Rest" }),
                style = T.Footnote, color = Ink.TextMid,
            )
            val big = photoFile(p)?.let { f -> remember(f.path) { trainer.app.Photos.thumbnail(f.path, 900)?.asImageBitmap() } }
            if (big != null) androidx.compose.foundation.Image(
                big, null, Modifier.padding(top = 10.dp).fillMaxWidth().aspectRatio(4f / 3f).clip(Rounded),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Ink.Red))
                Text("Workout", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp, end = 16.dp))
                Box(Modifier.size(10.dp).border(2.dp, Ink.Blue, CircleShape))
                Text("Climbing", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp, end = 16.dp))
                Box(Modifier.size(10.dp).border(1.5.dp, Ink.RedBright, CircleShape))
                Text("Ultimate, cardio", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun MonthArrow(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, style = T.Title2, color = if (enabled) Ink.Text else Ink.TextDim.copy(alpha = 0.4f))
    }
}

@Composable
private fun DayCell(date: LocalDate, mark: DayMark?, isToday: Boolean, future: Boolean, picked: Boolean, photo: java.io.File?, onClick: () -> Unit) {
    val lift = mark?.lift == true
    val climb = mark?.activities?.contains("climbing") == true
    val other = mark?.activities?.any { it != "climbing" } == true
    val activity = climb || other
    var m = Modifier.size(36.dp).clip(CircleShape)
    if (lift) m = m.background(Ink.Red)
    // Climbing gets the blue ring; when both, blue wins (red is already the fill or shown by "other").
    if (climb) m = m.border(2.dp, Ink.Blue, CircleShape)
    else if (other) m = m.border(1.5.dp, Ink.RedBright, CircleShape)
    if (picked && !activity) m = m.border(1.dp, Ink.TextMid, CircleShape)
    Box(
        m.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = !future, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // A tiny round photo under the day number, dimmed so the number stays readable.
        val thumb = photo?.let { f -> remember(f.path) { trainer.app.Photos.thumbnail(f.path, 96)?.asImageBitmap() } }
        if (thumb != null) {
            androidx.compose.foundation.Image(thumb, null, Modifier.fillMaxSize().padding(2.dp).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.fillMaxSize().padding(2.dp).clip(CircleShape).background(Ink.Black.copy(alpha = 0.45f)))
        }
        Text(
            date.dayOfMonth.toString(),
            style = T.Subhead.copy(fontWeight = if (isToday || lift) FontWeight.SemiBold else FontWeight.Normal),
            color = when {
                lift -> Ink.Text
                future -> Ink.TextDim.copy(alpha = 0.5f)
                isToday -> Ink.Text
                activity -> Ink.Text
                else -> Ink.TextDim
            },
        )
        if (isToday) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(4.dp).clip(CircleShape).background(if (lift) Ink.Text else Ink.RedBright))
    }
}

// ------------------------------------------------------------------ weekly volume

@Composable
private fun WeeklyVolumeCard(state: AppState, today: LocalDate) {
    val weeks = Progress.weeklyVolume(state.data.sessions, state.data.logs, today, 12)
    var sel by remember(weeks.size) { mutableIntStateOf(weeks.lastIndex) }
    val w = weeks[sel]
    val prev = weeks.getOrNull(sel - 1)
    val weekLabel = if (sel == weeks.lastIndex) "This week" else "Week of " + w.weekStart.format(dayMonth)
    Card {
        ChartHeader(
            kicker = weekLabel,
            value = lb(w.volumeLb),
            // The current week isn't over, so comparing it with a full week would mislead.
            detail = if (sel == weeks.lastIndex) plural(w.sessions, "workout") + " so far" else listOfNotNull(
                plural(w.sessions, "workout"),
                prev?.let { p -> pct(Progress.change(p.volumeLb, w.volumeLb))?.let { "$it vs week before" } },
            ).joinToString("  ·  "),
        )
        val max = weeks.maxOf { it.volumeLb }.coerceAtLeast(1.0)
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).padding(top = 14.dp).pointerInput(weeks) {
                detectTapGestures { o -> sel = (o.x / (size.width / weeks.size)).toInt().coerceIn(0, weeks.lastIndex) }
            },
        ) {
            val slot = size.width / weeks.size
            val barW = slot * 0.56f
            val r = 4.dp.toPx()
            // Faint guide at the top value, solid baseline.
            drawLine(Ink.Hairline, Offset(0f, 0f), Offset(size.width, 0f), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            weeks.forEachIndexed { i, wk ->
                val h = (wk.volumeLb / max * size.height).toFloat()
                if (h <= 0f) return@forEachIndexed
                val left = i * slot + (slot - barW) / 2
                val top = size.height - h
                val color = if (i == sel) Ink.RedBright else Ink.Red
                // Rounded top, square base anchored to the baseline.
                drawRoundRect(color, Offset(left, top), Size(barW, h), CornerRadius(r, r))
                if (h > r) drawRect(color, Offset(left, top + h - r), Size(barW, r))
            }
            drawLine(Ink.TextDim, Offset(0f, size.height), Offset(size.width, size.height), 1f)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            weeks.forEachIndexed { i, wk ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (i % 4 == 3 || i == 0 && weeks.size < 4) {
                        Text(wk.weekStart.format(dayMonth), style = T.Caption, color = Ink.TextDim, maxLines = 1, modifier = Modifier.wrapContentWidth(unbounded = true))
                    }
                }
            }
        }
        Text("Top line: ${lb(max)}", style = T.Caption, color = Ink.TextDim, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ChartHeader(kicker: String, value: String, detail: String) {
    Text(kicker.uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim)
    Text(value, style = T.Title.copy(fontWeight = FontWeight.SemiBold), color = Ink.Text)
    if (detail.isNotBlank()) Text(detail, style = T.Footnote, color = Ink.TextMid)
}

// ------------------------------------------------------------------ per-workout trend

@Composable
private fun WorkoutTrendCard(state: AppState) {
    val data = state.data
    val names = (data.workoutNames + data.sessions.map { it.workout }).distinct()
        .filter { n -> Progress.workoutTrend(n, data.sessions, data.logs).isNotEmpty() }
        .sortedWith(compareBy({ it.length }, { it }))
    if (names.isEmpty()) {
        Card { Text("Finish a workout to see its volume here.", style = T.Subhead, color = Ink.TextMid) }
        return
    }
    var workout by remember { mutableStateOf(names.first()) }
    if (workout !in names) workout = names.first()
    val trend = Progress.workoutTrend(workout, data.sessions, data.logs)
    var sel by remember(workout, trend.size) { mutableIntStateOf(trend.lastIndex) }
    val point = trend[sel]
    val first = trend.first()

    if (names.size > 1) {
        Segmented(names.take(5).map { it to it }, workout, { workout = it }, Modifier.padding(horizontal = Margin).padding(bottom = 10.dp))
    }
    Card {
        ChartHeader(
            kicker = "Workout $workout · " + point.date.format(dayMonth),
            value = lb(point.volumeLb),
            detail = listOfNotNull(
                plural(point.sets, "set"),
                if (sel > 0) pct(Progress.change(first.volumeLb, point.volumeLb))?.let { "$it since " + first.date.format(dayMonth) } else null,
            ).joinToString("  ·  "),
        )
        if (trend.size < 2) {
            Text("Do Workout $workout again to see the trend.", style = T.Footnote, color = Ink.TextDim, modifier = Modifier.padding(top = 12.dp))
            return@Card
        }
        val hi = trend.maxOf { it.volumeLb }
        val lo = trend.minOf { it.volumeLb }
        val span = (hi - lo).coerceAtLeast(hi * 0.1).coerceAtLeast(1.0)
        val top = hi + span * 0.15
        val bottom = (lo - span * 0.15).coerceAtLeast(0.0)
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).padding(top = 16.dp, bottom = 4.dp).pointerInput(trend) {
                detectTapGestures { o ->
                    val step = size.width / (trend.size - 1).coerceAtLeast(1)
                    sel = Math.round(o.x / step).coerceIn(0, trend.lastIndex)
                }
            },
        ) {
            val step = size.width / (trend.size - 1)
            fun pt(i: Int) = Offset(i * step, ((top - trend[i].volumeLb) / (top - bottom) * size.height).toFloat())
            drawLine(Ink.Hairline, Offset(0f, 0f), Offset(size.width, 0f), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            drawLine(Ink.Hairline, Offset(0f, size.height), Offset(size.width, size.height), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            val sx = pt(sel).x
            drawLine(Ink.TextDim.copy(alpha = 0.6f), Offset(sx, 0f), Offset(sx, size.height), 1f)
            val path = Path().apply { trend.indices.forEach { i -> val p = pt(i); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
            drawPath(path, Ink.RedBright, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            trend.indices.forEach { i ->
                val p = pt(i)
                val big = i == sel
                drawCircle(Ink.Black, (if (big) 7.dp else 5.dp).toPx(), p)
                drawCircle(if (big) Ink.Text else Ink.RedBright, (if (big) 5.dp else 3.5.dp).toPx(), p)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(first.date.format(dayMonth), style = T.Caption, color = Ink.TextDim, modifier = Modifier.weight(1f))
            Text("Range ${lb(bottom)} – ${lb(top)}", style = T.Caption, color = Ink.TextDim)
            Text(trend.last().date.format(dayMonth), style = T.Caption, color = Ink.TextDim, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

// ------------------------------------------------------------------ muscles

/** Sets per body region over a period, as horizontal bars; tap a region to see its muscles. */
@Composable
private fun MusclesCard(state: AppState, today: LocalDate) {
    var days by remember { mutableIntStateOf(30) }
    var open by remember { mutableStateOf<String?>(null) }
    val b = Muscles.breakdown(state.data.logs, state.data.exercises, today.minusDays(days.toLong() - 1), today)
    Segmented(listOf("7" to "7 days", "30" to "30 days", "90" to "90 days"), days.toString(), { days = it.toInt() }, Modifier.padding(horizontal = Margin).padding(bottom = 10.dp))
    Card {
        val max = b.regions.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        if (b.regions.values.all { it == 0.0 }) {
            Text("No sets in this period yet.", style = T.Subhead, color = Ink.TextMid)
            return@Card
        }
        b.regions.forEach { (region, sets) ->
            val isOpen = open == region
            Column(
                Modifier.fillMaxWidth().clip(Rounded)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = if (isOpen) null else region }
                    .padding(vertical = 7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(region, style = T.Subhead, color = Ink.Text, modifier = Modifier.width(84.dp))
                    Box(Modifier.weight(1f).height(10.dp)) {
                        if (sets > 0) Box(Modifier.fillMaxWidth((sets / max).toFloat()).height(10.dp).background(if (isOpen) Ink.RedBright else Ink.Red, Pill))
                    }
                    Text(fmtSets(sets), style = T.Subhead, color = Ink.TextMid, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
                }
                if (isOpen) {
                    val muscles = b.muscles.filter { (m, _) -> Muscles.region(m) == region }
                    Text(
                        muscles.entries.joinToString("  ·  ") { "${it.key} ${fmtSets(it.value)}" }.ifBlank { "Nothing logged" },
                        style = T.Footnote, color = Ink.TextDim, modifier = Modifier.padding(start = 84.dp, top = 4.dp),
                    )
                }
            }
        }
        Text("Sets per region. The main muscle of an exercise counts a full set, helpers half. Tap a row for detail.", style = T.Caption, color = Ink.TextDim, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun fmtSets(v: Double) = (if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v)) + " sets"

// ------------------------------------------------------------------ climbing

@Composable
private fun ClimbingCard(state: AppState, today: LocalDate) {
    val days = Climbing.days(state.data.activities, state.data.sessions)
    val month = days.count { YearMonth.from(it.date) == YearMonth.from(today) }
    val last30 = days.count { it.date > today.minusDays(30) }
    val weeks = Climbing.perWeek(days, today, 12)
    val avg = weeks.dropLast(1).takeLast(8).map { it.second }.average().takeIf { !it.isNaN() } ?: 0.0
    Row(Modifier.padding(horizontal = Margin).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(month.toString(), "This month", Modifier.weight(1f), Ink.Blue)
        StatTile(last30.toString(), "Last 30 days", Modifier.weight(1f), Ink.Blue)
        StatTile("%.1f".format(avg), "Per week", Modifier.weight(1f), Ink.Blue)
    }
    Spacer(Modifier.height(10.dp))
    Card {
        var sel by remember(weeks.size) { mutableIntStateOf(weeks.lastIndex) }
        val w = weeks[sel]
        ChartHeader(
            kicker = if (sel == weeks.lastIndex) "This week" else "Week of " + w.first.format(dayMonth),
            value = plural(w.second, "climbing day"),
            detail = days.filter { Planner.weekStart(it.date) == w.first }.map { it.gym.ifBlank { "?" } }.distinct().joinToString(", "),
        )
        val max = weeks.maxOf { it.second }.coerceAtLeast(3)
        Canvas(
            Modifier.fillMaxWidth().height(110.dp).padding(top = 14.dp).pointerInput(weeks) {
                detectTapGestures { o -> sel = (o.x / (size.width / weeks.size)).toInt().coerceIn(0, weeks.lastIndex) }
            },
        ) {
            val slot = size.width / weeks.size
            val barW = slot * 0.56f
            val r = 4.dp.toPx()
            weeks.forEachIndexed { i, (_, n) ->
                if (n == 0) return@forEachIndexed
                val h = n.toFloat() / max * size.height
                val left = i * slot + (slot - barW) / 2
                val c = if (i == sel) Ink.Blue else Ink.BlueFaint
                drawRoundRect(c, Offset(left, size.height - h), Size(barW, h), CornerRadius(r, r))
                if (h > r) drawRect(c, Offset(left, size.height - r), Size(barW, r))
            }
            drawLine(Ink.TextDim, Offset(0f, size.height), Offset(size.width, size.height), 1f)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            weeks.forEachIndexed { i, (start, _) ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (i % 4 == 3) Text(start.format(dayMonth), style = T.Caption, color = Ink.TextDim, maxLines = 1, modifier = Modifier.wrapContentWidth(unbounded = true))
                }
            }
        }
        val gyms = Climbing.byGym(days.filter { it.date > today.minusDays(90) })
        if (gyms.isNotEmpty()) {
            Text("GYMS, LAST 90 DAYS", style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            val top = gyms.first().second.toFloat()
            gyms.forEach { (g, n) ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g, style = T.Subhead, color = Ink.Text, maxLines = 1, modifier = Modifier.width(120.dp))
                    Box(Modifier.weight(1f).height(8.dp)) { Box(Modifier.fillMaxWidth(n / top).height(8.dp).background(Ink.Blue, Pill)) }
                    Text(plural(n, "day"), style = T.Subhead, color = Ink.TextMid, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ body weight

@Composable
private fun BodyWeightCard(state: AppState, today: LocalDate, onLog: (BodyWeight) -> Unit, onDelete: (LocalDate) -> Unit) {
    val all = state.data.bodyWeights
    var dialog by remember { mutableStateOf<BodyWeight?>(null) }
    var range by remember { mutableStateOf("6m") }
    val since = when (range) { "3m" -> today.minusMonths(3); "6m" -> today.minusMonths(6); "1y" -> today.minusYears(1); else -> LocalDate.MIN }
    val pts = all.filter { !it.date.isBefore(since) }
    var sel by remember(pts.size, range) { mutableIntStateOf(pts.lastIndex) }

    if (all.size > 1) Segmented(listOf("3m" to "3 months", "6m" to "6 months", "1y" to "1 year", "all" to "All"), range, { range = it }, Modifier.padding(horizontal = Margin).padding(bottom = 10.dp))
    Card {
        val p = pts.getOrNull(sel)
        if (p == null) {
            Text(if (all.isEmpty()) "No weigh-ins yet." else "No weigh-ins in this period.", style = T.Subhead, color = Ink.TextMid)
        } else {
            val first = pts.first()
            val diff = p.weightLb - first.weightLb
            ChartHeader(
                kicker = if (sel == pts.lastIndex) "Latest · " + p.date.format(dayMonth) else p.date.format(dayMonth),
                value = fmtNum(p.weightLb) + " lb",
                detail = if (sel > 0) (if (diff >= 0) "+" else "−") + fmtNum(Math.round(abs(diff) * 10) / 10.0) + " lb since " + first.date.format(dayMonth) else p.notes,
            )
            if (pts.size >= 2) {
                val hi = pts.maxOf { it.weightLb }
                val lo = pts.minOf { it.weightLb }
                val pad = ((hi - lo) * 0.2).coerceAtLeast(2.0)
                val top = hi + pad
                val bottom = lo - pad
                // Spaced by date, so gaps between weigh-ins show as gaps.
                val d0 = pts.first().date.toEpochDay()
                val days = (pts.last().date.toEpochDay() - d0).coerceAtLeast(1)
                Canvas(
                    Modifier.fillMaxWidth().height(130.dp).padding(top = 16.dp, bottom = 4.dp).pointerInput(pts) {
                        detectTapGestures { o ->
                            sel = pts.indices.minByOrNull { i -> abs((pts[i].date.toEpochDay() - d0) * size.width / days.toFloat() - o.x) } ?: sel
                        }
                    },
                ) {
                    fun pt(i: Int) = Offset((pts[i].date.toEpochDay() - d0) * size.width / days, ((top - pts[i].weightLb) / (top - bottom) * size.height).toFloat())
                    drawLine(Ink.Hairline, Offset(0f, 0f), Offset(size.width, 0f), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    drawLine(Ink.Hairline, Offset(0f, size.height), Offset(size.width, size.height), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    val sx = pt(sel).x
                    drawLine(Ink.TextDim.copy(alpha = 0.6f), Offset(sx, 0f), Offset(sx, size.height), 1f)
                    val path = Path().apply { pts.indices.forEach { i -> val q = pt(i); if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) } }
                    drawPath(path, Ink.RedBright, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    pts.indices.forEach { i ->
                        val q = pt(i)
                        val big = i == sel
                        drawCircle(Ink.Black, (if (big) 7.dp else 5.dp).toPx(), q)
                        drawCircle(if (big) Ink.Text else Ink.RedBright, (if (big) 5.dp else 3.5.dp).toPx(), q)
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(pts.first().date.format(dayMonth), style = T.Caption, color = Ink.TextDim, modifier = Modifier.weight(1f))
                    Text("${fmtNum(Math.round(lo * 10) / 10.0)} – ${fmtNum(Math.round(hi * 10) / 10.0)} lb", style = T.Caption, color = Ink.TextDim)
                    Text(pts.last().date.format(dayMonth), style = T.Caption, color = Ink.TextDim, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Log weight", { dialog = BodyWeight(today, all.lastOrNull()?.weightLb ?: 0.0) }, Modifier.weight(1f), style = Btn.Primary, height = 44.dp)
            if (p != null) PillButton("Edit " + p.date.format(dayMonth), { dialog = p }, Modifier.weight(1f), height = 44.dp)
        }
    }
    SectionFooter("Saved to the sheet's Body Weight tab, one weigh-in per day. The coach chat can add them there too.")

    dialog?.let { d ->
        WeightDialog(
            entry = d,
            existing = all.any { it.date == d.date },
            today = today,
            onDismiss = { dialog = null },
            onSave = { onLog(it); dialog = null },
            onDelete = { onDelete(d.date); dialog = null },
        )
    }
}

@Composable
private fun WeightDialog(entry: BodyWeight, existing: Boolean, today: LocalDate, onDismiss: () -> Unit, onSave: (BodyWeight) -> Unit, onDelete: () -> Unit) {
    var date by remember(entry) { mutableStateOf(entry.date) }
    var text by remember(entry) { mutableStateOf(if (entry.weightLb > 0) fmtNum(entry.weightLb) else "") }
    var notes by remember(entry) { mutableStateOf(entry.notes) }
    val w = text.replace(",", ".").toDoubleOrNull()?.takeIf { it in 50.0..700.0 }
    BlackDialog(
        title = if (existing) "Edit weigh-in" else "Log weight",
        onDismiss = onDismiss,
        buttons = {
            if (existing) PillButton("Delete", onDelete, Modifier.weight(1f), height = 46.dp)
            PillButton("Save", { w?.let { onSave(BodyWeight(date, it, notes.trim())) } }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp, enabled = w != null)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonthArrow("‹", true) { date = date.minusDays(1) }
                Text(
                    if (date == today) "Today" else date.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy")),
                    style = T.Headline, color = Ink.Text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                MonthArrow("›", date < today) { date = date.plusDays(1) }
            }
            Field(text, { text = it }, Modifier.fillMaxWidth(), label = "Weight", keyboardType = KeyboardType.Decimal, suffix = "lb")
            Field(notes, { notes = it }, Modifier.fillMaxWidth(), label = "Notes (optional)")
        }
    }
}
