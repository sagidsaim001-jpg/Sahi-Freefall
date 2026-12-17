package com.sajid.freefall.agent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.SystemClock
import android.view.View
import com.sajid.freefall.core.OrbPhase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The small floating orb, drawn on a plain Canvas so it needs no Compose host in an overlay window.
 * It redraws at about 12 frames a second when idle and 30 while working; with eco on, idle is static.
 */
class OrbView(context: Context, private val level: () -> Float, private val eco: () -> Boolean) : View(context) {
    /** Draws the small liquid blob used by the compact phone indicator instead of the orb. */
    var blob = false
    private val outline = Path()
    /** Set once the idle orb has faded: no more redraws until it wakes. */
    var still = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var phase: OrbPhase = OrbPhase.IDLE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val check = Path()
    private var glow: Shader? = null
    private var body: Shader? = null
    private var sweep: Shader? = null
    private var shaderPhase: OrbPhase? = null

    private fun color(p: OrbPhase) = when (p) {
        OrbPhase.IDLE, OrbPhase.LISTENING -> CYAN
        OrbPhase.THINKING, OrbPhase.EXECUTING -> VIOLET
        OrbPhase.WAITING -> AMBER
        OrbPhase.COMPLETED -> MINT
        OrbPhase.ERROR -> RED
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        shaderPhase = null
    }

