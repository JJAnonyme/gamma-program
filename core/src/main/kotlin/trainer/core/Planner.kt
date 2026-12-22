package trainer.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class Suggestion(
    /** Workout to suggest, or null on a rest day with nothing missed. */
    val workout: String?,
    val reason: String,
    /** Next scheduled lift later this week, for rest days. */
    val nextUp: String? = null,
)

data class WeekSlot(val day: DayOfWeek, val workout: String, val done: Boolean)

/** One planned set, pre-filled so the user only has to tap done. */
data class SetPlan(val weightLb: Double?, val reps: Int?)

data class Prefill(
    val sets: List<SetPlan>,
    /** Last time every set hit the top of the range: weight went up (or, bodyweight, make it harder). */
    val progressed: Boolean,
    /** "105×6, 105×6, 105×6" or "" when never done. */
    val lastTime: String,
    val lastDate: LocalDate?,
)

object Planner {
    const val DEFAULT_REST_SEC = 90
    const val DEFAULT_INCREMENT_LB = 5.0

    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    private fun liftSlots(schedule: List<ScheduleRow>) =
        schedule.filter { it.activity == "lift" && it.workout.isNotBlank() }.sortedBy { it.day.value }

    /** This week's planned lifts, each marked done if a session of that workout happened Mon..today. */
    fun week(today: LocalDate, schedule: List<ScheduleRow>, sessions: List<Session>): List<WeekSlot> {
        val start = weekStart(today)
        val done = sessions.filter { !it.date.isBefore(start) && !it.date.isAfter(today) }
            .groupingBy { it.workout.lowercase() }.eachCount().toMutableMap()
        return liftSlots(schedule).map { slot ->
            val k = slot.workout.lowercase()
            val n = done[k] ?: 0
            if (n > 0) done[k] = n - 1
            WeekSlot(slot.day, slot.workout, n > 0)
        }
    }

    /**
     * The next workout in the rotation, whatever day it is: the one after the last workout done.
     * The rotation is the order of the lifts in Schedule (A Tue, B Fri, C Sun -> A, B, C, A...),
     * or [fallback] (the Program's workouts) when Schedule has none. Missing a day doesn't skip a workout.
     */
    fun suggest(today: LocalDate, schedule: List<ScheduleRow>, sessions: List<Session>, fallback: List<String> = emptyList()): Suggestion {
        val rotation = liftSlots(schedule).map { it.workout }.distinctBy { it.lowercase() }.ifEmpty { fallback }
        if (rotation.isEmpty()) return Suggestion(null, "No workouts in the program")
        val last = sessions
            .filter { s -> !s.date.isAfter(today) && rotation.any { it.equals(s.workout, ignoreCase = true) } }
            .maxWithOrNull(compareBy<Session>({ it.date }, { it.id }))
            ?: return Suggestion(rotation.first(), "Next workout")
        val i = rotation.indexOfFirst { it.equals(last.workout, ignoreCase = true) }
        val next = rotation[(i + 1) % rotation.size]
        val reason = if (last.date == today) "Trained today · next time" else "Next workout · after ${last.workout} on ${dayShort(last.date.dayOfWeek)} ${last.date.dayOfMonth}"
        return Suggestion(next, reason)
    }

    fun dayShort(d: DayOfWeek) = d.name.take(1) + d.name.substring(1, 3).lowercase()

    /** The program's exercises for a workout, as of [date] (rows with a future active_from are hidden). */
    fun workoutRows(program: List<ProgramRow>, workout: String, date: LocalDate): List<ProgramRow> =
        program.filter { it.workout.equals(workout, ignoreCase = true) && !it.isWarmup }
            .filter { it.activeFrom == null || !it.activeFrom.isAfter(date) }
            .sortedBy { it.order }

    fun warmups(program: List<ProgramRow>, date: LocalDate): List<ProgramRow> =
        program.filter { it.isWarmup }.filter { it.activeFrom == null || !it.activeFrom.isAfter(date) }

    fun restSeconds(item: SessionItem?, exercise: Exercise?): Int =
        item?.restSec ?: exercise?.defaultRestSec ?: DEFAULT_REST_SEC

    /** Sets from the most recent other session that included [exercise]. */
    fun lastSets(exercise: String, logs: List<SetLog>, excludeSession: String? = null): List<SetLog> {
        val mine = logs.filter { it.exercise.equals(exercise, ignoreCase = true) && it.sessionId != excludeSession && it.reps != null }
        val last = mine.maxWithOrNull(compareBy<SetLog>({ it.date }, { it.sessionId })) ?: return emptyList()
        return mine.filter { it.sessionId == last.sessionId }.sortedBy { it.set }
    }

    /**
     * Pre-fill [setCount] sets. Rule (from the old workbook): if every set last time reached rep_max,
     * add the exercise's weight jump and aim for rep_min; otherwise repeat last time's numbers.
     */
    fun prefill(
        exercise: Exercise?,
        item: SessionItem,
        logs: List<SetLog>,
        excludeSession: String? = null,
    ): Prefill {
        val last = lastSets(item.exercise, logs, excludeSession)
        val loadType = exercise?.loadType ?: LoadType.WEIGHT
        val lastText = last.joinToString(", ") { s ->
            val w = s.weightLb
            val r = if (loadType == LoadType.TIME) "${s.reps}s" else "${s.reps}"
            if (w != null) "${fmtNum(w)}×$r" else r
        }
        if (last.isEmpty()) {
            val reps = item.repMin ?: item.repMax
            return Prefill(List(item.sets) { SetPlan(null, reps) }, false, "", null)
        }
        val top = item.repMax
        val progressed = top != null && last.all { (it.reps ?: 0) >= top }
        val inc = exercise?.incrementLb ?: DEFAULT_INCREMENT_LB
        val heaviest = last.mapNotNull { it.weightLb }.maxOrNull()
        val sets = List(item.sets) { i ->
            val base = last.getOrNull(i) ?: last.last()
            if (progressed && loadType == LoadType.WEIGHT && heaviest != null) {
                SetPlan(heaviest + inc, item.repMin ?: base.reps)
            } else {
                SetPlan(base.weightLb, base.reps)
            }
        }
        return Prefill(sets, progressed, lastText, last.first().date)
    }

    fun newSessionId(date: LocalDate, sessions: List<Session>): String {
        val prefix = "$date-"
        val n = sessions.mapNotNull { s -> s.id.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.toIntOrNull() }.maxOrNull() ?: 0
        return prefix + (n + 1)
    }

    /** Epley estimated 1RM. */
    fun e1rm(weight: Double, reps: Int): Double = weight * (1 + reps / 30.0)
}
