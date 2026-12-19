package com.sajid.freefall

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast

/** Fallback for a TV with no speech recogniser service: asks Android's voice-input window and sends the text on as a request. */
class SystemVoiceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "SAiM: bolo...")
        try {
            startActivityForResult(ask, REQUEST)
        } catch (_: Exception) {
            Toast.makeText(this, "TV has no microphone for apps", Toast.LENGTH_LONG).show()
            JarvisApp.controller(this).reportNoMic()
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (resultCode == RESULT_OK && !text.isNullOrBlank()) JarvisApp.controller(this).submitText(text)
        finish()
    }

    private companion object {
        const val REQUEST = 41
    }
}
