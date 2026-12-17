package com.sajid.freefall.core

/** A remote button. Some vendors report key code 0, so the scan code is kept too. */
data class RemoteKey(val keyCode: Int, val scanCode: Int) {
    fun matches(code: Int, scan: Int) = if (keyCode != 0) code == keyCode else code == 0 && scan == scanCode && scan != 0
}

object RemoteKeyPolicy {
    /** Buttons the remote needs for normal use, or that Android keeps for itself. Values are KeyEvent codes. */
    private val reserved = setOf(
        3, 4, // Home, Back
        19, 20, 21, 22, 23, 66, 160, // D-pad, Select, Enter
        24, 25, 164, // volume and mute
        26, 223, 224, // power, sleep, wake
    )

    fun isAssignable(keyCode: Int, scanCode: Int) = keyCode !in reserved && !(keyCode == 0 && scanCode == 0)
}

/**
 * Turns raw events for the assigned button into single presses. Holding the button, or a remote
 * that repeats quickly, activates Jarvis once. Other buttons are never consumed.
 */
class RemoteKeyGate(private val debounceMs: Long = 800) {
    data class Result(val consume: Boolean, val activate: Boolean)

    private var lastActivation: Long? = null

    fun onKey(assigned: RemoteKey?, down: Boolean, repeat: Int, keyCode: Int, scanCode: Int, now: Long): Result {
        if (assigned == null || !assigned.matches(keyCode, scanCode)) return PASS
        if (!down || repeat > 0) return Result(consume = true, activate = false)
        val last = lastActivation
        if (last != null && now - last < debounceMs) return Result(consume = true, activate = false)
        lastActivation = now
        return Result(consume = true, activate = true)
    }

    private companion object {
        val PASS = Result(consume = false, activate = false)
    }
}
