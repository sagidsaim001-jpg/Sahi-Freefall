package com.sajid.freefall

import com.sajid.freefall.core.*
import org.junit.Assert.*
import org.junit.Test

class ShortcutBookTest {
    @Test fun taughtWordsAreRewrittenBeforeRouting() {
        val saved = mutableListOf<Map<String, String>>()
        val book = ShortcutBook { saved += it }
        assertEquals(ShortcutBook.Taught.Saved("yt", "youtube"), book.teach("yt ka matlab youtube"))
        assertEquals(1, saved.size)
        assertEquals(CommandRouter.route("youtube kholo"), CommandRouter.route(book.apply("SAiM, yt kholo")))
        assertEquals("ytx kholo", book.apply("ytx kholo"))
        assertEquals(ShortcutBook.Taught.Saved("torch", "torch on"), book.teach("torch means torch on"))
    }

    @Test fun ordinarySentencesAreNotLessons() {
        assertNull(ShortcutBook().teach("youtube kholo"))
        assertNull(ShortcutBook().teach("volume kam karo"))
    }

    @Test fun stopAndConfirmWordsCannotBeRedefined() {
        val book = ShortcutBook()
        for (said in listOf("stop ka matlab play", "haan ka matlab delete", "ruko means open", "nahi ka matlab yes"))
            assertTrue(said, book.teach(said) is ShortcutBook.Taught.Refused)
        assertEquals(0, book.size)
    }

    @Test fun limitsAndForgetting() {
        val book = ShortcutBook()
        repeat(ShortcutBook.MAX) { book.teach("w$it ka matlab app$it") }
        assertTrue(book.teach("extra ka matlab app") is ShortcutBook.Taught.Refused)
        book.forget("w1"); assertEquals(ShortcutBook.MAX - 1, book.size)
        book.clear(); assertEquals(0, book.size)
    }

    @Test fun persistedPairsComeBack() {
        assertEquals("youtube kholo", ShortcutBook(mapOf("yt" to "youtube")).apply("yt kholo"))
    }
}
