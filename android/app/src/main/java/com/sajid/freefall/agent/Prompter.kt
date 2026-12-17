package com.sajid.freefall.agent

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Speaks SAiM's own confirmation question with the phone's built-in text-to-speech. Gemini cannot
 * ask it, because it is waiting for the result of the very action that needs permission.
 */
class Prompter(private val context: Context) {
    @Volatile var speaking = false
        private set
    private var tts: TextToSpeech? = null
    private var ready = CompletableDeferred<Boolean>()

    /** False when the phone could not speak. */
    suspend fun say(text: String): Boolean {
        val engine = tts ?: run {
            ready = CompletableDeferred()
            val pending = ready
            TextToSpeech(context) { status -> pending.complete(status == TextToSpeech.SUCCESS) }.also { tts = it }
        }
        if (withTimeoutOrNull(3_000) { ready.await() } != true) return false
        useLocalVoice(engine)
        val done = CompletableDeferred<Unit>()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { done.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { done.complete(Unit) }
        })
        speaking = true
        try {
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-confirm") != TextToSpeech.SUCCESS) return false
            withTimeoutOrNull(8_000) { done.await() }
        } finally {
            speaking = false
        }
        return true
    }

    /** A voice that needs the internet would be silent offline. */
    private fun useLocalVoice(engine: TextToSpeech) {
        runCatching {
            val current = engine.voice ?: return
            if (!current.isNetworkConnectionRequired) return
            engine.voices
                ?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == current.locale.language }
                ?.let { engine.setVoice(it) }
        }
    }

    fun release() {
        speaking = false
        tts?.let { runCatching { it.stop(); it.shutdown() } }
        tts = null
    }
}
