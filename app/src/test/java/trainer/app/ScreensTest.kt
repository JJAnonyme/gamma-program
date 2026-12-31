package trainer.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import androidx.compose.foundation.background
import org.junit.Test
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.filled.Home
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
    val paparazzi = Paparazzi(deviceConfig = PIXEL_10, theme = "android:Theme.Material.NoActionBar")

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
            Tabs.EXERCISES to g(listOf("name", "load_type", "default_rest_sec", "increment_lb", "cues", "muscle_group", "equipment"), listOf("DB RDL", "weight", 120, 5, "Hinge from the hips, flat back.", "Hamstrings, Glutes / Lower back, Adductors", "Dumbbells"), listOf("Calf raise (1-leg)", "weight", 60, 5, "Drive through the big toe.", "Calves", "Dumbbell"), listOf("Close-grip bench", "weight", 120, 5, "", "Chest / Triceps", "Barbell, bench"), listOf("Bulgarian split squat", "weight", 90, 5, "", "Quads / Glutes", "Dumbbells")),
            Tabs.SESSIONS to g(listOf("session_id", "date", "workout", "status"), listOf("2026-12-09-1", "2026-12-09", "B", "done"), listOf("2026-12-16-1", "2026-12-16", "A", "done")),
            Tabs.LOG to g(
                listOf("session_id", "date", "exercise", "set", "weight_lb", "reps"),
                listOf("2026-12-09-1", "2026-12-09", "DB RDL", 1, 35, 12), listOf("2026-12-09-1", "2026-12-09", "DB RDL", 2, 35, 12), listOf("2026-12-09-1", "2026-12-09", "DB RDL", 3, 35, 12),
                listOf("2026-12-09-1", "2026-12-09", "Bulgarian split squat", 1, 50, 8), listOf("2026-12-09-1", "2026-12-09", "Bulgarian split squat", 2, 50, 8),
            ),
            Tabs.GYMS to g(listOf("gym", "type"), listOf("Home gym", "gym"), listOf("Boulder spot", "climbing"), listOf("Big wall", "both")),
        ),
    )

    @Test
    fun todayOnPixel10() {
        val repo = Repository(paparazzi.context)
        val real = data.withOp(Op(900, Tabs.GYMS, Op.UPSERT, mapOf("gym" to "Allez Up Mile End", "type" to "both")))
            .withOp(Op(901, Tabs.GYMS, Op.UPSERT, mapOf("gym" to "Allez Up Pointe-Saint-Charles", "type" to "both")))
        paparazzi.snapshot { Themed { InApp("today") { TodayScreen(repo, AppState(data = real, settings = Settings("x", "y", "Home gym")), onOpenWorkout = {}) } } }
    }

    @Test
    fun today() {
        val repo = Repository(paparazzi.context)
        paparazzi.snapshot { Themed { TodayScreen(repo, AppState(data = data, settings = Settings("x", "y", "Home gym")), onOpenWorkout = {}) } }
    }

    @Test
    fun historyDuringWorkout() {
        val active = ActiveSession.start(data, "B", LocalDate.parse("2026-12-18"), "Home gym", "18:02", nowMs = System.currentTimeMillis() - 23 * 60_000L - 41_000L)
        paparazzi.snapshot {
            Themed {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    HistoryScreen(null, AppState(data = data, active = active), today = LocalDate.parse("2026-12-17"))
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 80.dp)) {
                        trainer.app.ui.MiniWorkoutBar(active) {}
                    }
                }
            }
        }
    }

    @Test
    fun workout() {
        val repo = Repository(paparazzi.context)
        val active = ActiveSession.start(data, "B", LocalDate.parse("2026-12-18"), "Home gym", "18:02", nowMs = System.currentTimeMillis() - 23 * 60_000L - 41_000L)
        val withSets = data.withOp(Op(1, Tabs.LOG, Op.UPSERT, SetLog(active.sessionId, active.date, "DB RDL", 1, 40.0, 7).toRow()))
            .withOp(Op(2, Tabs.LOG, Op.UPSERT, SetLog(active.sessionId, active.date, "DB RDL", 2, 40.0, 6).toRow()))
        RestTimer.start(paparazzi.context, 0, "") // no-op; bar hidden
        paparazzi.snapshot { Themed { WorkoutScreen(repo, AppState(data = withSets, active = active), onLeave = {}) } }
    }

    @Test
    fun history() {
        val d = data.withOp(Op(9, Tabs.ACTIVITIES, Op.UPSERT, trainer.core.Activity("a1", LocalDate.parse("2026-12-10"), "ultimate", 90, "hard", "League game", "manual").toRow()))
        paparazzi.snapshot { Themed { HistoryScreen(null, AppState(data = d), today = LocalDate.parse("2026-12-17")) } }
    }

    @Test
    fun picker() {
        val starter = TrainingData(trainer.core.Starter.grids("2027-01-04").mapValues { (_, g) -> tableToRows(g) })
        paparazzi.snapshot { Themed { trainer.app.ui.ExercisePicker(starter, "Add exercise", {}, {}) } }
    }

    @Test
    fun editWorkout() {
        val sess = trainer.core.Session("2026-12-29-1", LocalDate.parse("2026-12-29"), "B", "done", gym = "Home gym", durationMin = 20)
        paparazzi.snapshot { Themed { trainer.app.ui.EditEntryDialog(trainer.app.ui.Entry.S(sess), data, LocalDate.parse("2026-12-30"), {}) { _, _, _, _, _, _ -> } } }
    }

    @Test
    fun welcome() {
        val repo = Repository(paparazzi.context)
        paparazzi.snapshot { Themed { TodayScreen(repo, AppState(), onOpenWorkout = {}) } }
    }

    @Test
    fun settingsSignedOut() {
        paparazzi.snapshot { Themed { SettingsScreen(null, AppState(data = data)) } }
    }

    @Test
    fun settingsGoogle() {
        paparazzi.snapshot { Themed { SettingsScreen(null, AppState(data = data, settings = Settings(googleAccount = "alex@gmail.com", sheetId = "abc"))) } }
    }

    @Test
    fun settings() {
        paparazzi.snapshot {
            Themed {
                SettingsScreen(null, AppState(data = data, settings = Settings("https://script.google.com/macros/s/abc/exec", "y", "Home gym"), updateCheck = "You have the newest version."))
            }
        }
    }

    @Test
    fun plates() {
        paparazzi.snapshot {
            Themed {
                SetEditor("Close-grip bench · Set 1", 135.0, 6, false, 5.0, true, "reps", {}, { _, _ -> }, barbell = true)
            }
        }
    }

    @Test
    fun celebration() {
        paparazzi.snapshot {
            Themed {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(trainer.app.ui.Ink.Black)) {
                    trainer.app.ui.Celebration(trigger = 42L, frozenAt = 0.38f)
                }
            }
        }
    }

    @Test
    fun keypad() {
        paparazzi.snapshot {
            Themed {
                SetEditor("DB RDL · set 3", 40.0, 6, false, 5.0, true, "reps", {}, { _, _ -> })
            }
        }
    }
}

