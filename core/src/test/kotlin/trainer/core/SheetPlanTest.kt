package trainer.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SheetPlanTest {
    private val log = listOf(
        listOf("session_id", "date", "exercise", "set", "weight_lb", "reps"),
        listOf("s1", "2026-12-01", "Squat", "1", "100", "5"),
        listOf("s1", "2026-12-01", "Squat", "2", "100", "5"),
    )

    private fun op(id: Long, kind: String, vararg kv: Pair<String, String>) = Op(id, Tabs.LOG, kind, mapOf(*kv))

    @Test
    fun upsertUpdatesMatchingRowOnlyGivenColumns() {
        val r = SheetPlan.plan(mapOf(Tabs.LOG to log), listOf(op(1, Op.UPSERT, "session_id" to "s1", "exercise" to "Squat", "set" to "2.0", "reps" to "6")))
        assertEquals(setOf(1L), r.applied)
        val cells = r.edits.filterIsInstance<SheetPlan.Edit.SetCell>()
        assertEquals(listOf("session_id", "exercise", "set", "reps"), cells.map { it.header })
        assertTrue(cells.all { it.row == 2 })
    }

    @Test
    fun upsertAppendsNewAndDeleteShiftsLaterRows() {
        val r = SheetPlan.plan(
            mapOf(Tabs.LOG to log),
            listOf(
                op(1, Op.DELETE, "session_id" to "s1", "exercise" to "Squat", "set" to "1"),
                op(2, Op.UPSERT, "session_id" to "s1", "exercise" to "Squat", "set" to "2", "reps" to "7"),
                op(3, Op.UPSERT, "session_id" to "s1", "exercise" to "Squat", "set" to "3", "reps" to "4"),
                op(4, Op.DELETE, "session_id" to "nope", "exercise" to "x", "set" to "1"),
            ),
        )
        assertEquals(setOf(1L, 2L, 3L, 4L), r.applied)
        assertEquals(SheetPlan.Edit.DeleteRow(Tabs.LOG, 1), r.edits[0])
        assertTrue(r.edits.filterIsInstance<SheetPlan.Edit.SetCell>().all { it.row == 1 })
        val append = r.edits.last() as SheetPlan.Edit.AppendRow
        assertEquals(listOf("s1", "", "Squat", "3", "", "4"), append.values)
    }

    @Test
    fun badOpsFail() {
        val r = SheetPlan.plan(mapOf(Tabs.LOG to log), listOf(Op(1, Tabs.PROGRAM, Op.UPSERT, emptyMap()), op(2, Op.UPSERT, "reps" to "3"), Op(3, Tabs.GYMS, Op.UPSERT, mapOf("gym" to "x"))))
        assertEquals(setOf(1L, 2L, 3L), r.failed.keys)
    }

    @Test
    fun cellsRoundTrip() {
        val d = SheetPlan.cellFor("date", "2026-12-30") as SheetPlan.Cell.Num
        assertEquals("2026-12-30", SheetPlan.cellText("date", d.value))
        val t = SheetPlan.cellFor("start_time", "18:05") as SheetPlan.Cell.Num
        assertEquals("18:05", SheetPlan.cellText("start_time", t.value))
        assertEquals(SheetPlan.Cell.Num(40.5), SheetPlan.cellFor("weight_lb", "40.5"))
        assertEquals(SheetPlan.Cell.Text("=1+1"), SheetPlan.cellFor("notes", "=1+1"))
        assertEquals(SheetPlan.Cell.Text("007"), SheetPlan.cellFor("id", "007"))
        assertEquals("45.486894", SheetPlan.cellText("lat", 45.486894))
        assertEquals("40", SheetPlan.cellText("weight_lb", 40.0))
    }
}

class StarterTest {
    @Test
    fun starterSheetIsAUsableProgram() {
        val data = TrainingData(Starter.grids("2027-01-04").mapValues { (_, g) -> tableToRows(g) })
        assertEquals(setOf("A", "B"), data.program.map { it.workout }.toSet())
        assertTrue(data.program.all { data.exercise(it.exercise) != null })
        assertTrue(Planner.suggest(data, java.time.LocalDate.parse("2027-01-04")).workout in setOf("A", "B"))
        assertTrue(Keys.columns.keys.all { it in Starter.headers })
    }

    @Test
    fun libraryMusclesAreKnown() {
        val names = ExerciseLibrary.rows.map { it[0].lowercase() }
        assertEquals(names.size, names.toSet().size)
        for (r in ExerciseLibrary.rows) {
            assertEquals(10, r.size, r[0])
            for (m in Muscles.parts(r[2])) assertTrue(Muscles.region(m) != null, "${r[0]}: $m")
        }
    }

    @Test
    fun everyLibraryExerciseHasACategory() {
        for (r in ExerciseLibrary.rows) assertTrue(Muscles.category(r[2]) != "Other", "${r[0]}: ${r[2]}")
        assertEquals("Hamstrings", Muscles.category("Hamstrings / Glutes"))
        assertEquals("Legs", Muscles.category("Quads, Glutes / Adductors"))
        assertEquals("Back", Muscles.category("Lower back, Glutes / Hamstrings"))
    }
}
