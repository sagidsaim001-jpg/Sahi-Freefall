package com.sajid.freefall.agent

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Speaks Jarvis's own confirmation question with the phone's built-in text-to-speech. Gemini cannot
 * ask it, because it is waiting for the result of the very action that needs permission.
 */
class Prompter(private val context: Context) {
    @Volatile var speaking = false
        private set
    private var tts: TextToSpeech? = null
    private var ready = CompletableDeferred<Boolean>()

    suspend fun say(text: String) {
        val engine = tts ?: run {
            ready = CompletableDeferred()
            val pending = ready
            TextToSpeech(context) { status -> pending.complete(status == TextToSpeech.SUCCESS) }.also { tts = it }
        }
        if (withTimeoutOrNull(3_000) { ready.await() } != true) return
        val done = CompletableDeferred<Unit>()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { done.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { done.complete(Unit) }
        })
        speaking = true
        try {
            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-confirm") == TextToSpeech.SUCCESS) {
                withTimeoutOrNull(6_000) { done.await() }
            }
        } finally {
            speaking = false
        }
    }

    fun release() {
        speaking = false
        tts?.let { runCatching { it.stop(); it.shutdown() } }
        tts = null
    }
}
