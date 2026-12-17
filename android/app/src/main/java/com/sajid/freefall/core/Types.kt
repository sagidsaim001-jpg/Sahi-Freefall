package com.sajid.freefall.core

/** A function call requested by Gemini or produced by the local command engine. */
data class ToolCall(val id: String, val name: String, val args: Map<String, Any?> = emptyMap())

data class ToolResult(val ok: Boolean, val message: String, val data: Map<String, Any?> = emptyMap()) {
    fun toMap(): Map<String, Any?> = mapOf("ok" to ok, "message" to message) + data

    companion object {
        fun ok(message: String, data: Map<String, Any?> = emptyMap()) = ToolResult(true, message, data)
        fun fail(message: String, data: Map<String, Any?> = emptyMap()) = ToolResult(false, message, data)
    }
}

data class UiElement(
    val id: String,
    val label: String,
    val role: String,
    val viewId: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val password: Boolean = false,
    val checkable: Boolean = false,
    val focused: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    /** Identity that survives a re-read of the same screen. Position breaks ties between twins. */
    val signature: String get() = "$role|$viewId|$label"
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    fun contains(x: Int, y: Int) = x in left..right && y in top..bottom
}

data class ScreenSnapshot(
    val screenId: Int,
    val packageName: String,
    val elements: List<UiElement>,
    val width: Int,
    val height: Int,
) {
    val hasPasswordField: Boolean get() = elements.any { it.password }

    /** Changes when visible content changes; used to detect whether an action had an effect. */
    val contentHash: Int
        get() = elements.fold(packageName.hashCode()) { h, e ->
            31 * h + e.signature.hashCode() + 7 * e.top + e.left + if (e.focused) 1 else 0
        }
}

data class AppInfo(val label: String, val packageName: String)
