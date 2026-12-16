package com.sajid.freefall

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Executes only a short allow-listed action plan after the user presses
 * the explicit "Review & run actions" button in the app.
 */
class AgentAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var stopRequested = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No keylogging or screen-content collection is done from events.
    }

    override fun onInterrupt() {
        stopApprovedActions()
    }

    fun runApprovedActions(actions: List<AgentAction>) {
        if (actions.isEmpty()) return
        stopApprovedActions()
        stopRequested = false
        actions.take(8).forEachIndexed { index, action ->
            handler.postDelayed({
                if (!stopRequested) performApprovedAction(action)
            }, index * 900L + 250L)
        }
    }

    fun stopApprovedActions() {
        stopRequested = true
        handler.removeCallbacksAndMessages(null)
    }

    private fun performApprovedAction(action: AgentAction) {
        when (action.type) {
            "tap" -> tap(action.x, action.y)
            "scroll" -> scroll(action.direction)
            "type" -> typeIntoFocusedField(action.text)
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            else -> Toast.makeText(this, "Unsupported action skipped.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun tap(x: Int, y: Int) {
        val metrics = displayMetrics()
        val safeX = x.coerceIn(1, (metrics.widthPixels - 2).coerceAtLeast(1)).toFloat()
        val safeY = y.coerceIn(1, (metrics.heightPixels - 2).coerceAtLeast(1)).toFloat()
        val path = Path().apply {
            moveTo(safeX, safeY)
            lineTo(safeX + 0.2f, safeY + 0.2f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        dispatchGesture(gesture, null, handler)
    }

    private fun scroll(direction: String) {
        val metrics = displayMetrics()
        val centerX = metrics.widthPixels / 2f
        val centerY = metrics.heightPixels / 2f
        val distanceX = metrics.widthPixels * 0.32f
        val distanceY = metrics.heightPixels * 0.30f
        val coords = when (direction) {
            "up" -> floatArrayOf(centerX, centerY + distanceY, centerX, centerY - distanceY)
            "down" -> floatArrayOf(centerX, centerY - distanceY, centerX, centerY + distanceY)
            "left" -> floatArrayOf(centerX + distanceX, centerY, centerX - distanceX, centerY)
            "right" -> floatArrayOf(centerX - distanceX, centerY, centerX + distanceX, centerY)
            else -> return
        }
        val path = Path().apply {
            moveTo(coords[0], coords[1])
            lineTo(coords[2], coords[3])
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 420))
            .build()
        dispatchGesture(gesture, null, handler)
    }

    private fun typeIntoFocusedField(value: String) {
        if (value.isBlank()) return
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused == null) {
            Toast.makeText(this, "No focused text field. Tap the field first.", Toast.LENGTH_SHORT).show()
            return
        }
        // Never type into password or secure fields, even if a model suggests it.
        if (focused.isPassword) {
            focused.recycle()
            Toast.makeText(this, "Text entry is blocked in password or secure fields.", Toast.LENGTH_LONG).show()
            return
        }
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value.take(280))
        }
        val success = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        focused.recycle()
        if (!success) {
            Toast.makeText(this, "This app does not allow assisted text entry here.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun displayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    override fun onDestroy() {
        stopApprovedActions()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: AgentAccessibilityService? = null
            private set
    }
}
