package com.sajid.freefall.agent

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/** Android TV reports a television UI mode; some boxes only declare the Leanback feature. */
fun isTv(context: Context): Boolean {
    val mode = context.getSystemService(UiModeManager::class.java)?.currentModeType
    val configured = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    return mode == Configuration.UI_MODE_TYPE_TELEVISION ||
        configured == Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
