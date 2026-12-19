package com.sajid.freefall

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle

/**
 * Android's "assistant" entry point. A TV remote's voice/Assistant button, or a phone's assistant gesture,
 * opens this when SAiM is chosen as the default assistant app. It has no screen of its own: it starts or
 * ends the voice session and closes at once, so the app underneath stays in front.
 */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val controller = JarvisApp.controller(this)
        val state = controller.state.value
        val micAllowed = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        when {
            state.interaction || state.liveMode -> controller.endSession()
            micAllowed && state.screenControl -> controller.openInteraction()
            else -> startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_START_VOICE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        }
        finish()
    }
}
