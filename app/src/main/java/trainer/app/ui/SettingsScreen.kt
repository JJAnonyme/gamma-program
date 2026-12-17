package trainer.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        SectionTitle("Google Sheet")
        Text(
            "Paste the web app URL and token from the sheet's Apps Script (see SETUP.md). " +
                "Everything is saved on this phone first and synced when online.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(url, { url = it }, label = { Text("Web app URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(token, { token = it }, label = { Text("Token") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Button(onClick = { repo.saveSettings(url, token) }, modifier = Modifier.fillMaxWidth()) { Text("Save and sync") }
        SyncLine(repo, state)

        SectionTitle("Rest timer")
        Text(
            "The ding plays on the ALARM volume, so it rings over music and YouTube and when media is muted. " +
                "If you don't hear it, turn up the alarm volume. Do Not Disturb silences it only if you've blocked alarms there.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = { RestTimer.test(context) }, modifier = Modifier.fillMaxWidth()) { Text("Test the ding") }
        OutlinedButton(onClick = { RestTimer.start(context, 5, "test") }, modifier = Modifier.fillMaxWidth()) {
            Text("5-second test (lock the phone now)")
        }
        if (!unrestricted) {
            Text(
                "Some phones (Samsung, Xiaomi…) kill background apps. Let this app run unrestricted so the timer always rings.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                    )
                    unrestricted = true
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Allow running in the background") }
        } else {
            Text("Background running: allowed ✓", style = MaterialTheme.typography.bodySmall)
        }
    }
}
