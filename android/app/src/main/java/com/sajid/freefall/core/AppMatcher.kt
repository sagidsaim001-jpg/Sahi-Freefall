package com.sajid.freefall.core

object AppMatcher {
    private fun key(s: String) = s.lowercase()
        .replace(Regex("\\b(application|app)\\b", RegexOption.IGNORE_CASE), " ")
        .filter { it.isLetterOrDigit() }

    /** Names that speech recognition commonly splits or expands on Android TV. */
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
     * Exact name first, then a unique prefix or substring. Package names are a final fallback for
     * TV apps whose launcher label is localised, shortened, or supplied by the TV launcher.
     */
    fun match(query: String, apps: List<AppInfo>): List<AppInfo> {
        val q = key(query)
        if (q.isEmpty()) return emptyList()
        val direct = direct(q, apps)
        if (direct.isNotEmpty()) return direct
        for (alias in aliases[q].orEmpty()) {
            val found = direct(alias, apps)
            if (found.isNotEmpty()) return found
        }
        val packageMatches = apps.filter { key(it.packageName).contains(q) }
            .sortedBy { it.label.length }
        if (packageMatches.isNotEmpty()) return packageMatches
        return emptyList()
    }

    private fun direct(q: String, apps: List<AppInfo>): List<AppInfo> {
        val labels = apps.associateBy { it.packageName }
        val exact = labels.values.filter { key(it.label) == q }
        if (exact.isNotEmpty()) return exact
        val prefix = labels.values.filter { key(it.label).startsWith(q) }
        if (prefix.isNotEmpty()) return prefix.sortedBy { it.label.length }
        return labels.values.filter { key(it.label).contains(q) }.sortedBy { it.label.length }
    }
}
