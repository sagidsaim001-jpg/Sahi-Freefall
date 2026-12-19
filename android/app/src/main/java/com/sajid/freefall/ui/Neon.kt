package com.sajid.freefall.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Palette of the neon home screen.
private val NeonCyan = Color(0xFF22E5F5)
private val NeonBlue = Color(0xFF2F6BFF)
private val NeonPurple = Color(0xFF9B4DFF)
private val NeonPink = Color(0xFFFF3DCB)
private val NeonOrange = Color(0xFFFF8A3D)
private val NeonRed = Color(0xFFFF2D55)
private val DeepNight = Color(0xFF040716)

/**
 * Dark navy background with slow neon waves and a few floating glowing dots.
 * One light-weight animation clock drives everything; it only redraws, it never recomposes.
 * With [animate] off (eco mode) the same picture is drawn once and stays still.
 */
@Composable
fun NeonBackground(modifier: Modifier = Modifier, animate: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val phase = neonClock(animate, 26000)
    Box(
        modifier.fillMaxSize().drawBehind { drawNeonWaves(phase()) },
        content = content,
    )
}

/** A repeating 0..1 value, or a constant when animations are off. Read it only while drawing. */
@Composable
private fun neonClock(animate: Boolean, millis: Int, reverse: Boolean = false): () -> Float {
    if (!animate) return { if (reverse) 0.5f else 0f }
    val value by rememberInfiniteTransition(label = "neon").animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(millis, easing = LinearEasing), if (reverse) RepeatMode.Reverse else RepeatMode.Restart),
        label = "clock",
    )
    return { value }
}

private fun DrawScope.drawNeonWaves(t: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF070B22), DeepNight, Color(0xFF05061A))))
    val a = (2 * PI * t).toFloat()
    val s1 = sin(a)
    val c1 = cos(a)

    // Top-right ribbon: blue into purple and pink.
    val top = Path().apply {
        moveTo(w * 0.62f, -h * 0.02f)
        cubicTo(w * (0.70f + 0.03f * s1), h * 0.07f, w * (0.82f + 0.03f * c1), h * 0.02f, w * 1.04f, h * 0.15f)
    }
    drawRibbon(top, w * 0.14f, listOf(NeonPink, NeonPurple, NeonBlue), Offset(w * 0.6f, 0f), Offset(w, h * 0.15f))

    // Left-middle ribbon: orange into purple.
    val left = Path().apply {
        moveTo(-w * 0.05f, h * (0.47f + 0.01f * c1))
        cubicTo(w * 0.12f, h * (0.42f + 0.012f * s1), w * 0.28f, h * 0.52f, w * 0.40f, h * 0.56f)
    }
    drawRibbon(left, w * 0.11f, listOf(NeonOrange, NeonPink, NeonPurple), Offset(0f, h * 0.45f), Offset(w * 0.4f, h * 0.56f))

    // Bottom ribbons: purple and blue.
    val bottom = Path().apply {
        moveTo(w * 1.05f, h * (0.90f + 0.008f * s1))
        cubicTo(w * 0.85f, h * 0.97f, w * (0.70f + 0.02f * c1), h * 0.96f, w * 0.55f, h * 1.03f)
    }
    drawRibbon(bottom, w * 0.12f, listOf(NeonPurple, NeonBlue, NeonCyan), Offset(w, h * 0.9f), Offset(w * 0.55f, h))
    val bottomLeft = Path().apply {
        moveTo(-w * 0.05f, h * 0.93f)
        cubicTo(w * 0.15f, h * (0.90f + 0.01f * c1), w * 0.25f, h * 0.99f, w * 0.34f, h * 1.03f)
    }
    drawRibbon(bottomLeft, w * 0.09f, listOf(NeonBlue, NeonPurple), Offset(0f, h * 0.9f), Offset(w * 0.34f, h))

    // Floating glowing dots (position, size, colour, speed).
    for ((i, p) in PARTICLES.withIndex()) {
        val ang = a * p.speed + i
        val cx = w * (p.x + 0.015f * sin(ang))
        val cy = h * (p.y + 0.012f * cos(ang * 0.8f))
        val r = w * p.r
        drawCircle(
            Brush.radialGradient(
                listOf(p.color.copy(alpha = 0.95f), p.color.copy(alpha = 0.35f), Color.Transparent),
                center = Offset(cx, cy), radius = r * 2.2f,
            ),
            radius = r * 2.2f, center = Offset(cx, cy),
        )
    }
}

private class Dot(val x: Float, val y: Float, val r: Float, val color: Color, val speed: Float)

