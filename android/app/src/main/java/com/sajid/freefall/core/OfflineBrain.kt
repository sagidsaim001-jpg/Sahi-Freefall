package com.sajid.freefall.core

/** What the phone knows without a network, for the simple questions answered offline. */
data class LocalFacts(
    val hour: Int,
    val minute: Int,
    val day: Int,
    val month: Int,
    val year: Int,
    /** Battery level, or null when Android does not report one. */
    val battery: Int?,
)

sealed interface OfflineIntent {
    data class Act(val command: LocalCommand) : OfflineIntent
    data class Answer(val text: String) : OfflineIntent
    data object Unsupported : OfflineIntent
}

/**
 * Understands a spoken or typed request with no network. Like [CommandRouter] it matches whole
 * utterances; anything it does not fully understand is refused, never guessed.
 */
object OfflineBrain {
    const val CANNOT = "Yeh kaam main offline nahi kar sakta. Wi-Fi on karein."
    const val CREATOR = "Mujhe Sajid Saim ne banaya hai."
    const val TAP_TOOL = "tap_label"

    private fun run(tool: String, vararg args: Pair<String, Any?>) = OfflineIntent.Act(LocalCommand.Run(tool, mapOf(*args)))

    /**
     * [alternatives] are the recogniser's guesses, best first. A Stop in any of them wins. Text is
     * only ever typed from the best guess.
     */
    fun interpret(alternatives: List<String>, facts: () -> LocalFacts): OfflineIntent {
        val guesses = alternatives.filter { it.isNotBlank() }.take(3)
        if (guesses.any { CommandRouter.route(ScriptNormalizer.toRoman(it)) == LocalCommand.Stop }) {
            return OfflineIntent.Act(LocalCommand.Stop)
        }
        guesses.forEachIndexed { i, guess ->
            val found = one(guess, facts)
            val typing = (found as? OfflineIntent.Act)?.command.let { it is LocalCommand.Run && it.tool == "type_text" }
            if (found != OfflineIntent.Unsupported && (i == 0 || !typing)) return found
        }
        return OfflineIntent.Unsupported
    }

    private fun one(heard: String, facts: () -> LocalFacts): OfflineIntent {
        val words = ScriptNormalizer.words(heard)
        val text = ScriptNormalizer.toRoman(heard)
        if (text.isEmpty()) return OfflineIntent.Unsupported
        typing(heard, words)?.let { return run("type_text", "text" to it) }
        question(text, facts)?.let { return OfflineIntent.Answer(it) }
        CommandRouter.route(text)?.let { return OfflineIntent.Act(it) }
        alarm(text)?.let { return it }
        hourTimer.matchEntire(text)?.let {
            val hours = it.groupValues[1].toInt()
            return if (hours in 1..24) run("set_timer", "seconds" to hours * 3600) else OfflineIntent.Unsupported
        }
        if (text in setOf("confirm", "confirm karo", "confirm kar do")) {
            return OfflineIntent.Answer("Abhi confirm karne ke liye kuch nahi hai.")
        }
        tap(words)?.let { return run(TAP_TOOL, "labels" to it) }
        return OfflineIntent.Unsupported
    }

    // ---- typing ----

    /** The words to type, exactly as heard: "type hello", "likho hello", "hello likho". */
    private fun typing(heard: String, words: List<ScriptNormalizer.Word>): String? {
        if (words.size < 2) return null
        // Work on the original text so that punctuation and capitals survive.
        val tokens = heard.trim().split(Regex("\\s+"))
        val roman = tokens.map { ScriptNormalizer.toRoman(it) }
        val first = roman.indexOfFirst { it.isNotEmpty() }
        if (first < 0) return null
        if (roman[first] == "type" || roman[first] == "likho") {
            return tokens.drop(first + 1).joinToString(" ").takeIf { it.isNotBlank() && roman.drop(first + 1) != listOf("karo") }
        }
        val tail = listOf(listOf("type", "kar", "do"), listOf("type", "karo"), listOf("likh", "do"), listOf("likho"))
            .firstOrNull { it.size < roman.size && roman.takeLast(it.size) == it } ?: return null
        return tokens.subList(first, tokens.size - tail.size).joinToString(" ").takeIf { it.isNotBlank() }
    }

    // ---- tapping a visible button ----

    private val tapBefore = setOf("tap", "click", "press", "dabao")
    private val tapAfter = listOf(
        listOf("daba", "do"), listOf("dabao"), listOf("tap", "karo"), listOf("click", "karo"),
        listOf("tap", "kar", "do"), listOf("click", "kar", "do"),
    )
    private val labelNoise = setOf("button", "par", "pe", "ko", "on", "the")

    /** The button name in both spellings, because the screen may show either. */
    private fun tap(words: List<ScriptNormalizer.Word>): List<String>? {
        val roman = words.map { it.roman }
        val tail = tapAfter.firstOrNull { it.size < roman.size && roman.takeLast(it.size) == it }
        var label = when {
            tail != null -> words.dropLast(tail.size)
            roman.first() in tapBefore -> words.drop(1)
            else -> return null
        }
        label = label.dropWhile { it.roman in labelNoise }.dropLastWhile { it.roman in labelNoise }
        if (label.isEmpty() || label.size > 5) return null
        return listOf(label.joinToString(" ") { it.roman }, label.joinToString(" ") { it.raw }).distinct()
    }

    // ---- alarm and long timers ----

