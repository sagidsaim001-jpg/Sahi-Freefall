package com.sajid.freefall.agent

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Non-interactive overlay for temporary visual guidance. It never captures touches. */
class AnnotationView(context: Context) : View(context) {
    data class Mark(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Int)

    private val marks = ArrayList<Mark>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun add(x1: Int, y1: Int, x2: Int, y2: Int, colorName: String) {
        val color = when (colorName) {
            "red" -> Color.RED
            "green" -> Color.GREEN
            "blue" -> Color.CYAN
            "white" -> Color.WHITE
            else -> Color.YELLOW
        }
        if (marks.size >= 40) marks.removeAt(0)
        marks += Mark(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), color)
        invalidate()
    }

    fun clear() {
        marks.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        marks.forEach { mark ->
            paint.color = mark.color
            paint.strokeWidth = 5f * density
            canvas.drawLine(mark.x1, mark.y1, mark.x2, mark.y2, paint)
            val angle = kotlin.math.atan2(mark.y2 - mark.y1, mark.x2 - mark.x1)
            val head = 14f * density
            val leftCos = kotlin.math.cos(angle - 0.55).toFloat()
            val leftSin = kotlin.math.sin(angle - 0.55).toFloat()
            val rightCos = kotlin.math.cos(angle + 0.55).toFloat()
            val rightSin = kotlin.math.sin(angle + 0.55).toFloat()
            val path = Path().apply {
                moveTo(mark.x2, mark.y2)
                lineTo(mark.x2 - head * leftCos, mark.y2 - head * leftSin)
                moveTo(mark.x2, mark.y2)
                lineTo(mark.x2 - head * rightCos, mark.y2 - head * rightSin)
            }
            canvas.drawPath(path, paint)
        }
    }
}
