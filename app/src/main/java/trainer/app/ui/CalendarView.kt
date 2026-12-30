package trainer.app.ui

import trainer.app.climbingOn
import trainer.app.activitiesOn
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

// ------------------------------------------------------------------ calendar

/** Month calendar of training days, with diary photo thumbnails. Shown at the top of History. */
@Composable
fun HistoryCalendar(state: AppState, today: LocalDate, photoOf: (String) -> java.io.File?) {
    val showClimbing = state.climbingOn
    val showActivities = state.activitiesOn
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
    Column(Modifier.padding(horizontal = Margin).fillMaxWidth()) {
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
                            DayCell(date, marks[date]?.let { mk -> mk.copy(activities = mk.activities.filter { a -> if (a == "climbing") showClimbing else showActivities }) }, date == today, date.isAfter(today), date == picked, photoFile(date)) { picked = if (picked == date) null else date }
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
                Box(Modifier.size(10.dp).clip(CircleShape).background(Ink.Accent))
                Text("Workout", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp, end = 16.dp))
                if (showClimbing) {
                    Box(Modifier.size(10.dp).border(2.dp, Ink.Blue, CircleShape))
                    Text("Climbing", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp, end = 16.dp))
                }
                if (showActivities) {
                    Box(Modifier.size(10.dp).border(1.5.dp, Ink.TextMid, CircleShape))
                    Text("Other activity", style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
fun MonthArrow(symbol: String, enabled: Boolean, onClick: () -> Unit) {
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
    if (lift) m = m.background(Ink.Accent)
    // Climbing gets the blue ring; other activities a grey one.
    if (climb) m = m.border(2.dp, Ink.Blue, CircleShape)
    else if (other) m = m.border(1.5.dp, Ink.TextMid, CircleShape)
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
                lift -> androidx.compose.ui.graphics.Color.White
                future -> Ink.TextDim.copy(alpha = 0.5f)
                isToday -> Ink.Text
                activity -> Ink.Text
                else -> Ink.TextDim
            },
        )
        if (isToday) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(4.dp).clip(CircleShape).background(if (lift) Ink.Text else Ink.Accent))
    }
}

