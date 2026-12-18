package trainer.core

import java.time.LocalDate

/** One exercise in today's session. Starts as a copy of the program row; swaps and additions change it. */
data class SessionItem(
    val exercise: String,
    val sets: Int,
    val repMin: Int?,
    val repMax: Int?,
    val restSec: Int?,
    val notes: String = "",
)

/**
 * The workout in progress. Only the shape of the session (which exercises, how many sets) lives here;
 * every logged set goes straight to the Log tab.
 */
data class ActiveSession(
    val sessionId: String,
    val date: LocalDate,
    val workout: String,
    val gym: String,
    val startTime: String,
    val items: List<SessionItem>,
    /** Workout clock, in wall-clock millis. Paused time is left out of the workout's length. */
    val startedAtMs: Long = 0L,
    val pausedAtMs: Long? = null,
    val pausedMs: Long = 0L,
) {
    val paused get() = pausedAtMs != null

    fun elapsedMs(now: Long): Long = if (startedAtMs <= 0L) 0L else ((pausedAtMs ?: now) - startedAtMs - pausedMs).coerceAtLeast(0L)

    fun togglePause(now: Long): ActiveSession =
        if (pausedAtMs == null) copy(pausedAtMs = now)
        else copy(pausedAtMs = null, pausedMs = pausedMs + (now - pausedAtMs).coerceAtLeast(0L))

    fun replaceItem(index: Int, item: SessionItem) = copy(items = items.toMutableList().also { it[index] = item })
    fun removeItem(index: Int) = copy(items = items.toMutableList().also { it.removeAt(index) })
    fun addItem(item: SessionItem) = copy(items = items + item)
    fun moveItem(from: Int, to: Int): ActiveSession {
        if (to !in items.indices) return this
        val l = items.toMutableList()
        l.add(to, l.removeAt(from))
        return copy(items = l)
    }

    /** The first set not logged yet, in order: (exercise, set number). Null when every set is done. */
    fun nextUp(logs: List<SetLog>): Pair<String, Int>? {
        val mine = logs.filter { it.sessionId == sessionId }
        for (item in items) {
            val done = mine.filter { it.exercise.equals(item.exercise, ignoreCase = true) }.map { it.set }.toSet()
            val next = (1..item.sets).firstOrNull { it !in done } ?: continue
            return item.exercise to next
        }
        return null
    }

    /** done = every planned set logged; partial otherwise. */
    fun status(logs: List<SetLog>): String {
        val mine = logs.filter { it.sessionId == sessionId }
        val complete = items.isNotEmpty() && items.all { item ->
            mine.count { it.exercise.equals(item.exercise, ignoreCase = true) } >= item.sets
        }
        return if (complete) SessionStatus.DONE else SessionStatus.PARTIAL
    }

    companion object {
        fun start(
            data: TrainingData,
            workout: String,
            date: LocalDate,
            gym: String,
            startTime: String,
            nowMs: Long = System.currentTimeMillis(),
        ): ActiveSession {
            val rows = Planner.workoutRows(data.program, workout, date)
            val items = rows.map { SessionItem(it.exercise, it.sets, it.repMin, it.repMax, it.restSec, it.notes) }
            return ActiveSession(Planner.newSessionId(date, data.sessions), date, workout, gym, startTime, items, startedAtMs = nowMs)
        }

        /** A new item for an exercise not in the program: 3 sets, reps from history or 8-12. */
        fun itemFor(exercise: Exercise?, name: String, template: SessionItem? = null): SessionItem =
            if (template != null) template.copy(exercise = name, restSec = null, notes = "")
            else SessionItem(name, 3, if (exercise?.loadType == LoadType.TIME) 20 else 8, if (exercise?.loadType == LoadType.TIME) 30 else 12, null)
    }
}
