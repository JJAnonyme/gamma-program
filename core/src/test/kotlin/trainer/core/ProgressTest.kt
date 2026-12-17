package trainer.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProgressTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun session(id: String, date: String, w: String = "A") = Session(id, d(date), w, SessionStatus.DONE, "", "", "")
    private fun set(id: String, date: String, lb: Double?, reps: Int, n: Int = 1, ex: String = "X") = SetLog(id, d(date), ex, n, lb, reps)

    @Test fun volumeIgnoresBodyweight() {
        val v = Progress.volumeBySession(listOf(set("s", "2026-12-01", 50.0, 10), set("s", "2026-12-01", null, 12, 2)))
        assertEquals(500.0, v["s"])
    }

    @Test fun streakCountsConsecutiveWeeks() {
        val sessions = listOf(session("a", "2026-11-24"), session("b", "2026-12-02"), session("c", "2026-12-09"))
        // Thursday 17 Dec: this week has nothing yet, so the streak runs back from last week.
        assertEquals(3, Progress.weekStreak(sessions, d("2026-12-17")))
        assertEquals(4, Progress.weekStreak(sessions + session("d", "2026-12-15"), d("2026-12-17")))
        assertEquals(0, Progress.weekStreak(listOf(session("a", "2026-11-02")), d("2026-12-17")))
    }

    @Test fun weeklyVolumeHasEmptyWeeks() {
        val sessions = listOf(session("a", "2026-12-01"), session("b", "2026-12-15"))
        val logs = listOf(set("a", "2026-12-01", 100.0, 5), set("b", "2026-12-15", 100.0, 6))
        val w = Progress.weeklyVolume(sessions, logs, d("2026-12-17"), weeks = 3)
        assertEquals(listOf(500.0, 0.0, 600.0), w.map { it.volumeLb })
        assertEquals(d("2026-11-30"), w.first().weekStart)
    }

    @Test fun calendarMarksLiftsAndActivities() {
        val cal = Progress.calendar(
            YearMonth.of(2026, 12),
            listOf(session("a", "2026-12-01"), session("x", "2026-11-30")),
            listOf(Activity("1", d("2026-12-01"), "climbing", null, "", "", ""), Activity("2", d("2026-12-03"), "ultimate", 90, "", "", "")),
        )
        assertEquals(DayMark(true, listOf("climbing")), cal[d("2026-12-01")])
        assertEquals(DayMark(false, listOf("ultimate")), cal[d("2026-12-03")])
        assertEquals(2, cal.size)
    }

    @Test fun trendSkipsEmptySessionsAndOtherWorkouts() {
        val sessions = listOf(session("a", "2026-12-01"), session("b", "2026-12-08", "B"), session("c", "2026-12-15"), session("e", "2026-12-16"))
        val logs = listOf(set("a", "2026-12-01", 100.0, 5), set("b", "2026-12-08", 1.0, 1), set("c", "2026-12-15", 110.0, 5))
        val t = Progress.workoutTrend("A", sessions, logs)
        assertEquals(listOf("a", "c"), t.map { it.sessionId })
        assertEquals(10, Progress.change(t[0].volumeLb, t[1].volumeLb))
        assertNull(Progress.change(0.0, 5.0))
    }
}
