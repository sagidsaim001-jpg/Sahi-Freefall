package com.sajid.freefall.core

/** Words the user taught: "yt ka matlab youtube". Rewrites what was heard before it is routed. */
class ShortcutBook(initial: Map<String, String> = emptyMap(), private val onChange: (Map<String, String>) -> Unit = {}) {
    private val map = LinkedHashMap(initial)
    val all: Map<String, String> get() = map.toMap()
    val size get() = map.size

    sealed interface Taught {
        data class Saved(val from: String, val to: String) : Taught
        data class Refused(val reason: String) : Taught
    }

    /** Null when the sentence is not a teaching sentence. */
    fun teach(input: String): Taught? {
        val text = CommandRouter.normalize(input)
        val m = PATTERNS.firstNotNullOfOrNull { it.matchEntire(text) } ?: return null
        val from = m.groupValues[1].trim()
        val to = m.groupValues[2].trim()
        val words = from.split(' ')
        return when {
            from.isEmpty() || to.isEmpty() || from == to -> Taught.Refused("Samajh nahi aaya.")
            words.size > 3 || to.split(' ').size > 4 -> Taught.Refused("Chhota lafz bolein.")
            words.any { it in PROTECTED } || CommandRouter.route(from) == LocalCommand.Stop ->
                Taught.Refused("Stop, haan, nahi jaise lafz nahi badal sakta.")
            map.size >= MAX && from !in map -> Taught.Refused("Shortcuts bhar gaye. Kuch mita dein.")
            else -> { map[from] = to; onChange(all); Taught.Saved(from, to) }
        }
    }

    fun forget(from: String) { if (map.remove(CommandRouter.normalize(from)) != null) onChange(all) }
    fun clear() { if (map.isNotEmpty()) { map.clear(); onChange(all) } }

    /** Replaces taught words, whole words only. Stop and confirm words are never touched. */
    fun apply(input: String): String {
        if (map.isEmpty()) return input
        var text = " ${CommandRouter.normalize(input)} "
        for ((from, to) in map) text = text.replace(" $from ", " $to ")
        return text.trim()
    }

    companion object {
        const val MAX = 50
        private val PROTECTED = setOf("stop", "cancel", "ruko", "bas", "yes", "no", "haan", "han", "nahi", "nahin", "confirm", "ok", "okay", "haa", "na")
        private val PATTERNS = listOf(
            Regex("(.+?) ka matlab (.+?)( hai| samjho| hota hai)?"),
            Regex("(.+?) (?:means|mean) (.+)"),
            Regex("(.+?) ko (.+?) samjho"),
            Regex("(?:learn|yaad rakho) (.+?) (?:as|matlab|ka matlab) (.+)"),
        )
    }
}