    private val hourTimer = Regex("(\\d{1,2}) ghant[ea]( ka)? timer( lagao| laga do| set karo)?")
    private val alarmWords = setOf(
        "alarm", "baje", "subah", "shaam", "raat", "dopahar", "am", "pm", "a", "p", "m", "ka", "ke", "ki", "ko",
        "par", "pe", "lagao", "laga", "do", "set", "karo", "kar", "for", "at", "an", "the", "sade", "minute",
    )

    /** "subah 7 baje alarm lagao", "set alarm for 7 30 pm". A request about another day is refused. */
    private fun alarm(text: String): OfflineIntent? {
        val words = text.split(' ')
        if ("alarm" !in words || words.any { it !in alarmWords && it.toIntOrNull() == null }) return null
        val numbers = words.mapNotNull { it.toIntOrNull() }
        if (numbers.isEmpty() || numbers.size > 2) return null
        var hour = numbers[0]
        val minute = numbers.getOrElse(1) { if ("sade" in words) 30 else 0 }
        if (hour !in 0..23 || minute !in 0..59) return null
        val pm = "pm" in words || "shaam" in words || "p" in words
        hour = when {
            "raat" in words -> if (hour == 12) 0 else if (hour in 5..11) hour + 12 else hour
            "dopahar" in words -> if (hour in 1..5) hour + 12 else hour
            pm -> if (hour < 12) hour + 12 else hour
            ("subah" in words || "am" in words || "a" in words) && hour == 12 -> 0
            else -> hour
        }
        return run("set_alarm", "hour" to hour, "minute" to minute)
    }

    // ---- local questions ----

    private val timeQuestion = Regex(
        "(kya )?(time|samay|waqt)( kya| kitna)?( hua| ho gaya| ho raha)?( hai| batao)?|kitne baje( hain| hai)?|what( is)?( the)? time( is it| now)?",
    )
    private val dateQuestion = Regex(
        "(aaj )?(ki |ka )?(date|tarikh)( kya)?( hai| batao)?|aaj kaun sa din( hai)?|what( is)?( the)? date( today| is it)?|what is today s date",
    )
    private val batteryQuestion = Regex(
        "(phone ki |my )?battery (kitni|kitna)( percent)?( hai| bachi hai)?|battery (level|percentage|status|batao)|how much battery( is left| do i have)?",
    )
    private val creatorQuestion = Regex(
        "(tumhe|aapko|aap ko|tumko) (kisne|kis ne) banaya( hai)?|(kisne|kis ne) (tumhe|aapko|aap ko|tumko) banaya( hai)?|" +
            "(kisne|kis ne) banaya( hai)? (tumhe|aapko|aap ko|tumko)|who (made|created|built) you|who is your (creator|maker)",
    )
    private val nameQuestion = Regex("(tumhara|aapka) naam( kya)?( hai)?|what( is)? your name|what s your name|who are you|(tum|aap) kaun ho")
    private val modelQuestion = Regex("(which|what) (ai )?model.*|(tum |aap )?(kaun sa|konsa) (ai )?model.*|.*are you (gemini|chatgpt|google).*")
    private val modeQuestion = Regex("(kaun sa|konsa|which|what) mode.*|mode kya( hai)?")

    private val months = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    )

    private fun question(text: String, facts: () -> LocalFacts): String? = when {
        creatorQuestion.matches(text) -> CREATOR
        nameQuestion.matches(text) -> "Mera naam SAiM hai."
        modelQuestion.matches(text) ->
            "Offline mode mein main koi AI model use nahi karta. Online mode Google Gemini par chalta hai."
        modeQuestion.matches(text) -> "Abhi offline mode hai."
        timeQuestion.matches(text) -> facts().let {
            val hour = if (it.hour % 12 == 0) 12 else it.hour % 12
            "Abhi $hour:${it.minute.toString().padStart(2, '0')} ${if (it.hour < 12) "AM" else "PM"} hai."
        }
        dateQuestion.matches(text) -> facts().let { "Aaj ${it.day} ${months[it.month - 1]} ${it.year} hai." }
        batteryQuestion.matches(text) -> facts().battery?.let { "Battery $it percent hai." } ?: "Battery level nahi mil saka."
        else -> null
    }

    // ---- spoken results ----

    /** What to say after an action. A failure is always said as a failure. */
    fun report(tool: String, args: Map<String, Any?>, result: ToolResult): String {
        if (!result.ok) return "Yeh nahi hua. ${result.message}"
        return when (tool) {
            "launch_app" -> "${args["app_name"]} khol diya."
            "set_volume" -> "Volume set kar diya."
            "scroll_screen" -> "Scroll kar diya."
            "press_back" -> "Peeche chala gaya."
            "press_home" -> "Home screen par aa gaya."
            TAP_TOOL -> "Button daba diya."
            "type_text" -> "Likh diya."
            "take_screenshot" -> "Screenshot le liya."
            "media_control" -> "Media player ko command bhej di."
            "seek_video" -> if (args["direction"] == "forward") "Video aage kar di." else "Video peeche kar di."
            "set_torch" -> if (args["state"] == "on") "Torch on kar di." else "Torch off kar di."
            "set_brightness" -> "Brightness badal di."
            "set_timer" -> "Timer laga diya."
            "set_alarm" -> "Alarm ${args["hour"]}:${args["minute"].toString().padStart(2, '0')} ke liye clock app ko bhej diya."
            "open_accessible_screen" -> "Settings khol di."
            else -> result.message
        }
    }
}
