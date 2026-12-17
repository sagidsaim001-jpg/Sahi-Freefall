package com.sajid.freefall.core

/** A made-up value that shows what goes in the key field. It cannot connect to anything. */
object ExampleKey {
    const val VALUE = "AIzaEXAMPLE-ONLY-not-a-real-key"

    /** The example may be saved for practice, but never over a key the person already has. */
    fun mayStore(entered: String, hasSavedKey: Boolean) = entered.isNotBlank() && !(entered.trim() == VALUE && hasSavedKey)
}
