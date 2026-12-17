package com.sajid.freefall

import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.sajid.freefall.control.SystemSettingsController
import com.sajid.freefall.control.VolumeController
import com.sajid.freefall.core.*
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Simulated Android audio. It does not prove how a particular phone behaves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VolumeControllerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val volume = VolumeController(app)
    private val max get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    private val now get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    @Test fun percentagesUpAndDownStayInsideTheLimits() {
        assertTrue(volume.setVolume("media", "set", 100).ok)
        assertEquals(max, now)
        assertTrue(volume.setVolume("media", "up", null).ok)
        assertEquals(max, now)
        assertTrue(volume.setVolume("media", "down", null).ok)
        assertTrue(now < max)
        val lower = now
        assertTrue(volume.setVolume("media", "up", null).ok)
        assertTrue(now > lower)
        assertTrue(volume.setVolume("media", "set", 0).ok)
        assertEquals(0, now)
    }

    @Test fun onlyTheNamedStreamChanges() {
        volume.setVolume("media", "set", 100)
        assertTrue(volume.setVolume("alarm", "set", 0).ok)
        assertEquals(max, now)
    }

    @Test fun muteAndUnmute() {
        volume.setVolume("media", "set", 100)
        assertTrue(volume.setVolume("media", "mute", null).ok)
        assertTrue(audio.isStreamMute(AudioManager.STREAM_MUSIC) || now == 0)
        assertTrue(volume.setVolume("media", "unmute", null).ok)
        assertTrue(now > 0)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SystemSettingsControllerTest {
    @Test fun everyScreenHasAnIntentExceptTheGlobalActions() {
        val global = setOf("recents", "notifications", "quick_settings")
        for (screen in Tools.SCREENS - global) assertTrue(screen, SystemSettingsController.intents(screen).isNotEmpty())
        assertEquals(Settings.ACTION_SOUND_SETTINGS, SystemSettingsController.intents("sound").first().action)
        assertTrue(SystemSettingsController.intents("nonsense").isEmpty())
    }

    @Test fun theServiceStartsTheSettingsActivity() {
        val service = org.robolectric.Robolectric.buildService(AgentAccessibilityService::class.java).create().get()
        assertTrue(service.openScreen("location"))
        val started: Intent = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, started.action)
    }
}

private class Phone : DeviceControl {
    var ready = true
    var elements = listOf(
        UiElement("e1", "Name", "EditText", editable = true, focused = true, bottom = 50, right = 100),
        UiElement("e2", "City", "EditText", editable = true, top = 60, bottom = 110, right = 100),
    )
    var written: String? = null
    var obeys = true
    var focused: String? = null
    override fun isReady() = ready
    override fun snapshot() = ScreenSnapshot(1, "com.example", elements, 720, 1600)
    override suspend fun click(element: UiElement) = true
    override suspend fun tapAt(x: Int, y: Int) = true
    override suspend fun scroll(direction: String) = true
    override suspend fun setText(element: UiElement, text: String) = true.also { if (obeys) written = text }
    override suspend fun submit(element: UiElement) = true
    override fun back() = true
    override fun home() = true
    override fun installedApps() = emptyList<AppInfo>()
    override fun launch(packageName: String) = true
    override fun openScreen(screen: String) = true
    override suspend fun settle() {}
    override fun captureFrame() = false
    override fun fieldText(element: UiElement) = written ?: "old"
    override suspend fun focus(element: UiElement) = true.also { focused = element.label }
}

private class DeniedVolume : VolumeControl {
    override fun setVolume(stream: String, action: String, percent: Int?) = ToolResult.fail("Permission required")
    override fun volumes() = ToolResult.ok("x")
}

class SystemActionTest {
    private val phone = Phone()
    private val executor = ActionExecutor(phone, DeniedVolume()) { false }
    private fun run(name: String, args: Map<String, Any?> = emptyMap()) = runBlocking { executor.execute(ToolCall("1", name, args)) }

    @Test fun textIsVerifiedInTheFocusedField() {
        assertTrue(run("type_text", mapOf("text" to "hello")).ok)
        assertEquals("hello", phone.written)
        phone.written = null
        phone.obeys = false
        assertFalse(run("type_text", mapOf("text" to "hello")).ok)
    }

    @Test fun clearingAndMovingBetweenFields() {
        assertTrue(run("clear_text").ok)
        assertTrue(run("focus_next_field").ok)
        assertEquals("City", phone.focused)
    }

    @Test fun volumeWorksWithoutScreenControlAndReportsRefusal() {
        phone.ready = false
        assertEquals("Permission required", run("set_volume", mapOf("action" to "up")).message)
        assertFalse(run("clear_text").ok)
    }

    @Test fun invalidVolumeCommandsAreRejected() {
        assertFalse(run("set_volume", mapOf("action" to "set")).ok)
        assertFalse(run("set_volume", mapOf("action" to "set", "percent" to 101)).ok)
        assertFalse(run("set_volume", mapOf("action" to "louder")).ok)
        assertFalse(run("open_accessible_screen", mapOf("screen" to "root")).ok)
    }

