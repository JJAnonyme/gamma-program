package trainer.core

import java.time.LocalDate
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ------------------------------------------------------------------ muscles

/**
 * Sets per body region, from the Exercises tab's muscle_group ("Hamstrings / Glutes").
 * The first muscle listed counts a full set, the others half a set (Hevy counts the same way).
 */
object Muscles {
    val REGIONS = listOf("Chest", "Back", "Shoulders", "Arms", "Legs", "Core")

    private val map = mapOf(
        "chest" to "Chest",
        "lats" to "Back", "mid back" to "Back", "upper back" to "Back", "upper traps" to "Back", "lower traps" to "Back", "back" to "Back",
        "lower back" to "Back", "rear delts" to "Shoulders", "side delts" to "Shoulders", "front delts" to "Shoulders", "rotator cuff" to "Shoulders",
        "serratus" to "Shoulders", "shoulders" to "Shoulders",
        "triceps" to "Arms", "biceps" to "Arms", "forearms" to "Arms",
        "quads" to "Legs", "hamstrings" to "Legs", "glutes" to "Legs", "calves" to "Legs", "shins" to "Legs",
        "adductors" to "Legs", "legs" to "Legs",
        "core" to "Core", "hip flexors" to "Core", "abs" to "Core", "obliques" to "Core",
    )

    fun parts(muscleGroup: String): List<String> = weighted(muscleGroup).map { it.first }

    /**
     * muscle_group is "Primary, Primary / Secondary, Secondary": muscles before the "/" are the main
     * targets (a full set each), after it the helpers (half a set). "Plyometric" is a tag, not a muscle.
     */
    fun weighted(muscleGroup: String): List<Pair<String, Double>> {
        val halves = muscleGroup.split("/", limit = 2)
        fun list(s: String?) = s.orEmpty().split(",", "/").map { it.trim() }.filter { it.isNotEmpty() && !it.equals("plyometric", true) }
        return list(halves.getOrNull(0)).map { it to 1.0 } + list(halves.getOrNull(1)).map { it to 0.5 }
    }

    /** Muscle-group headings for browsing exercises, in display order. */
    val CATEGORIES = listOf("Chest", "Back", "Shoulders", "Arms", "Legs", "Hamstrings", "Calves", "Core", "Other")

    /** The heading an exercise goes under: from its first main muscle. */
    fun category(muscleGroup: String): String {
        val m = primary(muscleGroup).firstOrNull()?.lowercase() ?: return "Other"
        return when {
            m == "hamstrings" -> "Hamstrings"
            m == "calves" || m == "shins" -> "Calves"
            m in setOf("quads", "glutes", "adductors", "legs") -> "Legs"
            else -> when (region(m)) {
                "Chest" -> "Chest"; "Back" -> "Back"; "Shoulders" -> "Shoulders"; "Arms" -> "Arms"; "Core" -> "Core"
                else -> "Other"
            }
        }
    }

    fun primary(muscleGroup: String) = weighted(muscleGroup).filter { it.second == 1.0 }.map { it.first }
    fun secondary(muscleGroup: String) = weighted(muscleGroup).filter { it.second < 1.0 }.map { it.first }

    fun region(muscle: String): String? = map[muscle.lowercase()]

    data class Breakdown(val regions: Map<String, Double>, val muscles: Map<String, Double>)

    fun breakdown(logs: List<SetLog>, exercises: List<Exercise>, from: LocalDate, to: LocalDate): Breakdown {
        val byName = exercises.associateBy { it.name.lowercase() }
        val regions = linkedMapOf<String, Double>().apply { REGIONS.forEach { put(it, 0.0) } }
        val muscles = linkedMapOf<String, Double>()
        for (s in logs) {
            if (s.date < from || s.date > to || s.reps == null) continue
            val parts = weighted(byName[s.exercise.lowercase()]?.muscleGroup ?: continue)
            val seenRegions = mutableSetOf<String>()
            parts.forEach { (m, w) ->
                muscles[m] = (muscles[m] ?: 0.0) + w
                val r = region(m) ?: return@forEach
                // A set counts once per region, at its strongest weight.
                if (seenRegions.add(r)) regions[r] = regions.getValue(r) + w
            }
        }
        return Breakdown(regions, muscles.entries.sortedByDescending { it.value }.associate { it.key to it.value })
    }
}

// ------------------------------------------------------------------ personal records

