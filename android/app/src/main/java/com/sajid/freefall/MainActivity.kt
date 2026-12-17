package com.sajid.freefall

import android.os.Bundle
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

    override fun onResume() {
        super.onResume()
        JarvisApp.controller(this).onAccessibilityChanged()
    }
}
