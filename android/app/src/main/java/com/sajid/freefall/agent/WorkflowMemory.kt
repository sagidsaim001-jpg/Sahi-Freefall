package com.sajid.freefall.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Small on-device workflow memory. It stores only a short, screened request label and
 * successful tool names. It never stores tool arguments, typed text, screen contents or secrets.
 * This is retrieval memory, not model-weight training or blind action replay.
 */
class WorkflowMemory(context: Context) {
    data class Pattern(val request: String, val tool: String, val uses: Int, val updated: Long)

    private val file = File(context.filesDir, "workflow_memory.json")
    private val blocked = listOf("password", "passcode", "otp", "one time", "bank", "payment", "card number", "account number", "private message", "whatsapp message")

    @Synchronized
    fun remember(request: String, tool: String) {
        val clean = safeLabel(request) ?: return
        if (tool !in SAFE_TO_REMEMBER) return
        runCatching {
            val items = read().toMutableList()
            val key = normalize(clean)
            val index = items.indexOfFirst { normalize(it.request) == key && it.tool == tool }
            if (index >= 0) {
                val old = items.removeAt(index)
                items.add(0, old.copy(uses = old.uses + 1, updated = System.currentTimeMillis()))
            } else {
                items.add(0, Pattern(clean, tool, 1, System.currentTimeMillis()))
            }
            write(items.take(MAX_ITEMS))
        }
    }

    @Synchronized
    fun hints(request: String): String {
        val query = tokens(request)
        if (query.isEmpty()) return ""
        val matches = read().mapNotNull { item ->
            val words = tokens(item.request)
            val overlap = query.intersect(words).size.toFloat() / query.union(words).size.coerceAtLeast(1)
            if (overlap >= 0.30f) item to overlap else null
        }.sortedWith(compareByDescending<Pair<Pattern, Float>> { it.second }.thenByDescending { it.first.uses })
            .take(3)
        if (matches.isEmpty()) return ""
        return matches.joinToString(prefix = "[Local learning memory, advisory only. Never replay actions blindly; inspect the current screen and follow normal safety confirmations. Similar past successful action patterns: ", postfix = "]") {
            "${it.first.request} -> ${it.first.tool} (successful ${it.first.uses} time(s))"
        }
    }

    @Synchronized
    fun clear() {
        runCatching { file.delete() }
    }

    @Synchronized
    fun count(): Int = read().size

    private fun safeLabel(value: String): String? {
        val text = value.trim().replace(Regex("\\s+"), " ").take(120)
        if (text.length < 4 || text.any { it.isDigit() } || '@' in text) return null
        val lower = text.lowercase(Locale.ROOT)
        if (blocked.any { it in lower }) return null
        if (Regex("\\b\\d{5,}\\b").containsMatchIn(text)) return null
        return text
    }

    private fun read(): List<Pattern> = runCatching {
        val array = JSONArray(file.takeIf { it.exists() }?.readText() ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val request = o.optString("request")
            val tool = o.optString("tool")
            if (request.isBlank() || tool !in SAFE_TO_REMEMBER) null
            else Pattern(request, tool, o.optInt("uses", 1), o.optLong("updated"))
        }
    }.getOrDefault(emptyList())

    private fun write(items: List<Pattern>) {
        val array = JSONArray()
        items.forEach { p ->
            array.put(JSONObject().put("request", p.request).put("tool", p.tool).put("uses", p.uses).put("updated", p.updated))
        }
        file.writeText(array.toString())
    }

    private fun normalize(value: String) = value.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun tokens(value: String) = normalize(value).split(" ").filter { it.length > 2 }.toSet()

    companion object {
        private const val MAX_ITEMS = 100
        private val SAFE_TO_REMEMBER = setOf(
            "launch_app", "press_back", "press_home", "scroll_screen", "open_accessible_screen",
            "set_volume", "get_volume", "media_control", "set_torch", "set_brightness",
            "set_timer", "set_alarm", "get_visible_screen_summary", "find_visible_element"
        )
    }
}
