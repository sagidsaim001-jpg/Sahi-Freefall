package com.sajid.freefall

import android.Manifest
import android.app.Application
import android.os.Bundle
import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.core.OfflineBrain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.time.Duration

/** Mode switching inside the app on a simulated Android. Real networks and speech are not tested. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OfflineModeTest {
    private fun app() = ApplicationProvider.getApplicationContext<Application>()
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun controller(): AgentController = JarvisApp.controller(app()).also { idle() }

    @Test fun switchesOfflineAndBack() {
        val controller = controller()
        controller.onConnectivity(false)
        assertTrue(controller.state.value.offline)
        assertEquals("Offline mode", controller.state.value.status)
        controller.onConnectivity(false)
        assertTrue(controller.state.value.offline)
        controller.onConnectivity(true)
        assertFalse(controller.state.value.offline)
        assertEquals("Online mode", controller.state.value.status)
    }

    @Test fun offlineNeedsNoApiKeyAndRefusesWhatItCannotDo() {
        val controller = controller()
        controller.onConnectivity(false)
        controller.submitText("aaj ka weather batao")
        idle()
        assertEquals(OfflineBrain.CANNOT, controller.state.value.reply)
        assertNull(controller.state.value.error)
        assertTrue(controller.state.value.timeline.isEmpty())
    }

    @Test fun offlineAnswersAQuestionWithoutActing() {
        val controller = controller()
        controller.onConnectivity(false)
        controller.submitText("tumhe kisne banaya")
        idle()
        assertEquals(OfflineBrain.CREATOR, controller.state.value.reply)
        assertTrue(controller.state.value.timeline.isEmpty())
    }

    @Test fun offlineCommandsGoToTheSameExecutor() {
        val controller = controller()
        controller.onConnectivity(false)
        controller.submitText("YouTube kholo")
        idle()
        // Accessibility is off here, so the honest result is a failure.
        val item = controller.state.value.timeline.single()
        assertEquals("Open youtube", item.title)
        assertTrue(item.detail.contains("Screen control is off"))
        assertTrue(controller.state.value.reply.startsWith("Yeh nahi hua."))
    }

    private fun elapse(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    private fun recogniser() = Shadow.extract<ShadowSpeechRecognizer>(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    /** Results and errors are injected into a simulated recogniser; no audio is involved. */
    @Test fun theDeviceRecogniserDrivesOfflineModeAndItsErrorsAreShown() {
        shadowOf(app()).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val controller = controller()
        controller.settings.voiceReplies = false
        controller.onConnectivity(false)
        controller.startVoice()
        controller.onVoiceServiceReady()
        elapse(1)
        assertTrue(controller.state.value.micOn)
        val heard = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("तुम्हें किसने बनाया")) }
        recogniser().triggerOnResults(heard)
        elapse(1)
        assertEquals(OfflineBrain.CREATOR, controller.state.value.reply)
        recogniser().triggerOnError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
        elapse(1)
        assertFalse(controller.state.value.micOn)
        assertNotNull(controller.state.value.error)
    }
}
