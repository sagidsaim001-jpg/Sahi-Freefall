package com.sajid.freefall.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface ServerEvent {
    data object SetupComplete : ServerEvent
    class Audio(val pcm: ByteArray) : ServerEvent
    data class InputTranscript(val text: String) : ServerEvent
    data class OutputTranscript(val text: String) : ServerEvent
    data class ToolCalls(val calls: List<ToolCall>) : ServerEvent
    data class ToolCancelled(val ids: Set<String>) : ServerEvent
    data object Interrupted : ServerEvent
    data object TurnComplete : ServerEvent
    data class Resumption(val handle: String) : ServerEvent
    data object GoAway : ServerEvent
    data class Usage(val totalTokens: Int) : ServerEvent
    data class Error(val code: Int, val message: String) : ServerEvent
}

interface LiveTransport {
    interface Listener {
        fun onOpen()
        fun onMessage(text: String)
        /** [code] is -1 for network failures with no close frame. */
        fun onClosed(code: Int, reason: String)
    }

    fun send(text: String): Boolean
    fun close()
}

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    /** Only reached after the server answered setupComplete. */
    data object Connected : ConnectionState
    data class Reconnecting(val attempt: Int, val kind: LiveErrorKind) : ConnectionState
    data class Failed(val kind: LiveErrorKind, val detail: String) : ConnectionState
}

/**
 * Lifecycle of one Live session: setup, health, resumption and bounded reconnection.
 * Transport callbacks must be delivered on the scope's thread.
 */
class LiveSession(
    private val scope: CoroutineScope,
    private val open: (LiveTransport.Listener) -> LiveTransport,
    private val setupMessage: (resumptionHandle: String?) -> String,
    private val parse: (String) -> List<ServerEvent>,
    private val onState: (ConnectionState) -> Unit,
    private val onEvent: (ServerEvent) -> Unit,
    private val clock: () -> Long,
    private val onReconnected: (millis: Long) -> Unit = {},
    private val maxAttempts: Int = 5,
    private val setupTimeoutMs: Long = 15_000,
) {
    private var transport: LiveTransport? = null
    private var generation = 0
    private var attempts = 0
    private var handle: String? = null
    private var wanted = false
    private var connectedAt = 0L
    private var droppedAt: Long? = null
    private var setupTimer: Job? = null
    private var retry: Job? = null

    var state: ConnectionState = ConnectionState.Disconnected
        private set

    val isConnected get() = state == ConnectionState.Connected

    fun start() {
        if (wanted) return
        wanted = true
        attempts = 0
        handle = null
        connect()
    }

    fun stop() {
        wanted = false
        retry?.cancel()
        dropTransport()
        handle = null
        droppedAt = null
        set(ConnectionState.Disconnected)
    }

    fun send(message: String): Boolean = isConnected && transport?.send(message) == true

    private fun set(next: ConnectionState) {
        state = next
        onState(next)
    }

    private fun dropTransport() {
        generation++
        setupTimer?.cancel()
        transport?.close()
        transport = null
    }

    private fun connect() {
        dropTransport()
        val mine = generation
        if (state !is ConnectionState.Reconnecting) set(ConnectionState.Connecting)
        val listener = object : LiveTransport.Listener {
            override fun onOpen() {
                if (mine == generation) transport?.send(setupMessage(handle))
            }

            override fun onMessage(text: String) {
                if (mine != generation) return
                for (event in parse(text)) {
                    if (mine != generation) return
                    handleEvent(event)
                }
            }

            override fun onClosed(code: Int, reason: String) {
                if (mine == generation) failed(code, reason)
            }
        }
        setupTimer = scope.launch {
            delay(setupTimeoutMs)
            if (mine == generation && !isConnected) failed(-1, "Setup timed out")
        }
        try {
            transport = open(listener)
        } catch (e: Exception) {
            failed(-1, e.message ?: "Could not open the connection")
        }
    }

    private fun handleEvent(event: ServerEvent) {
        when (event) {
            ServerEvent.SetupComplete -> {
                setupTimer?.cancel()
                connectedAt = clock()
                droppedAt?.let { onReconnected(connectedAt - it) }
                droppedAt = null
                set(ConnectionState.Connected)
            }
            is ServerEvent.Resumption -> handle = event.handle
            ServerEvent.GoAway -> {
                droppedAt = clock()
                set(ConnectionState.Reconnecting(1, LiveErrorKind.SESSION_EXPIRED))
                connect()
                return
            }
            is ServerEvent.Error -> {
                failed(event.code, event.message)
                return
            }
            else -> Unit
        }
        onEvent(event)
    }

    private fun failed(code: Int, reason: String) {
        val wasConnected = isConnected
        dropTransport()
        if (!wanted) return
        val kind = LiveErrorKind.classify(code, reason)
        // A connection that stayed healthy earns a fresh retry budget.
        if (wasConnected) {
            droppedAt = clock()
            if (clock() - connectedAt > 30_000) attempts = 0
        }
        var retryable = kind.retryable
        if (handle != null && !wasConnected && !retryable) {
            // The server may have rejected a stale resumption handle; try once without it.
            handle = null
            retryable = true
        } else if (kind == LiveErrorKind.SESSION_EXPIRED) {
            handle = null
        }
        if (!retryable || attempts >= maxAttempts) {
            wanted = false
            set(ConnectionState.Failed(kind, reason.take(300)))
            return
        }
        attempts++
        set(ConnectionState.Reconnecting(attempts, kind))
        retry = scope.launch {
            delay(minOf(500L shl (attempts - 1), 8_000L))
            if (wanted) connect()
        }
    }
}
