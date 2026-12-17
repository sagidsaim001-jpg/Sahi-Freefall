package com.sajid.freefall

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sajid.freefall.ui.JarvisRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { JarvisRoot(JarvisApp.controller(this)) }
    }

    /** During remote setup, a key arriving here shows the Accessibility filter never received it. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        JarvisApp.controller(this).remote.onActivityKey(event)
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        JarvisApp.controller(this).onAccessibilityChanged()
    }
}
