package com.sajid.freefall.core

object AudioMath {
    /** RMS of PCM16LE audio, 0..1. */
    fun level(pcm: ByteArray, length: Int = pcm.size): Float {
        var sum = 0.0
        var i = 0
        while (i + 1 < length) {
            val v = (pcm[i].toInt() and 0xff) or (pcm[i + 1].toInt() shl 8)
            sum += v.toDouble() * v
            i += 2
        }
        val n = length / 2
        return if (n == 0) 0f else (Math.sqrt(sum / n) / 32768.0).toFloat()
    }
}

/** Energy endpoint used only to time latency; Gemini's server VAD decides the actual turns. */
class SpeechEndpoint(private val threshold: Float = 0.02f, private val silenceMs: Long = 500) {
    sealed interface Event {
        data object Started : Event
        data class Ended(val lastVoiceAt: Long) : Event
    }

    private var speaking = false
    private var lastVoiceAt = 0L

    fun update(level: Float, now: Long): Event? {
        if (level >= threshold) {
            lastVoiceAt = now
            if (!speaking) {
                speaking = true
                return Event.Started
            }
        } else if (speaking && now - lastVoiceAt >= silenceMs) {
            speaking = false
            return Event.Ended(lastVoiceAt)
        }
        return null
    }
}

/** Drops screen frames that look the same as the last one sent. Input is a small grayscale grid. */
class FrameGate(private val meanThreshold: Double = 1.5, private val cellThreshold: Int = 24) {
    private var last: IntArray? = null

    fun shouldSend(grid: IntArray): Boolean {
        val prev = last
        if (prev != null && prev.size == grid.size) {
            var sum = 0L
            var max = 0
            for (i in grid.indices) {
                val d = Math.abs(grid[i] - prev[i])
                sum += d
                if (d > max) max = d
            }
            if (sum.toDouble() / grid.size < meanThreshold && max < cellThreshold) return false
        }
        last = grid.copyOf()
        return true
    }

    fun reset() { last = null }
}
