package com.sajid.freefall.core

object AppMatcher {
    private fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Exact name first, then a unique prefix or substring. Returns every candidate when ambiguous. */
    /** Other names phones use for the same kind of app; tried only when the spoken name matches nothing. */
    private val aliases = mapOf(
        "gallery" to listOf("photos"),
        "photos" to listOf("gallery"),
        "browser" to listOf("chrome"),
        "playstore" to listOf("googleplaystore"),
    )

    fun match(query: String, apps: List<AppInfo>): List<AppInfo> =
        direct(query, apps).ifEmpty {
            aliases[key(query)].orEmpty().firstNotNullOfOrNull { direct(it, apps).ifEmpty { null } }.orEmpty()
        }

    private fun direct(query: String, apps: List<AppInfo>): List<AppInfo> {
        val q = key(query)
        if (q.isEmpty()) return emptyList()
        val exact = apps.filter { key(it.label) == q }
        if (exact.isNotEmpty()) return exact.take(1)
        val prefix = apps.filter { key(it.label).startsWith(q) }
        if (prefix.isNotEmpty()) return prefix.sortedBy { it.label.length }
        return apps.filter { key(it.label).contains(q) }.sortedBy { it.label.length }
    }
}
