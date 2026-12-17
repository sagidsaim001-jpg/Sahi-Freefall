package com.sajid.freefall.core

object AppMatcher {
    private fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Exact name first, then a unique prefix or substring. Returns every candidate when ambiguous. */
    fun match(query: String, apps: List<AppInfo>): List<AppInfo> {
        val q = key(query)
        if (q.isEmpty()) return emptyList()
        val exact = apps.filter { key(it.label) == q }
        if (exact.isNotEmpty()) return exact.take(1)
        val prefix = apps.filter { key(it.label).startsWith(q) }
        if (prefix.isNotEmpty()) return prefix.sortedBy { it.label.length }
        return apps.filter { key(it.label).contains(q) }.sortedBy { it.label.length }
    }
}
