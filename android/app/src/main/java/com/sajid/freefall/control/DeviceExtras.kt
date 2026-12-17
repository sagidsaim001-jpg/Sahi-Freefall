package com.sajid.freefall.control

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import com.sajid.freefall.core.ExtraControl
import com.sajid.freefall.core.ToolCall
import com.sajid.freefall.core.ToolResult
import kotlin.math.roundToInt

/** Media keys, flashlight, brightness, timers and alarms through public Android APIs. */
class DeviceExtras(private val context: Context) : ExtraControl {
    override fun perform(call: ToolCall): ToolResult = runCatching {
        when (call.name) {
            "media_control" -> media(call.args["action"] as String)
            "set_torch" -> torch(call.args["state"] == "on")
            "set_brightness" -> brightness(call.args["action"] as String, call.args["percent"] as? Int)
            "set_timer" -> clock(
                Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, call.args["seconds"] as Int), "Timer started.",
            )
            "set_alarm" -> clock(
                Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, call.args["hour"] as Int)
                    .putExtra(AlarmClock.EXTRA_MINUTES, call.args["minute"] as Int),
                "Alarm set.",
            )
            else -> ToolResult.fail("Unknown control.")
        }
    }.getOrElse { ToolResult.fail("This device did not allow that action.") }

    private fun media(action: String): ToolResult {
        val key = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "forward" -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            "rewind" -> KeyEvent.KEYCODE_MEDIA_REWIND
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val audio = context.getSystemService(AudioManager::class.java)
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0))
        // Android does not report whether a player acted on the key.
        return ToolResult.ok("Sent ${action.replace('_', ' ')} to the media player.")
    }

    private fun torch(on: Boolean): ToolResult {
        val cameras = context.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return ToolResult.fail("This device has no flashlight.")
        cameras.setTorchMode(id, on)
        return ToolResult.ok(if (on) "Flashlight on." else "Flashlight off.")
    }

    private fun brightness(action: String, percent: Int?): ToolResult {
        if (!Settings.System.canWrite(context)) {
            return ToolResult.fail(
                "Permission required: open modify_settings_access and allow SAJI JARVIS to change settings.",
                mapOf("permission_required" to true),
            )
        }
        val resolver = context.contentResolver
        val current = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val wanted = when (action) {
            "up" -> current + 40
            "down" -> current - 40
            else -> (255 * (percent ?: return ToolResult.fail("Missing percentage.")) / 100f).roundToInt()
        }.coerceIn(3, 255)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, wanted)
        return ToolResult.ok("Brightness is now ${(wanted * 100f / 255).roundToInt()}%.")
    }

    private fun clock(intent: Intent, done: String): ToolResult {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return ToolResult.ok(done)
    }
}
