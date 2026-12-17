package com.sajid.freefall.ai

import android.util.Base64
import com.sajid.freefall.core.ServerEvent
import com.sajid.freefall.core.ToolCall
import com.sajid.freefall.core.ToolResult
import com.sajid.freefall.core.ToolSpec
import com.sajid.freefall.core.Tools
import org.json.JSONArray
import org.json.JSONObject

/** JSON for the Gemini Live BidiGenerateContent WebSocket protocol. */
object GeminiProtocol {
    const val DEFAULT_MODEL = "gemini-3.8-live"
    private const val HOST = "generativelanguage.googleapis.com"

    /** Short-lived tokens use a separate, constrained endpoint. */
    fun isEphemeral(credential: String) = credential.startsWith("auth_tokens/")

    fun url(credential: String): String =
        if (isEphemeral(credential)) {
            "wss://$HOST/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContentConstrained?access_token=$credential"
        } else {
            "wss://$HOST/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        }

    fun headers(credential: String): Map<String, String> =
        if (isEphemeral(credential)) emptyMap() else mapOf("x-goog-api-key" to credential)

    fun setup(model: String, voice: String, instruction: String, resumptionHandle: String?): String {
        val id = model.trim().removePrefix("models/")
        // Sequential tool calls keep dependent steps in order. Other Live models either
        // are already sequential or reject the field.
        val blocking = id.startsWith("gemini-3.8-live") && !id.contains("extended")
        val declarations = JSONArray()
        Tools.all.forEach { declarations.put(declaration(it, blocking)) }

        val generation = JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
        if (voice.isNotBlank()) {
            generation.put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))))
        }
        val resumption = JSONObject()
        if (resumptionHandle != null) resumption.put("handle", resumptionHandle)

        val setup = JSONObject()
            .put("model", "models/$id")
            .put("generationConfig", generation)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instruction))))
            .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations)))
            .put("inputAudioTranscription", JSONObject())
            .put("outputAudioTranscription", JSONObject())
            .put(
                "realtimeInputConfig",
                JSONObject()
                    .put("activityHandling", "START_OF_ACTIVITY_INTERRUPTS")
                    .put("automaticActivityDetection", JSONObject().put("silenceDurationMs", 1500)),
            )
            .put("sessionResumption", resumption)
            .put("contextWindowCompression", JSONObject().put("slidingWindow", JSONObject()))
        return JSONObject().put("setup", setup).toString()
    }

    private fun declaration(spec: ToolSpec, blocking: Boolean): JSONObject {
        val out = JSONObject().put("name", spec.name).put("description", spec.description)
        if (blocking) out.put("behavior", "BLOCKING")
        if (spec.params.isNotEmpty()) {
            val properties = JSONObject()
            val required = JSONArray()
            for (p in spec.params) {
                val prop = JSONObject().put("type", p.type).put("description", p.description)
                if (p.options.isNotEmpty()) prop.put("enum", JSONArray(p.options))
                properties.put(p.name, prop)
                if (p.required) required.put(p.name)
            }
            val schema = JSONObject().put("type", "OBJECT").put("properties", properties)
            if (required.length() > 0) schema.put("required", required)
            out.put("parameters", schema)
        }
        return out
    }

    private fun realtime(body: JSONObject) = JSONObject().put("realtimeInput", body).toString()

    private fun blob(mime: String, data: ByteArray) =
        JSONObject().put("mimeType", mime).put("data", Base64.encodeToString(data, Base64.NO_WRAP))

    fun audio(pcm16k: ByteArray) = realtime(JSONObject().put("audio", blob("audio/pcm;rate=16000", pcm16k)))
    fun audioEnd() = realtime(JSONObject().put("audioStreamEnd", true))
    fun video(jpeg: ByteArray) = realtime(JSONObject().put("video", blob("image/jpeg", jpeg)))
    fun text(text: String) = realtime(JSONObject().put("text", text))

    fun toolResponse(call: ToolCall, result: ToolResult): String {
        val response = JSONObject().put("id", call.id).put("name", call.name).put("response", JSONObject.wrap(result.toMap()))
        return JSONObject().put("toolResponse", JSONObject().put("functionResponses", JSONArray().put(response))).toString()
    }

    fun parse(raw: String): List<ServerEvent> {
        val msg = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return emptyList()
        }
        val events = ArrayList<ServerEvent>()
        msg.optJSONObject("error")?.let {
            events += ServerEvent.Error(it.optInt("code"), "${it.optString("status")} ${it.optString("message")}".trim())
        }
        if (msg.has("setupComplete")) events += ServerEvent.SetupComplete
        msg.optJSONObject("serverContent")?.let { content ->
            if (content.optBoolean("interrupted")) events += ServerEvent.Interrupted
            content.optJSONObject("inputTranscription")?.optString("text")?.takeIf { it.isNotEmpty() }?.let { events += ServerEvent.InputTranscript(it) }
            val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    if (inline.optString("mimeType").startsWith("audio/")) {
                        events += ServerEvent.Audio(Base64.decode(inline.optString("data"), Base64.DEFAULT))
                    }
                }
            }
            content.optJSONObject("outputTranscription")?.optString("text")?.takeIf { it.isNotEmpty() }?.let { events += ServerEvent.OutputTranscript(it) }
            if (content.optBoolean("turnComplete")) events += ServerEvent.TurnComplete
        }
        msg.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { calls ->
            val list = ArrayList<ToolCall>()
            for (i in 0 until calls.length()) {
                val c = calls.optJSONObject(i) ?: continue
                val args = LinkedHashMap<String, Any?>()
                c.optJSONObject("args")?.let { a -> a.keys().forEach { k -> args[k] = a.opt(k).takeIf { v -> v != JSONObject.NULL } } }
                list += ToolCall(c.optString("id"), c.optString("name"), args)
            }
            if (list.isNotEmpty()) events += ServerEvent.ToolCalls(list)
        }
        msg.optJSONObject("toolCallCancellation")?.optJSONArray("ids")?.let { ids ->
            events += ServerEvent.ToolCancelled((0 until ids.length()).map { ids.getString(it) }.toSet())
        }
        msg.optJSONObject("sessionResumptionUpdate")?.let {
            val handle = it.optString("newHandle")
            if (it.optBoolean("resumable") && handle.isNotEmpty()) events += ServerEvent.Resumption(handle)
        }
        if (msg.has("goAway")) events += ServerEvent.GoAway
        msg.optJSONObject("usageMetadata")?.optInt("totalTokenCount")?.takeIf { it > 0 }?.let { events += ServerEvent.Usage(it) }
        return events
    }
}
