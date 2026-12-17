package trainer.core

import java.time.LocalDate
import java.time.YearMonth

/** What happened on one calendar day. */
data class DayMark(val lift: Boolean, val activities: List<String>)

data class WeekVolume(val weekStart: LocalDate, val volumeLb: Double, val sessions: Int)

data class SessionVolume(val sessionId: String, val date: LocalDate, val volumeLb: Double, val sets: Int)

/**
 * Numbers behind the Progression tab. Volume = weight × reps of logged sets; bodyweight sets
 * (no weight) add nothing, so volume tracks loaded work only.
 */
object Progress {
    fun setVolume(s: SetLog): Double = (s.weightLb ?: 0.0) * (s.reps ?: 0)

    fun volumeBySession(logs: List<SetLog>): Map<String, Double> =
        logs.groupBy { it.sessionId }.mapValues { (_, l) -> l.sumOf(::setVolume) }

    /** Days of [month] with a workout and/or activities. Days with nothing are absent. */
    fun calendar(month: YearMonth, sessions: List<Session>, activities: List<Activity>): Map<LocalDate, DayMark> {
        val lifts = sessions.map { it.date }.filter { YearMonth.from(it) == month }.toSet()
        val acts = activities.filter { YearMonth.from(it.date) == month }.groupBy({ it.date }, { it.sport })
        return (lifts + acts.keys).associateWith { DayMark(it in lifts, acts[it].orEmpty()) }
    }

    /**
     * Weeks in a row, ending this week, with at least [minSessions] workouts. The current week
     * counts only once it qualifies, so a streak isn't "broken" on Monday morning.
     */
    fun weekStreak(sessions: List<Session>, today: LocalDate, minSessions: Int = 1): Int {
        val perWeek = sessions.groupingBy { Planner.weekStart(it.date) }.eachCount()
        var week = Planner.weekStart(today)
        if ((perWeek[week] ?: 0) < minSessions) week = week.minusWeeks(1)
        var n = 0
        while ((perWeek[week] ?: 0) >= minSessions) {
            n++
            week = week.minusWeeks(1)
        }
        return n
    }

    /** The last [weeks] weeks, oldest first, including empty ones. */
    fun weeklyVolume(sessions: List<Session>, logs: List<SetLog>, today: LocalDate, weeks: Int = 12): List<WeekVolume> {
        val bySession = volumeBySession(logs)
        val current = Planner.weekStart(today)
        return (weeks - 1 downTo 0).map { back ->
            val start = current.minusWeeks(back.toLong())
            val inWeek = sessions.filter { Planner.weekStart(it.date) == start }
            WeekVolume(start, inWeek.sumOf { bySession[it.id] ?: 0.0 }, inWeek.size)
        }
    }

    /** Every session of [workout] with logged sets, oldest first. */
    fun workoutTrend(workout: String, sessions: List<Session>, logs: List<SetLog>): List<SessionVolume> {
        val bySession = logs.groupBy { it.sessionId }
        return sessions.filter { it.workout == workout }
            .mapNotNull { s -> bySession[s.id]?.takeIf { it.isNotEmpty() }?.let { SessionVolume(s.id, s.date, it.sumOf(::setVolume), it.size) } }
            .sortedWith(compareBy({ it.date }, { it.sessionId }))
    }

    /** Percent change from [from] to [to], or null when there's no base to compare with. */
    fun change(from: Double, to: Double): Int? = if (from <= 0.0) null else Math.round((to - from) / from * 100).toInt()
}
