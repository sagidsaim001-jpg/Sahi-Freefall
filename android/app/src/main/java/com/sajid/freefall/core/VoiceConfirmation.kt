package com.sajid.freefall.core

enum class VoiceAnswer { YES, NO, UNCLEAR }

/**
 * Understands the answer to SAiM's own confirmation prompt. Only a whole utterance that is
 * clearly a yes counts as consent; everything else is a no or unclear.
 */
object ConfirmationParser {
    private val yes = setOf(
        "confirm", "confirm karo", "confirm kar do", "confirm it", "haan confirm", "ok confirm", "कन्फर्म", "कंफर्म", "کنفرم",
        "haan", "han", "haa", "yes", "yes please", "haan haan", "yes yes", "haan karo", "haan kar do", "yes do it",
        "हाँ", "हां", "हा", "हाँ हाँ", "हां हां", "हाँ करो", "हां करो", "ہاں", "ہاں ہاں", "جی ہاں", "ہاں کرو", "यस",
    )
    private val no = setOf(
        "cancel karo", "cancel kar do", "cancel it", "कैंसल", "कैंसिल", "کینسل",
        "nahi", "nahin", "nahee", "nai", "naa", "na", "no", "nope", "mat karo", "nahi karo", "nahi nahi", "no no",
        "no thanks", "dont", "don t", "do not", "cancel", "rehne do", "नहीं", "नही", "ना", "नहीं नहीं", "मत करो",
        "نہیں", "نہیں نہیں", "مت کرو", "नो",
    )
    private val filler = setOf("saim", "saaim", "सैम", "साइम", "سائم", "ji", "जी", "جی", "please", "plz", "um", "uh", "hmm")

    fun parse(text: String): VoiceAnswer {
        val words = text.lowercase()
            .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
            .split(' ').filter { it.isNotBlank() }
        val trimmed = words.filter { it !in filler }.joinToString(" ")
        val full = words.joinToString(" ")
        return when {
            trimmed in no || full in no -> VoiceAnswer.NO
            trimmed in yes || full in yes -> VoiceAnswer.YES
            else -> VoiceAnswer.UNCLEAR
        }
    }
}

/**
 * Collects the transcript pieces of one spoken answer and judges them once the speaker pauses.
 * Pieces that arrive before [openAt] are dropped: they belong to the command, or to SAiM's own voice.
 */
class VoiceAnswerBuffer(private var openAt: Long, private val settleMs: Long = 800) {
    private var text = ""
    private var lastAt = 0L

    fun feed(piece: String, now: Long) {
        if (now < openAt) return
        text += piece
        lastAt = now
    }

    /** Null until an utterance has finished. */
    fun poll(now: Long): VoiceAnswer? {
        if (text.isBlank() || now - lastAt < settleMs) return null
        val answer = ConfirmationParser.parse(text)
        text = ""
        return answer
    }

    fun reopen(at: Long) {
        openAt = at
        text = ""
    }
}
