package com.sajid.freefall

import com.sajid.freefall.core.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

/** A scripted phone, used only to unit-test executor decisions. It is not evidence of device behaviour. */
private class FakeDevice : DeviceControl {
    var pkg = "com.example"
    var elements = listOf(UiElement("e1", "Search", "Button", clickable = true, right = 100, bottom = 100))
    var screenId = 0
    var accept = true
    val performed = mutableListOf<String>()
    override fun isReady() = true
    override fun snapshot() = ScreenSnapshot(++screenId, pkg, elements, 720, 1600)
    override suspend fun click(element: UiElement) = accept.also { performed += "click ${element.label}" }
    override suspend fun tapAt(x: Int, y: Int) = accept.also { performed += "tap $x $y" }
    override suspend fun scroll(direction: String) = accept.also { performed += "scroll $direction" }
    override suspend fun setText(element: UiElement, text: String) = accept.also { performed += "text $text" }
    override suspend fun submit(element: UiElement) = accept.also { performed += "submit" }
    override fun back() = accept.also { performed += "back" }
    override fun home() = accept
    override fun installedApps() = listOf(AppInfo("YouTube", "yt"))
    override fun launch(packageName: String) = accept.also { if (accept) pkg = packageName }
    override fun openScreen(screen: String) = accept
    override suspend fun settle() {}
    override fun captureFrame() = false
}

private fun tap(screenId: Int) = ToolCall("t", "tap_element", mapOf("element_id" to "e1", "screen_id" to screenId))

class ActionExecutorTest {
    private val device = FakeDevice()
    private var answer = false
    private val asked = mutableListOf<ConfirmRequest>()
    private val executor = ActionExecutor(device) { asked += it; answer }

    private suspend fun summaryId() = executor.execute(ToolCall("s", "get_visible_screen_summary")).data["screen_id"] as Int

    @Test fun tapsAnElementFoundAgainOnTheCurrentScreen() = runBlocking {
        assertTrue(executor.execute(tap(summaryId())).ok)
        assertEquals(listOf("click Search"), device.performed)
    }

    @Test fun refusesAStaleTarget() = runBlocking {
        val id = summaryId()
        device.elements = listOf(UiElement("e1", "Delete", "Button", clickable = true))
        assertFalse(executor.execute(tap(id)).ok)
        assertTrue(device.performed.isEmpty())
    }

    @Test fun cancelledConfirmationPerformsNothing() = runBlocking {
        device.elements = listOf(UiElement("e1", "Send", "Button", clickable = true))
        assertFalse(executor.execute(tap(summaryId())).ok)
        assertEquals(1, asked.size)
        assertTrue(device.performed.isEmpty())
        answer = true
        assertTrue(executor.execute(tap(summaryId())).ok)
    }

    @Test fun rejectedActionsAreReportedAsFailures() = runBlocking {
        device.accept = false
        assertFalse(executor.execute(ToolCall("1", "press_back")).ok)
        assertFalse(executor.execute(ToolCall("2", "launch_app", mapOf("app_name" to "YouTube"))).ok)
    }

    @Test fun launchesAnInstalledApp() = runBlocking {
        assertTrue(executor.execute(ToolCall("1", "launch_app", mapOf("app_name" to "youtube"))).ok)
        assertFalse(executor.execute(ToolCall("2", "launch_app", mapOf("app_name" to "nothing"))).ok)
    }
}

class ActionQueueTest {
    private val done = mutableListOf<Pair<String, Boolean>>()
    private fun call(id: String) = ToolCall(id, "press_back")

    private fun queue(scope: CoroutineScope, exec: suspend (ToolCall) -> ToolResult) =
        ActionQueue(scope, exec, onDone = { c, r -> done += c.id to r.ok })

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { block() }

    private suspend fun drain() = repeat(20) { yield() }

    @Test fun runsInOrderAndSkipsStepsAfterAFailure() = test {
        val q = queue(this) { if (it.id == "b") ToolResult.fail("no") else ToolResult.ok("yes") }
        listOf("a", "b", "c").forEach { q.submit(call(it)) }
        drain()
        assertEquals(listOf("a" to true, "b" to false, "c" to false), done)
    }

    @Test fun stopCancelsRunningAndQueued() = test {
        val q = queue(this) { awaitCancellation() }
        q.submit(call("a")); q.submit(call("b"))
        drain()
        assertEquals(2, q.stop())
        drain()
        assertFalse(q.isBusy)
        assertEquals(listOf("a" to false, "b" to false), done)
    }

    @Test fun pauseHoldsUntilResume() = test {
        val gate = CompletableDeferred<Unit>()
        val q = queue(this) { gate.complete(Unit); ToolResult.ok("x") }
        q.pause()
        q.submit(call("a"))
        drain()
        assertFalse(gate.isCompleted)
        q.resume()
        drain()
        assertEquals(listOf("a" to true), done)
    }

    @Test fun exceptionsBecomeFailures() = test {
        val q = queue(this) { error("boom") }
        q.submit(call("a"))
        drain()
        assertEquals(listOf("a" to false), done)
    }

    @Suppress("unused") private val unconfined = Dispatchers.Unconfined
}
