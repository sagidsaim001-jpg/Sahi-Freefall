package com.sajid.freefall

import com.sajid.freefall.core.*
import org.junit.Assert.*
import org.junit.Test

class WakeWordsTest {
    private val words = WakeWords(WakeWords.DEFAULTS)

    @Test fun wakeWordsAreHeardInAnyScript() {
        for (said in listOf("SAiM youtube kholo", "Jarvis, volume kam karo", "hello bhai torch on", "yaar scroll down", "सैम यूट्यूब खोलो", "سیم واپس جاؤ", "Sajid time kya hai"))
            assertTrue(said, words.heard(said))
    }

    @Test fun backgroundTalkDoesNotWake() {
        for (said in listOf("youtube kholo", "kal match dekhna hai", "what time is it", "samosa khana hai"))
            assertFalse(said, words.heard(said))
    }

    @Test fun strippedSentenceRoutesLikeTheBareCommand() {
        assertEquals(CommandRouter.route("youtube kholo"), CommandRouter.route(words.strip("hello bhai youtube kholo")))
        assertEquals(CommandRouter.route("youtube kholo"), CommandRouter.route(words.strip("हैलो भाई youtube kholo")))
        assertEquals(LocalCommand.Stop, CommandRouter.route(words.strip("Jarvis stop")))
    }

    @Test fun ownWordsCanBeAdded() {
        val mine = WakeWords(WakeWords.parse("ustad, oye"))
        assertTrue(mine.heard("Oye volume up"))
        assertFalse(mine.heard("jarvis volume up"))
    }
}