enum class PrKind(val label: String) { WEIGHT("Heaviest"), E1RM("Best 1RM"), REPS("Most reps") }

/**
 * A set is a record when it beats every earlier set of the same exercise. Earlier means earlier
 * sessions plus earlier sets of the same session. The first time you do an exercise sets no record,
 * so the badges mean something.
 */
object Records {
    fun of(set: SetLog, all: List<SetLog>): List<PrKind> {
        val before = all.filter {
            it.exercise.equals(set.exercise, true) && it.reps != null &&
                (it.date < set.date || (it.date == set.date && it.sessionId < set.sessionId) || (it.sessionId == set.sessionId && it.set < set.set))
        }
        if (before.isEmpty() || set.reps == null) return emptyList()
        val w = set.weightLb
        if (w == null || w <= 0.0) {
            // Bodyweight: only reps can improve.
            val best = before.filter { (it.weightLb ?: 0.0) <= 0.0 }.maxOfOrNull { it.reps ?: 0 } ?: return emptyList()
            return if (set.reps > best) listOf(PrKind.REPS) else emptyList()
        }
        val loaded = before.filter { (it.weightLb ?: 0.0) > 0.0 }
        if (loaded.isEmpty()) return emptyList()
        val out = mutableListOf<PrKind>()
        if (w > loaded.maxOf { it.weightLb!! }) out += PrKind.WEIGHT
        if (Planner.e1rm(w, set.reps) > loaded.maxOf { Planner.e1rm(it.weightLb!!, it.reps!!) } + 0.01) out += PrKind.E1RM
        return out
    }
}

// ------------------------------------------------------------------ plates

object Plates {
    val DEFAULT = listOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5)

    /** Plates for ONE side of the bar, heaviest first, and the leftover that can't be made. */
    fun perSide(total: Double, bar: Double = 45.0, plates: List<Double> = DEFAULT): Pair<List<Double>, Double> {
        var left = (total - bar) / 2
        if (left <= 0) return emptyList<Double>() to 0.0
        val out = mutableListOf<Double>()
        for (p in plates.sortedDescending()) {
            while (left >= p - 1e-9) {
                out += p
                left -= p
            }
        }
        return out to (if (left < 1e-6) 0.0 else left * 2)
    }

    fun isBarbell(e: Exercise?) = e != null && e.equipment.contains("barbell", true)
}

// ------------------------------------------------------------------ climbing

data class ClimbDay(val date: LocalDate, val gym: String)

object Climbing {
    /** One entry per day climbed: climbing activities, plus workouts marked "climbed before/after". */
    fun days(activities: List<Activity>, sessions: List<Session>): List<ClimbDay> {
        val fromActs = activities.filter { it.sport == "climbing" }.map { ClimbDay(it.date, it.gym) }
        val fromSessions = sessions.filter { it.climbing == "before" || it.climbing == "after" }.map { ClimbDay(it.date, it.gym) }
        return (fromActs + fromSessions).groupBy { it.date }
            .map { (d, l) -> ClimbDay(d, l.firstOrNull { it.gym.isNotBlank() }?.gym ?: "") }
            .sortedBy { it.date }
    }

    /** Climbing days per week for the last [weeks] weeks, oldest first. */
    fun perWeek(days: List<ClimbDay>, today: LocalDate, weeks: Int = 12): List<Pair<LocalDate, Int>> {
        val current = Planner.weekStart(today)
        val counts = days.groupingBy { Planner.weekStart(it.date) }.eachCount()
        return (weeks - 1 downTo 0).map { back -> current.minusWeeks(back.toLong()).let { it to (counts[it] ?: 0) } }
    }

    fun byGym(days: List<ClimbDay>): List<Pair<String, Int>> =
        days.groupingBy { it.gym.ifBlank { "Unknown gym" } }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
}

// ------------------------------------------------------------------ location

object Geo {
    const val DEFAULT_RADIUS_M = 250

    fun distanceM(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    /** The closest gym you're inside of (within its radius), optionally only gyms matching [filter]. */
    fun nearest(gyms: List<Gym>, lat: Double, lng: Double, filter: (Gym) -> Boolean = { true }): Gym? =
        gyms.filter { it.lat != null && it.lng != null && filter(it) }
            .map { it to distanceM(lat, lng, it.lat!!, it.lng!!) }
            .filter { (g, d) -> d <= (g.radiusM ?: DEFAULT_RADIUS_M) }
            .minByOrNull { it.second }?.first
}