    @Test fun stopCancelsAPendingSystemAction() = runBlocking {
        val done = mutableListOf<Boolean>()
        val queue = ActionQueue(this, { awaitCancellation() }, onDone = { _, r -> done += r.ok })
        queue.submit(ToolCall("1", "set_volume", mapOf("action" to "up")))
        repeat(5) { yield() }
        assertEquals(1, queue.stop())
        assertEquals(listOf(false), done)
    }

    @Test fun copyingTextAndReportingAScreenshotThatFailed() {
        assertFalse(run("take_screenshot").ok)
        assertFalse(run("copy_text").ok)
        assertFalse(run("copy_text", mapOf("text" to "hello")).ok)
        assertEquals(LocalCommand.Run("take_screenshot"), CommandRouter.route("Screenshot lo"))
    }

    @Test fun galleryFindsPhotos() {
        assertEquals("p", AppMatcher.match("gallery", listOf(AppInfo("Photos", "p"))).single().packageName)
    }
}

class VolumeRoutingTest {
    @Test fun videoIsHeardOnlyWhenAsked() {
        for (said in listOf("Video suno", "Tum suno video ki awaaz", "Listen to the video")) {
            assertTrue(said, VideoListening.starts(CommandRouter.normalize(said)))
        }
        assertFalse(VideoListening.starts(CommandRouter.normalize("video chalao")))
        assertTrue(VideoListening.ends(CommandRouter.normalize("and then he said video mat suno")))
    }

    @Test fun theMicrophoneClosesAfter45SecondsWithoutACommand() {
        val idle = MicIdle(0)
        assertFalse(idle.expired(44_999))
        idle.active(30_000)
        assertFalse(idle.expired(45_000))
        assertTrue(idle.expired(75_000))
    }

    @Test fun deviceControlPhrases() {
        fun run(tool: String, key: String, value: Any) = LocalCommand.Run(tool, mapOf(key to value))
        assertEquals(run("media_control", "action", "next"), CommandRouter.route("Agla gaana"))
        assertEquals(run("media_control", "action", "pause"), CommandRouter.route("Music band karo"))
        assertEquals(run("set_torch", "state", "on"), CommandRouter.route("Torch jalao"))
        assertEquals(run("set_timer", "seconds", 300), CommandRouter.route("5 minute ka timer lagao"))
        assertEquals(LocalCommand.Pause, CommandRouter.route("pause"))
        assertNull(CommandRouter.route("5 minute"))
    }

    @Test fun spokenConfirmAndCancel() {
        for (said in listOf("Confirm.", "confirm karo", "कन्फर्म")) assertEquals(said, VoiceAnswer.YES, ConfirmationParser.parse(said))
        for (said in listOf("Cancel.", "cancel karo")) assertEquals(said, VoiceAnswer.NO, ConfirmationParser.parse(said))
        assertEquals(VoiceAnswer.UNCLEAR, ConfirmationParser.parse("confirm or cancel"))
    }

    private fun volume(action: String, stream: String = "media", percent: Int? = null) = LocalCommand.Run(
        "set_volume",
        buildMap { put("action", action); put("stream", stream); if (percent != null) put("percent", percent) },
    )

    @Test fun englishAndHinglishVariations() {
        val cases = mapOf(
            "Jarvis, volume down." to volume("down"),
            "Volume kam karo." to volume("down"),
            "Awaz thodi neeche karo." to volume("down"),
            "Sound 40 percent kar do." to volume("set", percent = 40),
            "Jarvis, volume 100%." to volume("set", percent = 100),
            "Jarvis, mute volume." to volume("mute"),
            "Jarvis, unmute." to volume("unmute"),
            "Media volume down" to volume("down"),
            "Notification volume up" to volume("up", "notification"),
            "Ringtone volume 30 percent" to volume("set", "ring", 30),
        )
        for ((said, expected) in cases) assertEquals(said, expected, CommandRouter.route(said))
    }

    @Test fun unclearSentencesGoToTheModel() {
        for (said in listOf("volume kam mat karo", "mute this video on YouTube", "volume 150", "volume up down")) {
            assertNull(said, CommandRouter.route(said))
        }
        assertEquals(LocalCommand.Stop, CommandRouter.route("band karo"))
    }

    @Test fun settingsCommands() {
        fun screen(name: String) = LocalCommand.Run("open_accessible_screen", mapOf("screen" to name))
        assertEquals(screen("wifi"), CommandRouter.route("Open Wi-Fi settings."))
        assertEquals(screen("date_time"), CommandRouter.route("Open Date and Time settings"))
        assertEquals(screen("bluetooth"), CommandRouter.route("Bluetooth settings kholo"))
        assertEquals(LocalCommand.Run("launch_app", mapOf("app_name" to "settings")), CommandRouter.route("Settings kholo"))
    }

    @Test fun modelAndSpokenCommandShareOneKey() {
        assertEquals(actionKey("set_volume", mapOf("action" to "down", "stream" to "media")), actionKey("set_volume", mapOf("action" to "down")))
    }
}
