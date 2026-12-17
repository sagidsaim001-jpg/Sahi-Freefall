package com.sajid.freefall.agent

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

/**
 * Writes crashes and system kills into the on-device history. Only the error type and code
 * location are kept, never messages, which could contain screen text.
 */
object ExitRecorder {
    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val at = error.stackTrace.firstOrNull { it.className.startsWith("com.sajid") }
                TaskLog(context).add("app_crash", false, "${error.javaClass.simpleName} ${at?.fileName}:${at?.lineNumber}")
            }
            previous?.uncaughtException(thread, error)
        }
        runCatching { recordLastExit(context) }
    }

    private fun recordLastExit(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val exit = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return
        val seen = context.getSharedPreferences("exit", Context.MODE_PRIVATE)
        if (exit.timestamp <= seen.getLong("last", 0)) return
        seen.edit().putLong("last", exit.timestamp).apply()
        val why = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed"
            ApplicationExitInfo.REASON_ANR -> "stopped responding"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "closed by Android: low memory"
            ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_OTHER,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "closed by the system"
            else -> return
        }
        TaskLog(context).add("app_closed", false, "$why (code ${exit.reason})")
    }
}
