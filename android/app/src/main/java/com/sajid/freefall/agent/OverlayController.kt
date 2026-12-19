package com.sajid.freefall.agent

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.sajid.freefall.JarvisApp
import com.sajid.freefall.MainActivity
import com.sajid.freefall.core.ConfirmRequest
import com.sajid.freefall.core.OrbPhase
import kotlin.math.abs

/**
 * Everything drawn over other apps by the accessibility service: the floating orb, the compact
 * panel, the STOP button and the confirmation card. Windows take touches only inside their own
 * bounds. On a TV a window takes D-pad focus only while it waits for the person.
 */
class OverlayController(private val service: AccessibilityService) {
    private val windows = service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager
    private val tv = isTv(service)
    private var stop: View? = null
    private var card: View? = null
    private var orb: OrbView? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var panel: Panel? = null
    private var passThrough = false

    private var pointer: View? = null
    private val removePointer = Runnable { hidePointer() }
    private var annotations: AnnotationView? = null

    val orbAlpha get() = orb?.alpha
    val isPointerShowing get() = pointer != null
    val isOrbShowing get() = orb != null
    val isPanelShowing get() = panel != null
    val isConfirmationShowing get() = card != null

    private fun dp(v: Int) = (v * service.resources.displayMetrics.density).toInt()

    private fun params(width: Int, gravity: Int, focusable: Boolean = false) = WindowManager.LayoutParams(
        width, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        if (focusable) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply { this.gravity = gravity }

    private fun background(color: Int, stroke: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(18).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun button(label: String, color: Int, click: () -> Unit) = Button(service).apply {
        text = label
        setTextColor(Color.WHITE)
        isAllCaps = false
        background = background(color, Color.TRANSPARENT)
        if (tv) {
            textSize = 18f
            // A thick white border and slight growth make remote focus obvious.
            setOnFocusChangeListener { view, focused ->
                view.background = background(color, Color.TRANSPARENT).apply { setStroke(dp(if (focused) 3 else 1), if (focused) Color.WHITE else Color.TRANSPARENT) }
                view.scaleX = if (focused) 1.06f else 1f
                view.scaleY = view.scaleX
                view.clearAnimation()
                if (focused) view.startAnimation(AlphaAnimation(1f, 0.6f).apply {
                    duration = 450
                    repeatMode = Animation.REVERSE
                    repeatCount = 7
                })
            }
        }
        setOnClickListener { click() }
    }

    private fun label(size: Float, color: Int) = TextView(service).apply {
        textSize = if (tv) size * 1.4f else size
        setTextColor(color)
        setPadding(0, dp(2), 0, dp(2))
    }

    private fun remove(view: View?) {
        if (view != null) runCatching { windows.removeView(view) }
    }

    // ---- floating orb and panel ----

    fun render(state: UiState, showOrb: Boolean) {
        // On a phone the indicator also shows while the microphone is on from inside the app.
        if (state.interaction || (!tv && state.micOn)) {
            removeOrb()
            val p = panel ?: addPanel() ?: return
            p.update(state)
        } else {
            removePanel()
            if (showOrb) addOrb() else removeOrb()
            val phase = if (state.confirmation != null) OrbPhase.WAITING
            else if (state.busy) OrbPhase.EXECUTING
            else if (state.micOn) OrbPhase.LISTENING
            else OrbPhase.IDLE
            orb?.let {
                if (it.phase != phase) {
                    it.phase = phase
                    wakeOrb()
                    // A quick springy pop shows the change of state.
                    it.scaleX = 1.18f
                    it.scaleY = 1.18f
                    it.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
                }
            }
        }
        stop?.visibility = if (passThrough || panel != null) View.GONE else View.VISIBLE
    }

    private fun newOrb() = OrbView(
        service,
        level = { JarvisApp.controller(service).level.value },
        eco = { JarvisApp.controller(service).settings.ecoAnimations },
    )

    private val orbSize get() = dp(if (tv) 72 else 56)

    /** Created once and kept; position changes only update the existing window. */
    @SuppressLint("ClickableViewAccessibility")
    private fun addOrb() {
        if (orb != null) return
        val view = newOrb()
        view.contentDescription = "Open SAiM"
        view.setOnClickListener { JarvisApp.controller(service).openInteraction() }
        val p = params(orbSize, Gravity.TOP or Gravity.START)
        p.height = orbSize
        position(p)
        val slop = ViewConfiguration.get(service).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    wakeOrb()
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (dragging || abs(dx) > slop || abs(dy) > slop) {
                        dragging = true
                        p.x = (startX + dx.toInt()).coerceIn(0, freeWidth())
                        p.y = (startY + dy.toInt()).coerceIn(0, freeHeight())
                        runCatching { windows.updateViewLayout(v, p) }
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) {
                    JarvisApp.controller(service).settings.orbPosition = p.x.toFloat() / freeWidth() to p.y.toFloat() / freeHeight()
                } else {
                    v.performClick()
                }
            }
            true
        }
        if (runCatching { windows.addView(view, p) }.isSuccess) {
            orb = view
            orbParams = p
            if (passThrough) view.visibility = View.INVISIBLE
            wakeOrb()
        }
    }

