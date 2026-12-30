package trainer.app.ui

import trainer.app.climbingOn
import trainer.app.activitiesOn
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import trainer.app.AppState
import trainer.app.Repository
import trainer.app.RestTimer
import trainer.app.Updater
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(repo: Repository?, state: AppState) {
    val context = LocalContext.current
    val preview = LocalInspectionMode.current
    var url by remember(state.settings.scriptUrl) { mutableStateOf(state.settings.scriptUrl) }
    var token by remember(state.settings.token) { mutableStateOf(state.settings.token) }
    var ghToken by remember(state.settings.githubToken) { mutableStateOf(state.settings.githubToken) }
    var unrestricted by remember {
        mutableStateOf(
            preview || runCatching { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(true),
        )
    }
    val version = if (preview) "1.0" else runCatching { Updater.installedVersion(context).second }.getOrDefault("1.0")

    Column(Modifier.fillMaxSize().background(Ink.Black).verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
        LargeTitle("Settings")

        // ---------------------------------------------------------------- account / sheet
        val signIn = rememberGoogleSignIn(repo)
        val signInStatus by (repo?.signIn ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null)).collectAsState()
        var advanced by remember { mutableStateOf(false) }
        val s = state.settings
        if (!s.viaScript) SectionHeader("Google account")
        if (s.viaGoogle) {
            Group {
                GroupRow("Signed in", s.googleAccount, value = "✓")
                GroupRow("Open your sheet", "Gamma Program Data, in your Google Drive", chevron = true, onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://docs.google.com/spreadsheets/d/${s.sheetId}")))
                })
                GroupRow("Sign out", "Your workouts stay in your sheet and on this phone", onClick = { repo?.signOut() })
            }
            if (repo != null) SyncFooter(repo, state)
        } else if (!s.viaScript) {
            Column(Modifier.padding(horizontal = Margin)) {
                PillButton("Sign in with Google", signIn, Modifier.fillMaxWidth(), style = Btn.Primary, height = 52.dp)
            }
            SectionFooter(signInStatus ?: "The app makes its own sheet, “Gamma Program Data”, in your Google Drive. It can only see the files it made.")
        }

        if (s.viaScript || advanced) {
            SectionHeader("Apps Script sheet")
            Column(Modifier.padding(horizontal = Margin)) {
                Field(url, { url = it }, Modifier.fillMaxWidth(), label = "Web app URL", placeholder = "https://script.google.com/macros/s/…/exec")
                Spacer(Modifier.height(10.dp))
                Field(token, { token = it }, Modifier.fillMaxWidth(), label = "Token", visualTransformation = PasswordVisualTransformation())
                Spacer(Modifier.height(12.dp))
                PillButton("Save and sync", { repo?.saveSettings(url, token) }, Modifier.fillMaxWidth())
            }
            SectionFooter("From the sheet's Apps Script (see apps-script/SETUP.md). Everything is saved on this phone first and synced when online.")
            if (repo != null && s.viaScript) SyncFooter(repo, state)
        } else if (!s.viaGoogle) {
            Group { GroupRow("Use an Apps Script sheet instead", "Advanced", chevron = true, onClick = { advanced = true }) }
        }

        // ---------------------------------------------------------------- what to track
        SectionHeader("Track")
        Group {
            GroupRow("Climbing", subtitle = "Log climbs, climbing stats, blue days on the calendar", value = if (state.climbingOn) "On" else "Off", onClick = { repo?.setShowClimbing(!state.climbingOn) })
            GroupRow("Other activities", subtitle = "Sports and cardio: games, runs, rides…", value = if (state.activitiesOn) "On" else "Off", onClick = { repo?.setShowActivities(!state.activitiesOn) })
        }

        // ---------------------------------------------------------------- gyms
        GymsSection(repo, state)

        // ---------------------------------------------------------------- strava
        SectionHeader("Strava")
        if (!s.viaScript) {
            Group { GroupRow("Strava", "Not set up yet", value = "Later") }
            SectionFooter("Strava sync (importing your runs and games, posting workouts) needs extra setup that isn't available with Google sign-in yet.")
        } else Group {
            val st = state.strava
            when {
                st?.connected == true -> {
                    GroupRow("Connected", st.athlete.ifBlank { null }, value = "✓")
                    GroupRow("Post workouts by default", value = if (state.settings.postToStrava) "On" else "Off", onClick = { repo?.setPostToStrava(!state.settings.postToStrava) })
                }
                else -> GroupRow(
                    "Connect Strava", if (st?.configured == true) "Opens Strava to sign in" else "First add your Strava app keys to the sheet's script (apps-script/SETUP.md)",
                    chevron = true,
                    onClick = {
                        if (state.settings.connected) context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(state.settings.scriptUrl.trim() + "?action=strava&token=" + Uri.encode(state.settings.token.trim()))),
                        )
                    },
                )
            }
        }
        if (s.viaScript) SectionFooter(
            state.strava?.error?.let { "Strava: $it" }
                ?: "Posting is optional: the finish screen has a switch for each workout. Posted workouts include your sets in the description. Your Strava activities (runs, rides, games, climbs) are copied in within the hour.",
        )

        // ---------------------------------------------------------------- timer
        SectionHeader("Rest timer")
        Group {
            GroupRow("Play the chime", onClick = { RestTimer.test(context) }, chevron = true)
            GroupRow("5-second test", subtitle = "Lock the phone right after tapping", onClick = { RestTimer.start(context, 5, "test") }, chevron = true)
            if (unrestricted) {
                GroupRow("Background running", value = "Allowed")
            } else {
                GroupRow(
                    "Allow background running",
                    subtitle = "So the timer rings even if the phone closes apps",
                    titleColor = Ink.Text,
                    chevron = true,
                    onClick = {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                        )
                        unrestricted = true
                    },
                )
            }
        }
        SectionFooter("The chime uses the alarm volume, so it plays over music and videos and when media is muted. Turn up the alarm volume if it's too quiet.")

        // ---------------------------------------------------------------- updates
        SectionHeader("Updates")
        Group {
            val u = state.update
            GroupRow("Version", value = version)
            if (u != null) {
                GroupRow(
                    if (u.downloading) "Downloading ${u.versionName}…" else "Install version ${u.versionName}",
                    titleColor = Ink.Text,
                    chevron = !u.downloading,
                    onClick = if (u.downloading) null else ({ Updater.install(context) }),
                )
            } else {
                GroupRow("Check for updates", chevron = true, onClick = { Updater.check(context, force = true) })
            }
        }
        state.updateCheck?.let { SectionFooter(it) }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.padding(horizontal = Margin)) {
            Field(ghToken, { ghToken = it }, Modifier.fillMaxWidth(), label = "GitHub token (optional)", visualTransformation = PasswordVisualTransformation())
            if (ghToken != state.settings.githubToken) {
                Spacer(Modifier.height(10.dp))
                PillButton("Save token", { repo?.saveGithubToken(ghToken); Updater.check(context, force = true) }, Modifier.fillMaxWidth())
            }
        }
        SectionFooter("Only needed while the app's GitHub repository is private: a fine-grained token with read-only access to gamma-program.")
    }
}

