package trainer.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import trainer.core.fmtNum

/**
 * The whole palette: pure black, one dark red for contours, and greys for text.
 * Hierarchy comes from brightness and border weight, never from extra colours.
 */
object Ink {
    val Black = Color(0xFF000000)
    val Red = Color(0xFF8E1F24)          // standard contour
    val RedBright = Color(0xFFC8323A)    // pressed / selected / done
    val RedFaint = Color(0xFF8E1F24).copy(alpha = 0.35f) // panels, inactive things
    val Text = Color(0xFFE8E8E8)
    val TextMid = Color(0xFFA6A6A6)
    val TextDim = Color(0xFF6A6A6A)
}

val Rounded = RoundedCornerShape(14.dp)

@Composable
fun TrainingTheme(content: @Composable () -> Unit) {
    // Always dark: the point is true black pixels on OLED.
    val scheme = darkColorScheme(
        primary = Ink.Text, onPrimary = Ink.Black,
        primaryContainer = Ink.Black, onPrimaryContainer = Ink.Text,
        secondary = Ink.TextMid, onSecondary = Ink.Black,
        secondaryContainer = Ink.Black, onSecondaryContainer = Ink.Text,
        tertiary = Ink.TextMid,
        background = Ink.Black, onBackground = Ink.Text,
        surface = Ink.Black, onSurface = Ink.Text,
        surfaceVariant = Ink.Black, onSurfaceVariant = Ink.TextMid,
        surfaceTint = Ink.Black,
        surfaceContainerLowest = Ink.Black, surfaceContainerLow = Ink.Black, surfaceContainer = Ink.Black,
        surfaceContainerHigh = Ink.Black, surfaceContainerHighest = Ink.Black,
        inverseSurface = Ink.Text, inverseOnSurface = Ink.Black,
        outline = Ink.Red, outlineVariant = Ink.RedFaint,
        error = Ink.RedBright, onError = Ink.Black,
        scrim = Ink.Black,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

/**
 * The one interactive building block. Black inside, thin red contour. Pressing it sinks it a little:
 * it shrinks, and the border brightens and thickens, so the depth is carried by the outline alone.
 */
@Composable
fun Pressable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = Rounded,
    border: Color = Ink.Red,
    borderWidth: Dp = 1.dp,
    enabled: Boolean = true,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(90), label = "press")
    val width by animateDpAsState(if (pressed) borderWidth + 1.dp else borderWidth, tween(90), label = "width")
    val color by animateColorAsState(if (pressed) Ink.RedBright else border, tween(90), label = "border")
    Box(
        modifier
            .scale(scale)
            .clip(shape)
            .background(Ink.Black)
            .border(width, if (enabled) color else Ink.RedFaint, shape)
            .clickable(interactionSource = source, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** Text button. [strong] = the main action on a screen (brighter contour, bigger text). */
@Composable
fun RedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    height: Dp = 48.dp,
    enabled: Boolean = true,
) {
    Pressable(
        onClick, modifier.heightIn(min = height),
        border = if (strong) Ink.RedBright else Ink.Red,
        borderWidth = if (strong) 1.5.dp else 1.dp,
        enabled = enabled,
    ) {
        Text(
            text,
            color = if (enabled) Ink.Text else Ink.TextDim,
            fontSize = if (strong) 18.sp else 15.sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.3.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/** Option that can be on or off (gym, climbing before/after, sport...). */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Pressable(
        onClick, modifier.heightIn(min = 40.dp),
        border = if (selected) Ink.RedBright else Ink.RedFaint,
        borderWidth = if (selected) 1.5.dp else 1.dp,
    ) {
        Text(
            text,
            color = if (selected) Ink.Text else Ink.TextMid,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/** Non-interactive container: a faint contour, so interactive things stand out. */
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().clip(Rounded).background(Ink.Black).border(1.dp, Ink.RedFaint, Rounded)
    Column(if (onClick != null) m.clickable(onClick = onClick) else m, content = content)
}

/** Small red-outlined label, e.g. "↑ weight up". */
@Composable
fun Tag(text: String) {
    Text(
        text,
        color = Ink.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.border(1.dp, Ink.RedBright, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    textStyle: TextStyle? = null,
    suffix: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it, color = Ink.TextDim) } },
        singleLine = singleLine,
        minLines = minLines,
        shape = Rounded,
        textStyle = textStyle ?: MaterialTheme.typography.bodyLarge,
        suffix = suffix?.let { { Text(it, color = Ink.TextMid) } },
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Ink.RedBright, unfocusedBorderColor = Ink.Red,
            focusedLabelColor = Ink.Text, unfocusedLabelColor = Ink.TextMid,
            cursorColor = Ink.Text, focusedTextColor = Ink.Text, unfocusedTextColor = Ink.Text,
            focusedContainerColor = Ink.Black, unfocusedContainerColor = Ink.Black,
        ),
    )
}

/** Dialog: black, red contour, buttons are [RedButton]s laid out by the caller. */
@Composable
fun BlackDialog(
    title: String,
    onDismiss: () -> Unit,
    buttons: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, Ink.Red, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        containerColor = Ink.Black,
        titleContentColor = Ink.Text,
        textContentColor = Ink.TextMid,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = content,
        confirmButton = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() } },
    )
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
    BlackDialog(
        title = title,
        onDismiss = onDismiss,
        buttons = {
            RedButton("Cancel", onDismiss)
            RedButton("OK", { onConfirm(text.toDoubleOrNull()) }, strong = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pressable({ bump(-step) }, Modifier.size(64.dp)) { Text("−", fontSize = 28.sp, color = Ink.Text) }
                Field(
                    text, { v -> text = v.filter { it.isDigit() || it == '.' } },
                    modifier = Modifier.weight(1f),
                    keyboardType = KeyboardType.Decimal,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, color = Ink.Text),
                    suffix = unit,
                )
                Pressable({ bump(step) }, Modifier.size(64.dp)) { Text("+", fontSize = 28.sp, color = Ink.Text) }
            }
            if (allowBlank) RedButton("Bodyweight / no weight", { onConfirm(null) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = Ink.TextDim,
        letterSpacing = 1.5.sp,
        modifier = modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

fun mmss(totalSec: Long): String {
    val s = maxOf(0, totalSec)
    return "%d:%02d".format(s / 60, s % 60)
}
