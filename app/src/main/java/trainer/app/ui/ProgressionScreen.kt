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
import trainer.core.DayMark
import trainer.core.Planner
import trainer.core.Progress
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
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
fun ProgressionScreen(state: AppState, today: LocalDate = LocalDate.now()) {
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
        CalendarCard(state, today)

        SectionHeader("Weekly volume")
        WeeklyVolumeCard(state, today)

        SectionHeader("Volume by workout")
        WorkoutTrendCard(state)
        SectionFooter("Volume is weight × reps for every logged set. Bodyweight sets aren't counted.")
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Column(modifier.border(1.dp, Ink.RedFaint, Rounded).padding(horizontal = 14.dp, vertical = 12.dp)) {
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
private fun CalendarCard(state: AppState, today: LocalDate) {
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    val marks = Progress.calendar(month, state.data.sessions, state.data.activities)
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = T.Headline, color = Ink.Text, modifier = Modifier.weight(1f))
            MonthArrow("‹", true) { month = month.minusMonths(1); picked = null }
            MonthArrow("›", month < YearMonth.from(today)) { month = month.plusMonths(1); picked = null }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            for (d in DayOfWeek.entries) {
                Text(d.name.take(1), style = T.Caption, color = Ink.TextDim, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        val cells = lead + month.lengthOfMonth()
        for (week in 0 until (cells + 6) / 7) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val i = week * 7 + col - lead
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (i in 0 until month.lengthOfMonth()) {
                            val date = first.plusDays(i.toLong())
                            DayCell(date, marks[date], date == today, date.isAfter(today), date == picked) { picked = if (picked == date) null else date }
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
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Ink.Red))
                Text("Workout", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp, end = 16.dp))
                Box(Modifier.size(10.dp).border(1.5.dp, Ink.RedBright, CircleShape))
                Text("Climbing, ultimate…", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp))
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
private fun DayCell(date: LocalDate, mark: DayMark?, isToday: Boolean, future: Boolean, picked: Boolean, onClick: () -> Unit) {
    val lift = mark?.lift == true
    val activity = mark?.activities?.isNotEmpty() == true
    var m = Modifier.size(36.dp).clip(CircleShape)
    if (lift) m = m.background(Ink.Red)
    if (activity) m = m.border(1.5.dp, Ink.RedBright, CircleShape)
    if (picked && !activity) m = m.border(1.dp, Ink.TextMid, CircleShape)
    Box(
        m.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = !future, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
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
