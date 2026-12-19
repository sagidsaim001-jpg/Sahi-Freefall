package com.sajid.freefall

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.sajid.freefall.ai.GeminiProtocol
import com.sajid.freefall.core.ServerEvent
import com.sajid.freefall.core.ToolCall
import com.sajid.freefall.core.ToolResult
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** JVM simulation of Android 13 (no emulator, no phone): the app starts and the screens compose. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h780dp-xhdpi")
class AppSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun press(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    @Test fun onboardingLeadsToTheHomeScreenAndSettings() {
        rule.onNodeWithText("Your personal AI, ready to work with you.").assertExists()
        rule.onNodeWithTag("orb").assertExists()
        press("Get Started")
        rule.onNodeWithText("Allow microphone").assertExists()
        press("Continue")
        rule.onNodeWithText("Enable Accessibility").assertExists()
        press("Continue")
        rule.onNodeWithText("Screen sharing").assertExists()
        press("Continue")
        rule.onNodeWithText("Live model ID").assertExists()
        press("Add example")
        rule.onNodeWithText("Example ", substring = true).assertExists()
        press("Launch SAiM")
        // The live status line can legitimately change during lifecycle/accessibility updates.
        // Assert stable Home UI instead of requiring one transient status string.
        rule.onNodeWithText("SAiM").assertExists()
        rule.onNodeWithText("Start").assertExists()
        rule.onNodeWithText("Off").assertExists()
        press("Settings")
        press("AI configuration")
        rule.onNodeWithText("Live model ID").assertExists()
    }
}

/** Checks our JSON against the documented wire format. No server or AI is involved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GeminiProtocolTest {
    @Test fun setupDeclaresToolsTranscriptsAndResumption() {
        val setup = JSONObject(GeminiProtocol.setup("models/gemini-3.8-live", "Puck", "hi", "h1")).getJSONObject("setup")
        assertEquals("models/gemini-3.8-live", setup.getString("model"))
        assertEquals("h1", setup.getJSONObject("sessionResumption").getString("handle"))
        assertTrue(setup.has("inputAudioTranscription"))
        val first = setup.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").getJSONObject(0)
        assertEquals("launch_app", first.getString("name"))
        assertEquals("BLOCKING", first.getString("behavior"))
    }

    @Test fun parsesServerMessages() {
        val events = GeminiProtocol.parse(
            """{"serverContent":{"interrupted":true,"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAAB"}}]}},
               "toolCall":{"functionCalls":[{"id":"9","name":"scroll_screen","args":{"direction":"down"}}]}}""",
        )
        assertTrue(events[0] is ServerEvent.Interrupted)
        assertEquals(3, (events[1] as ServerEvent.Audio).pcm.size)
        assertEquals("down", (events[2] as ServerEvent.ToolCalls).calls[0].args["direction"])
        assertTrue(GeminiProtocol.parse("not json").isEmpty())
    }

    @Test fun toolResponsesCarryTheRealResult() {
        val json = JSONObject(GeminiProtocol.toolResponse(ToolCall("9", "press_back"), ToolResult.fail("nope")))
        val response = json.getJSONObject("toolResponse").getJSONArray("functionResponses").getJSONObject(0)
        assertEquals("9", response.getString("id"))
        assertFalse(response.getJSONObject("response").getBoolean("ok"))
    }

    @Test fun ephemeralTokensUseTheConstrainedEndpoint() {
        assertTrue(GeminiProtocol.url("auth_tokens/abc").contains("v1alpha.GenerativeService.BidiGenerateContentConstrained?access_token="))
        assertFalse(GeminiProtocol.url("AIza-key").contains("AIza-key"))
    }
}
