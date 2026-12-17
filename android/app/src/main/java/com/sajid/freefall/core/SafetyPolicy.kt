package com.sajid.freefall.core

/** Deterministic rules that run on the phone. The model cannot override or pre-approve them. */
object SafetyPolicy {
    sealed interface Verdict {
        data object Allow : Verdict
        data class Confirm(val reason: String) : Verdict
        data class Block(val reason: String) : Verdict
    }

    private val blockedPackages = listOf("permissioncontroller", "packageinstaller", "com.android.systemui.keyguard")
    private val financial = listOf("bank", "wallet", "easypaisa", "jazzcash", "sadapay", "nayapay", "paypal", "binance", "paisa", "meezan")
    private val financialSegments = setOf("pay", "upi", "hbl", "ubl")
    /** The agent must not operate its own settings or confirmation buttons. */
    private const val OWN_PACKAGE = "com.sajid.freefall"
    private val messaging = listOf("whatsapp", "telegram", "messaging", "com.android.mms", "android.gm", "mail", "instagram", "facebook", "orca", "snapchat", "twitter", "linkedin", "discord", "signal", "slack", "openai.chatgpt")

    private val sensitiveWords = Regex(
        "(?<![\\p{L}\\p{N}])(send|sent|pay|buy|purchase|order|checkout|subscribe|delete|remove|erase|uninstall|reset|" +
            "format|post|publish|share|tweet|reply|forward|call|dial|transfer|withdraw|confirm|submit|install|" +
            "sign out|log out|logout|deactivate|block|report|bhejo|bhejein|bhej do|hatao|mitao|" +
            "भेजें|भेजो|हटाएं|हटाएँ|بھیجیں|بھیجو|حذف|إرسال)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )
    /** Jarvis never presses these: paying and buying stay with the person, with or without a yes. */
    private val paymentWords = Regex(
        "(?<![\\p{L}\\p{N}])(pay|pay now|buy|buy now|purchase|checkout|place order|transfer|withdraw|send money)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )
    private val affirmative = Regex("^(ok|okay|yes|continue|proceed|done|agree|accept|haan|ji)$", RegexOption.IGNORE_CASE)
    private val security = Regex("unknown (apps|sources)|play protect|screen lock|password|fingerprint|device admin|accessibility|developer options|factory", RegexOption.IGNORE_CASE)

    fun isFinancial(pkg: String) = financial.any { pkg.contains(it, ignoreCase = true) } ||
        pkg.lowercase().split('.').any { it in financialSegments }
    fun isMessaging(pkg: String) = messaging.any { pkg.contains(it, ignoreCase = true) }
    fun isBlockedPackage(pkg: String) = pkg.startsWith(OWN_PACKAGE) || blockedPackages.any { pkg.contains(it, ignoreCase = true) }

    fun assessTap(screen: ScreenSnapshot, target: UiElement?): Verdict {
        val pkg = screen.packageName
        if (isBlockedPackage(pkg)) return Verdict.Block("Permission, installer and Jarvis screens must be handled by you.")
        if (target?.password == true) return Verdict.Block("Password fields must be handled by you.")
        if (paymentWords.containsMatchIn(target?.label.orEmpty())) return Verdict.Block("Payments and purchases must be made by you.")
        if (isFinancial(pkg)) return Verdict.Confirm("This is a banking or payment app.")
        val label = target?.label.orEmpty().trim()
        if (label.isEmpty()) {
            return if (isMessaging(pkg) || target == null) Verdict.Confirm("The button has no readable label.") else Verdict.Allow
        }
        if (sensitiveWords.containsMatchIn(label)) return Verdict.Confirm("'$label' may send, buy, delete or publish something.")
        if (affirmative.matches(label) && screen.elements.any { sensitiveWords.containsMatchIn(it.label) }) {
            return Verdict.Confirm("This dialog confirms a sensitive action.")
        }
        if (pkg.contains("settings", true) && (target?.checkable == true || security.containsMatchIn(label))) {
            return Verdict.Confirm("This changes a phone setting.")
        }
        return Verdict.Allow
    }

    fun assessType(screen: ScreenSnapshot, target: UiElement?, text: String, submit: Boolean): Verdict {
        val pkg = screen.packageName
        if (isBlockedPackage(pkg)) return Verdict.Block("Permission, installer and Jarvis screens must be handled by you.")
        if (target == null) return Verdict.Block("No text field is selected.")
        if (target.password || Redactor.isSecretField(target.label + " " + target.viewId)) {
            return Verdict.Block("Passwords, PINs, OTPs and card details must be typed by you.")
        }
        if (Redactor.containsSecret(text)) return Verdict.Block("That text looks like a card number or one-time code.")
        if (isFinancial(pkg)) return Verdict.Confirm("This is a banking or payment app.")
        if (submit && (isMessaging(pkg) || sensitiveWords.containsMatchIn(target.label))) {
            return Verdict.Confirm("Pressing enter here may send or publish the text.")
        }
        return Verdict.Allow
    }
}
