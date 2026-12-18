package trainer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import trainer.core.fmtNum

/**
 * Text being typed on the in-app keypad. The first key press replaces the old value
 * (like a selected field); later presses append.
 */
class NumEntry(initial: Double?, private val decimals: Boolean) {
    var text by mutableStateOf(fmtNum(initial))
        private set
    private var fresh = true

    fun key(k: String) {
        when (k) {
            "⌫" -> text = if (fresh) "" else text.dropLast(1)
            "." -> if (decimals && !text.contains('.')) text = (if (fresh || text.isEmpty()) "0" else text) + "."
            else -> {
                val base = if (fresh || text == "0") "" else text
                if ((base + k).replace(".", "").length <= 5) text = base + k
            }
        }
        fresh = false
    }

    fun step(d: Double) {
        text = fmtNum(maxOf(0.0, (text.toDoubleOrNull() ?: 0.0) + d))
        fresh = true
    }

    fun clear() {
        text = ""
        fresh = true
    }

    val value: Double? get() = text.toDoubleOrNull()
}

@Composable
fun Keypad(onKey: (String) -> Unit, decimals: Boolean, modifier: Modifier = Modifier) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(if (decimals) "." else "", "0", "⌫"))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) Spacer(Modifier.weight(1f).height(56.dp))
                    else Pressable({ onKey(k) }, Modifier.weight(1f).height(54.dp), border = Ink.Hairline) {
                        Text(k, style = T.Title2.copy(fontWeight = FontWeight.Normal), color = Ink.Text)
                    }
                }
            }
        }
    }
}

/** Big read-out of a value, outlined brighter when it's the one being typed. */
@Composable
fun ValueReadout(label: String, text: String, unit: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Pressable(
        onClick, modifier.height(76.dp),
        border = if (active) Ink.RedBright else Ink.RedFaint,
        borderWidth = if (active) 1.5.dp else 1.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label.uppercase(), style = T.Caption.copy(letterSpacing = 0.8.sp), color = Ink.TextDim)
            Text(
                (text.ifEmpty { "—" }) + " $unit",
                style = T.Title.copy(fontWeight = FontWeight.Normal),
                color = if (active) Ink.Text else Ink.TextMid,
            )
        }
    }
}

/** Bottom panel that slides over the screen; tapping the dimmed area above closes it. */
@Composable
fun BottomPanel(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Ink.Black.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        Column(
            Modifier.fillMaxWidth()
                .background(Ink.Black, shape)
                .border(1.dp, Ink.Red, shape)
                // Swallow taps so they don't close the panel.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .padding(start = Margin, end = Margin, top = 18.dp, bottom = 16.dp),
        ) { content() }
    }
}

/**
 * Weight and reps for one set, typed on the in-app keypad (the phone keyboard never opens).
 * [weightStep] is the exercise's weight jump for the − / + buttons.
 */
@Composable
fun SetEditor(
    title: String,
    weight: Double?,
    reps: Int?,
    startOnReps: Boolean,
    weightStep: Double,
    showWeight: Boolean,
    repsUnit: String,
    onDismiss: () -> Unit,
    onDone: (Double?, Int?) -> Unit,
    barbell: Boolean = false,
) {
    val w = remember { NumEntry(weight, decimals = true) }
    val r = remember { NumEntry(reps?.toDouble(), decimals = false) }
    var onReps by remember { mutableStateOf(startOnReps || !showWeight) }
    val cur = if (onReps) r else w
    BottomPanel(onDismiss) {
        Text(title, style = T.Headline, color = Ink.Text, modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (showWeight) ValueReadout("Weight", w.text, "lb", !onReps, { onReps = false }, Modifier.weight(1f))
            ValueReadout(if (repsUnit == "s") "Seconds" else "Reps", r.text, repsUnit, onReps, { onReps = true }, Modifier.weight(1f))
        }
        if (barbell && !onReps) PlateView(w.value)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val step = if (onReps) 1.0 else weightStep
            PillButton("− ${fmtNum(step)}", { cur.step(-step) }, Modifier.weight(1f), height = 44.dp)
            if (!onReps) PillButton("BW", { w.clear() }, Modifier.weight(1f), height = 44.dp)
            PillButton("+ ${fmtNum(step)}", { cur.step(step) }, Modifier.weight(1f), height = 44.dp)
        }
        Spacer(Modifier.height(10.dp))
        Keypad({ cur.key(it) }, decimals = !onReps)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showWeight && !onReps) {
                PillButton("Next: reps", { onReps = true }, Modifier.weight(1f), height = 52.dp)
            }
            PillButton("Done", { onDone(w.value, r.value?.toInt()) }, Modifier.weight(1f), style = Btn.Primary, height = 52.dp)
        }
    }
}

/**
 * Plate calculator: one side of a 45 lb bar, drawn to scale (bigger plates are taller and wider),
 * with the plate list underneath.
 */
@Composable
fun PlateView(total: Double?) {
    val (plates, left) = trainer.core.Plates.perSide(total ?: 0.0)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            val cy = size.height / 2
            val barH = 6.dp.toPx()
            val startX = size.width * 0.22f
            // Bar sleeve and collar.
            drawRoundRect(Ink.TextDim, androidx.compose.ui.geometry.Offset(0f, cy - barH / 2), androidx.compose.ui.geometry.Size(size.width * 0.9f, barH), androidx.compose.ui.geometry.CornerRadius(barH / 2))
            drawRoundRect(Ink.TextMid, androidx.compose.ui.geometry.Offset(startX - 8.dp.toPx(), cy - 9.dp.toPx()), androidx.compose.ui.geometry.Size(6.dp.toPx(), 18.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            var x = startX
            for (p in plates) {
                val h = size.height * (0.38f + 0.62f * (p / 45.0).toFloat().coerceIn(0f, 1f))
                val wPx = (if (p >= 35) 18 else if (p >= 25) 15 else if (p >= 10) 11 else 8).dp.toPx()
                val tl = androidx.compose.ui.geometry.Offset(x, cy - h / 2)
                drawRoundRect(if (p >= 25) Ink.Red else Ink.RedFaint, tl, androidx.compose.ui.geometry.Size(wPx, h), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
                drawRoundRect(Ink.RedBright, tl, androidx.compose.ui.geometry.Size(wPx, h), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                x += wPx + 2.dp.toPx()
            }
        }
        val text = when {
            total == null || total <= 45.0 -> "Empty bar (45 lb)"
            else -> "Each side: " + plates.joinToString(" + ") { fmtNum(it) } + " lb" + (if (left > 0) "  (+${fmtNum(left)} lb can't be made)" else "")
        }
        Text(text, style = T.Footnote, color = Ink.TextMid, modifier = Modifier.padding(top = 2.dp))
    }
}
