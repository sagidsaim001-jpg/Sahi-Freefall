package com.sajid.freefall.core

/** The phone operations the executor needs. Implemented with the Accessibility service on Android. */
interface DeviceControl {
    fun isReady(): Boolean
    /** A fresh read of the visible UI, or null when nothing can be read. */
    fun snapshot(): ScreenSnapshot?
    suspend fun click(element: UiElement): Boolean
    suspend fun tapAt(x: Int, y: Int): Boolean
    suspend fun scroll(direction: String): Boolean
    suspend fun setText(element: UiElement, text: String): Boolean
    suspend fun submit(element: UiElement): Boolean
    fun back(): Boolean
    fun home(): Boolean
    fun installedApps(): List<AppInfo>
    fun launch(packageName: String): Boolean
    fun openScreen(screen: String): Boolean
    /** Waits for the UI to stop changing, up to a short limit. */
    suspend fun settle()
    fun captureFrame(): Boolean
}

data class ConfirmRequest(val action: String, val appPackage: String, val details: String, val reason: String)

fun interface ConfirmationGate {
    /** Returns true only when the person pressed Confirm on the phone. */
    suspend fun confirm(request: ConfirmRequest): Boolean
}

/** Validates, checks safety, performs and then verifies one tool call. */
class ActionExecutor(private val device: DeviceControl, private val gate: ConfirmationGate) {
    private val history = object : LinkedHashMap<Int, Map<String, UiElement>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Map<String, UiElement>>?) = size > 8
    }

    suspend fun execute(raw: ToolCall): ToolResult {
        val call = when (val v = ActionValidator.validate(raw)) {
            is ActionValidator.Result.Invalid -> return ToolResult.fail(v.reason)
            is ActionValidator.Result.Valid -> v.call
        }
        if (call.name == "capture_screen_frame") {
            return if (device.captureFrame()) ToolResult.ok("A fresh frame was sent.")
            else ToolResult.fail("No frame available: screen sharing is off, or the screen is private.")
        }
        if (!device.isReady()) return ToolResult.fail("Screen control is off. The user must enable SAJI JARVIS in Accessibility settings.")
        return when (call.name) {
            "get_visible_screen_summary" -> read()?.let { ToolResult.ok("Current screen.", summary(it)) } ?: unreadable()
            "find_visible_element" -> find(call.args["query"] as String)
            "tap_element" -> tapElement(call)
            "tap_point" -> tapPoint(call)
            "scroll_screen" -> act("Scrolled ${call.args["direction"]}.") { device.scroll(call.args["direction"] as String) }
            "type_text" -> type(call)
            "press_back" -> act("Pressed Back.") { device.back() }
            "press_home" -> act("Went to the home screen.") { device.home() }
            "open_accessible_screen" -> act("Opened ${call.args["screen"]}.") { device.openScreen(call.args["screen"] as String) }
            "launch_app" -> launch(call.args["app_name"] as String)
            else -> ToolResult.fail("Tool '${call.name}' cannot be executed here.")
        }
    }

    private fun unreadable() = ToolResult.fail("The current screen cannot be read.")

    private fun read(): ScreenSnapshot? = device.snapshot()?.also { s -> history[s.screenId] = s.elements.associateBy { it.id } }

    fun summary(screen: ScreenSnapshot): Map<String, Any?> {
        if (SafetyPolicy.isFinancial(screen.packageName)) {
            return mapOf("app" to screen.packageName, "screen_id" to screen.screenId, "private" to "Contents of banking and payment apps are not shared.")
        }
        val codes = Redactor.screenHasCodeContext(screen)
        val lines = screen.elements.map { e ->
            val label = if (e.password) "[password field]" else Redactor.redact(e.label, codes).take(120)
            val flags = listOfNotNull("tap".takeIf { e.clickable }, "edit".takeIf { e.editable }, "scroll".takeIf { e.scrollable }, "focused".takeIf { e.focused })
            "${e.id} ${e.role} \"$label\" ${flags.joinToString(",")}".trim()
        }
        return mapOf("app" to screen.packageName, "screen_id" to screen.screenId, "elements" to lines)
    }

    private fun find(query: String): ToolResult {
        val screen = read() ?: return unreadable()
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        val hits = screen.elements.filter { e ->
            val hay = "${e.label} ${e.role} ${e.viewId}".lowercase()
            words.all { it in hay }
        }
        if (hits.isEmpty()) return ToolResult.fail("Nothing matching '$query' is visible.", summary(screen))
        return ToolResult.ok("Found ${hits.size}.", summary(screen.copy(elements = hits)))
    }

    /** Maps an id from an earlier summary onto the same element of the current screen. */
    private fun resolve(screen: ScreenSnapshot, elementId: String, screenId: Int): UiElement? {
        val old = history[screenId]?.get(elementId) ?: return null
        val same = screen.elements.filter { it.signature == old.signature }
        val nearest = same.minByOrNull { Math.abs(it.centerX - old.centerX) + Math.abs(it.centerY - old.centerY) } ?: return null
        // An unlabeled element is only trusted when it has not moved.
        if (old.label.isEmpty() && (Math.abs(nearest.centerX - old.centerX) > 8 || Math.abs(nearest.centerY - old.centerY) > 8)) return null
        return nearest
    }

    private fun stale(screen: ScreenSnapshot) =
        ToolResult.fail("That element is no longer on screen. Use the new summary.", summary(screen))

    private suspend fun approve(verdict: SafetyPolicy.Verdict, action: String, pkg: String, details: String): ToolResult? = when (verdict) {
        SafetyPolicy.Verdict.Allow -> null
        is SafetyPolicy.Verdict.Block -> ToolResult.fail("Blocked: ${verdict.reason}")
        is SafetyPolicy.Verdict.Confirm ->
            if (gate.confirm(ConfirmRequest(action, pkg, details, verdict.reason))) null
            else ToolResult.fail("The user did not confirm. Do not retry unless they ask.")
    }

    private suspend fun tapElement(call: ToolCall): ToolResult {
        val id = call.args["element_id"] as String
        val screenId = call.args["screen_id"] as Int
        var screen = read() ?: return unreadable()
        var target = resolve(screen, id, screenId) ?: return stale(screen)
        val verdict = SafetyPolicy.assessTap(screen, target)
        approve(verdict, "Tap", screen.packageName, "Button: ${target.label.ifBlank { target.role }}")?.let { return it }
        if (verdict is SafetyPolicy.Verdict.Confirm) {
            // The screen may have changed while the card was open.
            val pkg = screen.packageName
            device.settle()
            screen = read() ?: return unreadable()
            if (screen.packageName != pkg) return stale(screen)
            target = resolve(screen, id, screenId) ?: return stale(screen)
        }
        return act("Tapped ${target.label.ifBlank { target.role }}.") { device.click(target) }
    }

    private suspend fun tapPoint(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        if (screen.screenId != call.args["screen_id"]) return ToolResult.fail("The screen changed. Look again first.", summary(screen))
        val x = (call.args["x"] as Int) * (screen.width - 1) / 1000
        val y = (call.args["y"] as Int) * (screen.height - 1) / 1000
        val under = screen.elements.filter { it.contains(x, y) }.minByOrNull { (it.right - it.left) * (it.bottom - it.top) }
        approve(SafetyPolicy.assessTap(screen, under), "Tap", screen.packageName, under?.label?.ifBlank { null } ?: "Point $x, $y")?.let { return it }
        return act("Tapped the point.") { device.tapAt(x, y) }
    }

    private suspend fun type(call: ToolCall): ToolResult {
        val text = call.args["text"] as String
        val submit = call.args["submit"] as? Boolean ?: false
        val id = call.args["element_id"] as? String
        var screen = read() ?: return unreadable()
        fun locate(s: ScreenSnapshot): UiElement? =
            if (id != null) resolve(s, id, call.args["screen_id"] as Int)
            else s.elements.firstOrNull { it.focused && it.editable }
        var target = locate(screen) ?: return ToolResult.fail("No editable field found. Tap a text field first.", summary(screen))
        if (!target.editable) return ToolResult.fail("That element is not a text field.", summary(screen))
        val verdict = SafetyPolicy.assessType(screen, target, text, submit)
        approve(verdict, if (submit) "Type and submit" else "Type", screen.packageName, text)?.let { return it }
        if (verdict is SafetyPolicy.Verdict.Confirm) {
            val pkg = screen.packageName
            device.settle()
            screen = read() ?: return unreadable()
            if (screen.packageName != pkg) return stale(screen)
            target = locate(screen) ?: return stale(screen)
        }
        if (!device.setText(target, text)) return ToolResult.fail("This app refused assisted text entry.")
        if (submit && !device.submit(target)) {
            device.settle()
            return ToolResult.fail("Text was typed, but the enter key could not be pressed. Tap the search or go button instead.", read()?.let(::summary) ?: emptyMap())
        }
        return act(if (submit) "Typed and submitted." else "Typed the text.") { true }
    }

    private suspend fun launch(name: String): ToolResult {
        val matches = AppMatcher.match(name, device.installedApps())
        if (matches.isEmpty()) return ToolResult.fail("No installed app called '$name' was found.")
        if (matches.size > 1 && matches[0].label.length == matches[1].label.length) {
            return ToolResult.fail("Several apps match. Ask which one.", mapOf("candidates" to matches.take(5).map { it.label }))
        }
        val app = matches.first()
        return act("Opened ${app.label}.", expectPackage = app.packageName) { device.launch(app.packageName) }
    }

    private suspend fun act(success: String, expectPackage: String? = null, block: suspend () -> Boolean): ToolResult {
        val before = device.snapshot()?.contentHash
        if (!block()) return ToolResult.fail("Android did not accept the action.", read()?.let(::summary) ?: emptyMap())
        device.settle()
        // A cold app start can take a few seconds to reach the front.
        var waits = 0
        while (expectPackage != null && waits++ < 6 && device.snapshot()?.packageName != expectPackage) device.settle()
        val after = read() ?: return ToolResult.ok(success, mapOf("verified" to false))
        val data = summary(after) + ("screen_changed" to (after.contentHash != before))
        if (expectPackage != null && after.packageName != expectPackage) {
            return ToolResult.fail("The app was requested but is not in front yet. Check the screen.", data)
        }
        return ToolResult.ok(success, data)
    }
}
