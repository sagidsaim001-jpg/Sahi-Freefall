package com.sajid.freefall.core

object AppMatcher {
    private fun key(s: String) = s.lowercase()
        .replace(Regex("\\b(application|app)\\b", RegexOption.IGNORE_CASE), " ")
        .filter { it.isLetterOrDigit() }

    private fun squash(s: String) = s.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }

    private fun words(s: String) = s.replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    private fun cleanName(name: String): String {
        val n = name.lowercase().replace(Regex("[.!?,]"), "").trim().replace(Regex("\\s+"), " ")
        val withoutLead = n.replace(Regex("^(?:(?:mujhe|zara|please|plz|saji|ab|phir|fir|open|launch|start| kholo) )+"), "")
        return withoutLead.replace(Regex("(?:(?:^| )(?:app|application|wali|wala|ko))+$"), "").trim()
    }

    private fun rank(wanted: String, label: String): Int {
        val w = squash(wanted)
        val l = squash(label)
        if (w.isEmpty() || l.isEmpty()) return 0
        if (l == w) return 3
        if (l.startsWith(w)) return 2
        val have = words(label)
        val all = words(wanted).all { word ->
            have.any { other -> other == word || (word.length >= 4 && other.startsWith(word)) }
        }
        if (all) return 2
        return if (l.contains(w)) 1 else 0
    }

    private fun sound(value: String): String {
        var text = squash(value).replace("ph", "f").replace("ck", "k")
            .replace(Regex("c(?!h)"), "k").replace("q", "k").replace("x", "ks").replace("z", "s")
        if (text.isEmpty()) return text
        text = text.first() + text.drop(1).replace(Regex("[aeiou]"), "")
        return text.replace(Regex("([a-z])\\1+"), "$1")
    }

    private fun sounds(wanted: String, label: String): Boolean {
        val name = cleanName(wanted)
        val bare = name.replace(Regex(" (ai|a i)$"), "")
        val have = sound(label)
        return have.length >= 3 &&
            (squash(bare) == squash(label) || sound(name) == have || sound(bare) == have)
    }

    /** Names commonly split, translated or shortened by TV speech recognizers. */
    private val aliases = mapOf(
        "youtube" to listOf("youtubetv", "googleyoutube"),
        "youtubetv" to listOf("youtube"),
        "googleyoutube" to listOf("youtube"),
        "gallery" to listOf("photos"),
        "photos" to listOf("gallery"),
        "browser" to listOf("chrome", "googlechrome"),
        "chrome" to listOf("googlechrome", "browser"),
        "googlechrome" to listOf("chrome", "browser"),
        "playstore" to listOf("googleplaystore", "googleplay"),
        "googleplay" to listOf("googleplaystore", "playstore"),
        "googleplaystore" to listOf("playstore", "googleplay"),
        "primevideo" to listOf("amazonprimevideo"),
        "amazonprimevideo" to listOf("primevideo"),
        "hotstar" to listOf("disneyplushotstar"),
        "disneyplushotstar" to listOf("hotstar"),
    )

    /**
     * Skydive-style matching: exact name, prefix/all-words, substring, then a unique
     * phonetic match (e.g. "Claude" spoken as "cloud"). Never guess between two sound-alikes.
     */
    fun match(query: String, apps: List<AppInfo>): List<AppInfo> {
        val q = key(query)
        if (q.isEmpty()) return emptyList()
        val direct = ranked(q, apps)
        if (direct.isNotEmpty()) return direct
        for (alias in aliases[q].orEmpty()) {
            val found = ranked(alias, apps)
            if (found.isNotEmpty()) return found
        }
        val packageMatches = apps.filter { key(it.packageName).contains(q) }
            .sortedBy { it.label.length }
        if (packageMatches.isNotEmpty()) return packageMatches
        val phonetic = apps.filter { sounds(query, it.label) }
        return if (phonetic.size == 1) phonetic else emptyList()
    }

    private fun ranked(query: String, apps: List<AppInfo>): List<AppInfo> {
        val clean = cleanName(query)
        val scored = apps.map { it to maxOf(rank(query, it.label), rank(clean, it.label)) }
            .filter { it.second >= 2 }
            .sortedWith(compareByDescending<Pair<AppInfo, Int>> { it.second }.thenBy { it.first.label.length })
        if (scored.isNotEmpty()) {
            val best = scored.first().second
            return scored.filter { it.second == best }.map { it.first }
        }
        return emptyList()
    }
}