    private fun freeWidth() = maxOf(1, service.resources.displayMetrics.widthPixels - orbSize)
    private fun freeHeight() = maxOf(1, service.resources.displayMetrics.heightPixels - orbSize - dp(48))

    private fun position(p: WindowManager.LayoutParams) {
        val (x, y) = JarvisApp.controller(service).settings.orbPosition
        p.x = (x.coerceIn(0f, 1f) * freeWidth()).toInt()
        p.y = (y.coerceIn(0f, 1f) * freeHeight()).toInt()
    }

    private val fadeOrb = Runnable {
        orb?.takeIf { it.phase == OrbPhase.IDLE }?.let {
            it.still = true
            it.animate().alpha(IDLE_ALPHA).setDuration(600).start()
        }
    }

    /** Fully visible now; faded again after ten idle seconds. */
    private fun wakeOrb() {
        val view = orb ?: return
        view.removeCallbacks(fadeOrb)
        view.animate().cancel()
        view.alpha = 1f
        view.still = false
        view.postDelayed(fadeOrb, IDLE_AFTER_MS)
    }

    private fun removeOrb() {
        orb?.removeCallbacks(fadeOrb)
        remove(orb)
        orb = null
        orbParams = null
    }

    /** Rotation or a display change: keep both windows on screen. */
    fun onDisplayChanged() {
        val p = orbParams
        val view = orb
        if (p != null && view != null) {
            position(p)
            runCatching { windows.updateViewLayout(view, p) }
        }
        panel?.let { current ->
            runCatching { windows.updateViewLayout(current.root, current.params) }
        }
    }

    private fun panelWidth() = minOf(dp(if (tv) 560 else 440), service.resources.displayMetrics.widthPixels - dp(20))

    private inner class Panel(
        val root: LinearLayout,
        val params: WindowManager.LayoutParams,
        private val icon: (OrbPhase) -> Unit,
        private val title: TextView,
        private val detail: TextView,
        private val mic: TextView,
        private val stopButton: Button,
        private val openButton: Button,
        /** Parts that slide away after a command, leaving only the round blob. Empty on TV. */
        private val extras: List<View> = emptyList(),
    ) {
        private var lastKey = ""
        private val collapse = Runnable {
            extras.forEach { v ->
                v.animate().alpha(0f).translationY(-dp(6).toFloat()).setDuration(350).withEndAction { v.visibility = View.GONE }.start()
            }
        }
        private val hide = Runnable { root.animate().alpha(0f).setDuration(500).start() }

        /** Everything visible again; text goes after a few seconds and the blob after ten. */
        private fun wake(keepOpen: Boolean) {
            if (extras.isEmpty()) return
            root.removeCallbacks(collapse)
            root.removeCallbacks(hide)
            root.animate().cancel()
            root.alpha = 1f
            extras.forEach { v ->
                v.animate().cancel()
                v.alpha = 1f
                v.translationY = 0f
                if (v !== openButton) v.visibility = View.VISIBLE
            }
            if (!keepOpen) {
                root.postDelayed(collapse, TEXT_AFTER_MS)
                root.postDelayed(hide, IDLE_AFTER_MS)
            }
        }

        fun cancelTimers() {
            root.removeCallbacks(collapse)
            root.removeCallbacks(hide)
        }

        fun update(state: UiState) {
            val phase = state.phase
            val busyNow = state.busy || state.thinking || state.confirmation != null || state.error != null
            val key = "${phase}|${state.transcript}|${state.reply}|${state.error}|${state.confirmation != null}"
            if (key != lastKey) {
                lastKey = key
                wake(keepOpen = busyNow)
            } else if (busyNow) {
                wake(keepOpen = true)
            }
            icon(phase)
            title.text = if (state.offline) "Offline · ${phase.label}" else phase.label
            detail.text = state.error
                ?: state.transcript.takeIf { it.isNotEmpty() && phase != OrbPhase.COMPLETED && state.reply.isEmpty() }?.let { "“$it”" }
                ?: state.reply.takeIf { it.isNotEmpty() }
                ?: state.status
            if (tv) title.text = tvLine(state, phase)
            mic.text = if (!tv) "● " else if (state.micOn) "● Mic on" else "○ Mic off"
            if (!tv) mic.visibility = if (state.micOn) View.VISIBLE else View.GONE
            mic.setTextColor(if (state.micOn) Color.rgb(244, 63, 94) else Color.rgb(138, 155, 190))
            openButton.visibility = if (phase == OrbPhase.ERROR) View.VISIBLE else View.GONE
            setFocusable(tv && !state.busy && state.confirmation == null && !state.completed)
        }

        fun setFocusable(focusable: Boolean): Boolean {
            val flag = if (focusable) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            if (params.flags == flag) return false
            params.flags = flag
            runCatching { windows.updateViewLayout(root, params) }
            if (focusable) stopButton.requestFocus()
            return true
        }
    }

