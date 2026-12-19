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
    /** The text now in a field, "" when empty, or null when it cannot be read back. */
    fun fieldText(element: UiElement): String? = null
    suspend fun focus(element: UiElement): Boolean = click(element)
    suspend fun screenshot(): Boolean = false
    fun copy(text: String): Boolean = false
    suspend fun longPress(element: UiElement): Boolean = false
    suspend fun longPressAt(x: Int, y: Int): Boolean = false
    /** Two quick taps in a row, fast enough for a video player to treat them as a double-tap. */
    suspend fun doubleTapAt(x: Int, y: Int): Boolean = false
    suspend fun drag(fromX: Int, fromY: Int, toX: Int, toY: Int): Boolean = false
    fun movePointer(x: Int, y: Int): Boolean = false
    fun drawAnnotation(x1: Int, y1: Int, x2: Int, y2: Int, color: String): Boolean = false
    fun clearAnnotations(): Boolean = false
    fun pressKey(key: String): Boolean = false
    fun pressShortcut(shortcut: String): Boolean = false
}

/** Actions that use ordinary Android APIs and therefore work without the Accessibility service. */
interface VolumeControl {
    fun setVolume(stream: String, action: String, percent: Int?): ToolResult
    fun volumes(): ToolResult
}

data class ConfirmRequest(val action: String, val appPackage: String, val details: String, val reason: String)

fun interface ConfirmationGate {
    /** Returns true only when the person pressed Confirm on the phone. */
    suspend fun confirm(request: ConfirmRequest): Boolean
}

/** Validates, checks safety, performs and then verifies one tool call. */
/** Media, torch, brightness and clock actions, which use ordinary Android APIs. */
fun interface ExtraControl {
    fun perform(call: ToolCall): ToolResult
}

