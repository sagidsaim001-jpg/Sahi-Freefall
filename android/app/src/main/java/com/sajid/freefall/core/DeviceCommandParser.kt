package com.sajid.freefall.core

/** Exact offline phrases for media, flashlight, brightness and timers. Anything else goes to Gemini. */
object DeviceCommandParser {
    private val phrases: List<Pair<Regex, LocalCommand.Run>> = listOf(
        Regex("(next|agla) (song|gaana|gana|video|track)") to media("next"),
        Regex("(previous|pichla) (song|gaana|gana|video|track)") to media("previous"),
        Regex("(pause (music|song|video))|((music|song|gaana|gana|video) (pause|roko)( karo| kar do)?)|(music|gaana|gana) band (karo|kar do)") to media("pause"),
        Regex("(play (music|song|video))|((song|gaana|gana|video) (chalao|play karo))") to media("play"),
        Regex("((torch|flashlight) (on|jalao|on karo|chalao))|turn on (the )?(torch|flashlight)") to torch("on"),
        Regex("((torch|flashlight) (off|bujhao|band karo|off karo))|turn off (the )?(torch|flashlight)") to torch("off"),
        Regex("brightness (up|badhao|zyada karo)") to brightness("up"),
        Regex("brightness (down|kam karo|kam kar do)") to brightness("down"),
    )
    private val seekNumber = Regex("(?:video )?(\\d{1,3}) (?:seconds?|sec) (aage|forward|skip|peeche|piche|back|rewind)(?: karo| kar do| jao)?")
    private val seekBare = Regex("video (aage|forward|peeche|piche|back|rewind)(?: karo| kar do| jao)?")
    private val level = Regex("brightness (\\d{1,3})( percent)?( karo| kar do)?")
    private val timer = Regex("(?:set (?:a )?timer (?:for )?)?(\\d{1,3}) (minute|minutes|second|seconds)(?: ka)?(?: timer)?(?: lagao| laga do| set karo)?")

    private fun media(action: String) = LocalCommand.Run("media_control", mapOf("action" to action))
    private fun torch(state: String) = LocalCommand.Run("set_torch", mapOf("state" to state))
    private fun brightness(action: String) = LocalCommand.Run("set_brightness", mapOf("action" to action))

    /** Expects the output of CommandRouter.normalize. */
    fun parse(text: String): LocalCommand.Run? {
        phrases.firstOrNull { it.first.matches(text) }?.let { return it.second }
        (seekNumber.matchEntire(text) ?: seekBare.matchEntire(text))?.let {
            val seconds = if (it.groupValues.size > 2) it.groupValues[1].toInt() else 10
            val word = it.groupValues.last()
            val direction = if (word in setOf("aage", "forward", "skip")) "forward" else "back"
            return if (seconds in 5..60) LocalCommand.Run("seek_video", mapOf("direction" to direction, "seconds" to seconds)) else null
        }
        level.matchEntire(text)?.let {
            val percent = it.groupValues[1].toInt()
            return if (percent in 1..100) LocalCommand.Run("set_brightness", mapOf("action" to "set", "percent" to percent)) else null
        }
        timer.matchEntire(text)?.takeIf { "timer" in text }?.let {
            val seconds = it.groupValues[1].toInt() * if (it.groupValues[2].startsWith("minute")) 60 else 1
            return if (seconds > 0) LocalCommand.Run("set_timer", mapOf("seconds" to seconds)) else null
        }
        return null
    }
}
