package com.sajid.freefall.control

import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Official Settings intents for each screen name, best first. Opening one changes nothing. */
object SystemSettingsController {
    fun intents(screen: String): List<Intent> = actions(screen).map(::Intent)

    private fun actions(screen: String): List<String> = when (screen) {
        "settings" -> listOf(Settings.ACTION_SETTINGS)
        "wifi" -> listOf(Settings.ACTION_WIFI_SETTINGS)
        "bluetooth", "connected_devices" -> listOf(Settings.ACTION_BLUETOOTH_SETTINGS)
        "display" -> listOf(Settings.ACTION_DISPLAY_SETTINGS)
        "apps" -> listOf(Settings.ACTION_APPLICATION_SETTINGS)
        "installed_apps" -> listOf(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS)
        "sound" -> listOf(Settings.ACTION_SOUND_SETTINGS)
        "battery" -> listOf(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS)
        "accessibility" -> listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        "language" -> listOf(Settings.ACTION_LOCALE_SETTINGS)
        "date_time" -> listOf(Settings.ACTION_DATE_SETTINGS)
        "location" -> listOf(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        // Android has no public hotspot screen; its entry is under network settings.
        "network", "hotspot" -> listOf(Settings.ACTION_WIRELESS_SETTINGS)
        "storage" -> listOf(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        "modify_settings_access" -> listOf(Settings.ACTION_MANAGE_WRITE_SETTINGS)
        "do_not_disturb_access" -> listOf(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        "internet_panel" -> panel("android.settings.panel.action.INTERNET_CONNECTIVITY") + Settings.ACTION_WIFI_SETTINGS
        "volume_panel" -> panel("android.settings.panel.action.VOLUME") + Settings.ACTION_SOUND_SETTINGS
        else -> emptyList()
    }

    private fun panel(action: String) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listOf(action) else emptyList()
}
