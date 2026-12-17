package com.sajid.freefall

import com.sajid.freefall.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Exercises the session manager's decisions with a scripted transport (no network, no AI). */
class LiveSessionTest {
    private class Fake(val listener: LiveTransport.Listener) : LiveTransport {
        val sent = mutableListOf<String>()
        override fun send(text: String) = sent.add(text)
        override fun close() {}
    }

    private val sockets = mutableListOf<Fake>()
    private val states = mutableListOf<ConnectionState>()

    private fun session(scope: CoroutineScope) = LiveSession(
        scope,
        open = { Fake(it).also(sockets::add) },
        setupMessage = { "setup:$it" },
        parse = { if (it == "ready") listOf(ServerEvent.SetupComplete) else listOf(ServerEvent.Resumption(it)) },
        onState = { states += it },
        onEvent = {},
        clock = { System.currentTimeMillis() },
    )

    private fun test(block: suspend (LiveSession) -> Unit) = runBlocking {
        val job = Job()
        val s = session(CoroutineScope(coroutineContext + job))
        try { block(s) } finally { s.stop(); job.cancel() }
    }

    @Test fun connectedOnlyAfterSetupComplete() = test { s ->
        s.start()
        sockets[0].listener.onOpen()
        assertFalse(s.isConnected)
        assertFalse(s.send("audio"))
        sockets[0].listener.onMessage("ready")
        assertTrue(s.isConnected)
        assertTrue(s.send("audio"))
    }

    @Test fun invalidKeyFailsWithoutRetry() = test { s ->
        s.start()
        sockets[0].listener.onClosed(1007, "API key not valid")
        assertEquals(LiveErrorKind.INVALID_KEY, (s.state as ConnectionState.Failed).kind)
        delay(700)
        assertEquals(1, sockets.size)
    }

    @Test fun networkDropReconnectsWithResumptionHandle() = test { s ->
        s.start()
        sockets[0].listener.onOpen()
        sockets[0].listener.onMessage("ready")
        sockets[0].listener.onMessage("handle-1")
        sockets[0].listener.onClosed(-1, "reset")
        assertTrue(s.state is ConnectionState.Reconnecting)
        delay(900)
        sockets[1].listener.onOpen()
        assertEquals("setup:handle-1", sockets[1].sent[0])
    }

    @Test fun lateCallbacksFromAnOldSocketAreIgnored() = test { s ->
        s.start()
        s.stop()
        sockets[0].listener.onMessage("ready")
        assertEquals(ConnectionState.Disconnected, s.state)
    }
}

class LiveSessionReuseTest {
    @Test fun startingAnActiveSessionDoesNotOpenASecondSocket() = runBlocking {
        var opened = 0
        val job = kotlinx.coroutines.Job()
        val session = LiveSession(
            kotlinx.coroutines.CoroutineScope(coroutineContext + job),
            open = {
                opened++
                object : LiveTransport {
                    override fun send(text: String) = true
                    override fun close() {}
                }
            },
            setupMessage = { "setup" },
            parse = { emptyList() },
            onState = {},
            onEvent = {},
            clock = { 0L },
        )
        session.start()
        session.start()
        assertEquals(1, opened)
        session.stop()
        job.cancel()
    }
}
