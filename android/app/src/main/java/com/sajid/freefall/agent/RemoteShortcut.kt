package com.sajid.freefall.agent

import android.view.KeyEvent
import com.sajid.freefall.core.RemoteKey
import com.sajid.freefall.core.RemoteKeyGate
import com.sajid.freefall.core.RemoteKeyPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * One assignable TV remote button, delivered by the Accessibility service's key filter.
 * A button counts as supported only after its event has actually reached that filter.
 */
class RemoteShortcut(
    private val settings: Settings,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val onFilteringChanged: () -> Unit,
) {
    enum class Mode { NORMAL, CAPTURE, TEST }

    data class State(
        val mode: Mode = Mode.NORMAL,
        val detected: RemoteKey? = null,
        val message: String = "",
        val assigned: RemoteKey? = null,
        val enabled: Boolean = true,
    )

    private val _state = MutableStateFlow(State(assigned = settings.remoteKey, enabled = settings.remoteEnabled))
    val state: StateFlow<State> = _state.asStateFlow()

    private val gate = RemoteKeyGate()
    private var timeout: Job? = null
    private val consumedDown = HashSet<Pair<Int, Int>>()

    /** Key filtering is requested only while it is needed. */
    val needsFiltering: Boolean
        get() = _state.value.mode != Mode.NORMAL || (settings.remoteEnabled && settings.remoteKey != null)

    fun name(key: RemoteKey): String {
        val label = if (key.keyCode == 0) "UNKNOWN" else KeyEvent.keyCodeToString(key.keyCode).removePrefix("KEYCODE_")
        return "$label (key code ${key.keyCode}, scan code ${key.scanCode})"
    }

    fun startCapture() = listen(Mode.CAPTURE, "Press the remote button you want to assign to Jarvis.", 20_000, NOT_DELIVERED)

    fun startTest() {
        if (settings.remoteKey == null) return publish(Mode.NORMAL, message = "No button is assigned yet.")
        listen(Mode.TEST, "Press your assigned button now.", 15_000, "Test failed. $NOT_DELIVERED")
    }

    fun confirm() {
        val key = _state.value.detected ?: return
        settings.remoteKey = key
        settings.remoteEnabled = true
        publish(Mode.NORMAL, message = "Saved. Use Test button to check it.")
    }

    fun cancel() = publish(Mode.NORMAL)

    fun reset() {
        settings.remoteKey = null
        publish(Mode.NORMAL, message = "Remote button removed.")
    }

    fun setEnabled(enabled: Boolean) {
        settings.remoteEnabled = enabled
        publish(_state.value.mode, _state.value.detected, _state.value.message)
    }

    private fun listen(mode: Mode, prompt: String, millis: Long, failure: String) {
        publish(mode, message = prompt)
        timeout = scope.launch {
            delay(millis)
            publish(Mode.NORMAL, message = failure)
        }
    }

    private fun publish(mode: Mode, detected: RemoteKey? = null, message: String = "") {
        timeout?.cancel()
        _state.value = State(mode, detected, message, settings.remoteKey, settings.remoteEnabled)
        onFilteringChanged()
    }

    /** Events from the Accessibility key filter. Returns true when the event must not reach other apps. */
    fun onServiceKey(event: KeyEvent, onPress: () -> Unit): Boolean {
        val id = event.keyCode to event.scanCode
        val down = event.action == KeyEvent.ACTION_DOWN
        // Swallow the release (and repeats) of a press that setup already took.
        if (id in consumedDown) {
            if (!down) consumedDown.remove(id)
            return true
        }
        val current = _state.value
        if (current.mode != Mode.NORMAL) {
            if (!down || event.repeatCount > 0) return false
            val key = RemoteKey(event.keyCode, event.scanCode)
            if (!RemoteKeyPolicy.isAssignable(event.keyCode, event.scanCode)) {
                if (current.mode == Mode.CAPTURE && event.keyCode !in NAVIGATION) {
                    _state.value = current.copy(message = "${name(key)} is reserved by Android or needed for the remote. Press another button.")
                }
                return false
            }
            if (current.mode == Mode.CAPTURE) {
                consumedDown += id
                publish(Mode.CAPTURE, key, "Detected ${name(key)}. Save this button?")
                return true
            }
            if (current.assigned?.matches(event.keyCode, event.scanCode) == true) {
                consumedDown += id
                publish(Mode.NORMAL, message = "Test passed: the button reached Jarvis. Try it from another app too.")
                return true
            }
            return false
        }
        if (!settings.remoteEnabled) return false
        val result = gate.onKey(settings.remoteKey, down, event.repeatCount, event.keyCode, event.scanCode, clock())
        if (result.activate) onPress()
        return result.consume
    }

    /** A key that reaches our own screen during setup was never offered to the Accessibility filter. */
    fun onActivityKey(event: KeyEvent) {
        val current = _state.value
        if (current.mode == Mode.NORMAL || current.detected != null || event.action != KeyEvent.ACTION_DOWN) return
        if (!RemoteKeyPolicy.isAssignable(event.keyCode, event.scanCode)) return
        publish(
            Mode.NORMAL,
            message = "${name(RemoteKey(event.keyCode, event.scanCode))} reached this screen but not the Accessibility key filter, " +
                "so it cannot open Jarvis from other apps. Choose another button, or use the Talk button on the Jarvis screen.",
        )
    }

    private companion object {
        val NAVIGATION = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK)
        const val NOT_DELIVERED =
            "No button press reached Jarvis. Check that Accessibility is on. System and manufacturer buttons are often " +
                "not available to apps; choose another button, or use the Talk button on the Jarvis screen."
    }
}
