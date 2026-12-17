package com.sajid.freefall.control

import android.content.Context
import android.media.AudioManager
import android.os.Build
import com.sajid.freefall.core.ToolResult
import com.sajid.freefall.core.VolumeControl
import kotlin.math.roundToInt

/** Volume through AudioManager. Every change is read back before it is reported as done. */
class VolumeController(context: Context) : VolumeControl {
    private val audio = context.getSystemService(AudioManager::class.java)

    private val streams = linkedMapOf(
        "media" to AudioManager.STREAM_MUSIC,
        "ring" to AudioManager.STREAM_RING,
        "notification" to AudioManager.STREAM_NOTIFICATION,
        "alarm" to AudioManager.STREAM_ALARM,
        "call" to AudioManager.STREAM_VOICE_CALL,
    )

    override fun volumes(): ToolResult {
        val levels = streams.mapValues { percentOf(it.value) }
        return ToolResult.ok(levels.entries.joinToString { "${it.key} ${it.value}%" }, levels)
    }

    override fun setVolume(stream: String, action: String, percent: Int?): ToolResult {
        val type = streams[stream] ?: return ToolResult.fail("Unknown volume '$stream'.")
        if (audio.isVolumeFixed) return ToolResult.fail("This device has a fixed volume that apps cannot change.")
        return try {
            when (action) {
                "mute" -> mute(stream, type)
                "unmute" -> unmute(stream, type)
                else -> change(stream, type, action, percent)
            }
        } catch (_: SecurityException) {
            ToolResult.fail(
                "Permission required: Android blocks this while Do Not Disturb rules apply. Open do_not_disturb_access to allow it.",
                mapOf("permission_required" to true),
            )
        }
    }

    private fun minimum(type: Int) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audio.getStreamMinVolume(type) else 0

    private fun percentOf(type: Int): Int {
        val max = audio.getStreamMaxVolume(type)
        return if (max <= 0) 0 else (audio.getStreamVolume(type) * 100f / max).roundToInt()
    }

    private fun silent(type: Int) = audio.isStreamMute(type) || audio.getStreamVolume(type) == 0

    private fun mute(stream: String, type: Int): ToolResult {
        if (silent(type)) return ToolResult.ok("$stream volume is already muted.")
        audio.adjustStreamVolume(type, AudioManager.ADJUST_MUTE, 0)
        return if (silent(type)) ToolResult.ok("$stream volume muted.")
        else ToolResult.fail("Android did not mute the $stream volume.")
    }

    private fun unmute(stream: String, type: Int): ToolResult {
        if (!silent(type)) return ToolResult.ok("$stream volume is not muted.")
        audio.adjustStreamVolume(type, AudioManager.ADJUST_UNMUTE, 0)
        // A stream turned down to zero has nothing to restore, so give it one audible step.
        if (audio.getStreamVolume(type) == 0) audio.setStreamVolume(type, step(type), 0)
        return if (!silent(type)) ToolResult.ok("$stream volume is on at ${percentOf(type)}%.")
        else ToolResult.fail("Android did not unmute the $stream volume.")
    }

    private fun step(type: Int) = (audio.getStreamMaxVolume(type) / 10f).roundToInt().coerceAtLeast(1)

    private fun change(stream: String, type: Int, action: String, percent: Int?): ToolResult {
        val max = audio.getStreamMaxVolume(type)
        val muted = audio.isStreamMute(type)
        val current = audio.getStreamVolume(type)
        val wanted = when (action) {
            "up" -> current + step(type)
            "down" -> current - step(type)
            "set" -> (max * (percent ?: return ToolResult.fail("Missing percentage.")) / 100f).roundToInt()
            else -> return ToolResult.fail("Unknown volume action.")
        }.coerceIn(minimum(type), max)
        if (wanted == current && !(muted && wanted > 0)) {
            return ToolResult.ok("$stream volume is already ${percentOf(type)}%.", mapOf("percent" to percentOf(type)))
        }
        if (muted && wanted > 0) audio.adjustStreamVolume(type, AudioManager.ADJUST_UNMUTE, 0)
        audio.setStreamVolume(type, wanted, AudioManager.FLAG_SHOW_UI)
        if (audio.getStreamVolume(type) != wanted) return ToolResult.fail("Android did not change the $stream volume.")
        return ToolResult.ok("$stream volume is now ${percentOf(type)}%.", mapOf("percent" to percentOf(type)))
    }
}
