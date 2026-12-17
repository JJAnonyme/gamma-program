package trainer.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import trainer.app.AppState
import trainer.app.Repository
import trainer.app.RestTimer

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(repo: Repository, state: AppState) {
    val context = LocalContext.current
    var url by remember(state.settings.scriptUrl) { mutableStateOf(state.settings.scriptUrl) }
    var token by remember(state.settings.token) { mutableStateOf(state.settings.token) }
    val pm = context.getSystemService(PowerManager::class.java)
    var unrestricted by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(context.packageName)) }

    Column(
        Modifier.fillMaxSize().background(Ink.Black).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Light, color = Ink.Text)

        SectionTitle("Google Sheet")
        Text(
            "Paste the web app URL and token from the sheet's Apps Script (see SETUP.md). " +
                "Everything is saved on this phone first and synced when online.",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.TextMid,
        )
        Field(url, { url = it }, Modifier.fillMaxWidth(), label = "Web app URL")
        Field(token, { token = it }, Modifier.fillMaxWidth(), label = "Token", visualTransformation = PasswordVisualTransformation())
        RedButton("Save and sync", { repo.saveSettings(url, token) }, Modifier.fillMaxWidth(), strong = true)
        SyncLine(repo, state)

        SectionTitle("Rest timer")
        Text(
            "The ding plays on the ALARM volume, so it rings over music and YouTube and when media is muted. " +
                "If you don't hear it, turn up the alarm volume. Do Not Disturb silences it only if you've blocked alarms there.",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.TextMid,
        )
        RedButton("Test the ding", { RestTimer.test(context) }, Modifier.fillMaxWidth())
        RedButton("5-second test (lock the phone now)", { RestTimer.start(context, 5, "test") }, Modifier.fillMaxWidth())
        if (!unrestricted) {
            Text(
                "Some phones (Samsung, Xiaomi…) kill background apps. Let this app run unrestricted so the timer always rings.",
                style = MaterialTheme.typography.bodySmall,
                color = Ink.TextMid,
            )
            RedButton(
                "Allow running in the background",
                {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                    )
                    unrestricted = true
                },
                Modifier.fillMaxWidth(),
            )
        } else {
            Text("Background running: allowed ✓", style = MaterialTheme.typography.bodySmall, color = Ink.TextDim)
        }
    }
}