private val PARTICLES = listOf(
    Dot(0.80f, 0.19f, 0.022f, NeonCyan, 1f),
    Dot(0.06f, 0.38f, 0.020f, NeonPurple, 2f),
    Dot(0.93f, 0.29f, 0.012f, NeonPink, 1f),
    Dot(0.10f, 0.88f, 0.018f, NeonCyan, 1f),
    Dot(0.92f, 0.74f, 0.010f, NeonBlue, 2f),
    Dot(0.50f, 0.34f, 0.008f, NeonBlue, 2f),
)

/** A soft glowing band made of a few strokes, widest and faintest first. No blur needed. */
private fun DrawScope.drawRibbon(path: Path, width: Float, colors: List<Color>, from: Offset, to: Offset) {
    val brush = Brush.linearGradient(colors, from, to, TileMode.Clamp)
    drawPath(path, brush, alpha = 0.10f, style = Stroke(width, cap = StrokeCap.Round))
    drawPath(path, brush, alpha = 0.18f, style = Stroke(width * 0.7f, cap = StrokeCap.Round))
    drawPath(path, brush, alpha = 0.40f, style = Stroke(width * 0.35f, cap = StrokeCap.Round))
    drawPath(path, brush, alpha = 0.90f, style = Stroke(width * 0.04f, cap = StrokeCap.Round))
}

