package com.sajid.freefall

import android.annotation.SuppressLint
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Path
import android.view.Display
import java.io.ByteArrayOutputStream
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.sajid.freefall.agent.OverlayController
import com.sajid.freefall.control.SystemSettingsController
import com.sajid.freefall.core.AppInfo
import com.sajid.freefall.core.DeviceControl
import com.sajid.freefall.core.ScreenSnapshot
import com.sajid.freefall.core.UiElement
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Performs the actions that the agent engine has validated. It reads the screen only when
 * asked; accessibility events are used solely to notice when the UI stops changing.
 */
class AgentAccessibilityService : AccessibilityService(), DeviceControl {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var lastEventAt = 0L
    private var screenCounter = 0
    private var lastHash = 0
    private var nodes: Map<String, AccessibilityNodeInfo> = emptyMap()
    private var shown: Map<String, UiElement> = emptyMap()
    var overlay: OverlayController? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlay?.destroy()
        overlay = OverlayController(this)
        if (!screenReceiverOn) {
            registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
            screenReceiverOn = true
        }
        updateKeyFiltering()
        JarvisApp.controller(this).onAccessibilityChanged()
    }

    private var screenReceiverOn = false
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            JarvisApp.controller(this@AgentAccessibilityService).onScreenOff()
        }
    }

    /** Asks Android for remote key events only on a TV, and only while a button is set up or being set up. */
    fun updateKeyFiltering() {
        val info = serviceInfo ?: return
        val controller = JarvisApp.controller(this)
        // On a TV the filter stays on (it is also declared in the config); only phones turn it off when unused.
        val wanted = controller.tv || controller.remote.needsFiltering
        val flags = if (wanted) info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        else info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
        if (flags != info.flags) {
            info.flags = flags
            serviceInfo = info
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = JarvisApp.controller(this).onRemoteKey(event)

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onDisplayChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Only the timestamp is kept. Event text is never read or stored.
        if (event != null && event.packageName != packageName) lastEventAt = SystemClock.uptimeMillis()
    }

    override fun onInterrupt() {
        JarvisApp.controller(this).stopTask("Accessibility was interrupted.")
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    /** Turned off by the user or by Android: stop any orb request and remove every window. */
    private fun disconnect() {
        if (screenReceiverOn) {
            unregisterReceiver(screenOff)
            screenReceiverOn = false
        }
        if (instance !== this) return
        val controller = JarvisApp.controller(this)
        controller.stopByUser()
        overlay?.destroy()
        overlay = null
        instance = null
        controller.onAccessibilityChanged()
    }

    override fun isReady() = instance === this

    override fun snapshot(): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val metrics = displayMetrics()
        val elements = ArrayList<UiElement>()
        val found = HashMap<String, AccessibilityNodeInfo>()
        val rect = Rect()
        var visited = 0

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (elements.size >= 120 || visited++ > 1500 || depth > 40) return
            if (node.isVisibleToUser) {
                node.getBoundsInScreen(rect)
                val own = node.text?.toString()?.takeIf { it.isNotBlank() }
                    ?: node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                    ?: node.hintText?.toString().orEmpty()
                val actionable = node.isClickable || node.isEditable || node.isScrollable || node.isCheckable
                // A clickable row often carries its caption on a child.
                val label = when {
                    node.isPassword -> node.hintText?.toString().orEmpty()
                    own.isNotBlank() -> own
                    node.isClickable -> childCaption(node)
                    else -> ""
                }.replace('\n', ' ').take(200)
                if (!rect.isEmpty && (actionable || label.isNotBlank())) {
                    val id = "e${elements.size + 1}"
                    elements += UiElement(
                        id = id,
                        label = label,
                        role = node.className?.toString()?.substringAfterLast('.') ?: "View",
                        viewId = node.viewIdResourceName?.substringAfter(":id/").orEmpty(),
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        scrollable = node.isScrollable,
                        password = node.isPassword,
                        checkable = node.isCheckable,
                        focused = node.isFocused,
                        left = rect.left, top = rect.top, right = rect.right, bottom = rect.bottom,
                    )
                    found[id] = node
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        nodes = found
        shown = elements.associateBy { it.id }
        val screen = ScreenSnapshot(screenCounter, root.packageName?.toString().orEmpty(), elements, metrics.widthPixels, metrics.heightPixels)
        // screen_id changes only when the visible content does.
        if (screenCounter == 0 || screen.contentHash != lastHash) {
            lastHash = screen.contentHash
            screenCounter++
        }
        return screen.copy(screenId = screenCounter)
    }

    /** A read-only check that leaves the action snapshot untouched. */
    fun hasPasswordField(): Boolean {
        var visited = 0
        fun find(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (visited++ > 800 || depth > 40) return false
            if (node.isPassword && node.isVisibleToUser) return true
            return (0 until node.childCount).any { i -> node.getChild(i)?.let { find(it, depth + 1) } == true }
        }
        return rootInActiveWindow?.let { find(it, 0) } == true
    }

    /** The node behind an element, only if the latest read still describes the same thing. */
    private fun nodeFor(element: UiElement) = nodes[element.id]?.takeIf { shown[element.id]?.signature == element.signature }

    private fun childCaption(node: AccessibilityNodeInfo, depth: Int = 0): String {
        if (depth > 3) return ""
        val parts = ArrayList<String>()
        for (i in 0 until minOf(node.childCount, 8)) {
            val child = node.getChild(i) ?: continue
            if (child.isClickable || child.isPassword) continue
            val text = child.text?.toString() ?: child.contentDescription?.toString() ?: childCaption(child, depth + 1)
            if (text.isNotBlank()) parts += text
        }
        return parts.joinToString(" ").take(200)
    }

    override suspend fun click(element: UiElement): Boolean {
        var node = nodeFor(element) ?: return false
        point(element.centerX, element.centerY)
        var hops = 0
        while (!node.isClickable && hops++ < 4) node = node.parent ?: break
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        return tap(element.centerX, element.centerY)
    }

    /** Shows the person where the action will happen, just before it does. */
    private suspend fun point(x: Int, y: Int) {
        overlay?.showPointer(x, y)
        delay(300)
    }

    override suspend fun tapAt(x: Int, y: Int): Boolean {
        point(x, y)
        return tap(x, y)
    }

    override fun movePointer(x: Int, y: Int): Boolean {
        if (!isReady()) return false
        overlay?.moveCursor(x, y) ?: return false
        return true
    }

    override fun drawAnnotation(x1: Int, y1: Int, x2: Int, y2: Int, color: String): Boolean {
        if (!isReady()) return false
        overlay?.addAnnotation(x1, y1, x2, y2, color) ?: return false
        return true
    }

    override fun clearAnnotations(): Boolean {
        overlay?.clearAnnotations() ?: return false
        return true
    }

    override suspend fun doubleTapAt(x: Int, y: Int): Boolean {
        overlay?.moveCursor(x, y)
        if (!tap(x, y)) return false
        delay(70)
        return tap(x, y)
    }

    override suspend fun longPressAt(x: Int, y: Int): Boolean {
        val metrics = displayMetrics()
        if (x !in 1 until metrics.widthPixels || y !in 1 until metrics.heightPixels) return false
        overlay?.moveCursor(x, y)
        return gesture(Path().apply { moveTo(x.toFloat(), y.toFloat()) }, 650)
    }

    override suspend fun drag(fromX: Int, fromY: Int, toX: Int, toY: Int): Boolean {
        val metrics = displayMetrics()
        if (fromX !in 1 until metrics.widthPixels || toX !in 1 until metrics.widthPixels ||
            fromY !in 1 until metrics.heightPixels || toY !in 1 until metrics.heightPixels) return false
        overlay?.moveCursor(fromX, fromY)
        val path = Path().apply {
            moveTo(fromX.toFloat(), fromY.toFloat())
            lineTo(toX.toFloat(), toY.toFloat())
        }
        val ok = gesture(path, 500)
        if (ok) overlay?.moveCursor(toX, toY) else overlay?.hidePointer()
        return ok
    }

    override fun pressShortcut(shortcut: String): Boolean =
        SaimKeyboardService.sendShortcut(shortcut)

    @SuppressLint("NewApi")
    override fun pressKey(key: String): Boolean {
        if (!isReady()) return false
        if (key == "back") return back()
        if (key == "home") return home()
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (field.isPassword) return false
        return when (key) {
            "enter" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) else false
            "select_all" -> {
                val length = field.text?.length ?: 0
                length > 0 && field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, length)
                })
            }
            "copy" -> field.performAction(AccessibilityNodeInfo.ACTION_COPY)
            "cut" -> field.performAction(AccessibilityNodeInfo.ACTION_CUT)
            "paste" -> field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            else -> false
        }
    }

    private suspend fun tap(x: Int, y: Int): Boolean {
        val metrics = displayMetrics()
        val px = x.coerceIn(1, metrics.widthPixels - 2).toFloat()
        val py = y.coerceIn(1, metrics.heightPixels - 2).toFloat()
        val path = Path().apply { moveTo(px, py) }
        return gesture(path, 60)
    }

    override suspend fun scroll(direction: String): Boolean {
        // "down" reveals content below, so the finger travels upwards.
        snapshot()
        val forward = direction == "down" || direction == "right"
        val target = nodes.values.filter { it.isScrollable }.maxByOrNull {
            val r = Rect().also(it::getBoundsInScreen)
            r.width().toLong() * r.height()
        }
        val vertical = direction == "up" || direction == "down"
        if (vertical && target?.performAction(
                if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
            ) == true
        ) return true
        val m = displayMetrics()
        val cx = m.widthPixels / 2f
        val cy = m.heightPixels / 2f
        val dx = m.widthPixels * 0.35f
        val dy = m.heightPixels * 0.25f
        val path = Path()
        when (direction) {
            "down" -> { path.moveTo(cx, cy + dy); path.lineTo(cx, cy - dy) }
            "up" -> { path.moveTo(cx, cy - dy); path.lineTo(cx, cy + dy) }
            "right" -> { path.moveTo(cx + dx, cy); path.lineTo(cx - dx, cy) }
            "left" -> { path.moveTo(cx - dx, cy); path.lineTo(cx + dx, cy) }
            else -> return false
        }
        return gesture(path, 280)
    }

    private suspend fun gesture(path: Path, duration: Long): Boolean {
        // Our own floating controls must not receive the agent's gestures.
        overlay?.setPassThrough(true)
        // Give the window manager a moment to stop routing touches to our windows.
        delay(60)
        return try {
            val description = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, duration)).build()
            withTimeoutOrNull(3_000) {
                suspendCancellableCoroutine { cont ->
                    val accepted = dispatchGesture(description, object : GestureResultCallback() {
                        override fun onCompleted(g: GestureDescription?) { if (cont.isActive) cont.resume(true) }
                        override fun onCancelled(g: GestureDescription?) { if (cont.isActive) cont.resume(false) }
                    }, handler)
                    if (!accepted) cont.resume(false)
                }
            } ?: false
        } finally {
            overlay?.setPassThrough(false)
        }
    }

    override suspend fun setText(element: UiElement, text: String): Boolean {
        val node = nodeFor(element) ?: return false
        if (node.isPassword) return false
        point(element.centerX, element.centerY)
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    override fun fieldText(element: UiElement): String? {
        // The node found before typing; refresh() re-reads it from the app.
        val node = nodeFor(element) ?: return null
        if (!node.refresh() || node.isPassword) return null
        return if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
    }

    override suspend fun focus(element: UiElement): Boolean {
        val node = nodeFor(element) ?: return false
        return node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) || click(element)
    }

    override suspend fun screenshot(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        // Keep our own indicator out of the picture.
        overlay?.hidePointer()
        overlay?.setPassThrough(true)
        return try {
            delay(300)
            val accepted = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            delay(900)
            accepted
        } finally {
            overlay?.setPassThrough(false)
        }
    }

    override fun copy(text: String): Boolean = runCatching {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SAiM", text))
    }.isSuccess

    override suspend fun longPress(element: UiElement): Boolean {
        var node = nodeFor(element) ?: return false
        point(element.centerX, element.centerY)
        var hops = 0
        while (!node.isLongClickable && hops++ < 4) node = node.parent ?: break
        if (node.isLongClickable && node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
        return gesture(Path().apply { moveTo(element.centerX.toFloat(), element.centerY.toFloat()) }, 800)
    }

    override suspend fun submit(element: UiElement): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val node = nodeFor(element) ?: return false
        node.refresh()
        return node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    override fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    override fun home() = performGlobalAction(GLOBAL_ACTION_HOME)

    override fun installedApps(): List<AppInfo> {
        // On TV prefer Leanback entries, then merge ordinary launcher entries without losing TV labels.
        val phone = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val tv = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val onTv = com.sajid.freefall.agent.isTv(this)
        val activities = if (onTv) {
            packageManager.queryIntentActivities(tv, PackageManager.MATCH_ALL) +
                packageManager.queryIntentActivities(phone, PackageManager.MATCH_ALL)
        } else {
            packageManager.queryIntentActivities(phone, PackageManager.MATCH_ALL) +
                packageManager.queryIntentActivities(tv, PackageManager.MATCH_ALL)
        }
        return activities
            .map { AppInfo(it.loadLabel(packageManager).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
    }

    // An enabled accessibility service is allowed to start activities from the background.
    override fun launch(packageName: String): Boolean {
        val onTv = com.sajid.freefall.agent.isTv(this)
        val intent = if (onTv) {
            packageManager.getLeanbackLaunchIntentForPackage(packageName)
                ?: packageManager.getLaunchIntentForPackage(packageName)
        } else {
            packageManager.getLaunchIntentForPackage(packageName)
                ?: packageManager.getLeanbackLaunchIntentForPackage(packageName)
        } ?: return false
        return start(intent)
    }

    override fun openScreen(screen: String): Boolean = when (screen) {
        "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        else -> SystemSettingsController.intents(screen).any(::start)
    }

    private fun start(intent: Intent): Boolean = runCatching {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    override suspend fun settle() {
        val start = SystemClock.uptimeMillis()
        delay(120)
        while (true) {
            val now = SystemClock.uptimeMillis()
            if (now - start > 1_500 || now - maxOf(lastEventAt, start) > 250) return
            delay(50)
        }
    }

    /**
     * Mirrors Skydive Android: AccessibilityService captures the visible display directly,
     * so Gemini Live can see the TV without requiring a separate MediaProjection prompt.
     * Password-entry screens are never captured.
     */
    suspend fun captureLiveFrame(): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || rootInActiveWindow == null || hasPasswordField()) return null
        return suspendCancellableCoroutine { continuation ->
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback() {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val buffer = screenshot.hardwareBuffer
                        val jpeg = try {
                            val hardware = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            val full = hardware?.copy(Bitmap.Config.ARGB_8888, false)
                            if (full == null) {
                                null
                            } else {
                                val scale = minOf(1f, 768f / maxOf(full.width, full.height))
                                val small = if (scale < 1f) {
                                    Bitmap.createScaledBitmap(full, (full.width * scale).toInt(), (full.height * scale).toInt(), true)
                                } else full
                                val output = ByteArrayOutputStream()
                                small.compress(Bitmap.CompressFormat.JPEG, 60, output)
                                if (small !== full) small.recycle()
                                full.recycle()
                                output.toByteArray()
                            }
                        } catch (_: Exception) {
                            null
                        } finally {
                            buffer.close()
                        }
                        if (continuation.isActive) continuation.resume(jpeg)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                })
            } catch (_: Exception) {
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    override fun captureFrame() = JarvisApp.controller(this).sendLatestFrame()

    private fun displayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    companion object {
        @Volatile var instance: AgentAccessibilityService? = null
            private set
    }
}
