package com.sajid.freefall.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import com.sajid.freefall.agent.AgentController

/** Shows the floating mic. Accessibility is asked for only while it is still off. */
fun turnOn(context: Context, controller: AgentController) {
    controller.settings.floatingOrb = true
    controller.renderOverlay()
    if (!controller.state.value.screenControl) openAccessibilitySettings(context)
    else keepRunning(context)
}

/** Ends the session and hides the floating mic until Start is pressed again. */
fun turnOff(controller: AgentController) {
    controller.settings.floatingOrb = false
    controller.endSession()
    controller.stopScreen()
    controller.renderOverlay()
}

/** Asks once for battery exemption, so the system is less likely to close the assistant. */
@SuppressLint("BatteryLife")
private fun keepRunning(context: Context) {
    val power = context.getSystemService(PowerManager::class.java)
    if (power.isIgnoringBatteryOptimizations(context.packageName)) return
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
