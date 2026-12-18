package trainer.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import trainer.app.R
import trainer.core.fmtNum

/**
 * The palette: pure black, dark red for contours, greys for text, and steel blue for climbing only.
 * Hierarchy comes from type weight, brightness and border weight, never from extra colours.
 * Lines and dim text were raised so they read clearly on black (dim text is ~6.5:1 contrast).
 */
object Ink {
    val Black = Color(0xFF000000)
    val Red = Color(0xFF9A2228)          // standard contour
    val RedBright = Color(0xFFD0363E)    // pressed / selected / primary
    val RedFaint = Color(0xFF9A2228).copy(alpha = 0.75f) // inactive contours
    val Hairline = Color(0xFF9A2228).copy(alpha = 0.55f) // separators inside groups
    val Text = Color(0xFFF2F2F2)
    val TextMid = Color(0xFFBDBDBD)
    val TextDim = Color(0xFF8C8C8C)
    val Blue = Color(0xFF5B83AD)         // climbing
    val BlueFaint = Color(0xFF5B83AD).copy(alpha = 0.55f)
}

/** Screen edge margin, used everywhere so things line up. */
val Margin = 20.dp
val Rounded = RoundedCornerShape(14.dp)
val Pill = RoundedCornerShape(percent = 50)

// ------------------------------------------------------------------ type

/** Hanken Grotesk (Hanken Design Co., SIL Open Font License), one variable file for every weight. */
@OptIn(ExperimentalTextApi::class)
val Hanken = FontFamily(
    listOf(300, 400, 500, 600, 700).map { w ->
        Font(R.font.hanken_grotesk, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

/** Text styles on Apple's scale (sizes in sp match iOS points). Numbers use tabular figures so they line up. */
object T {
    private fun s(size: Int, weight: FontWeight, line: Int, track: Double = 0.0) =
        TextStyle(fontFamily = Hanken, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = track.sp, fontFeatureSettings = "tnum")

    val LargeTitle = s(34, FontWeight.Bold, 41, -0.6)
    val Title = s(28, FontWeight.Bold, 34, -0.4)
    val Title2 = s(22, FontWeight.SemiBold, 28, -0.2)
    val Title3 = s(20, FontWeight.SemiBold, 25, -0.2)
    val Headline = s(17, FontWeight.SemiBold, 22)
    val Body = s(17, FontWeight.Normal, 22)
    val Callout = s(16, FontWeight.Normal, 21)
    val Subhead = s(15, FontWeight.Normal, 20)
    val Footnote = s(13, FontWeight.Normal, 18)
    val Caption = s(12, FontWeight.Medium, 16, 0.2)
    val Timer = s(34, FontWeight.Light, 40, -0.5)
}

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
    // Every Material text style uses Hanken, so nothing falls back to the system font.
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = Hanken), displayMedium = base.displayMedium.copy(fontFamily = Hanken),
        displaySmall = base.displaySmall.copy(fontFamily = Hanken), headlineLarge = base.headlineLarge.copy(fontFamily = Hanken),
        headlineMedium = base.headlineMedium.copy(fontFamily = Hanken), headlineSmall = base.headlineSmall.copy(fontFamily = Hanken),
        titleLarge = T.Title3, titleMedium = T.Headline, titleSmall = T.Subhead.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = T.Body, bodyMedium = T.Subhead, bodySmall = T.Footnote,
        labelLarge = T.Subhead.copy(fontWeight = FontWeight.Medium), labelMedium = T.Caption, labelSmall = T.Caption.copy(fontSize = 11.sp),
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}

// ------------------------------------------------------------------ pressables

/**
 * Black inside, thin red contour. Pressing sinks it a little: it shrinks, and the border brightens
 * and thickens, so the depth is carried by the outline alone.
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
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(90), label = "press")
    val width by animateDpAsState(if (pressed) borderWidth + 1.dp else borderWidth, tween(90), label = "width")
    val color by animateColorAsState(if (pressed) Ink.RedBright else border, tween(90), label = "border")
    Box(
        modifier
            .scale(scale)
            .clip(shape)
            .background(Ink.Black)
            .border(width, if (enabled) color else Ink.Hairline, shape)
            .clickable(interactionSource = source, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = contentAlignment,
        content = content,
    )
}

enum class Btn { Primary, Secondary, Quiet }

/**
 * Pill button. Primary = the one main action on a screen (bright contour, semibold);
 * Secondary = normal contour; Quiet = text only, like an iOS bar button.
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: Btn = Btn.Secondary,
    height: Dp = 50.dp,
    enabled: Boolean = true,
) {
    if (style == Btn.Quiet) {
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val haptic = LocalHapticFeedback.current
        val a by animateFloatAsState(if (pressed) 0.4f else 1f, tween(if (pressed) 50 else 200), label = "quiet")
        Box(
            modifier.heightIn(min = 44.dp).alpha(a)
                .clickable(interactionSource = source, indication = null, enabled = enabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) { Text(text, style = T.Body, color = if (enabled) Ink.TextMid else Ink.TextDim) }
        return
    }
    val primary = style == Btn.Primary
    Pressable(
        onClick, modifier.height(height), shape = Pill,
        border = if (primary) Ink.RedBright else Ink.Red,
        borderWidth = if (primary) 1.5.dp else 1.dp,
        enabled = enabled,
    ) {
        Text(
            text,
            style = if (primary) T.Headline else T.Callout.copy(fontWeight = FontWeight.Medium),
            color = if (enabled) Ink.Text else Ink.TextDim,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/** iOS-style segmented control: one choice out of a few. */
@Composable
fun Segmented(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(40.dp).clip(Rounded).border(1.dp, Ink.RedFaint, Rounded).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (key, label) ->
            val on = key == selected
            Pressable(
                { onSelect(key) },
                Modifier.weight(1f).fillMaxWidth().height(34.dp),
                shape = RoundedCornerShape(11.dp),
                border = if (on) Ink.RedBright else Color.Transparent,
                borderWidth = if (on) 1.dp else 0.dp,
            ) {
                Text(label, style = T.Subhead.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) Ink.Text else Ink.TextMid, maxLines = 1)
            }
        }
    }
}

