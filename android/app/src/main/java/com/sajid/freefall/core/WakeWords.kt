package com.sajid.freefall.core

/**
 * Words people say before a command ("saim", "jarvis", "hello bhai"). Matches on the words that were
 * heard, in any script. It does not recognise a voice, so anyone who says the word wakes SAiM.
 */
class WakeWords(raw: List<String>) {
    private val phrases = raw.map(::key).filter { it.isNotEmpty() }.distinct().sortedByDescending { it.length }

    // Not CommandRouter.normalize or ScriptNormalizer: both throw "saim" away as filler, which is what we look for.
    private fun key(text: String) = text.trim().lowercase()
        .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun heard(text: String): Boolean {
        val said = " ${key(text)} "
        return phrases.any { " $it " in said }
    }

    /** The sentence without its wake words, so "hello bhai youtube kholo" routes like "youtube kholo". */
    fun strip(text: String): String {
        var said = " ${key(text)} "
        for (p in phrases) said = said.replace(" $p ", " ")
        return said.trim()
    }

    companion object {
        val DEFAULTS = listOf(
            "saim", "saaim", "sam", "सैम", "साइम", "سیم", "صائم",
            "sajid", "साजिद", "ساجد", "jarvis", "जार्विस", "जारविस", "جاروس",
            "yaar", "यार", "یار", "bhai", "भाई", "بھائی", "hello", "हैलो", "ہیلو",
        )
        fun parse(setting: String): List<String> = setting.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.take(30)
    }
}
