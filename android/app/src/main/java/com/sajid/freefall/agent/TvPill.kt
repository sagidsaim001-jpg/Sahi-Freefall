package com.sajid.freefall.agent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.SystemClock
import android.view.View
import com.sajid.freefall.core.OrbPhase
import kotlin.math.sin

/** Round dark badge with a glowing neon ring and a microphone, for the compact TV pill. */
internal class MicBadge(context: Context) : View(context) {
    var phase: OrbPhase = OrbPhase.IDLE
        set(value) {
            field = value
            invalidate()
        }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(8, 14, 38) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val d = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val r = d / 2f
        val error = phase == OrbPhase.ERROR
        val colors = if (error) intArrayOf(Color.rgb(244, 63, 94), Color.rgb(251, 146, 60), Color.rgb(244, 63, 94))
        else intArrayOf(Color.rgb(34, 211, 238), Color.rgb(59, 130, 246), Color.rgb(168, 85, 247), Color.rgb(34, 211, 238))
        val shader = SweepGradient(cx, cy, colors, null)
        glow.shader = shader
        glow.alpha = 110
        glow.strokeWidth = d * 0.09f
        canvas.drawCircle(cx, cy, r - d * 0.045f, glow)
        canvas.drawCircle(cx, cy, r - d * 0.1f, fill)
        ring.shader = shader
        ring.strokeWidth = d * 0.05f
        canvas.drawCircle(cx, cy, r - d * 0.1f, ring)

        glyph.style = Paint.Style.FILL
        val w = d * 0.20f
        rect.set(cx - w / 2, cy - d * 0.25f, cx + w / 2, cy + d * 0.07f)
        canvas.drawRoundRect(rect, w / 2, w / 2, glyph)
        glyph.style = Paint.Style.STROKE
        glyph.strokeWidth = d * 0.04f
        rect.set(cx - d * 0.16f, cy - d * 0.17f, cx + d * 0.16f, cy + d * 0.15f)
        canvas.drawArc(rect, 0f, 180f, false, glyph)
        canvas.drawLine(cx, cy + d * 0.15f, cx, cy + d * 0.25f, glyph)
        canvas.drawLine(cx - d * 0.08f, cy + d * 0.25f, cx + d * 0.08f, cy + d * 0.25f, glyph)
    }
}

/** A few neon bars that move while the microphone is listening, flat and dim otherwise. */
internal class WaveBars(context: Context) : View(context) {
    var active: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val shape = floatArrayOf(0.35f, 0.6f, 0.9f, 0.55f, 1f, 0.5f, 0.8f, 0.45f, 0.3f)
    private val colors = intArrayOf(
        Color.rgb(34, 211, 238), Color.rgb(34, 190, 240), Color.rgb(59, 130, 246), Color.rgb(96, 110, 246), Color.rgb(139, 92, 246),
        Color.rgb(168, 85, 247), Color.rgb(200, 80, 220), Color.rgb(226, 75, 190), Color.rgb(236, 72, 153),
    )

    override fun onDraw(canvas: Canvas) {
        val bar = width / (shape.size * 2f - 1f)
        val mid = height / 2f
        val t = SystemClock.uptimeMillis() / 1000f
        paint.strokeWidth = bar
        for (i in shape.indices) {
            val level = if (active) shape[i] * (0.45f + 0.55f * (0.5f + 0.5f * sin(t * 7f + i * 0.9f))) else 0.18f
            val half = maxOf(bar / 2f, height * 0.5f * level)
            paint.color = colors[i]
            paint.alpha = if (active) 255 else 110
            val x = bar / 2f + i * bar * 2f
            canvas.drawLine(x, mid - half + bar / 2f, x, mid + half - bar / 2f, paint)
        }
        if (active && isAttachedToWindow) postInvalidateOnAnimation()
    }
}
