package com.sajid.freefall.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Sequential executor. Each call starts as soon as it arrives and the previous one has finished.
 * A failure drops the steps queued behind it, because they depended on it.
 * All methods must be called on the scope's (single) thread.
 */
class ActionQueue(
    private val scope: CoroutineScope,
    private val execute: suspend (ToolCall) -> ToolResult,
    private val onStart: (ToolCall) -> Unit = {},
    private val onDone: (ToolCall, ToolResult) -> Unit,
    private val capacity: Int = 8,
) {
    private val pending = ArrayDeque<ToolCall>()
    private val paused = MutableStateFlow(false)
    private var worker: Job? = null
    private var current: ToolCall? = null

    val isPaused: Boolean get() = paused.value
    val isBusy: Boolean get() = current != null || pending.isNotEmpty()
    fun status(): Map<String, Any?> = mapOf("running" to current?.name, "queued" to pending.map { it.name }, "paused" to isPaused)

    fun submit(call: ToolCall): Boolean {
        if (pending.size >= capacity) {
            onDone(call, ToolResult.fail("Too many actions are queued. Wait for results."))
            return false
        }
        pending.addLast(call)
        if (worker?.isActive != true) {
            val job = scope.launch(start = CoroutineStart.LAZY) { drain() }
            worker = job
            job.start()
        }
        return true
    }

    private suspend fun drain() {
        while (pending.isNotEmpty()) {
            paused.first { !it }
            val call = pending.removeFirstOrNull() ?: break
            current = call
            onStart(call)
            val result = try {
                execute(call)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ToolResult.fail(e.message ?: "Action failed.")
            }
            current = null
            onDone(call, result)
            if (!result.ok) flush("Skipped because the previous step failed.")
        }
    }

    private fun flush(reason: String) {
        while (pending.isNotEmpty()) onDone(pending.removeFirst(), ToolResult.fail(reason))
    }

    /** Cancels the running action and everything queued. Returns how many were cancelled. */
    fun stop(reason: String = "Stopped by the user."): Int {
        val cancelled = listOfNotNull(current) + pending
        pending.clear()
        current = null
        worker?.cancel()
        worker = null
        paused.value = false
        cancelled.forEach { onDone(it, ToolResult.fail(reason)) }
        return cancelled.size
    }

    /** Drops calls Gemini withdrew (for example after an interruption). */
    fun cancel(ids: Set<String>) {
        pending.removeAll { it.id in ids }
        if (current?.id in ids) {
            current = null
            worker?.cancel()
            worker = null
            if (pending.isNotEmpty()) {
                val rest = pending.toList()
                pending.clear()
                rest.forEach { submit(it) }
            }
        }
    }

    fun pause() { paused.value = true }
    fun resume() { paused.value = false }
}
