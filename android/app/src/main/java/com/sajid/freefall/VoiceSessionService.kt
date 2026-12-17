package com.sajid.freefall

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.sajid.freefall.agent.Notifications

/** Keeps the microphone legal and visible while the user works in other apps. */
class VoiceSessionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = JarvisApp.controller(this)
        when (intent?.action) {
            ACTION_STOP_TASK -> controller.stopByUser()
            ACTION_END -> controller.endSession()
            ACTION_START -> try {
                val notification = Notifications.voice(this, controller.state.value.offline)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startForeground(Notifications.VOICE_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(Notifications.VOICE_ID, notification)
                }
                starting = false
                controller.onVoiceServiceReady()
            } catch (e: Exception) {
                starting = false
                controller.onVoiceServiceFailed(e.message ?: "Android refused the microphone service.")
                stopSelf()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away ends the session and releases the microphone.
        JarvisApp.controller(this).endSession()
    }

    companion object {
        const val ACTION_START = "com.sajid.freefall.START_VOICE"
        const val ACTION_END = "com.sajid.freefall.END_SESSION"
        const val ACTION_STOP_TASK = "com.sajid.freefall.STOP_TASK"

        /** Stopping a foreground service before it has started crashes the app. */
        @Volatile private var starting = false

        fun start(context: Context) {
            starting = true
            context.startForegroundService(Intent(context, VoiceSessionService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            if (starting) return
            context.stopService(Intent(context, VoiceSessionService::class.java))
        }
    }
}
