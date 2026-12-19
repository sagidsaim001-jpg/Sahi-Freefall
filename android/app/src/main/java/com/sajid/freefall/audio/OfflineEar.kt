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
 * Listens with Android's speech recogniser, one utterance after another. TV recognisers differ:
 * try the same Indian-English locale used by SAJI Voice first, then other installed language services.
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

    /** True only when the app is deliberately operating offline. */
    var preferOffline = true

    /** TV: one request per button press; stay quiet until asked again. */
    var oneShot = false
    private var hold = false
    private var heardOnce = false
    private var oneShotStartedAt = 0L

    var running = false
        private set

    private val again = Runnable { listen() }
    private val watchdog = Runnable { fault() }

    private val languages: List<String>
        get() = if (preferOffline) OFFLINE_LANGUAGES else ONLINE_LANGUAGES

    fun start() {
        onDevice = preferOffline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!onDevice && !SpeechRecognizer.isRecognitionAvailable(context)) {
            onFailed(UNAVAILABLE)
            return
        }
        running = true
        paused = false
        hold = false
        heardOnce = false
        oneShotStartedAt = android.os.SystemClock.uptimeMillis()
        language = 0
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
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languages[language.coerceIn(languages.indices)])
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (preferOffline) {
                request.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            } else {
                // Same online free-form request style used by the working SAJI Voice Android app.
                request.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }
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
        if (++faults > MAX_FAULTS) {
            fail(if (preferOffline) OFFLINE_SERVICE_FAILED else ONLINE_SERVICE_FAILED)
        } else {
            schedule(800)
        }
    }

    private fun nextLanguage() {
        val available = languages
        when {
            ++language < available.size -> schedule(350)
            onDevice && SpeechRecognizer.isRecognitionAvailable(context) -> {
                onDevice = false
                language = 0
                schedule(350)
            }
            else -> {
                language = 0
                fail(if (preferOffline) NO_PACK else NO_NET)
            }
        }
    }

    private fun fail(message: String) {
        stop()
        onFailed(message)
    }

    /** TV remote sessions keep waiting through recogniser silence until the 40-second window expires. */
    private fun retryOneShotOrFail() {
        if (android.os.SystemClock.uptimeMillis() - oneShotStartedAt < ONE_SHOT_IDLE_MS) {
            schedule(250)
        } else {
            fail(NOTHING)
        }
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
                if (heard.isEmpty() && !heardOnce) return retryOneShotOrFail()
                hold = true
                if (heard.isNotEmpty()) {
                    heardOnce = true
                    onHeard(heard)
                }
                return
            }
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
                        if (!heardOnce) retryOneShotOrFail() else hold = true
                    } else {
                        schedule(300)
                    }
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Microphone ki permission chahiye.")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> {
                    // A TV may have a recogniser service that cannot handle its default locale.
                    // Try the other supported locales before claiming that Wi-Fi is disconnected.
                    nextLanguage()
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    if (++faults > MAX_FAULTS) fail(if (preferOffline) OFFLINE_SERVICE_FAILED else ONLINE_SERVICE_FAILED)
                    else schedule(500)
                }
                12, 13 -> nextLanguage()
                else -> fault()
            }
        }
    }

    companion object {
        // Online first matches SAJI Voice's working en-IN configuration. Offline keeps Hindi first.
        private val ONLINE_LANGUAGES = listOf("en-IN", "hi-IN", "en-US", "ur-PK")
        private val OFFLINE_LANGUAGES = listOf("hi-IN", "en-IN", "en-US", "ur-PK")
        private const val SILENT_SERVICE_MS = 20_000L
        private const val ONE_SHOT_IDLE_MS = 40_000L
        private const val MAX_FAULTS = 5
        const val UNAVAILABLE = "Is device par speech recognition service nahi hai."
        const val NO_MIC = "TV ka microphone app ko nahi mil raha. SAiM ko Microphone permission dein ya doosra mic chunein."
        private const val NOTHING = "Kuch sunai nahi diya. Button dobara dabakar bolein."
        const val NO_NET = "TV ka speech-recognition service connect nahi ho pa raha. Wi-Fi connected ho sakta hai, lekin TV ka voice service request fail kar raha hai."
        private const val NO_PACK = "Offline speech pack nahi mila. Internet on karke Google ki voice settings mein Hindi ya English offline speech download karein."
        private const val OFFLINE_SERVICE_FAILED = "Offline speech service baar baar band ho rahi hai. Mic dobara on karein."
        private const val ONLINE_SERVICE_FAILED = "TV ka speech-recognition service baar baar band ho raha hai. TV ke system voice input ko check karein."
    }
}
