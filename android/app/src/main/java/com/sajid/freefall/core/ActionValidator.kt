package com.sajid.freefall.core

object ActionValidator {
    const val MAX_TEXT = 2000

    sealed interface Result {
        data class Valid(val call: ToolCall) : Result
        data class Invalid(val reason: String) : Result
    }

    /** Checks the tool exists and coerces each declared argument. Undeclared arguments are dropped. */
    fun validate(call: ToolCall): Result {
        val spec = Tools.byName[call.name] ?: return Result.Invalid("Unknown tool '${call.name}'.")
        val clean = LinkedHashMap<String, Any?>()
        for (p in spec.params) {
            val raw = call.args[p.name]
            if (raw == null || (raw is String && raw.isBlank())) {
                if (p.required) return Result.Invalid("Missing argument '${p.name}'.")
                continue
            }
            val value: Any = when (p.type) {
                "STRING" -> {
                    var s = raw as? String ?: return Result.Invalid("'${p.name}' must be text.")
                    if (p.options.isNotEmpty()) {
                        s = s.lowercase()
                        if (s !in p.options) return Result.Invalid("'${p.name}' must be one of ${p.options}.")
                    }
                    if (s.length > MAX_TEXT) return Result.Invalid("'${p.name}' is too long.")
                    s
                }
                "INTEGER" -> {
                    val n = (raw as? Number)?.toDouble() ?: (raw as? String)?.toDoubleOrNull()
                        ?: return Result.Invalid("'${p.name}' must be a whole number.")
                    if (n % 1.0 != 0.0) return Result.Invalid("'${p.name}' must be a whole number.")
                    n.toInt()
                }
                "BOOLEAN" -> raw as? Boolean ?: (raw as? String)?.lowercase()?.toBooleanStrictOrNull()
                    ?: return Result.Invalid("'${p.name}' must be true or false.")
                else -> return Result.Invalid("Unsupported parameter type.")
            }
            clean[p.name] = value
        }
        if (call.name == "tap_point") {
            for (axis in listOf("x", "y")) {
                if (clean[axis] as Int !in 0..1000) return Result.Invalid("'$axis' must be between 0 and 1000.")
            }
        }
        val coordinateNames = when (call.name) {
            "move_pointer", "click_pointer" -> listOf("x", "y")
            "drag_pointer" -> listOf("from_x", "from_y", "to_x", "to_y")
            "draw_annotation" -> listOf("x1", "y1", "x2", "y2")
            else -> emptyList()
        }
        for (name in coordinateNames) {
            val coordinate = clean[name] as? Int ?: return Result.Invalid("'$name' must be a whole number.")
            if (coordinate !in 0..1000) return Result.Invalid("'$name' must be between 0 and 1000.")
        }
        if (call.name == "set_volume") {
            val percent = clean["percent"] as? Int
            if (percent != null && percent !in 0..100) return Result.Invalid("'percent' must be between 0 and 100.")
            if (clean["action"] == "set" && percent == null) return Result.Invalid("Missing argument 'percent'.")
        }
        val ranges = when (call.name) {
            "set_brightness" -> mapOf("percent" to 1..100)
            "set_timer" -> mapOf("seconds" to 1..86_400)
            "set_alarm" -> mapOf("hour" to 0..23, "minute" to 0..59)
            else -> emptyMap()
        }
        for ((name, range) in ranges) {
            val value = clean[name] as? Int ?: continue
            if (value !in range) return Result.Invalid("'$name' must be between ${range.first} and ${range.last}.")
        }
        if (call.name == "set_brightness" && clean["action"] == "set" && clean["percent"] == null) {
            return Result.Invalid("Missing argument 'percent'.")
        }
        if (clean["element_id"] != null && clean["screen_id"] == null) return Result.Invalid("'screen_id' is required with element_id.")
        return Result.Valid(call.copy(args = clean))
    }
}
