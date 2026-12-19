package com.sajid.freefall.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Listens with the recogniser already on the device, one utterance after another. Which languages
 * work offline depends on the maker and on the downloaded speech packs, so they are tried in turn.
 * Call from the main thread only.
 */
class OfflineEar(
    private val context: Context,
    private val onHeard: (List<String>) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onFailed: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var paused = false
    private var generation = 0
    private var language = 0
    private var faults = 0
    private var onDevice = false

    /** False on a TV that is online: the normal recogniser (like Saji Voice), not the on-device one. */
    var preferOffline = true

    /** TV: one request per button press. Listens once, then stays quiet (no repeated start sound) until asked again. */
    var oneShot = false
    private var hold = false
    private var heardOnce = false

    var running = false
        private set

    private val again = Runnable { listen() }
    private val watchdog = Runnable { fault() }

    fun start() {
        onDevice = preferOffline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(context)) {
            onFailed(UNAVAILABLE)
            return
        }
        running = true
        paused = false
        hold = false
        heardOnce = false
        faults = 0
        listen()
    }

    /** Stops hearing while the app itself is speaking. */
    fun pause() {
        paused = true
        drop()
    }

    /** [force] listens again even in one-shot mode (for a Yes/No answer). */
    fun resume(force: Boolean = false) {
        if (!running || !paused) return
        paused = false
        if (hold && !force) return
        hold = false
        schedule(200)
    }

    fun stop() {
        running = false
        drop()
    }

    private fun drop() {
        generation++
        main.removeCallbacks(again)
        main.removeCallbacks(watchdog)
        recognizer?.let { runCatching { it.cancel(); it.destroy() } }
        recognizer = null
    }

    private fun schedule(delayMs: Long) {
        drop()
        main.postDelayed(again, delayMs)
    }

    private fun listen() {
        if (!running || paused) return
        drop()
        try {
            val built = if (onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
            recognizer = built
            built.setRecognitionListener(Listener(generation))
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGES[language])
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (preferOffline) request.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            else request
                .putExtra("android.speech.extras.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", 1500L)
                .putExtra("android.speech.extras.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS", 1200L)
            built.startListening(request)
            alive()
        } catch (_: Exception) {
            fault()
        }
    }

    private fun alive() {
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, SILENT_SERVICE_MS)
    }

    private fun fault() {
        if (!running) return
        if (++faults > 5) fail(if (preferOffline) "Offline speech service baar baar band ho rahi hai. Mic dobara on karein." else NO_MIC)
        else schedule(800)
    }

    private fun nextLanguage() {
        when {
            ++language < LANGUAGES.size -> schedule(300)
            onDevice && SpeechRecognizer.isRecognitionAvailable(context) -> {
                onDevice = false
                language = 0
                schedule(300)
            }
            else -> {
                language = 0
                fail(if (preferOffline) NO_PACK else NO_MIC)
            }
        }
    }

    private fun fail(message: String) {
        stop()
        onFailed(message)
    }

    private inner class Listener(private val mine: Int) : RecognitionListener {
        private val current get() = mine == generation

        override fun onReadyForSpeech(params: Bundle?) { if (current) alive() }
        override fun onBeginningOfSpeech() { if (current) alive() }
        override fun onEndOfSpeech() { if (current) alive() }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onRmsChanged(rmsdB: Float) {
            if (!current) return
            alive()
            onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }

        override fun onResults(results: Bundle?) {
            if (!current) return
            faults = 0
            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (oneShot) {
                drop()
                if (heard.isEmpty() && !heardOnce) return fail(NOTHING)
                hold = true
                if (heard.isNotEmpty()) {
                    heardOnce = true
                    onHeard(heard)
                }
                return
            }
            // Scheduled first: the handler may pause or stop listening, which cancels this.
            schedule(300)
            if (heard.isNotEmpty()) onHeard(heard)
        }

        override fun onError(error: Int) {
            if (!current) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    faults = 0
                    if (oneShot) {
                        drop()
                        if (!heardOnce) fail(NOTHING) else hold = true
                    } else {
                        schedule(300)
                    }
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Microphone ki permission chahiye.")
                // Network, server, or (12 and 13) a language this device cannot do offline.
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                    if (preferOffline) nextLanguage() else fail(NO_NET)
                12, 13 -> nextLanguage()
                else -> fault()
            }
        }
    }

    companion object {
        /** Hindi first: it also writes English command words, which the parsers understand. */
        private val LANGUAGES = listOf("hi-IN", "en-IN", "en-US", "ur-PK")
        private const val SILENT_SERVICE_MS = 20_000L
        const val UNAVAILABLE = "Is device par offline speech recognition nahi hai."
        const val NO_MIC = "TV has no microphone for apps. TV ya remote ka mic app ko nahi mil raha: SAiM ko Microphone permission dein, ya doosra mic chunein."
        private const val NOTHING = "Kuch sunai nahi diya. Button dobara dabakar bolein."
        private const val NO_NET = "Voice ke liye internet chahiye. Internet check karein."
        private const val NO_PACK = "Offline speech pack nahi mila. Internet on karke Google ki voice settings mein " +
            "Offline speech recognition se Hindi ya English download karein."
    }
}
