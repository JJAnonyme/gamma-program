package trainer.app.ui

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

        // ---------------------------------------------------------------- sheet
        SectionHeader("Google Sheet")
        Column(Modifier.padding(horizontal = Margin)) {
            Field(url, { url = it }, Modifier.fillMaxWidth(), label = "Web app URL", placeholder = "https://script.google.com/macros/s/…/exec")
            Spacer(Modifier.height(10.dp))
            Field(token, { token = it }, Modifier.fillMaxWidth(), label = "Token", visualTransformation = PasswordVisualTransformation())
            Spacer(Modifier.height(12.dp))
            PillButton("Save and sync", { repo?.saveSettings(url, token) }, Modifier.fillMaxWidth(), style = Btn.Primary)
        }
        SectionFooter("From the sheet's Apps Script (see SETUP.md). Everything is saved on this phone first and synced when online.")
        if (repo != null) SyncFooter(repo, state)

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
                    titleColor = Ink.RedBright,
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
                    titleColor = Ink.RedBright,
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
