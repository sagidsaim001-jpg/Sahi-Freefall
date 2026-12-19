package com.sajid.freefall.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.sajid.freefall.agent.OrbState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class Particle(val radius: Float, val phase: Float, val tilt: Float, val laps: Int)

/**
 * The AI core: a lit sphere with orbiting particles. [level] is read inside the draw
 * pass, so loudness changes redraw the canvas without recomposing anything.
 */
@Composable
fun JarvisOrb(state: OrbState, level: () -> Float, eco: Boolean, modifier: Modifier = Modifier) {
    val color by animateColorAsState(
        when (state) {
            OrbState.IDLE -> Electric
            OrbState.LISTENING -> Cyan
            OrbState.THINKING -> Violet
            OrbState.EXECUTING -> Mint
            OrbState.SPEAKING -> Cyan
            OrbState.PAUSED -> Amber
            OrbState.ERROR -> Danger
        },
        tween(450), label = "orbColor",
    )
    val period = when (state) {
        OrbState.EXECUTING -> 2200
        OrbState.THINKING -> 4000
        OrbState.LISTENING, OrbState.SPEAKING -> 6000
        else -> 11000
    }
    val transition = rememberInfiniteTransition(label = "orb")
    val turn by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(period, easing = LinearEasing)), label = "turn")
    val breath by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "breath")
    val loud by animateFloatAsState(
        if (state == OrbState.LISTENING || state == OrbState.SPEAKING) 1f else 0f, tween(300), label = "loud",
    )
    // Every change of state gives the sphere a small springy pop.
    val pop = remember { Animatable(1f) }
    LaunchedEffect(state) {
        pop.snapTo(1.14f)
        pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    val particles = remember(eco) {
        val r = Random(7)
        List(if (eco) 18 else 56) { Particle(1.05f + r.nextFloat() * 0.55f, r.nextFloat(), r.nextFloat(), 1 + r.nextInt(3)) }
    }

    Canvas(modifier.testTag("orb").semantics { contentDescription = "SAiM is ${state.name.lowercase()}" }) {
        val volume = (level() * 7f).coerceIn(0f, 1f) * loud
        val center = Offset(size.width / 2, size.height / 2)
        val core = size.minDimension * 0.24f * (1f + 0.05f * breath + 0.18f * volume) * pop.value
        val tau = (2 * PI).toFloat()

        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.34f + 0.2f * volume), Color.Transparent), center, core * 2.3f),
            core * 2.3f, center,
        )
        if (state == OrbState.LISTENING) {
            for (i in 0 until 3) {
                val p = (turn * 3 + i / 3f) % 1f
                drawCircle(color.copy(alpha = (1 - p) * 0.45f), core * (1.1f + p * 1.0f), center, style = Stroke(2.5f))
            }
        }
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f), color, Violet.copy(alpha = 0.55f), Night),
                center - Offset(core * 0.28f, core * 0.32f), core * 1.5f,
            ),
            core, center,
        )
        if (state == OrbState.LISTENING || state == OrbState.SPEAKING) {
            val bars = if (eco) 20 else 36
            for (i in 0 until bars) {
                val angle = i * tau / bars
                val wave = (sin(turn * tau * 12 + i * 0.9f) + 1f) / 2f
                val inner = core * 1.08f
                val outer = inner + core * (0.08f + 0.6f * wave * (0.25f + 0.75f * volume))
                val direction = Offset(cos(angle), sin(angle))
                drawLine(
                    if (i % 2 == 0) color else Violet,
                    center + direction * inner, center + direction * outer,
                    strokeWidth = core * 0.06f, cap = StrokeCap.Round,
                )
            }
        }
        // Tilted rings give the sphere depth.
        for (i in 0 until 3) {
            val start = turn * 360f * (if (i % 2 == 0) 1 else -1) + i * 120f
            val w = core * (2.5f + i * 0.22f)
            val h = w * (0.34f + 0.2f * i)
            drawArc(
                color.copy(alpha = 0.55f - 0.12f * i), start, if (state == OrbState.ERROR) 60f else 150f, false,
                Offset(center.x - w / 2, center.y - h / 2), Size(w, h), style = Stroke(3f, cap = StrokeCap.Round),
            )
        }
        val speed = if (state == OrbState.PAUSED || state == OrbState.ERROR) 0f else 1f
        for (p in particles) {
            val a = (p.phase + turn * p.laps * speed) * tau
            val r = core * p.radius * (1f + 0.12f * volume)
            val y = sin(a) * r * (0.35f + 0.65f * p.tilt)
            val depth = (sin(a) + 1f) / 2f
            drawCircle(color.copy(alpha = 0.25f + 0.65f * depth), 1.5f + 3f * depth, center + Offset(cos(a) * r, y))
        }
        if (state == OrbState.SPEAKING || state == OrbState.LISTENING) {
            val wave = Path()
            val width = size.width * 0.82f
            val left = center.x - width / 2
            val amp = core * (0.04f + 0.55f * volume)
            val steps = if (eco) 40 else 90
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val window = sin(t * PI).toFloat()
                val y = center.y + sin(t * 22f + turn * tau * 4) * amp * window
                if (i == 0) wave.moveTo(left, y) else wave.lineTo(left + width * t, y)
            }
            drawPath(wave, Color.White.copy(alpha = 0.8f), style = Stroke(3f, cap = StrokeCap.Round))
        }
    }
}
