package com.sajid.freefall.agent

import android.content.Context
import com.sajid.freefall.core.ShortcutBook
import org.json.JSONObject
import java.io.File

/** Keeps taught words on this phone only. Only the word pairs are stored, never what else was said. */
class ShortcutStore(context: Context) {
    private val file = File(context.filesDir, "shortcuts.json")
    val book = ShortcutBook(load()) { save(it) }

    private fun load(): Map<String, String> = runCatching {
        val o = JSONObject(file.takeIf { it.exists() }?.readText() ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    private fun save(map: Map<String, String>) {
        runCatching { if (map.isEmpty()) file.delete() else file.writeText(JSONObject(map).toString()) }
    }
}
