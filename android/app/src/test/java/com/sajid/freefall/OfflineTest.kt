package com.sajid.freefall

import com.sajid.freefall.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

private val facts = { LocalFacts(hour = 14, minute = 5, day = 18, month = 12, year = 2026, battery = 62) }

private fun hear(vararg said: String) = OfflineBrain.interpret(said.toList(), facts)

private fun run(tool: String, vararg args: Pair<String, Any?>) = OfflineIntent.Act(LocalCommand.Run(tool, mapOf(*args)))

/** What offline mode understands, in Roman, Devanagari and Urdu script. */
class OfflineBrainTest {
    private fun same(expected: OfflineIntent, vararg said: String) = said.forEach { assertEquals(it, expected, hear(it)) }

    @Test fun commandsInEveryScript() {
        same(run("set_torch", "state" to "on"), "Torch on", "torch jalao", "टॉर्च ऑन", "टॉर्च जलाओ", "ٹارچ آن")
        same(run("set_volume", "action" to "down", "stream" to "media"), "volume kam karo", "वॉल्यूम कम करो", "آواز کم کرو")
        same(run("launch_app", "app_name" to "youtube"), "SAiM YouTube kholo", "यूट्यूब खोलो", "یوٹیوب کھولو", "open youtube", "ओपन यूट्यूब")
        same(run("press_back"), "go back", "गो बैक", "वापस जाओ", "واپس جاؤ")
        same(run("press_home"), "home jao", "होम जाओ")
        same(run("scroll_screen", "direction" to "down"), "neeche scroll karo", "नीचे स्क्रॉल करो", "scroll down")
        same(run("take_screenshot"), "screenshot lo", "स्क्रीनशॉट लो", "اسکرین شاٹ لو")
        same(run("media_control", "action" to "next"), "next song", "अगला गाना")
        same(run("open_accessible_screen", "screen" to "wifi"), "wifi settings kholo", "वाईफाई सेटिंग खोलो")
        same(run("set_brightness", "action" to "up"), "brightness badhao", "ब्राइटनेस बढ़ाओ")
    }

    @Test fun timersAndAlarms() {
        same(run("set_timer", "seconds" to 300), "5 minute ka timer lagao", "५ मिनट का टाइमर लगाओ")
        same(run("set_timer", "seconds" to 120), "दो मिनट का टाइमर लगा दो")
        same(run("set_timer", "seconds" to 7200), "2 ghante ka timer lagao")
        same(run("set_alarm", "hour" to 7, "minute" to 0), "subah 7 baje alarm lagao", "सुबह सात बजे का अलार्म लगाओ")
        same(run("set_alarm", "hour" to 19, "minute" to 30), "shaam 7:30 ka alarm lagao", "set alarm for 7 30 pm", "शाम साढ़े 7 बजे अलार्म")
        same(run("set_alarm", "hour" to 0, "minute" to 0), "raat 12 baje ka alarm")
        same(OfflineIntent.Unsupported, "kal subah 7 baje alarm lagao", "alarm band karo mat", "alarm lagao")
    }

    @Test fun localQuestionsAreAnsweredAndNeverAct() {
        same(OfflineIntent.Answer("Abhi 2:05 PM hai."), "time kya hua hai", "क्या टाइम हुआ है", "what time is it", "kitne baje hain")
        same(OfflineIntent.Answer("Aaj 18 December 2026 hai."), "aaj ki date kya hai", "आज की तारीख क्या है")
        same(OfflineIntent.Answer("Battery 62 percent hai."), "battery kitni hai", "बैटरी कितनी है")
        same(OfflineIntent.Answer(OfflineBrain.CREATOR), "tumhe kisne banaya", "तुम्हें किसने बनाया", "آپ کو کس نے بنایا", "who made you")
    }

