package trainer.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlannerTest {
    private fun grid(vararg rows: List<Any>): List<List<String>> = rows.map { r -> r.map { it.toString() } }

    private val data = TrainingData(
        tables = mapOf(
            Tabs.SCHEDULE to tableToRows(
                grid(
                    listOf("day", "activity", "workout", "optional", "notes"),
                    listOf("Tue", "climb", "", "no", ""),
                    listOf("Tue", "lift", "A", "no", ""),
                    listOf("Thu", "ultimate", "", "no", ""),
                    listOf("Fri", "lift", "B", "no", ""),
                    listOf("Sun", "lift", "C", "no", ""),
                ),
            ),
            Tabs.PROGRAM to tableToRows(
                grid(
                    listOf("workout", "order", "exercise", "sets", "rep_min", "rep_max", "rest_sec", "type", "active_from", "notes"),
                    listOf("A", 5, "Calf raise (1-leg)", 3, 12, 16, 60, "main", "", ""),
                    listOf("A", 2, "Ring row", 3, 8, 12, "", "main", "", ""),
                    listOf("B", 1, "Pogo hops", 2, 20, 20, "", "plyo", "2027-01-01", ""),
                    listOf("B", 3, "DB RDL", 3, 6, 8, "", "main", "", ""),
                    listOf("B", 4, "Calf raise (1-leg)", 3, 6, 10, 90, "main", "", ""),
                    listOf("*", 0, "Wall slide", 1, 10, 10, "", "warmup", "", ""),
                ),
            ),
            Tabs.EXERCISES to tableToRows(
                grid(
                    listOf("name", "load_type", "default_rest_sec", "increment_lb"),
                    listOf("Calf raise (1-leg)", "weight", 60, 5),
                    listOf("Ring row", "bodyweight", 90, ""),
                    listOf("DB RDL", "weight", 120, 5),
                ),
            ),
            Tabs.SESSIONS to tableToRows(
                grid(
                    listOf("session_id", "date", "workout", "status"),
                    listOf("2026-12-09-1", "2026-12-09", "B", "done"),
                    listOf("2026-12-16-1", "2026-12-16", "A", "done"),
                ),
            ),
            Tabs.LOG to tableToRows(
                grid(
                    listOf("session_id", "date", "exercise", "set", "weight_lb", "reps"),
                    listOf("2026-12-09-1", "2026-12-09", "DB RDL", 1, 35, 12),
                    listOf("2026-12-09-1", "2026-12-09", "DB RDL", 2, 35, 12),
                    listOf("2026-12-09-1", "2026-12-09", "DB RDL", 3, 35, 12),
                    listOf("2026-12-16-1", "2026-12-16", "Calf raise (1-leg)", 1, 35, 15),
                    listOf("2026-12-16-1", "2026-12-16", "Calf raise (1-leg)", 2, 35, 15),
                    listOf("2026-12-16-1", "2026-12-16", "Calf raise (1-leg)", 3, 35, 14),
                    listOf("2026-12-16-1", "2026-12-16", "Ring row", 1, "", 8),
                    listOf("2026-12-16-1", "2026-12-16", "Ring row", 2, "", 8),
                    listOf("2026-12-16-1", "2026-12-16", "Ring row", 3, "", 8),
                ),
            ),
        ),
    )

    private fun day(s: String) = LocalDate.parse(s)

    @Test
    fun nextWorkoutFollowsTheRotationNotTheDay() {
        // Last done was A (Wed 16). B comes next on any day, even a scheduled A or C day.
        for (d in listOf("2026-12-17", "2026-12-20", "2026-12-22")) {
            assertEquals("B", Planner.suggest(day(d), data.schedule, data.sessions).workout, d)
        }
        assertEquals("Next workout · after A on Wed 16", Planner.suggest(day("2026-12-17"), data.schedule, data.sessions).reason)
    }

    @Test
    fun rotationWrapsAround() {
        val sessions = data.sessions + Session("2026-12-18-1", day("2026-12-18"), "B", "done") + Session("2026-12-20-1", day("2026-12-20"), "C", "partial")
        assertEquals("A", Planner.suggest(day("2026-12-21"), data.schedule, sessions).workout)
        assertEquals("Trained today · next time", Planner.suggest(day("2026-12-20"), data.schedule, sessions).reason)
    }

    @Test
    fun firstEverWorkoutIsTheFirstInTheRotation() {
        assertEquals("A", Planner.suggest(day("2026-12-17"), data.schedule, emptyList()).workout)
    }

    @Test
    fun weekShowsDoneSlots() {
        val w = Planner.week(day("2026-12-20"), data.schedule, data.sessions)
        assertEquals(listOf(true, false, false), w.map { it.done })
    }

    @Test
    fun plyosHiddenUntilJanuaryAndWarmupsExcluded() {
        assertEquals(listOf("DB RDL", "Calf raise (1-leg)"), Planner.workoutRows(data.program, "B", day("2026-12-18")).map { it.exercise })
        assertEquals("Pogo hops", Planner.workoutRows(data.program, "B", day("2027-01-02")).first().exercise)
        assertEquals(listOf("Wall slide"), Planner.warmups(data.program, day("2026-12-18")).map { it.exercise })
    }

    @Test
    fun progressionAddsWeightWhenTopOfRangeHitEverywhere() {
        val s = ActiveSession.start(data, "B", day("2026-12-18"), "", "18:00")
        val rdl = s.items.first { it.exercise == "DB RDL" }
        val p = Planner.prefill(data.exercise("DB RDL"), rdl, data.logs)
        assertTrue(p.progressed)
        assertEquals(SetPlan(40.0, 6), p.sets[0])
        assertEquals("35×12, 35×12, 35×12", p.lastTime)

        // B calf raise (6-10) after A's 35×15/15/14 -> heavier.
        val calfB = s.items.first { it.exercise == "Calf raise (1-leg)" }
        assertEquals(SetPlan(40.0, 6), Planner.prefill(data.exercise(calfB.exercise), calfB, data.logs).sets[2])
    }

    @Test
    fun noProgressionRepeatsLastTimeSetBySet() {
        val a = ActiveSession.start(data, "A", day("2026-12-22"), "", "18:00")
        val calfA = a.items.first { it.exercise == "Calf raise (1-leg)" } // 12-16, last 15/15/14
        val p = Planner.prefill(data.exercise(calfA.exercise), calfA, data.logs)
        assertFalse(p.progressed)
        assertEquals(listOf(SetPlan(35.0, 15), SetPlan(35.0, 15), SetPlan(35.0, 14)), p.sets)
    }

    @Test
    fun programOrderAndRestFallback() {
        val a = ActiveSession.start(data, "A", day("2026-12-22"), "", "18:00")
        assertEquals(listOf("Ring row", "Calf raise (1-leg)"), a.items.map { it.exercise })
        assertEquals(90, Planner.restSeconds(a.items[0], data.exercise("Ring row")))
        assertEquals(60, Planner.restSeconds(a.items[1], data.exercise("Calf raise (1-leg)")))
        assertEquals("2026-12-22-1", a.sessionId)
    }

    @Test
    fun neverDoneExerciseHasBlankWeight() {
        val item = ActiveSession.itemFor(null, "Shrug")
        val p = Planner.prefill(null, item, data.logs)
        assertEquals(SetPlan(null, 8), p.sets[0])
        assertEquals("", p.lastTime)
    }

    @Test
    fun pendingOpsOverlayTheSheet() {
        val log = SetLog("2026-12-18-1", day("2026-12-18"), "DB RDL", 1, 40.0, 7)
        var d = data.withOp(Op(1, Tabs.LOG, Op.UPSERT, log.toRow()))
        assertEquals(10, d.logs.size)
        d = d.withOp(Op(2, Tabs.LOG, Op.UPSERT, log.copy(reps = 8).toRow()))
        assertEquals(10, d.logs.size)
        assertEquals(8, d.logs.last().reps)
        d = d.withOp(Op(3, Tabs.LOG, Op.DELETE, log.toRow()))
        assertEquals(9, d.logs.size)
    }

    @Test
    fun statusPartialUntilEverySetLogged() {
        val s = ActiveSession.start(data, "A", day("2026-12-16"), "", "18:00").copy(sessionId = "2026-12-16-1")
        assertEquals(SessionStatus.DONE, s.status(data.logs))
        assertEquals(SessionStatus.PARTIAL, s.addItem(ActiveSession.itemFor(null, "Shrug")).status(data.logs))
    }

    @Test
    fun parsesSheetFormats() {
        assertEquals(day("2026-11-09"), parseDate("11/9/2026"))
        assertEquals("2.5", fmtNum(2.5))
        assertEquals("35", fmtNum(35.0))
        assertEquals(java.time.DayOfWeek.TUESDAY, parseDay("Tuesday"))
    }
}
