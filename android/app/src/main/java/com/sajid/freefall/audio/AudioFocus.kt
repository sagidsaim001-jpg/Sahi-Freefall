package com.sajid.freefall.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

/** Asks music and video apps to pause while the microphone is open, so they are not heard as commands. */
class AudioFocus(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null
    private val main = Handler(Looper.getMainLooper())
    private var pausedByUs = false

    // Some players ignore the focus request, so they also get a pause key.
    private val pauseStubborn = Runnable {
        if (audio.isMusicActive) {
            key(KeyEvent.KEYCODE_MEDIA_PAUSE)
            pausedByUs = true
        }
    }

    private fun key(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    /** The user chose what should be playing, so do not resume the old media afterwards. */
    fun forget() {
        main.removeCallbacks(pauseStubborn)
        pausedByUs = false
    }

    fun hold() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || request != null) return
        val built = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build()
        audio.requestAudioFocus(built)
        request = built
        main.postDelayed(pauseStubborn, 400)
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) request?.let { audio.abandonAudioFocusRequest(it) }
        request = null
        main.removeCallbacks(pauseStubborn)
        if (pausedByUs) key(KeyEvent.KEYCODE_MEDIA_PLAY)
        pausedByUs = false
    }
}
