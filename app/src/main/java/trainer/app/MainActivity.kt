package trainer.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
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
        enableEdgeToEdge()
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
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(selected = tab == "today", onClick = { tab = "today" }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Today") })
                                NavigationBarItem(selected = tab == "history", onClick = { tab = "history" }, icon = { Icon(Icons.Default.DateRange, null) }, label = { Text("History") })
                                NavigationBarItem(selected = tab == "settings", onClick = { tab = "settings" }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") })
                            }
                        },
                    ) { pad ->
                        Box(Modifier.fillMaxSize().padding(pad)) {
                            when (tab) {
                                "history" -> HistoryScreen(state)
                                "settings" -> SettingsScreen(repo, state)
                                else -> TodayScreen(repo, state, onOpenWorkout = { inWorkout = true })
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
    }
}