/** Small red-outlined label, e.g. "↑ +5 lb". */
@Composable
fun Tag(text: String) {
    Text(
        text,
        style = T.Caption,
        color = Ink.Text,
        modifier = Modifier.border(1.dp, Ink.RedBright, Pill).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

// ------------------------------------------------------------------ layout

/** Large bold title at the top of a tab, as on iOS. */
@Composable
fun LargeTitle(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(start = Margin, end = Margin, top = 12.dp, bottom = 8.dp)) {
        if (subtitle != null) Text(subtitle.uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim)
        Text(title, style = T.LargeTitle, color = Ink.Text)
    }
}

/** Grey caption above a group. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = T.Caption.copy(letterSpacing = 0.8.sp),
        color = Ink.TextDim,
        modifier = modifier.fillMaxWidth().padding(start = Margin + 16.dp, end = Margin, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
fun SectionFooter(text: String, modifier: Modifier = Modifier) {
    Text(text, style = T.Footnote, color = Ink.TextDim, modifier = modifier.fillMaxWidth().padding(start = Margin + 16.dp, end = Margin + 16.dp, top = 8.dp))
}

/** iOS inset-grouped list: one rounded block with hairlines between rows. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable GroupScope.() -> Unit) {
    Column(
        modifier.padding(horizontal = Margin).fillMaxWidth().clip(Rounded).border(1.dp, Ink.RedFaint, Rounded),
    ) { GroupScope(this).content() }
}

class GroupScope(private val column: ColumnScope) : ColumnScope by column {
    private var rows = 0

    /** True for every row after the first. Read once per row while the group itself composes. */
    fun nextNeedsSeparator(): Boolean = rows++ > 0

    @Composable
    fun Separator(inset: Dp = 16.dp) {
        if (nextNeedsSeparator()) Hairline(inset)
    }
}

@Composable
private fun Hairline(inset: Dp) = Box(Modifier.padding(start = inset).fillMaxWidth().height(1.dp).background(Ink.Hairline))

/**
 * One row of a [Group]: title (and optional subtitle) on the left, value and chevron on the right.
 * Every row is the same height and the same insets, so lists line up.
 * Non-restartable so the separator is decided while the whole group composes, never when one row redraws alone.
 */
@Composable
@NonRestartableComposable
fun GroupScope.GroupRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    chevron: Boolean = false,
    leading: (@Composable RowScope.() -> Unit)? = null,
    titleColor: Color = Ink.Text,
    onClick: (() -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val separator = nextNeedsSeparator()
    GroupRowBody(separator, title, subtitle, value, chevron, leading, titleColor, onClick, below)
}