/** The Progression tab is long; render it on a tall screen so the preview shows all of it. */
class ProgressionPreviewTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = PIXEL_10, theme = "android:Theme.Material.NoActionBar")

    private val data = TrainingData(
        mapOf(
            Tabs.SCHEDULE to tableToRows(listOf(listOf("day", "activity", "workout", "optional"), listOf("Tue", "lift", "A", "no"), listOf("Fri", "lift", "B", "no"), listOf("Sun", "lift", "C", "no"))),
            Tabs.EXERCISES to tableToRows(
                listOf(listOf("name", "muscle_group")) + listOf(
                    "Bench" to "Chest / Triceps", "Row" to "Mid back / Lats", "RDL" to "Hamstrings / Glutes", "Squat" to "Quads / Glutes",
                    "Raise" to "Side delts", "Curl" to "Biceps", "Calf" to "Calves", "Plank" to "Core", "Fly" to "Rear delts / Upper back",
                ).map { listOf(it.first, it.second) },
            ),
        ),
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
                for (s in 1..9) d = d.withOp(Op(id++, Tabs.LOG, Op.UPSERT, SetLog(sid, date, listOf("Bench", "Row", "RDL", "Squat", "Raise", "Curl", "Calf", "Plank", "Fly")[s - 1], 1, 40.0 + w * 2 + s * 5, 8).toRow()))
            }
            val thu = start.plusWeeks(w.toLong()).plusDays(3)
            if (!thu.isAfter(LocalDate.parse("2026-12-17"))) d = d.withOp(Op(id++, Tabs.ACTIVITIES, Op.UPSERT, trainer.core.Activity("u$w", thu, "ultimate", 90).toRow()))
            for ((k, off) in listOf(0 to 1, 1 to 4, 2 to 6)) {
                if ((w + k) % 4 == 3) continue
                val day = start.plusWeeks(w.toLong()).plusDays(off.toLong())
                if (day.isAfter(LocalDate.parse("2026-12-17"))) continue
                d = d.withOp(Op(id++, Tabs.ACTIVITIES, Op.UPSERT, trainer.core.Activity("c$w$k", day, "climbing", null, gym = listOf("Boulder spot", "Big wall", "Crux")[(w + k) % 3]).toRow()))
            }
        }
        listOf("2026-07-02" to 150.0, "2026-08-10" to 148.5, "2026-09-01" to 147.0, "2026-10-19" to 149.0, "2026-11-05" to 146.2, "2026-11-19" to 145.6, "2026-12-14" to 144.8)
            .forEach { (dt, w) -> d = d.withOp(Op(id++, Tabs.BODY_WEIGHT, Op.UPSERT, trainer.core.BodyWeight(LocalDate.parse(dt), w).toRow())) }
        paparazzi.snapshot("top") { Themed { ProgressionScreen(AppState(data = d), today = LocalDate.parse("2026-12-17")) } }
        for (sec in listOf("volume", "muscles", "climbing", "weight")) paparazzi.snapshot("pixel10_$sec") {
            Themed { InApp("progress") { ProgressionScreen(AppState(data = d), today = LocalDate.parse("2026-12-17"), initialSection = sec) } }
        }

    }
}