/** The big round Start button with two rotating neon rings and a breathing glow. */
@Composable
fun NeonStartButton(size: Dp, modifier: Modifier = Modifier, animate: Boolean = true, onClick: () -> Unit) {
    val clock = neonClock(animate, 9000)
    val breath = neonClock(animate, 2600, reverse = true)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.size(size).scale(if (focused) 1.06f else 1f)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = this.size.minDimension / 2f
            val core = r * 0.78f
            val b = breath()
            // Breathing outer glow.
            drawCircle(
                Brush.radialGradient(
                    listOf(NeonBlue.copy(alpha = 0.28f + 0.2f * b), NeonPurple.copy(alpha = 0.12f + 0.1f * b), Color.Transparent),
                    center = c, radius = r * (1.0f + 0.04f * b),
                ),
                radius = r * (1.0f + 0.04f * b), center = c,
            )
            val deg = clock() * 360f
            val ringWidth = r * 0.025f
            // Two thin rings turning in opposite directions.
            rotate(deg, c) {
                drawArc(
                    Brush.sweepGradient(listOf(Color.Transparent, NeonCyan, Color.White, Color.Transparent, Color.Transparent), c),
                    0f, 360f, false, Offset(c.x - r * 0.93f, c.y - r * 0.93f), Size(r * 1.86f, r * 1.86f),
                    style = Stroke(ringWidth * 1.4f, cap = StrokeCap.Round),
                )
            }
            rotate(-deg * 1.4f, c) {
                drawArc(
                    Brush.sweepGradient(listOf(Color.Transparent, NeonPink, NeonPurple, Color.Transparent, Color.Transparent), c),
                    0f, 360f, false, Offset(c.x - r * 0.86f, c.y - r * 0.86f), Size(r * 1.72f, r * 1.72f),
                    style = Stroke(ringWidth * 1.8f, cap = StrokeCap.Round),
                )
            }
            // The button body.
            drawCircle(
                Brush.linearGradient(
                    listOf(Color(0xFF16E0EE), NeonBlue, NeonPurple),
                    Offset(c.x - core, c.y - core), Offset(c.x + core, c.y + core),
                ),
                radius = core, center = c,
            )
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(c.x - core * 0.3f, c.y - core * 0.5f), core),
                radius = core, center = c,
            )
            drawCircle(Color.White.copy(alpha = 0.75f), radius = core, center = c, style = Stroke(r * 0.012f))
            drawCircle(Color.White.copy(alpha = 0.25f), radius = core * 0.93f, center = c, style = Stroke(r * 0.008f))
            if (focused) drawCircle(Color.White, radius = r * 0.97f, center = c, style = Stroke(r * 0.03f))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(size * 0.17f)) {
                val p = Path().apply {
                    moveTo(0f, 0f); lineTo(this@Canvas.size.width, this@Canvas.size.height / 2f)
                    lineTo(0f, this@Canvas.size.height); close()
                }
                drawPath(p, Color(0xFF05060F), style = Fill)
            }
            Spacer(Modifier.height(size * 0.02f))
            Text("Start", color = Color.White, fontSize = (size.value * 0.19f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

enum class PillIcon { STOP, SCREEN, GEAR }

/**
 * A wide rounded pill: glossy gradient fill, glow, and a coloured border.
 * [animatedBorder] slides the border gradient slowly along the pill.
 */
@Composable
fun NeonPill(
    label: String,
    icon: PillIcon,
    fill: List<Color>,
    border: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 68.dp,
    fontSize: Float = 22f,
    animatedBorder: Boolean = false,
    animate: Boolean = true,
    onClick: () -> Unit,
) {
    val clock = neonClock(animate && animatedBorder, 5000)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.height(height).scale(if (focused) 1.05f else 1f)
            .onFocusChanged { focused = it.isFocused }
            .drawBehind {
                val corner = CornerRadius(this.size.height / 2f)
                // Cheap glow: a few widening, fading strokes.
                for (i in 3 downTo 1) {
                    drawRoundRect(border.first().copy(alpha = 0.07f * (4 - i)), Offset(-i * 3f, -i * 3f), Size(this.size.width + i * 6f, this.size.height + i * 6f), CornerRadius(this.size.height / 2f + i * 3f), style = Stroke(i * 4f))
                }
                if (fill.isNotEmpty()) {
                    drawRoundRect(Brush.verticalGradient(fill), cornerRadius = corner)
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), endY = this.size.height * 0.5f),
                        cornerRadius = corner,
                    )
                }
                val shift = clock() * this.size.width * 2f
                val brush = Brush.linearGradient(
                    border + border.first(), Offset(-shift, 0f), Offset(this.size.width - shift, 0f), TileMode.Repeated,
                )
                drawRoundRect(brush, cornerRadius = corner, style = Stroke(if (focused) 6f else 3.5f))
                if (focused) drawRoundRect(Color.White, cornerRadius = corner, style = Stroke(3f))
            }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val tint = if (icon == PillIcon.GEAR) NeonCyan else Color.White
            Canvas(Modifier.size(height * 0.52f)) { drawPillIcon(icon, tint) }
            Text(label, color = Color.White, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun DrawScope.drawPillIcon(icon: PillIcon, tint: Color) {
    val w = size.width
    val h = size.height
    when (icon) {
        PillIcon.STOP -> drawRoundRect(tint, Offset(w * 0.08f, h * 0.08f), Size(w * 0.84f, h * 0.84f), CornerRadius(w * 0.08f))
        PillIcon.SCREEN -> {
            val line = Stroke(w * 0.08f, cap = StrokeCap.Round)
            drawRoundRect(tint, Offset(w * 0.04f, h * 0.08f), Size(w * 0.92f, h * 0.62f), CornerRadius(w * 0.06f), style = line)
            drawLine(tint, Offset(w * 0.5f, h * 0.70f), Offset(w * 0.5f, h * 0.88f), w * 0.08f)
            drawLine(tint, Offset(w * 0.25f, h * 0.92f), Offset(w * 0.75f, h * 0.92f), w * 0.08f, StrokeCap.Round)
        }
        PillIcon.GEAR -> {
            val c = center
            val tooth = w * 0.13f
            for (i in 0 until 8) {
                rotate(i * 45f, c) { drawRoundRect(tint, Offset(c.x - tooth / 2, 0f), Size(tooth, h * 0.28f), CornerRadius(tooth / 3)) }
            }
            drawCircle(tint, w * 0.34f, c)
            drawCircle(Color(0xFF0A1030), w * 0.15f, c)
        }
    }
}

/** The small accessibility figure used next to the instruction text. */
@Composable
fun AccessibilityGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier.size(54.dp)) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.1f
        drawCircle(NeonCyan, w * 0.1f, Offset(w * 0.5f, h * 0.12f))
        drawLine(NeonCyan, Offset(w * 0.12f, h * 0.30f), Offset(w * 0.88f, h * 0.30f), stroke, StrokeCap.Round)
        drawLine(NeonCyan, Offset(w * 0.5f, h * 0.30f), Offset(w * 0.5f, h * 0.60f), stroke, StrokeCap.Round)
        drawLine(NeonCyan, Offset(w * 0.5f, h * 0.60f), Offset(w * 0.28f, h * 0.95f), stroke, StrokeCap.Round)
        drawLine(NeonCyan, Offset(w * 0.5f, h * 0.60f), Offset(w * 0.72f, h * 0.95f), stroke, StrokeCap.Round)
    }
}

/** The "ONLINE MODE" outlined badge. */
@Composable
fun ModeBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.drawBehind {
            val corner = CornerRadius(size.height / 2f)
            drawRoundRect(color.copy(alpha = 0.10f), cornerRadius = corner)
            drawRoundRect(color.copy(alpha = 0.25f), Offset(-3f, -3f), Size(size.width + 6f, size.height + 6f), CornerRadius(size.height / 2f + 3f), style = Stroke(6f))
            drawRoundRect(color, cornerRadius = corner, style = Stroke(3f))
        }.padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(14.dp).drawBehind { drawCircle(color) })
        Spacer(Modifier.width(10.dp))
        Text(text, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}
