package com.sajid.freefall.agent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** A small yellow arrow whose tip (the top left corner) marks where Jarvis is acting. */
class PointerView(context: Context) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 214, 10) }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(60, 40, 0)
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val arrow = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        arrow.reset()
        arrow.moveTo(w * 0.04f, h * 0.04f)
        arrow.lineTo(w * 0.86f, h * 0.52f)
        arrow.lineTo(w * 0.52f, h * 0.60f)
        arrow.lineTo(w * 0.70f, h * 0.90f)
        arrow.lineTo(w * 0.52f, h * 0.97f)
        arrow.lineTo(w * 0.34f, h * 0.67f)
        arrow.lineTo(w * 0.08f, h * 0.90f)
        arrow.close()
        edge.strokeWidth = w * 0.07f
        canvas.drawPath(arrow, edge)
        canvas.drawPath(arrow, fill)
    }
}
