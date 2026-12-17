package com.sajid.freefall.core

/** Removes card numbers and one-time codes before any screen text leaves the phone. */
object Redactor {
    private val card = Regex("(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)")
    private val code = Regex("(?<!\\d)\\d{4,8}(?!\\d)")
    private val codeContext = Regex("otp|one[- ]?time|verification|passcode|security code|\\bpin\\b|\\bcvv\\b|\\bcvc\\b|code is|is your .*code", RegexOption.IGNORE_CASE)
    private val secretField = Regex("password|passcode|\\botp\\b|\\bpin\\b|\\bcvv\\b|\\bcvc\\b|card.?number|one.?time|verification.?code", RegexOption.IGNORE_CASE)

    fun isSecretField(hint: String) = secretField.containsMatchIn(hint.replace('_', ' '))

    fun containsSecret(text: String) = card.containsMatchIn(text) || (codeContext.containsMatchIn(text) && code.containsMatchIn(text))

    fun redact(text: String, screenHasCodeContext: Boolean = false): String {
        var out = card.replace(text, "[card number hidden]")
        if (screenHasCodeContext || codeContext.containsMatchIn(out)) out = code.replace(out, "[code hidden]")
        return out
    }

    fun screenHasCodeContext(screen: ScreenSnapshot) = screen.elements.any { codeContext.containsMatchIn(it.label) }
}