    private fun shaders(cx: Float, cy: Float, r: Float) {
        if (shaderPhase == phase) return
        shaderPhase = phase
        val c = color(phase)
        glow = RadialGradient(cx, cy, r, intArrayOf(c and 0x66FFFFFF, c and 0x00FFFFFF), floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP)
        body = RadialGradient(cx - r * 0.2f, cy - r * 0.25f, r, intArrayOf(c, BLUE, VIOLET), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        sweep = SweepGradient(cx, cy, intArrayOf(Color.TRANSPARENT, c, Color.WHITE), null)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val half = minOf(width, height) / 2f
        if (half <= 0f) return
        shaders(cx, cy, half)
        val animate = !((still || eco()) && phase == OrbPhase.IDLE)
        val time = if (animate) SystemClock.uptimeMillis() else 0L
        val breath = sin((time % 2600) / 2600.0 * 2 * PI).toFloat()
        val volume = if (phase == OrbPhase.LISTENING) (level() * 7f).coerceIn(0f, 1f) else 0f
        if (blob) {
            drawBlob(canvas, cx, cy, half, time, volume)
            if (animate && phase != OrbPhase.ERROR) postInvalidateDelayed(33L)
            return
        }
        val core = half * (0.62f + 0.025f * breath + 0.07f * volume)

        paint.style = Paint.Style.FILL
        paint.shader = glow
        canvas.drawCircle(cx, cy, half, paint)
        paint.shader = body
        canvas.drawCircle(cx, cy, core, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = half * 0.08f
        bounds.set(cx - half * 0.82f, cy - half * 0.82f, cx + half * 0.82f, cy + half * 0.82f)
        when (phase) {
            OrbPhase.LISTENING -> {
                val p = (time % 1200) / 1200f
                paint.color = CYAN
                paint.alpha = ((1 - p) * 200).toInt()
                canvas.drawCircle(cx, cy, core + (half * 0.95f - core) * p, paint)
            }
            OrbPhase.THINKING -> {
                canvas.save()
                canvas.rotate((time % 1400) / 1400f * 360f, cx, cy)
                paint.shader = sweep
                canvas.drawCircle(cx, cy, half * 0.82f, paint)
                paint.shader = null
                canvas.restore()
            }
            OrbPhase.EXECUTING -> {
                paint.color = Color.WHITE
                val start = (time % 900) / 900f * 360f
                canvas.drawArc(bounds, start, 70f + 60f * (breath + 1f), false, paint)
            }
            OrbPhase.WAITING, OrbPhase.ERROR, OrbPhase.COMPLETED -> {
                paint.color = color(phase)
                canvas.drawCircle(cx, cy, half * 0.82f, paint)
            }
            OrbPhase.IDLE -> Unit
        }

        if (phase == OrbPhase.LISTENING) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = half * 0.05f
            for (i in 0 until BARS) {
                val angle = i * 2 * PI / BARS
                val wave = (sin(time / 110.0 + i * 0.9) + 1).toFloat() / 2f
                val inner = core + half * 0.05f
                val outer = inner + half * (0.04f + 0.24f * wave * (0.25f + 0.75f * volume))
                val dx = cos(angle).toFloat()
                val dy = sin(angle).toFloat()
                paint.color = if (i % 2 == 0) CYAN else VIOLET
                canvas.drawLine(cx + dx * inner, cy + dy * inner, cx + dx * outer, cy + dy * outer, paint)
            }
        }

        paint.color = Color.WHITE
        paint.strokeWidth = half * 0.09f
        when (phase) {
            OrbPhase.COMPLETED -> {
                check.reset()
                check.moveTo(cx - core * 0.42f, cy)
                check.lineTo(cx - core * 0.1f, cy + core * 0.32f)
                check.lineTo(cx + core * 0.45f, cy - core * 0.3f)
                canvas.drawPath(check, paint)
            }
            OrbPhase.ERROR, OrbPhase.WAITING -> {
                paint.style = Paint.Style.FILL
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = core * 1.3f
                paint.isFakeBoldText = true
                canvas.drawText(if (phase == OrbPhase.ERROR) "!" else "?", cx, cy + core * 0.45f, paint)
            }
            else -> {
                // Microphone glyph.
                paint.style = Paint.Style.FILL
                bounds.set(cx - core * 0.17f, cy - core * 0.52f, cx + core * 0.17f, cy + core * 0.12f)
                canvas.drawRoundRect(bounds, core * 0.17f, core * 0.17f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = core * 0.11f
                bounds.set(cx - core * 0.34f, cy - core * 0.34f, cx + core * 0.34f, cy + core * 0.3f)
                canvas.drawArc(bounds, 0f, 180f, false, paint)
                canvas.drawLine(cx, cy + core * 0.3f, cx, cy + core * 0.5f, paint)
                if (phase == OrbPhase.LISTENING) {
                    for (side in intArrayOf(-1, 1)) {
                        for (i in 0..1) {
                            val x = cx + side * core * (0.55f + 0.18f * i)
                            val wave = sin(time / 90.0 + i * 1.7).toFloat()
                            val len = core * (0.08f + (0.3f - 0.1f * i) * volume * (0.7f + 0.3f * wave))
                            canvas.drawLine(x, cy - len, x, cy + len, paint)
                        }
                    }
                }
            }
        }

        if (animate && phase != OrbPhase.ERROR) postInvalidateDelayed(if (phase == OrbPhase.IDLE) 80L else 33L)
    }

    /** A soft shape that ripples with the voice, with three level bars inside. */
    private fun drawBlob(canvas: Canvas, cx: Float, cy: Float, half: Float, time: Long, volume: Float) {
        val t = time / 420.0
        outline.reset()
        for (i in 0..BLOB_POINTS) {
            val a = i * 2 * PI / BLOB_POINTS
            val ripple = sin(2 * a + t) * 0.6 + sin(3 * a - t * 1.4) * 0.4
            val r = half * (0.78f + (0.05f + 0.12f * volume) * ripple.toFloat())
            val x = cx + r * cos(a).toFloat()
            val y = cy + r * sin(a).toFloat()
            if (i == 0) outline.moveTo(x, y) else outline.lineTo(x, y)
        }
        outline.close()
        paint.style = Paint.Style.FILL
        paint.shader = body
        canvas.drawPath(outline, paint)
        paint.shader = null

        paint.color = Color.WHITE
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = half * 0.11f
        for (i in -1..1) {
            val wave = (sin(time / 120.0 + i * 1.9) + 1).toFloat() / 2f
            val length = half * (0.08f + 0.26f * wave * (0.2f + 0.8f * volume))
            val x = cx + i * half * 0.24f
            canvas.drawLine(x, cy - length, x, cy + length, paint)
        }
    }

    private companion object {
        const val BLOB_POINTS = 60
        const val BARS = 24
        val CYAN = 0xFF22D3EE.toInt()
        val BLUE = 0xFF3B82F6.toInt()
        val VIOLET = 0xFF8B5CF6.toInt()
        val AMBER = 0xFFFBBF24.toInt()
        val MINT = 0xFF34D399.toInt()
        val RED = 0xFFF43F5E.toInt()
    }
}
