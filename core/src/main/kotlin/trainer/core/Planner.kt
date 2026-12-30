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
     * Pick today's workout from all of them, not just the next letter.
     *
     * Each workout starts from how long ago it was last done (longest wins, so a missed one comes back).
     * Then it loses points for:
     *  - muscles trained hard in the last 2 days (from the Log and the Exercises tab's muscle_group);
     *  - legs before a game: a sport on tomorrow's Schedule, or today's not played yet (strong);
     *  - legs right after a sport logged yesterday, from the app or Strava (light);
     *  - back after climbing yesterday (light);
     *  - regions named in an active Injury Watch issue (light).
     * It's only a suggestion: every other workout stays one tap away.
     */
    fun suggest(data: TrainingData, today: LocalDate): Suggestion {
        val rotation = liftSlots(data.schedule).map { it.workout }.distinctBy { it.lowercase() }.ifEmpty { data.workoutNames }
        if (rotation.isEmpty()) return Suggestion(null, "No workouts in the program")
        val doneToday = data.sessions.any { it.date == today && rotation.any { w -> w.equals(it.workout, true) } }
        // Already trained today: suggest for tomorrow, counting today's work as recent.
        val day = if (doneToday) today.plusDays(1) else today
        val picks = rotation.mapIndexed { i, w -> score(data, w, day, rotation, i) }
        val natural = picks.maxWith(compareBy<Pick>({ it.base }, { -it.order }))
        val best = picks.maxWith(compareBy<Pick>({ it.score }, { it.base }, { -it.order }))
        val prefix = if (doneToday) "Trained today · next time" else "Next workout"
        val reason = when {
            best.workout != natural.workout && natural.why != null -> "${natural.workout} ${natural.why}"
            best.last != null -> "$prefix · ${best.workout} last done ${dayShort(best.last.dayOfWeek)} ${best.last.dayOfMonth}"
            else -> prefix
        }
        return Suggestion(best.workout, if (doneToday && best.workout != natural.workout) "Trained today · $reason" else reason)
    }

    private class Pick(val workout: String, val base: Double, val score: Double, val order: Int, val last: LocalDate?, val why: String?)

    private val NOT_GAMES = setOf("lift", "climb", "climbing", "rest", "conditioning", "cardio", "mobility", "yoga", "")

    /** Leg-heavy sports that count as "yesterday's game" even when they're not on the Schedule (e.g. from Strava). */
    private val LEG_SPORTS = setOf("ultimate", "frisbee", "soccer", "football", "basketball", "rugby", "hockey", "tennis", "volleyball", "run", "running", "squash", "badminton")

    private val INJURY_REGIONS = mapOf(
        "shoulder" to "Shoulders", "rotator" to "Shoulders", "elbow" to "Arms", "wrist" to "Arms", "bicep" to "Arms",
        "tricep" to "Arms", "knee" to "Legs", "shin" to "Legs", "calf" to "Legs", "ankle" to "Legs", "toe" to "Legs",
        "hamstring" to "Legs", "quad" to "Legs", "hip" to "Legs", "back" to "Back", "chest" to "Chest", "pec" to "Chest",
    )

    private fun score(data: TrainingData, w: String, day: LocalDate, rotation: List<String>, i: Int): Pick {
        val last = data.sessions.filter { it.workout.equals(w, true) && it.date < day }.maxOfOrNull { it.date }
        // Never done: as overdue as can be. Order breaks ties (A before B before C).
        val base = last?.let { java.time.temporal.ChronoUnit.DAYS.between(it, day).toDouble().coerceAtMost(21.0) } ?: 22.0
        val share = regionShare(data, w, day)
        val penalties = mutableListOf<Pair<Double, String>>()

        // Recent work: yesterday counts fully, the day before half.
        val y = day.minusDays(1)
        val recentRegions = Muscles.REGIONS.associateWith { r ->
            Muscles.breakdown(data.logs, data.exercises, y, y).regions[r]!! +
                0.5 * Muscles.breakdown(data.logs, data.exercises, day.minusDays(2), day.minusDays(2)).regions[r]!! +
                Muscles.breakdown(data.logs, data.exercises, day, day).regions[r]!!
        }
        val overlap = share.entries.sumOf { (r, f) -> f * minOf(1.0, (recentRegions[r] ?: 0.0) / 6.0) }
        if (overlap > 0.05) penalties += 8 * overlap to "hits muscles you trained recently"

        // Big leg muscles only: calf, shin and adductor work is light enough before a game.
        val legs = muscleShare(data, w, day, setOf("quads", "hamstrings", "glutes"))
        val anyLegs = share["Legs"] ?: 0.0
        // A "game" is any Schedule activity that isn't lifting, climbing, conditioning or rest (ultimate, soccer…).
        val games = data.schedule.filter { !it.optional && it.activity.lowercase() !in NOT_GAMES }
        fun played(day: LocalDate, sport: String) = data.activities.any { it.date == day && it.sport.equals(sport, true) }
        val tomorrowGame = games.firstOrNull { it.day == day.plusDays(1).dayOfWeek }
        val todayGame = games.firstOrNull { it.day == day.dayOfWeek && !played(day, it.activity) }
        if (tomorrowGame != null) penalties += 20 * legs to "would load your legs before ${tomorrowGame.activity.lowercase()} tomorrow"
        else if (todayGame != null) penalties += 20 * legs to "would load your legs before ${todayGame.activity.lowercase()} today"
        val gameNames = games.map { it.activity.lowercase() }.toSet() + LEG_SPORTS
        data.activities.firstOrNull { it.date == y && it.sport.lowercase() in gameNames }?.let {
            penalties += 2.5 * anyLegs to "is legs right after ${it.sport.lowercase()}"
        }

        val climbedYesterday = Climbing.days(data.activities, data.sessions).any { it.date == y }
        if (climbedYesterday) penalties += 4 * (share["Back"] ?: 0.0) to "is heavy on back after climbing yesterday"

        val injured = data.view(Tabs.INJURIES).filter { it.str("status").equals("active", true) }
            .flatMap { row -> INJURY_REGIONS.filterKeys { row.str("issue").contains(it, true) }.values }.toSet()
        val hurt = injured.sumOf { share[it] ?: 0.0 }
        if (hurt > 0.05) penalties += 3 * hurt to "loads an area on Injury Watch"

        val total = penalties.sumOf { it.first }
        val why = penalties.maxByOrNull { it.first }?.takeIf { it.first >= 1.0 }?.second
        return Pick(w, base, base - total, i, last, why)
    }

    /** Fraction of a workout's sets whose muscles include any of [muscles] (lowercase). */
    private fun muscleShare(data: TrainingData, w: String, day: LocalDate, muscles: Set<String>): Double {
        val rows = workoutRows(data.program, w, day)
        val total = rows.sumOf { it.sets }.coerceAtLeast(1)
        val hit = rows.filter { r -> Muscles.parts(data.exercise(r.exercise)?.muscleGroup ?: "").any { it.lowercase() in muscles } }.sumOf { it.sets }
        return hit.toDouble() / total
    }

    /** Fraction of a workout's sets in each region (first muscle a full set, the rest half). */
    private fun regionShare(data: TrainingData, w: String, day: LocalDate): Map<String, Double> {
        val counts = mutableMapOf<String, Double>()
        for (row in workoutRows(data.program, w, day)) {
            val parts = Muscles.parts(data.exercise(row.exercise)?.muscleGroup ?: continue)
            val seen = mutableSetOf<String>()
            parts.forEachIndexed { k, m ->
                val r = Muscles.region(m) ?: return@forEachIndexed
                if (seen.add(r)) counts[r] = (counts[r] ?: 0.0) + row.sets * (if (k == 0) 1.0 else 0.5)
            }
        }
        val total = counts.values.sum().coerceAtLeast(1e-9)
        return counts.mapValues { it.value / total }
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
