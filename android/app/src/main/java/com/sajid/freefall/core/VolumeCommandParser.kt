package com.sajid.freefall.core

/**
 * Offline volume commands in English and Hinglish. Every word must be understood; a sentence
 * with anything else in it ("volume kam mat karo") is left to Gemini.
 */
object VolumeCommandParser {
    private fun words(list: String) = list.split(' ').toSet()

    private val subject = words("volume awaz awaaz aawaz avaz sound आवाज़ आवाज वॉल्यूम آواز")
    private val streams = mapOf(
        "media" to "media", "music" to "media", "ring" to "ring", "ringtone" to "ring", "ringer" to "ring",
        "notification" to "notification", "alarm" to "alarm", "call" to "call",
    )
    private val up = words("up increase badhao badha barhao barha tez zyada upar unchi बढ़ाओ")
    private val down = words("down decrease lower kam neeche niche dheere dheemi dheema धीमी कम")
    private val full = words("full max maximum")
    private val filler = words("karo kar do de dijiye kijiye kardo ko ki ka set to turn the my thodi thora pe par at percent pratishat fisad करो कर दो")

    /** Expects the output of CommandRouter.normalize. */
    fun parse(text: String): LocalCommand.Run? {
        var hasSubject = false
        var stream: String? = null
        var percent: Int? = null
        val actions = HashSet<String>()
        for (word in text.split(' ')) {
            val number = word.toIntOrNull()
            when {
                number != null -> if (percent != null || number !in 0..100) return null else percent = number
                word in subject -> hasSubject = true
                word in streams -> stream = streams[word]
                word == "mute" || word == "band" -> actions += "mute"
                word == "unmute" -> actions += "unmute"
                word in up -> actions += "up"
                word in down -> actions += "down"
                word in full -> percent = 100
                word !in filler -> return null
            }
        }
        // "mute" and "unmute" name themselves; anything else must mention volume or sound.
        if (!hasSubject && text != "mute" && text != "unmute") return null
        if (actions.size > 1) return null
        val action = actions.firstOrNull()
        val args = LinkedHashMap<String, Any?>()
        args["action"] = when {
            percent != null -> if (action == "mute" || action == "unmute") return null else "set"
            else -> action ?: return null
        }
        args["stream"] = stream ?: "media"
        if (percent != null) args["percent"] = percent
        return LocalCommand.Run("set_volume", args)
    }
}

/** One identity per action, so a spoken command and Gemini's call for it are not both performed. */
fun actionKey(name: String, args: Map<String, Any?>): String =
    if (name == "set_timer") "$name ${(args["seconds"] as? Number)?.toInt()}"
    else if (name != "set_volume") name + args
    else "$name ${args["action"]} ${args["stream"] ?: "media"} ${if (args["action"] == "set") (args["percent"] as? Number)?.toInt() else ""}"
