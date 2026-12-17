package trainer.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import trainer.app.ui.Ink
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import trainer.app.ui.HistoryScreen
import trainer.app.ui.RestBar
import androidx.compose.ui.Alignment
import trainer.app.ui.ProgressionScreen
import trainer.app.ui.SettingsScreen
import trainer.app.ui.TodayScreen
import trainer.app.ui.TrainingTheme
import trainer.app.ui.WorkoutScreen

class TrainingApp : Application() {
    lateinit var repo: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repo = Repository(this)
    }
}

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Black bars with light icons, whatever the system theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )
        val repo = (application as TrainingApp).repo
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            TrainingTheme {
                val state by repo.state.collectAsStateWithLifecycle()
                var tab by rememberSaveable { mutableStateOf("today") }
                var inWorkout by rememberSaveable { mutableStateOf(state.active != null) }

                if (inWorkout && state.active != null) {
                    WorkoutScreen(repo, state, onLeave = { inWorkout = false })
                } else {
                    Scaffold(
                        containerColor = Ink.Black,
                        bottomBar = {
                            Column {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.RedFaint))
                                NavigationBar(containerColor = Ink.Black, tonalElevation = 0.dp) {
                                    val colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Ink.Text, selectedTextColor = Ink.Text,
                                        unselectedIconColor = Ink.TextDim, unselectedTextColor = Ink.TextDim,
                                        indicatorColor = Ink.Black,
                                    )
                                    NavigationBarItem(selected = tab == "today", onClick = { tab = "today" }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Today") }, colors = colors)
                                    NavigationBarItem(selected = tab == "history", onClick = { tab = "history" }, icon = { Icon(Icons.Default.DateRange, null) }, label = { Text("History") }, colors = colors)
                                    NavigationBarItem(selected = tab == "progress", onClick = { tab = "progress" }, icon = { Icon(trainer.app.ui.ChartIcon, null) }, label = { Text("Progression") }, colors = colors)
                                    NavigationBarItem(selected = tab == "settings", onClick = { tab = "settings" }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") }, colors = colors)
                                }
                            }
                        },
                    ) { pad ->
                        Box(Modifier.fillMaxSize().padding(pad)) {
                            when (tab) {
                                "history" -> HistoryScreen(repo, state)
                                "settings" -> SettingsScreen(repo, state)
                                "progress" -> ProgressionScreen(state)
                                else -> TodayScreen(repo, state, onOpenWorkout = { inWorkout = true })
                            }
                            // A rest still running after leaving the workout stays visible and can be skipped.
                            val rest by RestTimer.state.collectAsStateWithLifecycle()
                            rest?.let { r ->
                                RestBar(
                                    r.endsAt, r.totalSec, r.label, Modifier.align(Alignment.BottomCenter), insetForNavBar = false,
                                    onOpen = if (state.active != null) ({ inWorkout = true }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Pick up program changes Claude made in the sheet.
        (application as TrainingApp).repo.requestSync(0)
        // Look for a newer build on GitHub (at most every few hours).
        Updater.check(this)
    }
}
