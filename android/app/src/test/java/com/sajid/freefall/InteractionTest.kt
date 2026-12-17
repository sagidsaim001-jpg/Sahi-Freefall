package com.sajid.freefall

import com.sajid.freefall.core.*
import com.sajid.freefall.core.InteractionTracker.Decision
import org.junit.Assert.*
import org.junit.Test

private fun InteractionTracker.at(
    now: Long,
    busy: Boolean = false,
    paused: Boolean = false,
    speaking: Boolean = false,
    confirming: Boolean = false,
) = decide(now, busy, paused, speaking, confirming)

/** Timing rules for one orb request, driven by a hand-made clock. */
class InteractionTrackerTest {
    @Test fun completesAfterTheTurnEndsAndSpeechStops() {
        val t = InteractionTracker(0)
        t.request(100)
        t.action(changes = true, now = 200)
        assertEquals(Decision.KEEP, t.at(5_000, busy = true))
        t.awaitingModel(5_100)
        t.replyText("Opened YouTube.", 5_500)
        t.turnComplete(5_600)
        assertEquals(Decision.KEEP, t.at(8_000, speaking = true))
        assertEquals(Decision.KEEP, t.at(9_000))
        assertEquals(Decision.COMPLETE, t.at(9_600))
    }

    @Test fun silenceClosesTheMicrophone() {
        val t = InteractionTracker(0)
        assertEquals(Decision.KEEP, t.at(9_000))
        assertEquals(Decision.TIMEOUT, t.at(10_100))
    }

    @Test fun aMissingDetailIsAwaitedButNotForever() {
        val t = InteractionTracker(0)
        t.request(100)
        t.replyText("Which app?", 200)
        t.turnComplete(300)
        assertEquals(Decision.KEEP, t.at(5_000))
        assertEquals(Decision.TIMEOUT, t.at(13_000))
    }

    @Test fun waitingForPermissionOrPausedIsNotCompletion() {
        val t = InteractionTracker(0)
        t.request(100)
        t.turnComplete(200)
        assertEquals(Decision.KEEP, t.at(40_000, busy = true, confirming = true))
        assertEquals(Decision.KEEP, t.at(41_000, busy = true, paused = true))
        assertEquals(Decision.TIMEOUT, t.at(71_000, busy = true, paused = true))
    }

    @Test fun aMissingTurnEndStillCompletes() {
        val t = InteractionTracker(0)
        t.action(changes = true, now = 100)
        assertEquals(Decision.KEEP, t.at(10_000))
        assertEquals(Decision.COMPLETE, t.at(15_200))
    }

    @Test fun orbPhasesFollowWhatIsHappening() {
        fun phase(confirming: Boolean = false, error: Boolean = false, completed: Boolean = false, busy: Boolean = false, thinking: Boolean = false, mic: Boolean = false) =
            OrbPhase.of(confirming, error, completed, busy, thinking, mic)
        assertEquals(OrbPhase.IDLE, phase())
        assertEquals(OrbPhase.LISTENING, phase(mic = true))
        assertEquals(OrbPhase.THINKING, phase(thinking = true, mic = true))
        assertEquals(OrbPhase.EXECUTING, phase(busy = true, mic = true))
        assertEquals(OrbPhase.WAITING, phase(confirming = true, busy = true))
        assertEquals(OrbPhase.COMPLETED, phase(completed = true))
        assertEquals(OrbPhase.ERROR, phase(error = true, mic = true))
    }
}

class VoiceConfirmationTest {
    private fun all(answer: VoiceAnswer, vararg said: String) =
        said.forEach { assertEquals(it, answer, ConfirmationParser.parse(it)) }

    @Test fun haanAndYesConsent() = all(VoiceAnswer.YES, "Haan.", "Yes", "haan ji", "Jarvis, yes", "हाँ।", "जी हाँ", "ہاں")

    @Test fun nahiAndNoCancel() = all(VoiceAnswer.NO, "Nahi.", "No", "nahin", "no, no", "mat karo", "नहीं", "نہیں")

    @Test fun anythingElseIsNeverConsent() = all(
        VoiceAnswer.UNCLEAR,
        "", "maybe", "yes but wait", "haan nahi", "not yes", "ok", "hmm", "Should I continue with this action?",
        "Please say haan, or nahi.",
    )

    @Test fun waitsForThePauseAndIgnoresEarlierSpeech() {
        val buffer = VoiceAnswerBuffer(openAt = 1_000)
        buffer.feed("yes", 500)
        assertNull(buffer.poll(5_000))
        buffer.feed("ha", 6_000)
        buffer.feed("an", 6_200)
        assertNull(buffer.poll(6_500))
        assertEquals(VoiceAnswer.YES, buffer.poll(7_100))
        assertNull(buffer.poll(9_000))
    }
}

class RemoteKeyTest {
    private val assigned = RemoteKey(183, 398)

    @Test fun repeatedEventsActivateOnce() {
        val gate = RemoteKeyGate()
        fun press(now: Long, down: Boolean = true, repeat: Int = 0) = gate.onKey(assigned, down, repeat, 183, 398, now)
        assertTrue(press(0).activate)
        assertFalse(press(50, repeat = 1).activate)
        assertTrue(press(60, down = false).consume)
        assertFalse(press(200).activate)
        assertTrue(press(2_000).activate)
    }

    @Test fun otherButtonsPassThrough() {
        val gate = RemoteKeyGate()
        assertFalse(gate.onKey(assigned, true, 0, 184, 399, 0).consume)
        assertFalse(gate.onKey(null, true, 0, 183, 398, 0).consume)
    }

    @Test fun navigationAndSystemButtonsCannotBeAssigned() {
        for (code in listOf(3, 4, 19, 20, 21, 22, 23, 24, 25, 26, 66)) assertFalse("$code", RemoteKeyPolicy.isAssignable(code, 1))
        assertTrue(RemoteKeyPolicy.isAssignable(183, 398))
        assertTrue(RemoteKeyPolicy.isAssignable(0, 240))
        assertFalse(RemoteKeyPolicy.isAssignable(0, 0))
        assertFalse(RemoteKey(0, 240).matches(0, 241))
    }
}

class ExampleKeyTest {
    @Test fun theExampleNeverReplacesASavedKey() {
        assertTrue(ExampleKey.mayStore(ExampleKey.VALUE, hasSavedKey = false))
        assertFalse(ExampleKey.mayStore(ExampleKey.VALUE, hasSavedKey = true))
        assertTrue(ExampleKey.mayStore("another-key", hasSavedKey = true))
        assertFalse(ExampleKey.mayStore("  ", hasSavedKey = false))
    }
}
