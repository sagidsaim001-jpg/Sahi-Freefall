package com.sajid.freefall.agent

import android.app.ActivityManager
import android.content.Context
import com.sajid.freefall.EncryptedSecretStore
import com.sajid.freefall.ai.GeminiProtocol

/** Non-secret preferences. The API key goes through [EncryptedSecretStore] only. */
class Settings(private val context: Context) {
    private val prefs = context.getSharedPreferences("saji_jarvis_settings", Context.MODE_PRIVATE)
    private val lowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice

    var apiKey: String
        get() = EncryptedSecretStore.load(context)
        set(value) = EncryptedSecretStore.save(context, value.trim())

    var model: String
        get() = prefs.getString("model", null) ?: GeminiProtocol.DEFAULT_MODEL
        set(v) = put("model", v.trim())
    var voice: String
        get() = prefs.getString("voice", "Puck")!!
        set(v) = put("voice", v)
    var speed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit().putFloat("speed", v).apply()
    var voiceReplies: Boolean
        get() = prefs.getBoolean("voice_replies", true)
        set(v) = put("voice_replies", v)
    var hinglish: Boolean
        get() = prefs.getBoolean("hinglish", true)
        set(v) = put("hinglish", v)
    var language: String
        get() = prefs.getString("language", "English")!!
        set(v) = put("language", v)
    var instantCommands: Boolean
        get() = prefs.getBoolean("instant_commands", true)
        set(v) = put("instant_commands", v)
    var confirmEveryAction: Boolean
        get() = prefs.getBoolean("confirm_every_action", false)
        set(v) = put("confirm_every_action", v)
    var privacyMode: Boolean
        get() = prefs.getBoolean("privacy_mode", true)
        set(v) = put("privacy_mode", v)
    var frameIntervalMs: Int
        get() = prefs.getInt("frame_interval", 1000)
        set(v) = prefs.edit().putInt("frame_interval", v.coerceAtLeast(1000)).apply()
    var highQualityFrames: Boolean
        get() = prefs.getBoolean("hq_frames", !lowRam)
        set(v) = put("hq_frames", v)
    var lowMemory: Boolean
        get() = prefs.getBoolean("low_memory", lowRam)
        set(v) = put("low_memory", v)
    var ecoAnimations: Boolean
        get() = prefs.getBoolean("eco_animations", lowRam)
        set(v) = put("eco_animations", v)
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = put("onboarded", v)

    fun clearAll() {
        prefs.edit().clear().apply()
        EncryptedSecretStore.save(context, "")
    }

    private fun put(key: String, value: String) = prefs.edit().putString(key, value).apply()
    private fun put(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
}
