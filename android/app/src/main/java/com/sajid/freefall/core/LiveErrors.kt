package com.sajid.freefall.core

enum class LiveErrorKind(val title: String, val advice: String, val retryable: Boolean) {
    INVALID_KEY("Invalid API key", "Check the key from Google AI Studio in Settings.", false),
    UNSUPPORTED_MODEL("Model not supported", "Pick a Live model from the list in Settings.", false),
    UNSUPPORTED_FEATURE("Unsupported API feature", "This model rejected part of the setup.", false),
    QUOTA("Quota exhausted", "Wait, or check your limits in Google AI Studio.", false),
    SESSION_EXPIRED("Session expired", "Starting a new session.", true),
    NETWORK("Network problem", "Check your internet connection.", true),
    DISCONNECTED("Disconnected", "The connection closed.", true);

    companion object {
        /** Maps a WebSocket close code, HTTP status or error text onto something a person can act on. */
        fun classify(code: Int, reason: String): LiveErrorKind {
            val r = reason.lowercase()
            return when {
                "api key" in r || "api_key" in r || "unauthenticated" in r || "permission denied" in r ||
                    "permission_denied" in r || "unregistered caller" in r || code == 401 || code == 403 -> INVALID_KEY
                "quota" in r || "resource_exhausted" in r || "resource has been exhausted" in r || "rate limit" in r || code == 429 -> QUOTA
                "session" in r && ("expired" in r || "not found" in r || "resum" in r) -> SESSION_EXPIRED
                "deadline" in r && "exceeded" in r -> SESSION_EXPIRED
                ("model" in r && ("not found" in r || "not supported" in r)) || "is not found for api version" in r || code == 404 -> UNSUPPORTED_MODEL
                code == 1003 || code == 1007 || "unsupported" in r || "invalid argument" in r || "not implemented" in r || "unknown name" in r || code == 400 -> UNSUPPORTED_FEATURE
                code == -1 -> NETWORK
                else -> DISCONNECTED
            }
        }
    }
}