@Composable
private fun GymsSection(repo: Repository?, state: AppState) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var editing by remember { mutableStateOf<trainer.core.Gym?>(null) }
    var finding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun locateThen(f: (android.location.Location) -> Unit) {
        finding = true
        message = null
        scope.launch {
            val here = trainer.app.Here.now(context)
            finding = false
            if (here == null) message = "Couldn't get your location. Is location turned on?" else f(here)
        }
    }
    var after by remember { mutableStateOf<((android.location.Location) -> Unit)?>(null) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val f = after
        after = null
        if (granted.values.any { it } && f != null) locateThen(f) else if (f != null) message = "Location wasn't allowed, so gyms can't be detected."
    }
    fun withLocation(f: (android.location.Location) -> Unit) {
        if (trainer.app.Here.allowed(context)) locateThen(f)
        else {
            after = f
            ask.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    SectionHeader("Gyms")
    Group {
        state.data.gyms.forEach { g ->
            GroupRow(
                g.name,
                listOf(
                    when (g.type) { "climbing" -> "Climbing"; "both" -> "Climbing + weights"; else -> "Weights" },
                    if (g.lat != null) "location saved" else "no location",
                ).joinToString(" · "),
                leading = { Box(Modifier.size(10.dp).background(if (g.forClimbing) Ink.Blue else Ink.TextMid, androidx.compose.foundation.shape.CircleShape)) },
                chevron = true,
                onClick = { editing = g },
            )
        }
        GroupRow(
            if (finding) "Finding you…" else "Add this location as a gym",
            titleColor = Ink.Text,
            onClick = if (finding) null else ({ withLocation { here -> editing = trainer.core.Gym("", "gym", lat = here.latitude, lng = here.longitude) } }),
        )
    }
    SectionFooter(message ?: "Add each gym once while you're there. The app then picks it for you when you start a workout or log a climb.")

    editing?.let { g ->
        GymDialog(
            gym = g,
            isNew = state.data.gyms.none { it.name == g.name },
            onDismiss = { editing = null },
            onSave = { updated ->
                if (updated.name != g.name && g.name.isNotBlank()) repo?.deleteGym(g.name)
                repo?.saveGym(updated)
                editing = null
            },
            onDelete = { repo?.deleteGym(g.name); editing = null },
            onUpdateLocation = { withLocation { here -> editing = g.copy(lat = here.latitude, lng = here.longitude) } },
        )
    }
}

@Composable
internal fun GymDialog(
    gym: trainer.core.Gym,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (trainer.core.Gym) -> Unit,
    onDelete: () -> Unit,
    onUpdateLocation: () -> Unit,
) {
    var name by remember(gym) { mutableStateOf(gym.name) }
    var type by remember(gym) { mutableStateOf(gym.type) }
    BlackDialog(
        title = if (isNew) "New gym" else gym.name,
        onDismiss = onDismiss,
        buttons = {
            if (!isNew) PillButton("Delete", onDelete, Modifier.weight(1f), height = 46.dp)
            PillButton("Save", { if (name.isNotBlank()) onSave(gym.copy(name = name.trim(), type = type)) }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp, enabled = name.isNotBlank())
        },
    ) {
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            Field(name, { name = it }, Modifier.fillMaxWidth(), label = "Name")
            Segmented(listOf("gym" to "Weights", "climbing" to "Climbing", "both" to "Both"), type, { type = it })
            androidx.compose.material3.Text(
                if (gym.lat != null) "Location saved." else "No location yet.",
                style = T.Footnote, color = Ink.TextDim,
            )
            if (!isNew) PillButton("Use my current location", onUpdateLocation, Modifier.fillMaxWidth(), height = 44.dp)
        }
    }
}
