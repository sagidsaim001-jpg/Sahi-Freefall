package com.sajid.freefall.core

enum class Metric(val label: String) {
    TRANSCRIPT("Speech to first transcript"),
    ENDPOINT("Speech endpoint detection"),
    FIRST_RESPONSE("End of speech to first AI response"),
    FIRST_TOOL("End of speech to first tool call"),
    FIRST_ACTION("End of speech to first action done"),
    ACTION("Action completion"),
    FRAME("Screen frame processing"),
    RECONNECT("WebSocket reconnection"),
}

/** Keeps the last samples of each measurement. Nothing is estimated: no samples, no numbers. */
class LatencyTracker(private val limit: Int = 200) {
    data class Stats(val count: Int, val median: Long, val p95: Long?)

    private val samples = HashMap<Metric, ArrayDeque<Long>>()

    @Synchronized
    fun record(metric: Metric, millis: Long) {
        if (millis < 0) return
        val q = samples.getOrPut(metric) { ArrayDeque() }
        q.addLast(millis)
        if (q.size > limit) q.removeFirst()
    }

    @Synchronized
    fun stats(metric: Metric): Stats? {
        val s = samples[metric]?.sorted() ?: return null
        if (s.isEmpty()) return null
        val median = if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        val p95 = if (s.size >= 20) s[Math.ceil(s.size * 0.95).toInt() - 1] else null
        return Stats(s.size, median, p95)
    }

    @Synchronized
    fun clear() = samples.clear()
}
