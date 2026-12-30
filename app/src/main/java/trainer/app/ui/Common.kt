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
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
    // OLED black stays the background. Things you touch sit on dark grey surfaces, text is white/grey,
    // and red is the accent: only for the main action, achievements, today and logged work.
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF161616)      // buttons, fields, keys
    val SurfaceHi = Color(0xFF242424)    // pressed / selected surface
    val Line = Color(0xFF2A2A2A)         // separators
    val Accent = Color(0xFFD0363E)
    val AccentDim = Color(0xFFD0363E).copy(alpha = 0.22f)

    // Older names, now neutral except RedBright (= Accent).
    val Red = Color(0xFF3A3A3A)          // neutral strong: inactive bars, outlines
    val RedBright = Accent
    val RedFaint = Line
    val Hairline = Line

    val Text = Color(0xFFF2F2F2)
    val TextMid = Color(0xFFB5B5B5)
    val TextDim = Color(0xFF858585)
    val Blue = Color(0xFF5B83AD)         // climbing
    val BlueFaint = Color(0xFF5B83AD).copy(alpha = 0.55f)
}

/** Screen edge margin, used everywhere so things line up. */
val Margin = 20.dp
val Rounded = RoundedCornerShape(12.dp)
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
        surfaceContainerLowest = Ink.Black, surfaceContainerLow = Ink.Surface, surfaceContainer = Ink.Surface,
        surfaceContainerHigh = Ink.Surface, surfaceContainerHighest = Ink.SurfaceHi,
        inverseSurface = Ink.Text, inverseOnSurface = Ink.Black,
        outline = Ink.Line, outlineVariant = Ink.Line,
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
 * A dark grey surface you can press: it sinks a little (shrinks) and lightens while pressed.
 * [border] is optional (transparent by default) for the few places that need an outline.
 */
@Composable
fun Pressable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = Rounded,
    border: Color = Color.Transparent,
    borderWidth: Dp = 1.dp,
    enabled: Boolean = true,
    contentAlignment: Alignment = Alignment.Center,
    fill: Color = Ink.Surface,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(90), label = "press")
    val bg by animateColorAsState(
        if (pressed) (if (fill == Ink.Accent) Color(0xFFB02C34) else if (fill == Color.Transparent) Ink.Surface else Ink.SurfaceHi) else fill,
        tween(if (pressed) 60 else 200), label = "fill",
    )
    Box(
        modifier
            .scale(scale)
            .clip(shape)
            .background(if (enabled) bg else Ink.Surface)
            .border(borderWidth, if (enabled) border else Color.Transparent, shape)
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
 * Pill button. Primary = the one main action on a screen (filled red);
 * Secondary = dark grey; Quiet = text only, like an iOS bar button.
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
        fill = if (primary) Ink.Accent else Ink.Surface,
        enabled = enabled,
    ) {
        Text(
            text,
            style = if (primary) T.Headline else T.Callout.copy(fontWeight = FontWeight.Medium),
            color = if (!enabled) Ink.TextDim else if (primary) Color.White else Ink.Text,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/** iOS-style segmented control: one choice out of a few. */
@Composable
fun Segmented(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(38.dp).clip(Rounded).background(Ink.Surface).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (key, label) ->
            val on = key == selected
            Pressable(
                { onSelect(key) },
                Modifier.weight(1f).fillMaxWidth().height(34.dp),
                shape = RoundedCornerShape(9.dp),
                fill = if (on) Ink.SurfaceHi else Color.Transparent,
            ) {
                Text(label, style = T.Subhead.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) Ink.Text else Ink.TextMid, maxLines = 1)
            }
        }
    }
}

/** A row of pill buttons, one chosen (white): the same look as the buttons at the bottom of other screens. */
@Composable
fun PillTabs(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 48.dp) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (key, label) ->
            val on = key == selected
            Pressable({ onSelect(key) }, Modifier.weight(1f).height(height), shape = Pill, fill = if (on) Ink.Text else Ink.Surface) {
                Text(label, style = T.Subhead.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) Ink.Black else Ink.TextMid, maxLines = 1)
            }
        }
    }
}

/** Small grey label, e.g. "↑ +5 lb". */
@Composable
fun Tag(text: String) {
    Text(
        text,
        style = T.Caption,
        color = Ink.TextMid,
        modifier = Modifier.background(Ink.SurfaceHi, Pill).padding(horizontal = 8.dp, vertical = 2.dp),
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
        modifier = modifier.fillMaxWidth().padding(start = Margin, end = Margin, top = 28.dp, bottom = 4.dp),
    )
}

@Composable
fun SectionFooter(text: String, modifier: Modifier = Modifier) {
    Text(text, style = T.Footnote, color = Ink.TextDim, modifier = modifier.fillMaxWidth().padding(start = Margin, end = Margin, top = 8.dp))
}

/** A plain list: rows on the black background, hairlines between them, no box around it. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable GroupScope.() -> Unit) {
    Column(modifier.padding(horizontal = Margin).fillMaxWidth()) { GroupScope(this).content() }
}

class GroupScope(private val column: ColumnScope) : ColumnScope by column {
    private var rows = 0

    /** True for every row after the first. Read once per row while the group itself composes. */
    fun nextNeedsSeparator(): Boolean = rows++ > 0

    @Composable
    fun Separator(inset: Dp = 0.dp) {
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
    if (separator) Hairline(0.dp)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    // Pressed rows lighten briefly, fading in and out rather than snapping.
    val tint by animateColorAsState(if (pressed) Ink.Surface else Ink.Black, tween(if (pressed) 60 else 220), label = "row")
    val base = Modifier.fillMaxWidth().background(tint)
    Column(
        if (onClick != null) base.clickable(interactionSource = source, indication = null) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        } else base,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 10.dp),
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
        if (below != null) Column(Modifier.padding(bottom = 12.dp), content = below)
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
    TextField(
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
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            focusedLabelColor = Ink.TextMid, unfocusedLabelColor = Ink.TextDim,
            cursorColor = Ink.Text, focusedTextColor = Ink.Text, unfocusedTextColor = Ink.Text,
            focusedContainerColor = Ink.SurfaceHi, unfocusedContainerColor = Ink.Surface,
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
        shape = RoundedCornerShape(24.dp),
        containerColor = Color(0xFF101010),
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
