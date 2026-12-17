package com.sajid.freefall.ai

import android.os.Handler
import com.sajid.freefall.core.LiveErrorKind
import com.sajid.freefall.core.LiveTransport
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Network {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(15, TimeUnit.SECONDS) // detects dead connections
            .build()
    }

    /** OkHttp WebSocket; callbacks are posted to [handler] so session state stays single-threaded. */
    fun webSocket(credential: String, handler: Handler, listener: LiveTransport.Listener): LiveTransport {
        val request = Request.Builder().url(GeminiProtocol.url(credential))
        GeminiProtocol.headers(credential).forEach { (k, v) -> request.header(k, v) }
        var closedReported = false
        fun closed(code: Int, reason: String) = handler.post {
            if (!closedReported) {
                closedReported = true
                // Never let a credential reach the UI or logs through an error message.
                listener.onClosed(code, reason.replace(credential, "***"))
            }
        }
        val socket = client.newWebSocket(request.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                handler.post { listener.onOpen() }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handler.post { listener.onMessage(text) }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val text = bytes.utf8()
                handler.post { listener.onMessage(text) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                closed(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed(code, reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                closed(response?.code ?: -1, t.message ?: t.javaClass.simpleName)
            }
        })
        return object : LiveTransport {
            // Drop instead of queueing without bound on a slow network.
            override fun send(text: String) = socket.queueSize() < 1_000_000 && socket.send(text)
            override fun close() {
                if (!socket.close(1000, null)) socket.cancel()
            }
        }
    }

    /** Models this key can use with the Live API. Blocking; call off the main thread. */
    fun listLiveModels(apiKey: String): List<String> {
        require(!GeminiProtocol.isEphemeral(apiKey)) { "Short-lived tokens cannot list models." }
        val found = ArrayList<String>()
        var page = ""
        repeat(5) {
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200$page")
                .header("x-goog-api-key", apiKey)
                .build()
            val json = client.newCall(request).apply { timeout().timeout(20, TimeUnit.SECONDS) }.execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault("HTTP ${response.code}")
                    val kind = LiveErrorKind.classify(response.code, detail)
                    throw IllegalStateException("${kind.title}: $detail".replace(apiKey, "***"))
                }
                JSONObject(body)
            }
            val models = json.optJSONArray("models")
            if (models != null) {
                for (i in 0 until models.length()) {
                    val m = models.getJSONObject(i)
                    if (m.optJSONArray("supportedGenerationMethods")?.toString()?.contains("bidiGenerateContent") == true) {
                        found += m.getString("name").removePrefix("models/")
                    }
                }
            }
            val next = json.optString("nextPageToken")
            if (next.isEmpty()) return found
            page = "&pageToken=$next"
        }
        return found
    }
}
