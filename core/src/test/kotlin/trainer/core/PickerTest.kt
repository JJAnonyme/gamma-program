package trainer.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PickerTest {
    private fun grid(vararg rows: List<Any>): List<List<String>> = rows.map { r -> r.map { it.toString() } }
    private fun day(s: String) = LocalDate.parse(s)

    private fun data(
        sessions: List<List<Any>>,
        ultimateThursday: Boolean = true,
        activities: List<List<Any>> = emptyList(),
        injuries: List<List<Any>> = emptyList(),
    ) = TrainingData(
        tables = mapOf(
            Tabs.SCHEDULE to tableToRows(
                grid(
                    listOf("day", "activity", "workout", "optional"),
                    listOf("Tue", "lift", "A", "no"),
                    listOf("Thu", if (ultimateThursday) "ultimate" else "rest", "", "no"),
                    listOf("Fri", "lift", "B", "no"),
                    listOf("Sun", "lift", "C", "no"),
                ),
            ),
            Tabs.PROGRAM to tableToRows(
                grid(
                    listOf("workout", "order", "exercise", "sets", "rep_min", "rep_max"),
                    listOf("A", 1, "Bench", 3, 6, 10), listOf("A", 2, "Row", 3, 8, 12), listOf("A", 3, "Calf raise", 3, 12, 16),
                    listOf("B", 1, "RDL", 3, 6, 8), listOf("B", 2, "Split squat", 3, 8, 12), listOf("B", 3, "Row", 3, 8, 12),
                    listOf("C", 1, "Goblet squat", 3, 8, 12), listOf("C", 2, "Nordic", 3, 4, 8), listOf("C", 3, "Bench", 3, 6, 10),
                ),
            ),
            Tabs.EXERCISES to tableToRows(
                grid(
                    listOf("name", "muscle_group"),
                    listOf("Bench", "Chest / Triceps"), listOf("Row", "Lats / Biceps"), listOf("Calf raise", "Calves"),
                    listOf("RDL", "Hamstrings / Glutes"), listOf("Split squat", "Quads / Glutes"),
                    listOf("Goblet squat", "Quads / Glutes"), listOf("Nordic", "Hamstrings"),
                ),
            ),
            Tabs.SESSIONS to tableToRows(grid(listOf("session_id", "date", "workout", "status"), *sessions.toTypedArray())),
            Tabs.ACTIVITIES to tableToRows(grid(listOf("id", "date", "sport", "source"), *activities.toTypedArray())),
            Tabs.INJURIES to tableToRows(grid(listOf("issue", "status"), *injuries.toTypedArray())),
        ),
    )

    private val history = listOf(
        listOf("s1", "2026-12-12", "C", "partial"),
        listOf("s2", "2026-12-16", "A", "done"),
        listOf("s3", "2026-12-21", "B", "partial"),
    )

    @Test
    fun noLegsTheDayBeforeUltimate() {
        // Wednesday: C is the most overdue, but it's a leg day and Thursday is ultimate.
        val s = Planner.suggest(data(history), day("2026-12-23"))
        assertEquals("A", s.workout)
        assertEquals("C would load your legs before ultimate tomorrow", s.reason)
    }

    @Test
    fun withoutAGameTheMostOverdueWins() {
        val s = Planner.suggest(data(history, ultimateThursday = false), day("2026-12-23"))
        assertEquals("C", s.workout)
        assertEquals("Next workout · C last done Sat 12", s.reason)
    }

    @Test
    fun firstEverWorkoutIsTheFirstInTheRotation() {
        assertEquals("A", Planner.suggest(data(emptyList()), day("2026-12-22")).workout)
    }

    @Test
    fun aMissedWorkoutComesBack() {
        // A on Tue, then C on Fri (B skipped): B is next, not A.
        val s = Planner.suggest(data(listOf(listOf("s1", "2026-12-15", "A", "done"), listOf("s2", "2026-12-18", "C", "done"))), day("2026-12-20"))
        assertEquals("B", s.workout)
    }

    @Test
    fun avoidsMusclesTrainedYesterday() {
        // C yesterday (legs). B is the most overdue, but it is mostly legs too.
        val sessions = listOf(listOf("a", "2026-12-14", "A", "done"), listOf("b", "2026-12-13", "B", "done"), listOf("c", "2026-12-19", "C", "done"))
        val d = data(sessions, ultimateThursday = false).let { base ->
            var x = base
            var id = 1L
            for (ex in listOf("Goblet squat", "Nordic")) for (set in 1..3) x = x.withOp(Op(id++, Tabs.LOG, Op.UPSERT, SetLog("c", day("2026-12-19"), ex, set, 40.0, 8).toRow()))
            x
        }
        val s = Planner.suggest(d, day("2026-12-20"))
        assertEquals("A", s.workout)
        assertTrue(s.reason.startsWith("B hits muscles"), s.reason)
    }

    @Test
    fun ultimateFromStravaYesterdayIsOnlyALightNudge() {
        // B is far more overdue; a game yesterday doesn't stop a leg day.
        val sessions = listOf(listOf("a", "2026-12-18", "A", "done"), listOf("c", "2026-12-17", "C", "done"), listOf("b", "2026-12-08", "B", "done"))
        val s = Planner.suggest(data(sessions, activities = listOf(listOf("x", "2026-12-18", "ultimate", "strava"))), day("2026-12-19"))
        assertEquals("B", s.workout)
    }

    @Test
    fun trainedTodaySuggestsForTomorrow() {
        val s = Planner.suggest(data(history + listOf(listOf("s4", "2026-12-23", "A", "done")), ultimateThursday = false), day("2026-12-23"))
        assertEquals("C", s.workout)
        assertTrue(s.reason.startsWith("Trained today"), s.reason)
    }
}
