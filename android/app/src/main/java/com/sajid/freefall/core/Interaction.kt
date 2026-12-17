package com.sajid.freefall.core

/** What the floating orb and its panel show. */
enum class OrbPhase(val label: String) {
    IDLE("Ready"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    EXECUTING("Executing"),
    WAITING("Waiting for your permission"),
    COMPLETED("Completed"),
    ERROR("Error");

    companion object {
        fun of(
            confirming: Boolean,
            error: Boolean,
            completed: Boolean,
            busy: Boolean,
            thinking: Boolean,
            micOn: Boolean,
        ): OrbPhase = when {
            confirming -> WAITING
            error -> ERROR
            completed -> COMPLETED
            busy -> EXECUTING
            thinking -> THINKING
            micOn -> LISTENING
            else -> IDLE
        }
    }
}

/**
 * Decides when a one-shot request started from the orb or the TV remote is over, so that the
 * microphone never stays open waiting for work nobody asked for. Times are in milliseconds.
 */
class InteractionTracker(start: Long) {
    enum class Decision { KEEP, COMPLETE, TIMEOUT }

    private var lastActivity = start
    private var hasRequest = false
    private var turnDone = false
    private var actionRan = false
    private var reply = ""

    /** Anything happened: speech, audio, an action starting or ending. */
    fun activity(now: Long) { lastActivity = now }

    /** The user said or typed something. */
    fun request(now: Long) {
        hasRequest = true
        turnDone = false
        reply = ""
        activity(now)
    }

    fun replyText(text: String, now: Long) {
        reply += text
        activity(now)
    }

    /** An action was queued. [changes] is false for actions that only read the screen. */
    fun action(changes: Boolean, now: Long) {
        hasRequest = true
        turnDone = false
        if (changes) actionRan = true
        activity(now)
    }

    /** A result went back to the model, which now continues the same turn. */
    fun awaitingModel(now: Long) {
        turnDone = false
        activity(now)
    }

    fun turnComplete(now: Long) {
        turnDone = true
        activity(now)
    }

    /** True when the assistant only asked a question and is waiting for the missing detail. */
    private val asking get() = !actionRan && reply.trim().let { it.endsWith("?") || it.endsWith("\u061F") }

    fun decide(now: Long, busy: Boolean, paused: Boolean, speaking: Boolean, confirming: Boolean): Decision {
        if (confirming || speaking) {
            activity(now)
            return Decision.KEEP
        }
        val quiet = now - lastActivity
        if (paused) return if (quiet > PAUSED_MS) Decision.TIMEOUT else Decision.KEEP
        if (busy) {
            activity(now)
            return Decision.KEEP
        }
        return when {
            !hasRequest -> if (quiet > SILENCE_MS) Decision.TIMEOUT else Decision.KEEP
            asking && turnDone -> if (quiet > ANSWER_MS) Decision.TIMEOUT else Decision.KEEP
            turnDone && quiet > SETTLE_MS -> Decision.COMPLETE
            quiet > STALLED_MS -> if (actionRan || reply.isNotEmpty()) Decision.COMPLETE else Decision.TIMEOUT
            else -> Decision.KEEP
        }
    }

    companion object {
        const val SETTLE_MS = 1_500L
        const val SILENCE_MS = 10_000L
        const val ANSWER_MS = 12_000L
        const val STALLED_MS = 15_000L
        const val PAUSED_MS = 30_000L
    }
}
