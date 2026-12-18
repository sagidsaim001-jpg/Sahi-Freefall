package com.sajid.freefall

import android.inputmethodservice.InputMethodService
import android.graphics.Color
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

/**
 * Optional shortcut IME. Android routes its events only to the focused text editor
 * after the user has explicitly enabled and selected this input method.
 */
class SaimKeyboardService : InputMethodService() {
    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        active = this
    }

    override fun onFinishInput() {
        if (active === this) active = null
        super.onFinishInput()
    }

    override fun onCreateInputView(): View {
        val scroll = HorizontalScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.rgb(20, 27, 42))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(6, 6, 6, 6)
        }
        val shortcuts = listOf(
            "Ctrl+A" to "select_all", "Copy" to "copy", "Cut" to "cut", "Paste" to "paste",
            "Undo" to "undo", "Redo" to "redo", "Find" to "find", "Save" to "save",
            "Tab" to "tab", "Enter" to "enter", "Esc" to "escape",
        )
        shortcuts.forEach { (label, shortcut) ->
            row.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setTextColor(Color.WHITE)
                setOnClickListener { dispatch(shortcut) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)))
        }
        scroll.addView(row)
        return scroll
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun dispatch(shortcut: String): Boolean = send(currentInputConnection, shortcut)

    companion object {
        @Volatile private var active: SaimKeyboardService? = null

        fun sendShortcut(shortcut: String): Boolean {
            val service = active ?: return false
            return send(service.currentInputConnection, shortcut)
        }

        private fun send(connection: android.view.inputmethod.InputConnection?, shortcut: String): Boolean {
            if (connection == null) return false
            val mapping = when (shortcut) {
                "select_all" -> KeyEvent.KEYCODE_A to KeyEvent.META_CTRL_ON
                "copy" -> KeyEvent.KEYCODE_C to KeyEvent.META_CTRL_ON
                "cut" -> KeyEvent.KEYCODE_X to KeyEvent.META_CTRL_ON
                "paste" -> KeyEvent.KEYCODE_V to KeyEvent.META_CTRL_ON
                "undo" -> KeyEvent.KEYCODE_Z to KeyEvent.META_CTRL_ON
                "redo" -> KeyEvent.KEYCODE_Y to KeyEvent.META_CTRL_ON
                "find" -> KeyEvent.KEYCODE_F to KeyEvent.META_CTRL_ON
                "save" -> KeyEvent.KEYCODE_S to KeyEvent.META_CTRL_ON
                "tab" -> KeyEvent.KEYCODE_TAB to 0
                "enter" -> KeyEvent.KEYCODE_ENTER to 0
                "escape" -> KeyEvent.KEYCODE_ESCAPE to 0
                "backspace" -> KeyEvent.KEYCODE_DEL to 0
                "delete" -> KeyEvent.KEYCODE_FORWARD_DEL to 0
                "left" -> KeyEvent.KEYCODE_DPAD_LEFT to 0
                "right" -> KeyEvent.KEYCODE_DPAD_RIGHT to 0
                "up" -> KeyEvent.KEYCODE_DPAD_UP to 0
                "down" -> KeyEvent.KEYCODE_DPAD_DOWN to 0
                "home" -> KeyEvent.KEYCODE_MOVE_HOME to 0
                "end" -> KeyEvent.KEYCODE_MOVE_END to 0
                else -> return false
            }
            val now = SystemClock.uptimeMillis()
            val (code, meta) = mapping
            val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags)
            val up = KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0, meta,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags)
            val downSent = connection.sendKeyEvent(down)
            val upSent = connection.sendKeyEvent(up)
            return downSent && upSent
        }
    }
}
