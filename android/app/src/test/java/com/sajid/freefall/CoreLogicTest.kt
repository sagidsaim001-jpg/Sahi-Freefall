package com.sajid.freefall

import com.sajid.freefall.core.*
import org.junit.Assert.*
import org.junit.Test

private fun el(id: String, label: String, role: String = "Button", clickable: Boolean = true, editable: Boolean = false, password: Boolean = false, focused: Boolean = false, top: Int = 0) =
    UiElement(id, label, role, clickable = clickable, editable = editable, password = password, focused = focused, left = 0, top = top, right = 100, bottom = top + 50)

private fun screen(vararg e: UiElement, pkg: String = "com.example.app") = ScreenSnapshot(1, pkg, e.toList(), 720, 1600)

class ActionValidatorTest {
    private fun invalid(name: String, args: Map<String, Any?> = emptyMap()) =
        assertTrue(ActionValidator.validate(ToolCall("1", name, args)) is ActionValidator.Result.Invalid)

    @Test fun rejectsUnknownAndMalformedCalls() {
        invalid("run_shell", mapOf("cmd" to "rm"))
        invalid("launch_app")
        invalid("scroll_screen", mapOf("direction" to "sideways"))
        invalid("tap_point", mapOf("x" to 2000, "y" to 1, "screen_id" to 1))
        invalid("tap_element", mapOf("element_id" to "e1", "screen_id" to 1.5))
        invalid("type_text", mapOf("text" to "hi", "element_id" to "e1"))
    }

    @Test fun coercesNumbersAndDropsExtras() {
        val v = ActionValidator.validate(ToolCall("1", "tap_element", mapOf("element_id" to "e1", "screen_id" to 3.0, "confirmed" to true)))
        assertEquals(mapOf("element_id" to "e1", "screen_id" to 3), (v as ActionValidator.Result.Valid).call.args)
    }

    @Test fun acceptsSupportedEditorShortcutsAndRejectsUnknownOnes() {
        val valid = ActionValidator.validate(ToolCall("2", "press_shortcut", mapOf("shortcut" to "undo")))
        assertEquals(mapOf("shortcut" to "undo"), (valid as ActionValidator.Result.Valid).call.args)
        invalid("press_shortcut", mapOf("shortcut" to "launch_shell"))
    }
}

class SafetyPolicyTest {
    @Test fun sensitiveButtonsNeedConfirmation() {
        for (label in listOf("Send", "Delete chat", "Post", "Voice call", "भेजें")) {
            assertTrue(label, SafetyPolicy.assessTap(screen(), el("e1", label)) is SafetyPolicy.Verdict.Confirm)
        }
        assertEquals(SafetyPolicy.Verdict.Allow, SafetyPolicy.assessTap(screen(), el("e1", "Search")))
    }

    @Test fun paymentButtonsAreNeverPressed() {
        for (label in listOf("Pay now", "Buy", "Purchase", "Checkout", "Place order", "Withdraw")) {
            assertTrue(label, SafetyPolicy.assessTap(screen(), el("e1", label)) is SafetyPolicy.Verdict.Block)
        }
        // A free "Subscribe" button still only asks first.
        assertTrue(SafetyPolicy.assessTap(screen(), el("e1", "Subscribe")) is SafetyPolicy.Verdict.Confirm)
    }

    @Test fun okInADeleteDialogNeedsConfirmation() {
        val s = screen(el("e1", "Delete this file?", "Text", clickable = false), el("e2", "OK"))
        assertTrue(SafetyPolicy.assessTap(s, s.elements[1]) is SafetyPolicy.Verdict.Confirm)
    }

    @Test fun secretsAreBlockedAndRedacted() {
        val pass = el("e1", "Password", "EditText", editable = true, password = true)
        assertTrue(SafetyPolicy.assessType(screen(pass), pass, "abc", false) is SafetyPolicy.Verdict.Block)
        val field = el("e2", "Message", "EditText", editable = true)
        assertTrue(SafetyPolicy.assessType(screen(field), field, "4111 1111 1111 1111", false) is SafetyPolicy.Verdict.Block)
        assertFalse(Redactor.redact("Your OTP is 493021").contains("493021"))
        assertFalse(Redactor.redact("card 4111111111111111").contains("4111"))
        assertEquals("Year 2026", Redactor.redact("Year 2026"))
    }

    @Test fun installerScreensAreBlockedAndBankingNeedsConfirmation() {
        assertTrue(SafetyPolicy.assessTap(screen(pkg = "com.google.android.packageinstaller"), el("e1", "Install")) is SafetyPolicy.Verdict.Block)
        assertTrue(SafetyPolicy.assessTap(screen(pkg = "pk.com.easypaisa"), el("e1", "Home")) is SafetyPolicy.Verdict.Confirm)
    }