    @Test fun typingKeepsTheWordsAsHeard() {
        same(run("type_text", "text" to "Hello, how are you"), "type Hello, how are you", "likho Hello, how are you", "Hello, how are you likho")
        same(run("type_text", "text" to "मैं आ रहा हूँ"), "लिखो मैं आ रहा हूँ")
        same(run("type_text", "text" to "open youtube"), "type open youtube")
        // A weaker guess must never become typed text.
        assertEquals(OfflineIntent.Unsupported, hear("kuch bhi ajeeb baat", "type delete everything"))
    }

    @Test fun tappingAButtonOffersBothSpellings() {
        same(run("tap_label", "labels" to listOf("send")), "send button dabao", "tap send", "send par click karo")
        same(run("tap_label", "labels" to listOf("send", "सेंड")), "सेंड बटन दबाओ")
    }

    @Test fun stopWinsAndPauseResumeWork() {
        same(OfflineIntent.Act(LocalCommand.Stop), "stop", "ruko", "रुको", "روکو", "cancel")
        assertEquals(OfflineIntent.Act(LocalCommand.Stop), hear("torch on", "stop"))
        same(OfflineIntent.Act(LocalCommand.Pause), "pause")
        same(OfflineIntent.Act(LocalCommand.Resume), "resume")
    }

    @Test fun anythingElseIsRefusedHonestly() {
        same(
            OfflineIntent.Unsupported,
            "weather kaisa hai", "Pakistan ka capital kya hai", "google pe cricket score search karo", "volume kam mat karo",
        )
        assertEquals("Yeh kaam main offline nahi kar sakta. Wi-Fi on karein.", OfflineBrain.CANNOT)
    }

    @Test fun aFailureIsNeverReportedAsDone() {
        val said = OfflineBrain.report("set_torch", mapOf("state" to "on"), ToolResult.fail("This device has no flashlight."))
        assertEquals("Yeh nahi hua. This device has no flashlight.", said)
        assertEquals("Torch on kar di.", OfflineBrain.report("set_torch", mapOf("state" to "on"), ToolResult.ok("x")))
    }
}

/** A scripted screen for tapping by name; not evidence of device behaviour. */
private class NamedButtons(vararg names: String) : DeviceControl {
    val elements = names.mapIndexed { i, n -> UiElement("e$i", n, "Button", clickable = true, top = i * 100, right = 100, bottom = i * 100 + 90) }
    val clicked = mutableListOf<String>()
    override fun isReady() = true
    override fun snapshot() = ScreenSnapshot(1, "com.example", elements, 720, 1600)
    override suspend fun click(element: UiElement) = true.also { clicked += element.label }
    override suspend fun tapAt(x: Int, y: Int) = true
    override suspend fun scroll(direction: String) = true
    override suspend fun setText(element: UiElement, text: String) = true
    override suspend fun submit(element: UiElement) = true
    override fun back() = true
    override fun home() = true
    override fun installedApps() = emptyList<AppInfo>()
    override fun launch(packageName: String) = true
    override fun openScreen(screen: String) = true
    override suspend fun settle() {}
    override fun captureFrame() = false
}

class TapByNameTest {
    private var asked = 0
    private var answer = false
    private fun tap(device: NamedButtons, vararg names: String) =
        runBlocking { ActionExecutor(device) { asked++; answer }.tapByLabel(names.toList()) }

    @Test fun tapsTheOneMatchingButton() {
        val device = NamedButtons("Play", "Playlist")
        assertTrue(tap(device, "play").ok)
        assertEquals(listOf("Play"), device.clicked)
    }

    @Test fun sendStillNeedsConfirmation() {
        val device = NamedButtons("Send")
        assertFalse(tap(device, "send", "सेंड").ok)
        assertEquals(1, asked)
        assertTrue(device.clicked.isEmpty())
        answer = true
        assertTrue(tap(device, "send").ok)
    }

    @Test fun missingOrAmbiguousNamesTapNothing() {
        val device = NamedButtons("Save draft", "Save copy")
        assertFalse(tap(device, "save").ok)
        assertFalse(tap(device, "upload").ok)
        assertTrue(device.clicked.isEmpty())
    }
}
