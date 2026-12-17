package trainer.app

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test
import trainer.app.ui.SetEditor
import trainer.app.ui.TodayScreen
import trainer.app.ui.SettingsScreen
import trainer.app.ui.HistoryScreen
import trainer.app.ui.ProgressionScreen
import trainer.app.ui.TrainingTheme
import trainer.app.ui.WorkoutScreen
import trainer.core.ActiveSession
import trainer.core.Op
import trainer.core.SetLog
import trainer.core.Tabs
import trainer.core.TrainingData
import trainer.core.tableToRows
import java.time.LocalDate

/** Renders screens to PNG (no device needed) to check the look. Run: ./gradlew :app:recordPaparazziRelease */
class ScreensTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, theme = "android:Theme.Material.NoActionBar")

    private fun g(vararg rows: List<Any>) = tableToRows(rows.map { r -> r.map { it.toString() } })

    private val data = TrainingData(
        mapOf(
            Tabs.SCHEDULE to g(listOf("day", "activity", "workout", "optional"), listOf("Tue", "climb", "", "no"), listOf("Tue", "lift", "A", "no"), listOf("Thu", "ultimate", "", "no"), listOf("Fri", "lift", "B", "no"), listOf("Sun", "lift", "C", "no")),
            Tabs.PROGRAM to g(
                listOf("workout", "order", "exercise", "sets", "rep_min", "rep_max", "rest_sec", "type", "notes"),
                listOf("B", 3, "DB RDL", 3, 6, 8, "", "main", "Start light."),
                listOf("B", 4, "Calf raise (1-leg)", 3, 6, 10, 90, "main", "Heavy."),
                listOf("B", 5, "Bulgarian split squat", 3, 8, 12, "", "main", "Reps per leg. Explosive up."),
                listOf("A", 1, "Close-grip bench", 3, 6, 10, "", "main", ""),
                listOf("C", 1, "Goblet squat", 3, 6, 10, "", "main", ""),
                listOf("*", 0, "Wall slide", 1, 10, 10, "", "warmup", ""),
            ),
            Tabs.EXERCISES to g(listOf("name", "load_type", "default_rest_sec", "increment_lb", "cues"), listOf("DB RDL", "weight", 120, 5, "Hinge from the hips, flat back."), listOf("Calf raise (1-leg)", "weight", 60, 5, "Drive through the big toe.")),
            Tabs.SESSIONS to g(listOf("session_id", "date", "workout", "status"), listOf("2026-12-09-1", "2026-12-09", "B", "done"), listOf("2026-12-16-1", "2026-12-16", "A", "done")),
            Tabs.LOG to g(
                listOf("session_id", "date", "exercise", "set", "weight_lb", "reps"),
                listOf("2026-12-09-1", "2026-12-09", "DB RDL", 1, 35, 12), listOf("2026-12-09-1", "2026-12-09", "DB RDL", 2, 35, 12), listOf("2026-12-09-1", "2026-12-09", "DB RDL", 3, 35, 12),
                listOf("2026-12-09-1", "2026-12-09", "Bulgarian split squat", 1, 50, 8), listOf("2026-12-09-1", "2026-12-09", "Bulgarian split squat", 2, 50, 8),
            ),
            Tabs.GYMS to g(listOf("gym", "type"), listOf("Home gym", "commercial"), listOf("Boulder spot", "climbing")),
        ),
    )

    @Test
    fun today() {
        val repo = Repository(paparazzi.context)
        paparazzi.snapshot { TrainingTheme { TodayScreen(repo, AppState(data = data, settings = Settings("x", "y", "Home gym")), onOpenWorkout = {}) } }
    }

    @Test
    fun workout() {
        val repo = Repository(paparazzi.context)
        val active = ActiveSession.start(data, "B", LocalDate.parse("2026-12-18"), "Home gym", "18:02")
        val withSets = data.withOp(Op(1, Tabs.LOG, Op.UPSERT, SetLog(active.sessionId, active.date, "DB RDL", 1, 40.0, 7).toRow()))
            .withOp(Op(2, Tabs.LOG, Op.UPSERT, SetLog(active.sessionId, active.date, "DB RDL", 2, 40.0, 6).toRow()))
        RestTimer.start(paparazzi.context, 0, "") // no-op; bar hidden
        paparazzi.snapshot { TrainingTheme { WorkoutScreen(repo, AppState(data = withSets, active = active), onLeave = {}) } }
    }

    @Test
    fun history() {
        val d = data.withOp(Op(9, Tabs.ACTIVITIES, Op.UPSERT, trainer.core.Activity("a1", LocalDate.parse("2026-12-10"), "ultimate", 90, "hard", "League game", "manual").toRow()))
        paparazzi.snapshot { TrainingTheme { HistoryScreen(null, AppState(data = d)) } }
    }

    @Test
    fun settings() {
        paparazzi.snapshot {
            TrainingTheme {
                SettingsScreen(null, AppState(data = data, settings = Settings("https://script.google.com/macros/s/abc/exec", "y", "Home gym"), updateCheck = "You have the newest version."))
            }
        }
    }

    @Test
    fun keypad() {
        paparazzi.snapshot {
            TrainingTheme {
                SetEditor("DB RDL · set 3", 40.0, 6, false, 5.0, true, "reps", {}, { _, _ -> })
            }
        }
    }
}

/** The Progression tab is long; render it on a tall screen so the preview shows all of it. */
class ProgressionPreviewTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 3600), theme = "android:Theme.Material.NoActionBar")

    private val data = TrainingData(
        mapOf(Tabs.SCHEDULE to tableToRows(listOf(listOf("day", "activity", "workout", "optional"), listOf("Tue", "lift", "A", "no"), listOf("Fri", "lift", "B", "no"), listOf("Sun", "lift", "C", "no")))),
    )

    @Test
    fun progression() {
        // Twelve weeks of A/B/C with slowly rising loads, plus ultimate on Thursdays.
        var d = data
        var id = 100L
        val start = LocalDate.parse("2026-09-28")
        for (w in 0 until 12) {
            if (w == 5) continue
            listOf(1 to "A", 4 to "B", 6 to "C").forEachIndexed { k, (off, name) ->
                if (w % 3 == 2 && k == 2) return@forEachIndexed
                val date = start.plusWeeks(w.toLong()).plusDays(off.toLong())
                if (date.isAfter(LocalDate.parse("2026-12-17"))) return@forEachIndexed
                val sid = "$date-1"
                d = d.withOp(Op(id++, Tabs.SESSIONS, Op.UPSERT, trainer.core.Session(sid, date, name, "done").toRow()))
                for (s in 1..9) d = d.withOp(Op(id++, Tabs.LOG, Op.UPSERT, SetLog(sid, date, "Ex$s", 1, 40.0 + w * 2 + s * 5, 8).toRow()))
            }
            val thu = start.plusWeeks(w.toLong()).plusDays(3)
            if (!thu.isAfter(LocalDate.parse("2026-12-17"))) d = d.withOp(Op(id++, Tabs.ACTIVITIES, Op.UPSERT, trainer.core.Activity("u$w", thu, "ultimate", 90).toRow()))
        }
        paparazzi.snapshot { TrainingTheme { ProgressionScreen(AppState(data = d), today = LocalDate.parse("2026-12-17")) } }
    }
}