    @Test fun submittingInAChatNeedsConfirmation() {
        val field = el("e1", "Message", "EditText", editable = true)
        val chat = screen(field, pkg = "com.whatsapp")
        assertEquals(SafetyPolicy.Verdict.Allow, SafetyPolicy.assessType(chat, field, "hello", false))
        assertTrue(SafetyPolicy.assessType(chat, field, "hello", true) is SafetyPolicy.Verdict.Confirm)
    }
}

class CommandRouterTest {
    private fun run(tool: String, vararg args: Pair<String, Any?>) = LocalCommand.Run(tool, mapOf(*args))

    @Test fun routesHinglishAndEnglish() {
        assertEquals(run("scroll_screen", "direction" to "down"), CommandRouter.route("Thoda neeche scroll karo."))
        assertEquals(run("scroll_screen", "direction" to "up"), CommandRouter.route("Scroll up"))
        assertEquals(run("press_back"), CommandRouter.route("Ab wapas jao."))
        assertEquals(run("launch_app", "app_name" to "youtube"), CommandRouter.route("SAiM YouTube kholo."))
        assertEquals(run("launch_app", "app_name" to "settings"), CommandRouter.route("Ab settings mein jao."))
        assertEquals(LocalCommand.Stop, CommandRouter.route("Ruko, abhi kuch mat karo."))
        assertEquals(LocalCommand.Stop, CommandRouter.route("रुको"))
        assertEquals(LocalCommand.Pause, CommandRouter.route("pause"))
        assertEquals(LocalCommand.Resume, CommandRouter.route("Resume"))
    }

    @Test fun compoundOrOpenEndedRequestsGoToTheModel() {
        assertNull(CommandRouter.route("WhatsApp open karke message draft karo"))
        assertNull(CommandRouter.route("YouTube kholo aur search mein mera video title type karo"))
        assertNull(CommandRouter.route("Jo screen par likha hai mujhe samjhao"))
        assertNull(CommandRouter.route("Is button ko press karo"))
        assertNull(CommandRouter.route("stop the music in Spotify"))
    }
}

class MiscLogicTest {
    @Test fun frameGateDropsDuplicates() {
        val gate = FrameGate()
        val a = IntArray(64) { 100 }
        assertTrue(gate.shouldSend(a))
        assertFalse(gate.shouldSend(a.copyOf()))
        assertTrue(gate.shouldSend(a.copyOf().also { it[3] = 200 }))
    }

    @Test fun percentilesNeedEnoughSamples() {
        val t = LatencyTracker()
        assertNull(t.stats(Metric.ACTION))
        repeat(19) { t.record(Metric.ACTION, (it + 1).toLong()) }
        assertNull(t.stats(Metric.ACTION)!!.p95)
        t.record(Metric.ACTION, 20)
        assertEquals(10L, t.stats(Metric.ACTION)!!.median)
        assertEquals(19L, t.stats(Metric.ACTION)!!.p95)
    }

    @Test fun errorsAreClassified() {
        assertEquals(LiveErrorKind.INVALID_KEY, LiveErrorKind.classify(1007, "API key not valid. Please pass a valid API key."))
        assertEquals(LiveErrorKind.UNSUPPORTED_MODEL, LiveErrorKind.classify(1008, "models/x is not found for API version v1beta"))
        assertEquals(LiveErrorKind.QUOTA, LiveErrorKind.classify(1011, "You exceeded your current quota"))
        assertEquals(LiveErrorKind.NETWORK, LiveErrorKind.classify(-1, "Unable to resolve host"))
        assertEquals(LiveErrorKind.UNSUPPORTED_FEATURE, LiveErrorKind.classify(1007, "Request contains an invalid argument."))
    }

    @Test fun appMatchingPrefersExactNames() {
        val apps = listOf(AppInfo("YouTube", "yt"), AppInfo("YouTube Music", "ytm"))
        assertEquals(listOf("yt"), AppMatcher.match("you tube", apps).map { it.packageName })
        assertTrue(AppMatcher.match("zzz", apps).isEmpty())
    }
}

class PackageRulesTest {
    @Test fun ownScreensAreBlockedAndShortNamesDoNotOverMatch() {
        assertTrue(SafetyPolicy.isBlockedPackage("com.sajid.freefall.debug"))
        assertTrue(SafetyPolicy.isFinancial("com.ubl.digital"))
        assertFalse(SafetyPolicy.isFinancial("com.example.publisher"))
    }
}
