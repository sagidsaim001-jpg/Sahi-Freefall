package com.sajid.freefall

import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class AgentAction(
    val type: String,
    val x: Int = 0,
    val y: Int = 0,
    val text: String = "",
    val direction: String = ""
)

data class AgentReply(
    val message: String,
    val actions: List<AgentAction>
)

/**
 * Small OpenAI-compatible HTTP adapter. Screen images are sent only when
 * the user explicitly starts a request after granting screen-capture access.
 */
object AgentEngine {
    private const val TIMEOUT_MS = 45_000
    private const val SYSTEM_PROMPT = """
You are SAHI Freefall, an Android screen assistant.
Help the user understand the currently shared Android screen and prepare simple UI actions.
Return ONLY one JSON object with this exact shape:
{"message":"brief natural-language answer","actions":[{"type":"tap","x":100,"y":200},{"type":"scroll","direction":"down"},{"type":"type","text":"example"},{"type":"back"}]}
Allowed action types are tap, scroll, type, and back only. Use at most 8 actions.
Coordinates must refer to the supplied screenshot pixels. Use actions only when needed for the user's explicit request.
Never ask for or enter passwords, PINs, payment information, or one-time codes. Never propose purchases, payments,
account deletion, security setting changes, or other sensitive irreversible actions. Do not invent screen contents.
If the user asks for an action that is sensitive, unsafe, or not possible, explain this in message and return no actions.
The app will show the proposed actions to the user and will not run them until the user taps the approval button.
If no screenshot is attached, answer normally and do not invent coordinates.
"""
    private val allowedActions = setOf("tap", "scroll", "type", "back")
    private val allowedDirections = setOf("up", "down", "left", "right")

    fun ask(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        screenshot: Bitmap?
    ): AgentReply {
        require(prompt.isNotBlank()) { "Message is empty." }
        require(model.isNotBlank()) { "Add a model name in Settings." }
        val endpoint = normalizeEndpoint(baseUrl)
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
        }

        try {
            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))

            val content = JSONArray()
            content.put(JSONObject().put("type", "text").put("text", prompt))
            if (screenshot != null) {
                val bytes = ByteArrayOutputStream()
                screenshot.compress(Bitmap.CompressFormat.JPEG, 68, bytes)
                val encoded = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                content.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            JSONObject().put("url", "data:image/jpeg;base64,$encoded")
                        )
                )
            }
            messages.put(JSONObject().put("role", "user").put("content", content))

            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.2)
                .put("max_tokens", 900)

            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val responseStream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = try {
                    JSONObject(responseText).optJSONObject("error")?.optString("message")
                } catch (_: Exception) {
                    null
                }
                throw IllegalStateException(detail?.takeIf { it.isNotBlank() } ?: "Provider returned HTTP $status.")
            }
            return parseProviderResponse(responseText)
        } finally {
            connection.disconnect()
        }
    }

    private fun normalizeEndpoint(input: String): String {
        val cleaned = input.trim().trimEnd('/')
        require(cleaned.isNotBlank()) { "Add an API base URL in Settings." }
        val parsed = URL(cleaned)
        val localHost = parsed.host.equals("localhost", true) ||
            parsed.host == "127.0.0.1" || parsed.host == "::1"
        require(parsed.protocol.equals("https", true) || (parsed.protocol.equals("http", true) && localHost)) {
            "Use HTTPS for provider connections. Plain HTTP is allowed only for localhost."
        }
        return when {
            cleaned.endsWith("/chat/completions") -> cleaned
            cleaned.endsWith("/v1") -> "$cleaned/chat/completions"
            else -> "$cleaned/v1/chat/completions"
        }
    }

    private fun parseProviderResponse(raw: String): AgentReply {
        val content = JSONObject(raw)
            .optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.opt("content")
        val answerText = when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    append(part.optString("text", ""))
                }
            }
            else -> ""
        }.trim()
        if (answerText.isBlank()) throw IllegalStateException("The AI provider returned an empty answer.")

        val start = answerText.indexOf('{')
        val end = answerText.lastIndexOf('}')
        if (start < 0 || end <= start) return AgentReply(answerText, emptyList())

        return try {
            val objectText = answerText.substring(start, end + 1)
            val json = JSONObject(objectText)
            val message = json.optString("message", "Plan ready.")
            val actionArray = json.optJSONArray("actions") ?: JSONArray()
            val actions = ArrayList<AgentAction>()
            for (i in 0 until actionArray.length().coerceAtMost(8)) {
                val item = actionArray.optJSONObject(i) ?: continue
                val type = item.optString("type").lowercase(Locale.ROOT)
                if (type !in allowedActions) continue
                val direction = item.optString("direction").lowercase(Locale.ROOT)
                val text = item.optString("text").take(280)
                if (type == "scroll" && direction !in allowedDirections) continue
                if (type == "type" && text.isBlank()) continue
                actions += AgentAction(
                    type = type,
                    x = item.optInt("x", 0).coerceAtLeast(0),
                    y = item.optInt("y", 0).coerceAtLeast(0),
                    text = text,
                    direction = direction
                )
            }
            AgentReply(message.ifBlank { "Plan ready." }, actions)
        } catch (_: Exception) {
            AgentReply(answerText, emptyList())
        }
    }
}
