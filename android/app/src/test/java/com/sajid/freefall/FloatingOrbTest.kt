package com.sajid.freefall

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.sajid.freefall.agent.OverlayController
import com.sajid.freefall.agent.RemoteShortcut
import com.sajid.freefall.agent.Settings
import com.sajid.freefall.agent.UiState
import com.sajid.freefall.agent.isTv
import com.sajid.freefall.core.ConfirmRequest
import com.sajid.freefall.core.OrbPhase
import com.sajid.freefall.core.RemoteKey
import com.sajid.freefall.ui.JarvisRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private fun app() = ApplicationProvider.getApplicationContext<Application>()
private fun service() = Robolectric.buildService(AgentAccessibilityService::class.java).create().get()

/** Simulated Android: windows are added to a test window manager, not to a real screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h780dp-xhdpi")
class OverlayControllerTest {
    @Test fun idleShowsOnlyTheOrbAndARequestShowsThePanel() {
        val overlay = OverlayController(service())
        overlay.render(UiState(), showOrb = true)
        assertTrue(overlay.isOrbShowing)
        assertFalse(overlay.isPanelShowing)
        overlay.render(UiState(interaction = true), showOrb = true)
        assertFalse(overlay.isOrbShowing)
        assertTrue(overlay.isPanelShowing)
        overlay.render(UiState(), showOrb = true)
        assertTrue(overlay.isOrbShowing)
        assertFalse(overlay.isPanelShowing)
    }

    @Test fun theOrbCanBeHiddenAndEverythingIsRemovedOnDisconnect() {
        val overlay = OverlayController(service())
        overlay.render(UiState(), showOrb = false)
        assertFalse(overlay.isOrbShowing)
        overlay.render(UiState(interaction = true), showOrb = false)
        overlay.showConfirmation(ConfirmRequest("Tap", "com.example", "Send", "test")) {}
        assertTrue(overlay.isConfirmationShowing)
        overlay.destroy()
        assertFalse(overlay.isPanelShowing)
        assertFalse(overlay.isOrbShowing)
        assertFalse(overlay.isConfirmationShowing)
    }

    @Test fun thePointerAppearsAndStopRemovesIt() {
        val overlay = OverlayController(service())
        overlay.showPointer(100, 200)
        assertTrue(overlay.isPointerShowing)
        overlay.hideAll()
        assertFalse(overlay.isPointerShowing)
    }

    @Test fun theMicrophoneAloneShowsTheCompactIndicatorOnAPhone() {
        val overlay = OverlayController(service())
        overlay.render(UiState(micOn = true), showOrb = true)
        assertTrue(overlay.isPanelShowing)
        overlay.render(UiState(), showOrb = true)
        assertFalse(overlay.isPanelShowing)
    }

    @Test fun theIdleOrbFadesAfterTenSeconds() {
        val overlay = OverlayController(service())
        overlay.render(UiState(), showOrb = true)
        assertEquals(1f, overlay.orbAlpha!!, 0.01f)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(12))
        assertTrue(overlay.orbAlpha!! < 0.5f)
    }

    @Test fun stoppingTaskControlsKeepsTheOrb() {
        val overlay = OverlayController(service())
        overlay.render(UiState(), showOrb = true)
        overlay.showStop(true)
        overlay.hideAll()
        assertTrue(overlay.isOrbShowing)
    }

    @Test fun connectingShowsTheOrbAndDisconnectingRemovesIt() {
        val service = service()
        AgentAccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val overlay = service.overlay!!
        assertTrue(overlay.isOrbShowing)
        assertTrue(Settings(app()).accessibilityWasConnected)
        service.onDestroy()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(overlay.isOrbShowing)
        assertNull(AgentAccessibilityService.instance)
        assertFalse(JarvisApp.controller(app()).state.value.screenControl)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OneShotRequestTest {
    @Test fun withoutMicrophonePermissionNothingRecords() {
        val controller = JarvisApp.controller(app())
        controller.openInteraction()
        assertTrue(controller.state.value.interaction)
        assertFalse(controller.state.value.micOn)
        assertEquals(OrbPhase.ERROR, controller.state.value.phase)
        controller.stopByUser()
        assertFalse(controller.state.value.interaction)
    }

    @Test fun withoutAnApiKeyTheErrorIsShownAndStopCollapses() {
        shadowOf(app()).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val controller = JarvisApp.controller(app())
        controller.openInteraction()
        controller.openInteraction()
        assertTrue(controller.state.value.error!!.contains("API key"))
        assertFalse(controller.state.value.micOn)
        controller.stopByUser()
        assertFalse(controller.state.value.interaction)
        assertNull(controller.state.value.error)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RemoteShortcutTest {
    private fun key(code: Int, down: Boolean = true, repeat: Int = 0) =
        KeyEvent(0, 0, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, repeat, 0, 0, 398)

    private fun shortcut() = RemoteShortcut(Settings(app()), CoroutineScope(Dispatchers.Main), { 10_000L }) {}

    @Test fun captureConfirmAndPersist() {
        val remote = shortcut()
        remote.startCapture()
        assertFalse(remote.onServiceKey(key(KeyEvent.KEYCODE_DPAD_DOWN)) {})
        assertTrue(remote.onServiceKey(key(KeyEvent.KEYCODE_PROG_RED)) {})
        assertNull(Settings(app()).remoteKey)
        assertTrue(remote.onServiceKey(key(KeyEvent.KEYCODE_PROG_RED, down = false)) {})
        remote.confirm()
        assertEquals(RemoteKey(KeyEvent.KEYCODE_PROG_RED, 398), Settings(app()).remoteKey)

        var opened = 0
        val restarted = shortcut()
        assertTrue(restarted.onServiceKey(key(KeyEvent.KEYCODE_PROG_RED)) { opened++ })
        assertTrue(restarted.onServiceKey(key(KeyEvent.KEYCODE_PROG_RED, repeat = 1)) { opened++ })
        assertFalse(restarted.onServiceKey(key(KeyEvent.KEYCODE_PROG_GREEN)) { opened++ })
        assertEquals(1, opened)

        restarted.setEnabled(false)
        assertFalse(restarted.onServiceKey(key(KeyEvent.KEYCODE_PROG_RED)) { opened++ })
        restarted.reset()
        assertNull(Settings(app()).remoteKey)
    }

    @Test fun aKeyThatOnlyReachesTheScreenIsReportedAsUnsupported() {
        val remote = shortcut()
        remote.startCapture()
        remote.onActivityKey(key(KeyEvent.KEYCODE_PROG_RED))
        assertEquals(RemoteShortcut.Mode.NORMAL, remote.state.value.mode)
        assertTrue(remote.state.value.message.contains("cannot open Jarvis from other apps"))
        assertNull(remote.state.value.assigned)
    }
}

/** A simulated 1080p television. Not a test on television hardware. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TvLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theTvHomeIsUsedAndTheDpadMovesFocus() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        assertTrue(isTv(app()))
        val controller = JarvisApp.controller(app())
        controller.settings.onboarded = true
        rule.setContent { JarvisRoot(controller) }
        rule.onNodeWithTag("tv-home").assertExists()
        rule.onNodeWithText("🎙 Talk to Jarvis").assertIsFocused()
        rule.onNodeWithText("🎙 Talk to Jarvis").performKeyInput { pressKey(Key.DirectionRight) }
        rule.onNodeWithText("■ Stop").assertIsFocused()
    }
}
