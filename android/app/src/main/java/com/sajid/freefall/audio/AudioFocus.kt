package com.sajid.freefall.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/** Asks music and video apps to pause while the microphone is open, so they are not heard as commands. */
class AudioFocus(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null

    fun hold() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || request != null) return
        val built = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .build()
        audio.requestAudioFocus(built)
        request = built
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) request?.let { audio.abandonAudioFocusRequest(it) }
        request = null
    }
}