class ActionExecutor(
    private val device: DeviceControl,
    private val volume: VolumeControl? = null,
    private val extras: ExtraControl? = null,
    private val gate: ConfirmationGate,
) {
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
        if (call.name == "set_volume" || call.name == "get_volume") {
            val control = volume ?: return ToolResult.fail("Volume control is not available.")
            return if (call.name == "get_volume") control.volumes()
            else control.setVolume(call.args["stream"] as? String ?: "media", call.args["action"] as String, call.args["percent"] as? Int)
        }
        if (call.name in Tools.EXTRAS) {
            // Android silently drops activities started from the background without screen control.
            if ((call.name == "set_timer" || call.name == "set_alarm") && !device.isReady()) {
                return ToolResult.fail("Turn on Accessibility first so the clock app can be opened.")
            }
            return extras?.perform(call) ?: ToolResult.fail("That control is not available.")
        }
        if (!device.isReady()) return ToolResult.fail("Screen control is off. The user must enable SAiM in Accessibility settings.")
        return when (call.name) {
            "get_visible_screen_summary" -> read()?.let { ToolResult.ok("Current screen.", summary(it)) } ?: unreadable()
            "find_visible_element" -> find(call.args["query"] as String)
            "tap_element" -> tapElement(call)
            "tap_point" -> tapPoint(call)
            "scroll_screen" -> act("Scrolled ${call.args["direction"]}.") { device.scroll(call.args["direction"] as String) }
            "type_text" -> type(call)
            "press_back" -> act("Pressed Back.") { device.back() }
            "press_home" -> act("Went to the home screen.") { device.home() }
            "open_accessible_screen" -> openScreen(call.args["screen"] as String)
            "clear_text" -> clear(call)
            "focus_next_field" -> focusNext()
            "take_screenshot" ->
                if (device.screenshot()) ToolResult.ok("Asked Android to take a screenshot. It is saved in the gallery.")
                else ToolResult.fail("Android did not take the screenshot. It needs Android 9 or newer.")
            "copy_text" -> copy(call)
            "long_press_element" -> longPress(call)
            "move_pointer" -> movePointer(call)
            "click_pointer" -> clickPointer(call)
            "drag_pointer" -> dragPointer(call)
            "draw_annotation" -> drawAnnotation(call)
            "clear_annotations" -> if (device.clearAnnotations()) ToolResult.ok("Annotations cleared.") else ToolResult.fail("Could not clear annotations.")
            "seek_video" -> seekVideo(call)
            "press_key" -> pressKey(call)
            "press_shortcut" -> pressShortcut(call)
            "launch_app" -> launch(call.args["app_name"] as String)
            else -> ToolResult.fail("Tool '${call.name}' cannot be executed here.")
        }
    }

    private fun point(screen: ScreenSnapshot, x: Int, y: Int) =
        (x * (screen.width - 1) / 1000) to (y * (screen.height - 1) / 1000)

    private fun movePointer(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        val (x, y) = point(screen, call.args["x"] as Int, call.args["y"] as Int)
        return if (device.movePointer(x, y)) ToolResult.ok("Pointer moved.") else ToolResult.fail("Pointer could not be displayed.")
    }

    private suspend fun clickPointer(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        val (x, y) = point(screen, call.args["x"] as Int, call.args["y"] as Int)
        val button = call.args["button"] as String
        val under = screen.elements.filter { it.contains(x, y) }.minByOrNull { (it.right-it.left).toLong() * (it.bottom-it.top) }
        approve(SafetyPolicy.assessTap(screen, under), "Pointer action", screen.packageName,
            under?.label?.ifBlank { null } ?: "Screen point $x, $y")?.let { return it }
        return act("Pointer action completed.") {
            when (button) {
                "right" -> device.longPressAt(x, y)
                "double" -> device.tapAt(x, y) && device.tapAt(x, y)
                else -> device.tapAt(x, y)
            }
        }
    }

    /**
     * Skips a video forward or back by double-tapping its right or left side, which is how YouTube and most
     * players do it (10 seconds per double-tap). Android cannot report whether the player really moved.
     */
    private suspend fun seekVideo(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        if (SafetyPolicy.isBlockedPackage(screen.packageName) || SafetyPolicy.isFinancial(screen.packageName))
            return ToolResult.fail("Blocked: this screen must be handled by you.")
        val forward = call.args["direction"] == "forward"
        val seconds = ((call.args["seconds"] as? Int) ?: 10).coerceIn(5, 60)
        val taps = (seconds + 9) / 10
        val x = if (forward) screen.width * 82 / 100 else screen.width * 18 / 100
        // Full-screen video fills the screen; in portrait the player sits near the top.
        val y = if (screen.width > screen.height) screen.height / 2 else screen.height * 20 / 100
        val word = if (forward) "forward" else "back"
        return act("Double-tapped the video $taps time(s) to skip about ${taps * 10} seconds $word. The player decides whether it moved.") {
            var ok = true
            repeat(taps) { i ->
                if (ok) {
                    ok = device.doubleTapAt(x, y)
                    if (i < taps - 1) kotlinx.coroutines.delay(150)
                }
            }
            ok
        }
    }

    private suspend fun dragPointer(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        val (fx, fy) = point(screen, call.args["from_x"] as Int, call.args["from_y"] as Int)
        val (tx, ty) = point(screen, call.args["to_x"] as Int, call.args["to_y"] as Int)
        val under = screen.elements.filter { it.contains(tx, ty) }.minByOrNull { (it.right-it.left).toLong() * (it.bottom-it.top) }
        approve(SafetyPolicy.assessTap(screen, under), "Drag", screen.packageName,
            "Drag to " + (under?.label?.ifBlank { null } ?: "screen point $tx, $ty"))?.let { return it }
        return act("Drag gesture completed.") { device.drag(fx, fy, tx, ty) }
    }

    private fun drawAnnotation(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        val (x1, y1) = point(screen, call.args["x1"] as Int, call.args["y1"] as Int)
        val (x2, y2) = point(screen, call.args["x2"] as Int, call.args["y2"] as Int)
        val color = call.args["color"] as? String ?: "yellow"
        return if (device.drawAnnotation(x1, y1, x2, y2, color)) ToolResult.ok("Screen annotation added.")
        else ToolResult.fail("Could not draw the annotation.")
    }

    private suspend fun pressKey(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        val key = call.args["key"] as String
        if (SafetyPolicy.isBlockedPackage(screen.packageName)) return ToolResult.fail("Blocked: this screen must be handled by you.")
        if (key in setOf("copy", "cut", "paste") && SafetyPolicy.isFinancial(screen.packageName))
            return ToolResult.fail("Blocked: keyboard clipboard actions are disabled in banking and payment apps.")
        if (screen.elements.any { it.focused && it.password } && key !in setOf("back", "home"))
            return ToolResult.fail("Blocked: keyboard actions are disabled while a password field is focused.")
        if (key in setOf("copy", "cut", "paste", "enter")) {
            approve(SafetyPolicy.Verdict.Confirm("Keyboard action '$key' can expose or change content."),
                "Keyboard " + key, screen.packageName, "Focused screen input")?.let { return it }
        }
        if (key == "tab") return focusNext()
        return act("Keyboard action '" + key + "' completed.") { device.pressKey(key) }
    }

    private suspend fun pressShortcut(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        val shortcut = call.args["shortcut"] as String
        if (SafetyPolicy.isBlockedPackage(screen.packageName)) return ToolResult.fail("Blocked: this screen must be handled by you.")
        if (screen.elements.any { it.focused && it.password }) return ToolResult.fail("Blocked: keyboard shortcuts are disabled while a password field is focused.")
        if (SafetyPolicy.isFinancial(screen.packageName) && shortcut in setOf("copy", "cut", "paste", "save"))
            return ToolResult.fail("Blocked: clipboard and save shortcuts are disabled in banking and payment apps.")
        if (shortcut in setOf("copy", "cut", "paste", "save", "undo", "redo")) {
            approve(SafetyPolicy.Verdict.Confirm("Shortcut '$shortcut' can copy or change editor content."),
                "Keyboard shortcut", screen.packageName, shortcut)?.let { return it }
        }
        return if (device.pressShortcut(shortcut)) ToolResult.ok("Shortcut '$shortcut' sent to the focused editor.")
        else ToolResult.fail("SAiM Keyboard is not selected or the current app has no active text editor.")
    }

    private fun unreadable() = ToolResult.fail("The current screen cannot be read.")

    /**
     * Taps the visible element with this name, under the same safety rules as any tap. [names] are
     * spellings of one name. Failure messages never quote the screen.
     */
    suspend fun tapByLabel(names: List<String>): ToolResult {
        if (!device.isReady()) return ToolResult.fail("Screen control is off. The user must enable SAiM in Accessibility settings.")
        val screen = read() ?: return unreadable()
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK }
        val wanted = names.map(::key).filter { it.isNotEmpty() }
        val named = screen.elements.filter { !it.password && it.label.isNotBlank() }
        val hits = named.filter { key(it.label) in wanted }.ifEmpty {
            named.filter { e -> wanted.any { it.length >= 3 && key(e.label).contains(it) } }
        }
        val best = hits.filter { it.clickable }.ifEmpty { hits }
        if (best.isEmpty()) return ToolResult.fail("No visible button has that name.")
        if (best.map { key(it.label) }.distinct().size > 1) return ToolResult.fail("Several buttons match. Say the exact name.")
        return tapElement(ToolCall("tap", "tap_element", mapOf("element_id" to best.first().id, "screen_id" to screen.screenId)))
    }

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
        device.settle()
        val written = device.fieldText(target)
        if (written != null && !written.contains(text)) {
            return ToolResult.fail("The text did not appear in the field. This app may block assisted typing.", read()?.let(::summary) ?: emptyMap())
        }
        if (submit && !device.submit(target)) {
            device.settle()
            return ToolResult.fail("Text was typed, but the enter key could not be pressed. Tap the search or go button instead.", read()?.let(::summary) ?: emptyMap())
        }
        return act(if (submit) "Typed and submitted." else "Typed the text.") { true }
    }

    private suspend fun openScreen(screen: String): ToolResult {
        val note = when (screen) {
            "recents", "notifications", "quick_settings" -> ""
            "hotspot" -> " Tap Hotspot and tethering there; Android does not let apps switch it."
            else -> " Nothing has been changed yet."
        }
        return act("Opened $screen.$note") { device.openScreen(screen) }
    }

    private suspend fun clear(call: ToolCall): ToolResult {
        val id = call.args["element_id"] as? String
        val screen = read() ?: return unreadable()
        val target = (if (id != null) resolve(screen, id, call.args["screen_id"] as Int)
        else screen.elements.firstOrNull { it.focused && it.editable })
            ?: return ToolResult.fail("No editable field found. Tap a text field first.", summary(screen))
        if (!target.editable) return ToolResult.fail("That element is not a text field.", summary(screen))
        approve(SafetyPolicy.assessType(screen, target, "", false), "Clear", screen.packageName, target.label)?.let { return it }
        if (!device.setText(target, "")) return ToolResult.fail("This app refused assisted text entry.")
        device.settle()
        if (!device.fieldText(target).isNullOrEmpty()) return ToolResult.fail("The field still has text in it.")
        return act("Cleared the field.") { true }
    }

    private suspend fun focusNext(): ToolResult {
        val screen = read() ?: return unreadable()
        if (SafetyPolicy.isBlockedPackage(screen.packageName)) return ToolResult.fail("Blocked: this screen must be handled by you.")
        val fields = screen.elements.filter { it.editable }
        val next = fields.getOrNull(fields.indexOfFirst { it.focused } + 1)
            ?: return ToolResult.fail("There is no next text field on this screen.", summary(screen))
        if (next.password) return ToolResult.fail("The next field is a password field. Please fill it yourself.")
        return act("Moved to the next field.") { device.focus(next) }
    }

    private fun copy(call: ToolCall): ToolResult {
        val id = call.args["element_id"] as? String
        val content = if (id == null) {
            call.args["text"] as? String ?: return ToolResult.fail("Say which text to copy.")
        } else {
            val screen = read() ?: return unreadable()
            if (SafetyPolicy.isBlockedPackage(screen.packageName) || SafetyPolicy.isFinancial(screen.packageName)) {
                return ToolResult.fail("Blocked: copy from this screen yourself.")
            }
            val target = resolve(screen, id, call.args["screen_id"] as Int) ?: return stale(screen)
            if (target.password) return ToolResult.fail("Blocked: passwords are never copied.")
            // The full text of the field, which may be longer than the on-screen summary.
            device.fieldText(target)?.ifEmpty { null } ?: target.label
        }
        if (content.isBlank()) return ToolResult.fail("There is no text to copy there.")
        return if (device.copy(content)) ToolResult.ok("Copied.") else ToolResult.fail("Android did not accept the clipboard text.")
    }

    private suspend fun longPress(call: ToolCall): ToolResult {
        val screen = read() ?: return unreadable()
        val target = resolve(screen, call.args["element_id"] as String, call.args["screen_id"] as Int) ?: return stale(screen)
        if (SafetyPolicy.isBlockedPackage(screen.packageName) || target.password) {
            return ToolResult.fail("Blocked: this must be handled by you.")
        }
        if (SafetyPolicy.isFinancial(screen.packageName)) {
            approve(SafetyPolicy.Verdict.Confirm("This is a banking or payment app."), "Press and hold", screen.packageName, target.label)?.let { return it }
        }
        return act("Pressed and held.") { device.longPress(target) }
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
