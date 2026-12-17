package com.sajid.freefall.core

/** A deliberately invalid demo value. Never use a real credential as a bundled example. */
object ExampleKey {
    const val VALUE = "AQ.DEMO-ONLY-NOT-A-REAL-KEY"

    /** The demo may be saved only when no real key is already stored. */
    fun mayStore(candidate: String, hasSavedKey: Boolean): Boolean =
        candidate.isNotBlank() && (candidate != VALUE || !hasSavedKey)
}
