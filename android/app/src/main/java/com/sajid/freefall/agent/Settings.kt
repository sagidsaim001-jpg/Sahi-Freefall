package com.sajid.freefall.agent

import android.app.ActivityManager
import android.content.Context
import com.sajid.freefall.EncryptedSecretStore
import com.sajid.freefall.ai.GeminiProtocol
import com.sajid.freefall.core.RemoteKey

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
    var learningEnabled: Boolean
        get() = prefs.getBoolean("learning_enabled", true)
        set(v) = put("learning_enabled", v)
    var confirmEveryAction: Boolean
        get() = prefs.getBoolean("confirm_every_action", false)
        set(v) = put("confirm_every_action", v)
    var privacyMode: Boolean
        get() = prefs.getBoolean("privacy_mode", true)
        set(v) = put("privacy_mode", v)
    /** Live Vision frame cadence. 500 ms = about 2 frames/second; bounded for ARM32 devices. */
    var frameIntervalMs: Int
        get() = prefs.getInt("frame_interval", 1000).coerceIn(1000, 5000)
        set(v) = prefs.edit().putInt("frame_interval", v.coerceIn(1000, 5000)).apply()
    var continuousScreen: Boolean
        get() = prefs.getBoolean("continuous_screen", true)
        set(v) = put("continuous_screen", v)
    var highQualityFrames: Boolean
        get() = prefs.getBoolean("hq_frames", !lowRam)
        set(v) = put("hq_frames", v)
    var lowMemory: Boolean
        get() = prefs.getBoolean("low_memory", lowRam)
        set(v) = put("low_memory", v)
    var ecoAnimations: Boolean
        get() = prefs.getBoolean("eco_animations", lowRam)
        set(v) = put("eco_animations", v)
    /** When on, SAiM answers only after one of the wake words is heard (or a deliberate tap). */
    var wakeWordEnabled: Boolean
        get() = prefs.getBoolean("wake_word_enabled", false)
        set(v) = put("wake_word_enabled", v)
    var wakeWords: String
        get() = prefs.getString("wake_words", null) ?: com.sajid.freefall.core.WakeWords.DEFAULTS.joinToString(", ")
        set(v) = put("wake_words", v)
    var persistentVoiceMode: Boolean
        get() = prefs.getBoolean("persistent_voice_mode", false)
        set(v) = put("persistent_voice_mode", v)

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = put("onboarded", v)

    var floatingOrb: Boolean
        get() = prefs.getBoolean("floating_orb", true)
        set(v) = put("floating_orb", v)
    var accessibilityWasConnected: Boolean
        get() = prefs.getBoolean("accessibility_was_connected", false)
        set(v) = put("accessibility_was_connected", v)

    /** Orb position as a fraction of the free screen space, so it survives rotation. */
    var orbPosition: Pair<Float, Float>
        get() = prefs.getFloat("orb_x", 0.5f) to prefs.getFloat("orb_y", 0f)
        set(v) = prefs.edit().putFloat("orb_x", v.first).putFloat("orb_y", v.second).apply()

    var remoteEnabled: Boolean
        get() = prefs.getBoolean("remote_enabled", true)
        set(v) = put("remote_enabled", v)
    var remoteKey: RemoteKey?
        get() = if (!prefs.contains("remote_code")) null
        else RemoteKey(prefs.getInt("remote_code", 0), prefs.getInt("remote_scan", 0))
        set(v) {
            val edit = prefs.edit()
            if (v == null) edit.remove("remote_code").remove("remote_scan")
            else edit.putInt("remote_code", v.keyCode).putInt("remote_scan", v.scanCode)
            edit.apply()
        }

    fun clearAll() {
        prefs.edit().clear().apply()
        EncryptedSecretStore.save(context, "")
    }

    private fun put(key: String, value: String) = prefs.edit().putString(key, value).apply()
    private fun put(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
}
