package com.sajid.freefall.core

/** Decides when an open microphone has waited long enough without a command. */
class MicIdle(start: Long, private val limitMs: Long = 45_000) {
    private var last = start

    /** The user spoke, or Jarvis is still working, speaking or asking. */
    fun active(now: Long) { last = now }

    fun expired(now: Long) = now - last >= limitMs
}
