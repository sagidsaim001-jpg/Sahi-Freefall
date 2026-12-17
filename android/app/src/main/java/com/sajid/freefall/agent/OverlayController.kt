package com.sajid.freefall.agent

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.sajid.freefall.JarvisApp
import com.sajid.freefall.core.ConfirmRequest

/** Floating STOP button and confirmation card shown over other apps by the accessibility service. */
class OverlayController(private val service: AccessibilityService) {
    private val windows = service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager
    private var stop: View? = null
    private var card: View? = null

    private fun dp(v: Int) = (v * service.resources.displayMetrics.density).toInt()

    private fun params(width: Int, gravity: Int) = WindowManager.LayoutParams(
        width, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply { this.gravity = gravity }

    private fun background(color: Int, stroke: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(18).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun button(label: String, color: Int, click: () -> Unit) = Button(service).apply {
        text = label
        setTextColor(Color.WHITE)
        isAllCaps = false
        background = background(color, Color.TRANSPARENT)
        setOnClickListener { click() }
    }

    fun showStop(show: Boolean) {
        if (!show) {
            stop?.let { runCatching { windows.removeView(it) } }
            stop = null
            return
        }
        if (stop != null) return
        val view = button("■ STOP JARVIS", Color.rgb(176, 32, 56)) { JarvisApp.controller(service).stopTask("Stopped by the user.") }
        view.textSize = 12f
        view.setPadding(dp(12), 0, dp(12), 0)
        val p = params(WindowManager.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL)
        if (runCatching { windows.addView(view, p) }.isSuccess) stop = view
    }

    fun showConfirmation(request: ConfirmRequest, onAnswer: (Boolean) -> Unit) {
        hideConfirmation()
        val view = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = background(Color.rgb(12, 18, 34), Color.rgb(34, 211, 238))
        }
        fun line(text: String, size: Float, color: Int) = view.addView(TextView(service).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            setPadding(0, dp(3), 0, dp(3))
        })
        line("Confirm: ${request.action}", 17f, Color.WHITE)
        line("App: ${appName(request.appPackage)}", 13f, Color.rgb(148, 197, 255))
        line(request.details.take(400), 14f, Color.WHITE)
        line(request.reason, 12f, Color.rgb(251, 191, 36))
        val row = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        val weight = LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(4), dp(8), dp(4), 0) }
        row.addView(button("Cancel", Color.rgb(55, 65, 90)) { onAnswer(false) }, weight)
        row.addView(button("Confirm", Color.rgb(8, 130, 160)) { onAnswer(true) }, LinearLayout.LayoutParams(weight))
        view.addView(row)
        // Ignore taps that arrive while another window covers the card.
        view.filterTouchesWhenObscured = true
        if (runCatching { windows.addView(view, params(WindowManager.LayoutParams.MATCH_PARENT, Gravity.BOTTOM)) }.isSuccess) card = view
    }

    fun appName(pkg: String): String = runCatching {
        val pm = service.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    fun hideConfirmation() {
        card?.let { runCatching { windows.removeView(it) } }
        card = null
    }

    fun setPassThrough(enabled: Boolean) {
        stop?.visibility = if (enabled) View.GONE else View.VISIBLE
    }

    fun hideAll() {
        showStop(false)
        hideConfirmation()
    }
}
