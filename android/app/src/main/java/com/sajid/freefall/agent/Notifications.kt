package com.sajid.freefall.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.sajid.freefall.MainActivity
import com.sajid.freefall.R
import com.sajid.freefall.ScreenCaptureService
import com.sajid.freefall.VoiceSessionService

object Notifications {
    const val VOICE_ID = 71
    const val SCREEN_ID = 73
    private const val CHANNEL = "jarvis_sessions"

    private fun builder(context: Context): Notification.Builder {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Live sessions", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(open)
            .setOngoing(true)
    }

    private fun action(context: Context, label: String, intent: Intent, code: Int): Notification.Action {
        val pending = PendingIntent.getService(context, code, intent, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null, label, pending).build()
    }

    fun voice(context: Context, offline: Boolean = false): Notification = builder(context)
        .setContentTitle("SAiM is listening")
        .setContentText(if (offline) "Offline mode: speech is handled by this device." else "Your microphone is streaming to Gemini.")
        .addAction(action(context, "Stop task", Intent(context, VoiceSessionService::class.java).setAction(VoiceSessionService.ACTION_STOP_TASK), 1))
        .addAction(action(context, "End session", Intent(context, VoiceSessionService::class.java).setAction(VoiceSessionService.ACTION_END), 2))
        .build()

    fun screen(context: Context): Notification = builder(context)
        .setContentTitle("SAiM can see your screen")
        .setContentText("Screen sharing is on.")
        .addAction(action(context, "Stop sharing", Intent(context, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP), 3))
        .build()
}