@Composable
private fun GroupRowBody(
    separator: Boolean,
    title: String,
    subtitle: String?,
    value: String?,
    chevron: Boolean,
    leading: (@Composable RowScope.() -> Unit)?,
    titleColor: Color,
    onClick: (() -> Unit)?,
    below: (@Composable ColumnScope.() -> Unit)?,
) {
    if (separator) Hairline(16.dp)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    // Pressed rows tint red briefly, fading in and out rather than snapping.
    val tint by animateColorAsState(if (pressed) Ink.Red.copy(alpha = 0.18f) else Ink.Black, tween(if (pressed) 60 else 220), label = "row")
    val base = Modifier.fillMaxWidth().background(tint)
    Column(
        if (onClick != null) base.clickable(interactionSource = source, indication = null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        } else base,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = T.Body, color = titleColor)
                if (subtitle != null) Text(subtitle, style = T.Footnote, color = Ink.TextDim)
            }
            if (value != null) Text(value, style = T.Body, color = Ink.TextMid, textAlign = TextAlign.End, modifier = Modifier.padding(start = 12.dp))
            if (chevron) Text("›", style = T.Title3.copy(fontWeight = FontWeight.Normal), color = Ink.TextDim, modifier = Modifier.padding(start = 8.dp))
        }
        if (below != null) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), content = below)
    }
}

// ------------------------------------------------------------------ inputs and dialogs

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
        label = label?.let { { Text(it, style = T.Footnote) } },
        placeholder = placeholder?.let { { Text(it, style = T.Body, color = Ink.TextDim) } },
        singleLine = singleLine,
        minLines = minLines,
        shape = Rounded,
        textStyle = textStyle ?: T.Body,
        suffix = suffix?.let { { Text(it, style = T.Body, color = Ink.TextMid) } },
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Ink.RedBright, unfocusedBorderColor = Ink.RedFaint,
            focusedLabelColor = Ink.TextMid, unfocusedLabelColor = Ink.TextDim,
            cursorColor = Ink.Text, focusedTextColor = Ink.Text, unfocusedTextColor = Ink.Text,
            focusedContainerColor = Ink.Black, unfocusedContainerColor = Ink.Black,
        ),
    )
}

/**
 * Dialog in the iOS alert spirit: centred title, short text, then buttons.
 * [buttons] are laid out in an equal-width row by the caller (use Modifier.weight(1f)).
 */
@Composable
fun BlackDialog(
    title: String,
    onDismiss: () -> Unit,
    buttons: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, Ink.Red, RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        containerColor = Ink.Black,
        titleContentColor = Ink.Text,
        textContentColor = Ink.TextMid,
        title = { Text(title, style = T.Headline, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = content,
        confirmButton = { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons() } },
    )
}

/** One number typed on the in-app keypad, in a dialog. */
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
    val decimals = step % 1.0 != 0.0 || unit == "lb"
    val e = remember { NumEntry(initial, decimals) }
    BlackDialog(
        title = title,
        onDismiss = onDismiss,
        buttons = {
            PillButton("Cancel", onDismiss, Modifier.weight(1f), height = 46.dp)
            PillButton("Done", { onConfirm(e.value) }, Modifier.weight(1f), style = Btn.Primary, height = 46.dp)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ValueReadout(unit, e.text, unit, true, {}, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("− ${fmtNum(step)}", { e.step(-step) }, Modifier.weight(1f), height = 44.dp)
                if (allowBlank) PillButton("BW", { e.clear() }, Modifier.weight(1f), height = 44.dp)
                PillButton("+ ${fmtNum(step)}", { e.step(step) }, Modifier.weight(1f), height = 44.dp)
            }
            Keypad({ e.key(it) }, decimals = decimals)
        }
    }
}

fun mmss(totalSec: Long): String {
    val s = maxOf(0, totalSec)
    return "%d:%02d".format(s / 60, s % 60)
}

fun plural(n: Int, word: String) = "$n $word" + if (n == 1) "" else "s"

/** Three rising bars, for the Progression tab. */
val ChartIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("chart", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            androidx.compose.ui.graphics.vector.PathParser().parsePathString(
                "M4,20 L4,13 A1,1 0 0 1 5,12 L7,12 A1,1 0 0 1 8,13 L8,20 Z " +
                    "M10,20 L10,8 A1,1 0 0 1 11,7 L13,7 A1,1 0 0 1 14,8 L14,20 Z " +
                    "M16,20 L16,4 A1,1 0 0 1 17,3 L19,3 A1,1 0 0 1 20,4 L20,20 Z",
            ).toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
        )
    }.build()
}
