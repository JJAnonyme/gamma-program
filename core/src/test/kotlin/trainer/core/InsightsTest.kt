package trainer.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InsightsTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun set(sid: String, date: String, ex: String, n: Int, lb: Double?, reps: Int) = SetLog(sid, d(date), ex, n, lb, reps)

    @Test fun musclesCountPrimaryFullSecondaryHalf() {
        val ex = listOf(Exercise("DB RDL", muscleGroup = "Hamstrings / Glutes"), Exercise("Close-grip bench", muscleGroup = "Chest / Triceps"))
        val logs = listOf(set("a", "2026-12-10", "DB RDL", 1, 40.0, 8), set("a", "2026-12-10", "Close-grip bench", 1, 95.0, 6), set("old", "2026-10-01", "DB RDL", 1, 40.0, 8))
        val b = Muscles.breakdown(logs, ex, d("2026-12-01"), d("2026-12-17"))
        assertEquals(1.0, b.regions["Legs"]) // hamstrings + glutes are both legs: counted once
        assertEquals(1.0, b.regions["Chest"])
        assertEquals(0.5, b.regions["Arms"])
        assertEquals(0.5, b.muscles["Glutes"])
    }

    @Test fun recordsNeedHistoryAndMustBeatIt() {
        val logs = listOf(
            set("a", "2026-12-01", "Bench", 1, 100.0, 5),
            set("b", "2026-12-08", "Bench", 1, 105.0, 3),
            set("b", "2026-12-08", "Bench", 2, 100.0, 8),
        )
        assertEquals(emptyList(), Records.of(logs[0], logs)) // first time ever
        assertEquals(listOf(PrKind.WEIGHT), Records.of(logs[1], logs)) // 105x3 e1rm 115.5 < 100x5? 116.7: weight only
        assertEquals(listOf(PrKind.E1RM), Records.of(logs[2], logs))
        val bw = listOf(set("a", "2026-12-01", "Dip", 1, null, 8), set("b", "2026-12-08", "Dip", 1, null, 10))
        assertEquals(listOf(PrKind.REPS), Records.of(bw[1], bw))
    }

    @Test fun platesPerSide() {
        assertEquals(listOf(45.0, 35.0, 2.5) to 0.0, Plates.perSide(210.0))
        assertEquals(emptyList<Double>() to 0.0, Plates.perSide(45.0))
        assertEquals(listOf(2.5) to 1.0, Plates.perSide(51.0))
    }

    @Test fun climbDaysMergeSourcesAndCountGyms() {
        val acts = listOf(Activity("1", d("2026-12-01"), "climbing", null, gym = "Boulder spot"), Activity("2", d("2026-12-03"), "ultimate", 90))
        val sessions = listOf(Session("s", d("2026-12-01"), "A", "done", climbing = "after"), Session("t", d("2026-12-05"), "B", "done", gym = "Big wall", climbing = "before"))
        val days = Climbing.days(acts, sessions)
        assertEquals(listOf(d("2026-12-01"), d("2026-12-05")), days.map { it.date })
        assertEquals(listOf("Boulder spot" to 1, "Big wall" to 1), Climbing.byGym(days))
        assertEquals(2, Climbing.perWeek(days, d("2026-12-06"), 1).single().second)
    }

    @Test fun nearestGymWithinRadius() {
        val gyms = listOf(Gym("A", "climbing", lat = 45.5000, lng = -73.5700), Gym("B", "gym", lat = 45.5010, lng = -73.5700))
        assertEquals("A", Geo.nearest(gyms, 45.5001, -73.5700)?.name)
        assertEquals("B", Geo.nearest(gyms, 45.5001, -73.5700) { it.forLifting }?.name)
        assertNull(Geo.nearest(gyms, 45.6, -73.57))
        assertTrue(Geo.distanceM(45.5, -73.57, 45.501, -73.57) in 100.0..120.0)
    }
}

class ClockTest {
    @Test fun nextUpSkipsLoggedSets() {
        val a = ActiveSession("s", LocalDate.parse("2026-12-18"), "B", "", "18:00", listOf(SessionItem("RDL", 2, 6, 8, null), SessionItem("Calf", 3, 6, 10, null)))
        val logs = listOf(SetLog("s", LocalDate.parse("2026-12-18"), "RDL", 1, 40.0, 7), SetLog("s", LocalDate.parse("2026-12-18"), "RDL", 2, 40.0, 6), SetLog("other", LocalDate.parse("2026-12-18"), "Calf", 1, 40.0, 6))
        assertEquals("Calf" to 1, a.nextUp(logs))
        assertEquals("RDL" to 1, a.nextUp(emptyList()))
    }

    @Test fun pausedTimeIsLeftOut() {
        var a = ActiveSession("s", LocalDate.parse("2026-12-18"), "A", "", "18:00", emptyList(), startedAtMs = 0L + 1_000)
        assertEquals(60_000, a.elapsedMs(61_000))
        a = a.togglePause(61_000)
        assertEquals(60_000, a.elapsedMs(500_000)) // frozen while paused
        a = a.togglePause(121_000) // paused for 60 s
        assertEquals(90_000, a.elapsedMs(151_000))
    }

    @Test
    fun primaryAndSecondaryMuscles() {
        assertEquals(listOf("Hamstrings", "Glutes"), Muscles.primary("Hamstrings, Glutes / Lower back, Adductors"))
        assertEquals(listOf("Lower back", "Adductors"), Muscles.secondary("Hamstrings, Glutes / Lower back, Adductors"))
        assertEquals(listOf("Calves"), Muscles.primary("Calves / Plyometric"))
        assertEquals(emptyList(), Muscles.secondary("Calves / Plyometric"))
        assertEquals(listOf("Triceps"), Muscles.primary("Triceps"))
    }
}
