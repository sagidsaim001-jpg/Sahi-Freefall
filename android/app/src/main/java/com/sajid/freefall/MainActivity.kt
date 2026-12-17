package com.sajid.freefall

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sajid.freefall.ui.JarvisRoot

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_START_VOICE = "com.sajid.freefall.START_VOICE"
        private const val VOICE_START_PERMISSION = 91
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { JarvisRoot(JarvisApp.controller(this)) }
        consumeVoiceStartIntent()
    }

    /** During remote setup, a key arriving here shows the Accessibility filter never received it. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        JarvisApp.controller(this).remote.onActivityKey(event)
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeVoiceStartIntent()
    }

    private fun consumeVoiceStartIntent() {
        if (!intent.getBooleanExtra(EXTRA_START_VOICE, false)) return
        intent.removeExtra(EXTRA_START_VOICE)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            JarvisApp.controller(this).startVoice()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), VOICE_START_PERMISSION)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != VOICE_START_PERMISSION) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            JarvisApp.controller(this).startVoice()
        } else {
            Toast.makeText(this, "SAiM microphone permission was not granted.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        JarvisApp.controller(this).onAccessibilityChanged()
    }
}
