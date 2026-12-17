package trainer.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import trainer.core.fmtNum

val Green = Color(0xFF2E9E78)

@Composable
fun TrainingTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) {
        darkColorScheme(primary = Color(0xFF5FD3A8), onPrimary = Color(0xFF00382A), secondary = Color(0xFFB4CCC2), background = Color(0xFF101418), surface = Color(0xFF101418))
    } else {
        lightColorScheme(primary = Color(0xFF1B6B54), secondary = Color(0xFF4C6359))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/**
 * Change a number without the keyboard: big − / + buttons with the given step,
 * plus a text field for jumps.
 */
@Composable
fun NumberDialog(
    title: String,
    initial: Double?,
    step: Double,
    unit: String,
    allowBlank: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double?) -> Unit,
) {
    var text by remember { mutableStateOf(fmtNum(initial)) }
    fun bump(d: Double) {
        val v = (text.toDoubleOrNull() ?: 0.0) + d
        text = fmtNum(maxOf(0.0, v))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { bump(-step) }, modifier = Modifier.size(72.dp)) { Text("−", fontSize = 28.sp) }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v -> text = v.filter { it.isDigit() || it == '.' } },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        suffix = { Text(unit) },
                    )
                    FilledTonalButton(onClick = { bump(step) }, modifier = Modifier.size(72.dp)) { Text("+", fontSize = 28.sp) }
                }
                if (allowBlank) {
                    TextButton(onClick = { onConfirm(null) }, modifier = Modifier.fillMaxWidth()) { Text("Bodyweight / no weight") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.toDoubleOrNull()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = modifier.padding(top = 8.dp, bottom = 4.dp))
}

fun mmss(totalSec: Long): String {
    val s = maxOf(0, totalSec)
    return "%d:%02d".format(s / 60, s % 60)
}
