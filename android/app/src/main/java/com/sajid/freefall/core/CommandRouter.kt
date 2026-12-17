package com.sajid.freefall.core

sealed interface LocalCommand {
    data object Stop : LocalCommand
    data object Pause : LocalCommand
    data object Resume : LocalCommand
    data class Run(val tool: String, val args: Map<String, Any?> = emptyMap()) : LocalCommand
}

/**
 * Brain B: recognises short Hinglish/English commands without calling a model.
 * It matches whole utterances only, so compound requests always go to Gemini.
 * Everything it returns still passes through the validator and safety policy.
 */
object CommandRouter {
    private val filler = setOf("saim", "saaim", "सैम", "साइम", "سائم", "please", "plz", "zara", "thoda", "ab", "abhi", "ji", "hey", "ok", "okay", "अब", "ज़रा", "थोड़ा", "اب")

    private val stop = setOf("stop", "stop it", "stop now", "cancel", "ruko", "ruk jao", "ruk ja", "rukho", "band karo", "bas", "bas karo", "kuch mat karo", "ruko kuch mat karo", "रुको", "रुक जाओ", "बस", "बंद करो", "روکو", "رک جاؤ", "بس", "بند کرو")
    private val pause = setOf("pause", "pause karo", "wait", "thehro", "theher jao", "hold on", "ठहरो", "ٹھہرو")
    private val resume = setOf("resume", "continue", "jari rakho", "chalu karo", "resume karo", "continue karo", "जारी रखो", "جاری رکھو")

    private val commands: List<Pair<Regex, LocalCommand>> = listOf(
        Regex("scroll down|neeche scroll( karo)?|niche scroll( karo)?|scroll neeche( karo)?|neeche (jao|karo)|niche (jao|karo)|नीचे स्क्रॉल( करो)?|नीचे करो") to scroll("down"),
        Regex("scroll up|upar scroll( karo)?|oopar scroll( karo)?|scroll upar( karo)?|upar (jao|karo)|ऊपर स्क्रॉल( करो)?|ऊपर करो") to scroll("up"),
        Regex("next tab|agla tab") to scroll("right"),
        Regex("previous tab|pichla tab") to scroll("left"),
        Regex("go back|press back|back|wapas( jao)?|wapis( jao)?|peeche (jao|chalo)|back jao|वापस( जाओ)?|واپس( جاؤ)?") to LocalCommand.Run("press_back"),
        Regex("take (a )?screenshot|screenshot (lo|le lo|lelo|lena|nikalo)|स्क्रीनशॉट (लो|ले लो)") to LocalCommand.Run("take_screenshot"),
        Regex("go home|press home|home (jao|par jao|screen)|होम( पर)? जाओ") to LocalCommand.Run("press_home"),
    )

    private val openPatterns = listOf(
        Regex("open (.+)"),
        Regex("launch (.+)"),
        Regex("(.+?) (kholo|khol do|open karo|open kar do|chalao|खोलो)"),
        Regex("(.+?) (mein|me) jao"),
    )
    private val compound = setOf("and", "aur", "phir", "then", "karke", "kar", "ke", "par", "pe", "search", "type", "और", "फिर")

    private fun scroll(direction: String) = LocalCommand.Run("scroll_screen", mapOf("direction" to direction))

    private val settingsNames = mapOf(
        "wifi" to "wifi", "wi fi" to "wifi", "bluetooth" to "bluetooth", "display" to "display",
        "sound" to "sound", "battery" to "battery", "app" to "apps", "apps" to "apps",
        "accessibility" to "accessibility", "language" to "language", "date and time" to "date_time",
        "date time" to "date_time", "location" to "location", "network" to "network", "hotspot" to "hotspot",
        "storage" to "storage", "installed apps" to "installed_apps", "connected device" to "connected_devices",
        "connected devices" to "connected_devices", "available network" to "internet_panel",
    )
    private val settingsPatterns = listOf(
        Regex("(?:open|show) (.+) settings?"),
        Regex("(.+) settings? (?:kholo|khol do|open karo|open kar do|open|dikhao)"),
    )

    private fun settingsScreen(text: String): String? =
        settingsPatterns.firstNotNullOfOrNull { it.matchEntire(text) }?.let { settingsNames[it.groupValues[1]] }

    fun normalize(input: String): String = input.lowercase()
        .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
        .split(' ').filter { it.isNotBlank() && it !in filler }
        .joinToString(" ")

    fun route(input: String): LocalCommand? {
        val text = normalize(input)
        if (text.isEmpty()) return null
        if (text in stop) return LocalCommand.Stop
        if (text in pause) return LocalCommand.Pause
        if (text in resume) return LocalCommand.Resume
        commands.firstOrNull { it.first.matches(text) }?.let { return it.second }
        DeviceCommandParser.parse(text)?.let { return it }
        VolumeCommandParser.parse(text)?.let { return it }
        settingsScreen(text)?.let { return LocalCommand.Run("open_accessible_screen", mapOf("screen" to it)) }
        for (pattern in openPatterns) {
            val app = pattern.matchEntire(text)?.groupValues?.get(1) ?: continue
            val words = app.split(' ')
            if (words.size > 3 || words.any { it in compound }) return null
            return LocalCommand.Run("launch_app", mapOf("app_name" to app))
        }
        return null
    }
}