/** Theme plus a do-nothing photo picker registry, which previews don't have. */
@androidx.compose.runtime.Composable
fun Themed(content: @androidx.compose.runtime.Composable () -> Unit) {
    val owner = object : androidx.activity.result.ActivityResultRegistryOwner {
        override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
                input: I,
                options: androidx.core.app.ActivityOptionsCompat?,
            ) {}
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) {
        TrainingTheme(content)
    }
}

/** Google Pixel 10: 1080 x 2424 px at 420 dpi, i.e. 411 x 923 dp. */
val PIXEL_10 = DeviceConfig.PIXEL_6.copy(screenHeight = 2424, screenWidth = 1080)

/** A screen as it really appears: status bar on top, the app's tab bar and the gesture bar below. */
@androidx.compose.runtime.Composable
fun InApp(tab: String, content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(trainer.app.ui.Ink.Black)) {
        androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(44.dp))
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { content() }
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth().height(1.dp).background(trainer.app.ui.Ink.Line))
        androidx.compose.material3.NavigationBar(containerColor = trainer.app.ui.Ink.Black, tonalElevation = 0.dp) {
            val colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                selectedIconColor = trainer.app.ui.Ink.Text, selectedTextColor = trainer.app.ui.Ink.Text,
                unselectedIconColor = trainer.app.ui.Ink.TextDim, unselectedTextColor = trainer.app.ui.Ink.TextDim, indicatorColor = trainer.app.ui.Ink.SurfaceHi,
            )
            listOf("today" to "Today", "history" to "History", "progress" to "Progression", "settings" to "Settings").forEach { (k, l) ->
                NavigationBarItem(selected = k == tab, onClick = {}, icon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Default.Home, null) }, label = { androidx.compose.material3.Text(l) }, colors = colors)
            }
        }
    }
}
