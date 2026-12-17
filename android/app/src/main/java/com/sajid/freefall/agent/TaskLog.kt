package com.sajid.freefall.agent

import android.content.Context
import org.json.JSONObject
import java.io.File

/** On-device action history. Typed text and screen contents are never written here. */
class TaskLog(context: Context) {
    data class Entry(val time: Long, val tool: String, val ok: Boolean, val note: String)

    private val file = File(context.filesDir, "task_history.jsonl")

    fun add(tool: String, ok: Boolean, note: String) {
        runCatching {
            if (file.length() > 200_000) file.writeText(file.readLines().takeLast(500).joinToString("\n", postfix = "\n"))
            file.appendText(JSONObject().put("t", System.currentTimeMillis()).put("tool", tool).put("ok", ok).put("note", note.take(120)).toString() + "\n")
        }
    }

    fun recent(limit: Int = 50): List<Entry> = runCatching {
        file.readLines().takeLast(limit).reversed().map {
            val j = JSONObject(it)
            Entry(j.getLong("t"), j.getString("tool"), j.getBoolean("ok"), j.getString("note"))
        }
    }.getOrDefault(emptyList())

    fun clear() {
        file.delete()
    }
}