    private fun addPanel(): Panel? = if (tv) addTvPanel() else addCompactPanel()

    /** Phone: a small blob, a status pill with Stop, and the words in tiny text, top centre. */
    private fun addCompactPanel(): Panel? {
        val controller = JarvisApp.controller(service)
        val dark = Color.argb(230, 12, 18, 34)
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        fun below() = LinearLayout.LayoutParams(wrap, wrap).apply { topMargin = dp(4) }
        fun small(view: Button) = view.apply {
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            textSize = 11f
        }

        val icon = newOrb().apply { blob = true }
        root.addView(icon, LinearLayout.LayoutParams(dp(52), dp(52)))

        val pill = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(2), dp(3), dp(2))
            background = background(dark, Color.rgb(34, 211, 238))
        }
        val mic = label(9f, Color.rgb(244, 63, 94))
        val title = label(12f, Color.WHITE)
        val stopButton = small(button("■", Color.rgb(176, 32, 56)) { controller.stopByUser() })
        stopButton.contentDescription = "Stop"
        pill.addView(mic)
        pill.addView(title)
        pill.addView(stopButton, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(8) })
        root.addView(pill, below())

        val detail = label(11f, Color.WHITE).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.START
            maxWidth = dp(260)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = background(dark, Color.TRANSPARENT)
        }
        root.addView(detail, below())

        val openButton = small(button("Open app", Color.rgb(55, 65, 90)) {
            controller.stopByUser()
            runCatching { service.startActivity(Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
        openButton.visibility = View.GONE
        root.addView(openButton, LinearLayout.LayoutParams(dp(92), dp(36)).apply { topMargin = dp(4) })

        val p = params(WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        p.y = dp(8)
        return attach(root, p, Panel(root, p, { icon.phase = it }, title, detail, mic, stopButton, openButton, listOf(pill, detail, openButton)))
    }

    private fun attach(root: LinearLayout, p: WindowManager.LayoutParams, built: Panel): Panel? {
        if (!runCatching { windows.addView(root, p) }.isSuccess) return null
        if (passThrough) root.visibility = View.INVISIBLE
        root.alpha = 0f
        root.scaleX = 0.92f
        root.scaleY = 0.92f
        root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
        return built.also { panel = it }
    }

    /** The one line of the compact TV pill. */
    private fun tvLine(state: UiState, phase: OrbPhase): String = when {
        state.error != null -> state.error
        state.reply.isNotEmpty() -> state.reply
        state.transcript.isNotEmpty() && phase != OrbPhase.COMPLETED -> "\u201C${state.transcript}\u201D"
        phase == OrbPhase.LISTENING -> "Listening\u2026"
        phase == OrbPhase.COMPLETED -> "Done"
        else -> phase.label
    }

    private fun pillBackground(): LayerDrawable {
        fun pill(vararg colors: Int, alpha: Int = 255) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply {
            cornerRadius = dp(40).toFloat()
            this.alpha = alpha
        }
        val glow = pill(Color.rgb(34, 211, 238), Color.rgb(59, 130, 246), Color.rgb(168, 85, 247), alpha = 70)
        val border = pill(Color.rgb(34, 211, 238), Color.rgb(59, 130, 246), Color.rgb(168, 85, 247))
        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.rgb(14, 22, 52), Color.rgb(6, 10, 28))).apply {
            cornerRadius = dp(40).toFloat()
        }
        return LayerDrawable(arrayOf(glow, border, body)).apply {
            setLayerInset(1, dp(3), dp(3), dp(3), dp(3))
            setLayerInset(2, dp(5), dp(5), dp(5), dp(5))
        }
    }

    private fun stopBackground(focused: Boolean): LayerDrawable {
        val disc = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(239, 31, 74))
            setStroke(dp(if (focused) 3 else 2), if (focused) Color.WHITE else Color.rgb(255, 120, 150))
        }
        val square = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(3).toFloat()
        }
        return LayerDrawable(arrayOf(disc, square)).apply { setLayerInset(1, dp(14), dp(14), dp(14), dp(14)) }
    }

    /** Small pill at the top centre of a TV: mic badge, one line of text, moving bars, a divider and a round red stop. */
    private fun addTvPanel(): Panel? {
        val controller = JarvisApp.controller(service)
        val root = object : LinearLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) controller.stopByUser()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(12), dp(8))
            background = pillBackground()
        }
        val badge = MicBadge(service)
        root.addView(badge, LinearLayout.LayoutParams(dp(52), dp(52)))
        val title = TextView(service).apply {
            textSize = 19f
            setTextColor(Color.WHITE)
            maxLines = 1
            minWidth = dp(120)
            maxWidth = dp(300)
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(10), 0, dp(8), 0)
        }
        root.addView(title, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val bars = WaveBars(service)
        root.addView(bars, LinearLayout.LayoutParams(dp(54), dp(32)))
        val divider = View(service).apply { setBackgroundColor(Color.argb(90, 255, 255, 255)) }
        root.addView(divider, LinearLayout.LayoutParams(dp(1), dp(30)).apply { setMargins(dp(14), 0, dp(14), 0) })
        val stopButton = Button(service).apply {
            background = stopBackground(false)
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            stateListAnimator = null
            contentDescription = "Stop"
            setOnFocusChangeListener { view, focused ->
                view.background = stopBackground(focused)
                view.scaleX = if (focused) 1.1f else 1f
                view.scaleY = view.scaleX
            }
            setOnClickListener { controller.stopByUser() }
        }
        root.addView(stopButton, LinearLayout.LayoutParams(dp(46), dp(46)))
        val openButton = button("Open app", Color.rgb(55, 65, 90)) {
            controller.stopByUser()
            runCatching { service.startActivity(Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        openButton.visibility = View.GONE
        root.addView(openButton, LinearLayout.LayoutParams(dp(130), dp(40)).apply { leftMargin = dp(10) })

        // Not shown on TV any more; the Panel still writes to them.
        val detail = TextView(service)
        val mic = TextView(service)
        val onPhase: (OrbPhase) -> Unit = {
            badge.phase = it
            bars.active = it == OrbPhase.LISTENING
        }
        val p = params(WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        p.x = 0
        p.y = dp(20)
        return attach(root, p, Panel(root, p, onPhase, title, detail, mic, stopButton, openButton))
    }

    private fun removePanel() {
        panel?.cancelTimers()
        remove(panel?.root)
        panel = null
    }

    /** Gives D-pad focus back to the app underneath. True when the panel actually held it. */
    fun releaseFocus(): Boolean = panel?.setFocusable(false) ?: false

    // ---- stop button and confirmation ----

    fun showStop(show: Boolean) {
        if (!show) {
            remove(stop)
            stop = null
            return
        }
        if (stop != null) return
        val view = button("■ STOP JARVIS", Color.rgb(176, 32, 56)) { JarvisApp.controller(service).stopByUser() }
        view.textSize = if (tv) 18f else 12f
        view.setPadding(dp(12), 0, dp(12), 0)
        val p = params(WindowManager.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL)
        if (panel != null) view.visibility = View.GONE
        if (runCatching { windows.addView(view, p) }.isSuccess) stop = view
    }

    fun showConfirmation(request: ConfirmRequest, onAnswer: (Boolean) -> Unit) {
        hideConfirmation()
        releaseFocus()
        val view = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = background(Color.rgb(12, 18, 34), Color.rgb(34, 211, 238))
        }
        fun line(text: String, size: Float, color: Int) = view.addView(label(size, color).apply { this.text = text })
        line("Confirm: ${request.action}", 17f, Color.WHITE)
        line("App: ${appName(request.appPackage)}", 13f, Color.rgb(148, 197, 255))
        line(request.details.take(400), 14f, Color.WHITE)
        line(request.reason, 12f, Color.rgb(251, 191, 36))
        val row = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL }
        val weight = LinearLayout.LayoutParams(0, dp(if (tv) 60 else 48), 1f).apply { setMargins(dp(4), dp(8), dp(4), 0) }
        val no = button("No · Nahi", Color.rgb(55, 65, 90)) { onAnswer(false) }
        row.addView(no, weight)
        row.addView(button("Yes · Haan", Color.rgb(8, 130, 160)) { onAnswer(true) }, LinearLayout.LayoutParams(weight))
        view.addView(row)
        // Ignore taps that arrive while another window covers the card.
        view.filterTouchesWhenObscured = true
        val width = if (tv) dp(640) else WindowManager.LayoutParams.MATCH_PARENT
        val p = params(width, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, focusable = tv)
        if (runCatching { windows.addView(view, p) }.isSuccess) {
            card = view
            // The safe choice holds remote focus first.
            if (tv) no.requestFocus()
        }
    }

    fun appName(pkg: String): String = runCatching {
        val pm = service.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    fun hideConfirmation() {
        remove(card)
        card = null
    }

    /** Takes our own windows out of the way while the agent performs a gesture. */
    fun setPassThrough(enabled: Boolean) {
        passThrough = enabled
        stop?.visibility = if (enabled || panel != null) View.GONE else View.VISIBLE
        val own = if (enabled) View.INVISIBLE else View.VISIBLE
        orb?.visibility = own
        panel?.root?.visibility = own
    }

    // ---- pointer ----

    /** Adds a persistent, non-interactive annotation layer over the current app. */
    fun addAnnotation(x1: Int, y1: Int, x2: Int, y2: Int, color: String) {
        val layer = annotations ?: run {
            val created = AnnotationView(service)
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.START }
            if (!runCatching { windows.addView(created, p) }.isSuccess) return
            annotations = created
            created
        }
        layer.add(x1, y1, x2, y2, color)
    }

    fun clearAnnotations() {
        remove(annotations)
        annotations = null
    }

    /** Moves the visible cursor without its short auto-hide timer. */
    fun moveCursor(x: Int, y: Int) {
        val view = pointer ?: run {
            showPointer(x, y)
            pointer ?: return
        }
        view.removeCallbacks(removePointer)
        val p = view.layoutParams as? WindowManager.LayoutParams ?: return
        p.x = x
        p.y = y
        runCatching { windows.updateViewLayout(view, p) }
    }

    /** Shows the arrow with its tip at a screen position. It never takes touches or focus. */
    fun showPointer(x: Int, y: Int) {
        hidePointer()
        val size = dp(if (tv) 48 else 34)
        val p = params(size, Gravity.TOP or Gravity.START).apply {
            height = size
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            this.x = x
            this.y = y
        }
        val view = PointerView(service)
        if (!runCatching { windows.addView(view, p) }.isSuccess) return
        pointer = view
        // A short slide onto the target catches the eye.
        view.translationX = size * 0.3f
        view.translationY = size * 0.3f
        view.animate().translationX(0f).translationY(0f).setDuration(220).start()
        view.postDelayed(removePointer, 1_200)
    }

    fun hidePointer() {
        pointer?.removeCallbacks(removePointer)
        remove(pointer)
        pointer = null
    }

    /** Stops task controls. The idle orb stays. */
    fun hideAll() {
        hidePointer()
        clearAnnotations()
        showStop(false)
        hideConfirmation()
    }

    /** The service is going away: remove every window. */
    fun destroy() {
        hideAll()
        clearAnnotations()
        removePanel()
        removeOrb()
    }

    private companion object {
        const val IDLE_AFTER_MS = 10_000L
        const val TEXT_AFTER_MS = 3_000L
        const val IDLE_ALPHA = 0.35f
    }
}
