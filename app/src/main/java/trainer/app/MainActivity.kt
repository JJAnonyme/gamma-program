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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
    /** Bumped when the workout notification is tapped, to open the workout screen. */
    private val openWorkout = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(RestTimerService.EXTRA_OPEN_WORKOUT, false)) openWorkout.intValue++
    }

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
                androidx.compose.runtime.LaunchedEffect(openWorkout.intValue) {
                    if (openWorkout.intValue > 0 && state.active != null) inWorkout = true
                }
                // Ongoing notification for as long as a workout is in progress.
                val context = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.runtime.LaunchedEffect(state.active?.sessionId) {
                    WorkoutNotification.sync(context, state.active != null)
                }

                val tabs = listOf("today", "history", "progress", "settings")
                val showWorkout = inWorkout && state.active != null
                Box(Modifier.fillMaxSize().background(Ink.Black)) {
                    // The workout slides up over the tabs and back down when you leave it.
                    AnimatedContent(
                        targetState = showWorkout,
                        transitionSpec = {
                            if (targetState) (slideInVertically(tween(260)) { it / 10 } + fadeIn(tween(200))) togetherWith fadeOut(tween(120))
                            else fadeIn(tween(200)) togetherWith (slideOutVertically(tween(220)) { it / 10 } + fadeOut(tween(160)))
                        },
                        label = "workout",
                    ) { workout ->
                        if (workout) {
                            WorkoutScreen(repo, state, onLeave = { inWorkout = false })
                        } else {
                            Scaffold(
                                containerColor = Ink.Black,
                                bottomBar = {
                                    Column {
                                        // During a workout you can still use the other tabs; this bar brings you back.
                                        val restNow by RestTimer.state.collectAsStateWithLifecycle()
                                        val act = state.active
                                        if (act != null && restNow == null) trainer.app.ui.MiniWorkoutBar(act) { inWorkout = true }
                                        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Line))
                                        NavigationBar(containerColor = Ink.Black, tonalElevation = 0.dp) {
                                            val colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = Ink.Text, selectedTextColor = Ink.Text,
                                                unselectedIconColor = Ink.TextDim, unselectedTextColor = Ink.TextDim,
                                                indicatorColor = Ink.SurfaceHi,
                                            )
                                            val haptic = LocalHapticFeedback.current
                                            fun go(t: String) { if (t != tab) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); tab = t }
                                            NavigationBarItem(selected = tab == "today", onClick = { go("today") }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Today") }, colors = colors)
                                            NavigationBarItem(selected = tab == "history", onClick = { go("history") }, icon = { Icon(Icons.Default.DateRange, null) }, label = { Text("History") }, colors = colors)
                                            NavigationBarItem(selected = tab == "progress", onClick = { go("progress") }, icon = { Icon(trainer.app.ui.ChartIcon, null) }, label = { Text("Progression") }, colors = colors)
                                            NavigationBarItem(selected = tab == "settings", onClick = { go("settings") }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Settings") }, colors = colors)
                                        }
                                    }
                                },
                            ) { pad ->
                                Box(Modifier.fillMaxSize().padding(pad)) {
                                    // Quick fade with a small sideways nudge in the direction you moved.
                                    AnimatedContent(
                                        targetState = tab,
                                        transitionSpec = {
                                            val dir = if (tabs.indexOf(targetState) > tabs.indexOf(initialState)) 1 else -1
                                            (fadeIn(tween(180, delayMillis = 40)) + slideInHorizontally(tween(220)) { dir * it / 14 }) togetherWith
                                                (fadeOut(tween(100)) + slideOutHorizontally(tween(180)) { -dir * it / 20 })
                                        },
                                        label = "tabs",
                                    ) { t ->
                                        when (t) {
                                            "history" -> HistoryScreen(repo, state, photoOf = { repo.photoFile(it) })
                                            "settings" -> SettingsScreen(repo, state)
                                            "progress" -> ProgressionScreen(state, onLogWeight = repo::logWeight, onDeleteWeight = repo::deleteWeight)
                                            else -> TodayScreen(repo, state, onOpenWorkout = { inWorkout = true })
                                        }
                                    }
                                    // A rest still running after leaving the workout stays visible and can be skipped.
                                    val rest by RestTimer.state.collectAsStateWithLifecycle()
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = rest != null,
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                        enter = slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(180)),
                                        exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(140)),
                                    ) {
                                        val r = rest ?: return@AnimatedVisibility
                                        RestBar(
                                            r.endsAt, r.totalSec, r.label, Modifier, insetForNavBar = false,
                                            onOpen = if (state.active != null) ({ inWorkout = true }) else null,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    trainer.app.ui.Celebration(state.celebrate)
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
