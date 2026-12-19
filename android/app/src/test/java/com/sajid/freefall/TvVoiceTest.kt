package com.sajid.freefall

import com.sajid.freefall.core.TvListening
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TvVoiceTest {
    @Test fun tvAlwaysUsesTheRecogniserPhoneOnlyOffline() {
        assertTrue(TvListening.usesRecogniser(tv = true, offline = false))
        assertTrue(TvListening.usesRecogniser(tv = true, offline = true))
        assertTrue(TvListening.usesRecogniser(tv = false, offline = true))
        assertFalse(TvListening.usesRecogniser(tv = false, offline = false))
    }

    @Test fun onlyOfflineNeedsTheOnDeviceRecogniser() {
        assertTrue(TvListening.onDeviceOnly(true))
        assertFalse(TvListening.onDeviceOnly(false))
    }

    @Test fun keyFilterIsDeclaredStatically() {
        val xml = File("src/main/res/xml/accessibility_service_config.xml").readText()
        assertTrue(xml.contains("flagRequestFilterKeyEvents"))
        assertTrue(xml.contains("flagReportViewIds"))
    }

    @Test fun assistAndVoiceFallbackAreDeclared() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        for (needed in listOf("android.intent.action.ASSIST", "android.intent.action.VOICE_COMMAND", ".SystemVoiceActivity", "android.speech.action.RECOGNIZE_SPEECH"))
            assertTrue(needed, manifest.contains(needed))
    }
}
