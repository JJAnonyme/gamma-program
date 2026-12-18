package trainer.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private class Burst(val x: Float, val y: Float, val start: Float, val color: Color, val rays: Int, val reach: Float, val tilt: Float)

/**
 * A small celebration when a workout is finished, in Material's flat geometric style: four little
 * bursts of rounded strokes (two red, two faint steel blue) around a short "Workout complete".
 * Plays once for each new [trigger] (a timestamp), then draws nothing.
 */
@Composable
fun Celebration(trigger: Long, title: String = "Workout complete", frozenAt: Float? = null) {
    if (trigger == 0L) return
    // Only right after finishing, not when the app is reopened later.
    if (frozenAt == null && System.currentTimeMillis() - trigger > 10_000) return
    val t = remember(trigger) { Animatable(frozenAt ?: 0f) }
    LaunchedEffect(trigger) { if (frozenAt == null) t.animateTo(1f, tween(1700, easing = LinearEasing)) }
    if (t.value >= 1f) return

    val bursts = remember(trigger) {
        val r = Random(trigger)
        // Four small bursts around the title: two red, two faint blue. Cute, not a light show.
        val spots = listOf(0.28f to 0.30f, 0.72f to 0.26f, 0.38f to 0.62f, 0.66f to 0.58f)
        spots.mapIndexed { i, (x, y) ->
            val blue = i == 1 || i == 2
            Burst(
                x = x + (r.nextFloat() - 0.5f) * 0.06f,
                y = y + (r.nextFloat() - 0.5f) * 0.05f,
                start = i * 0.11f,
                color = if (blue) Ink.Blue.copy(alpha = 0.5f) else Ink.RedBright,
                rays = 8,
                reach = if (blue) 0.09f else 0.11f,
                tilt = r.nextFloat() * (2 * PI.toFloat()),
            )
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { bursts.forEach { drawBurst(it, t.value) } }
        // Title fades in, then out with the last sparks.
        val a = when {
            t.value < 0.15f -> t.value / 0.15f
            t.value > 0.75f -> (1f - t.value) / 0.25f
            else -> 1f
        }.coerceIn(0f, 1f)
        Column(Modifier.graphicsLayer { alpha = a; translationY = (1f - a) * 24f }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = T.Title2, color = Ink.Text)
        }
    }
}

private fun DrawScope.drawBurst(b: Burst, time: Float) {
    val life = 0.62f
    val p = ((time - b.start) / life).coerceIn(0f, 1f)
    if (p <= 0f || p >= 1f) return
    val ease = 1f - (1f - p).pow(3)              // fast out, slow stop
    val fade = if (p < 0.7f) 1f else (1f - p) / 0.3f
    val c = Offset(b.x * size.width, b.y * size.height)
    val reach = b.reach * size.width
    val stroke = 2.4f * density * (1f - p * 0.6f)
    for (i in 0 until b.rays) {
        val ang = b.tilt + i * (2 * PI.toFloat() / b.rays)
        val dir = Offset(cos(ang), sin(ang))
        val outer = reach * ease
        val inner = outer * (0.35f + 0.6f * p)       // the stroke shortens as it flies
        val gravity = Offset(0f, 8f * density * p * p)
        val from = c + dir * inner + gravity
        val to = c + dir * outer + gravity
        drawLine(b.color.copy(alpha = b.color.alpha * fade), from, to, stroke, cap = StrokeCap.Round)
        // Dot past the tip on every other ray, Material confetti style.
        if (i % 2 == 0) drawCircle(b.color.copy(alpha = b.color.alpha * fade), stroke * 0.9f, c + dir * (outer + 6f * density) + gravity)
    }
    // Small ring at the centre that expands and fades early.
    if (p < 0.35f) {
        val rp = p / 0.35f
        drawCircle(
            b.color.copy(alpha = b.color.alpha * (1f - rp)), reach * 0.18f * rp, c,
            style = androidx.compose.ui.graphics.drawscope.Stroke(2f * density),
        )
    }
}
