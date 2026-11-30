package com.mitraai.patient.data.remote

import com.google.gson.JsonParser
import okhttp3.*
import java.util.concurrent.TimeUnit

class PendantWebSocketClient(
    private val onEventReceived: (eventType: String, payloadJson: String) -> Unit,
    private val onConnectionChanged: (Boolean) -> Unit
) {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null

    fun connect(baseHttpUrl: String, patientId: String) {
        disconnect()
        val wsUrl = buildWebSocketUrl(baseHttpUrl, patientId)
        val request = Request.Builder().url(wsUrl).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onConnectionChanged(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val obj = JsonParser.parseString(text).asJsonObject
                    val eventType = obj.get("eventType")?.asString ?: "UNKNOWN"
                    val payload = obj.get("payload")?.toString() ?: "{}"
                    onEventReceived(eventType, payload)
                } catch (_: Exception) {
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onConnectionChanged(false)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onConnectionChanged(false)
            }
        })
    }

    fun disconnect() {
        webSocket?.close(1000, "Client closed")
        webSocket = null
        onConnectionChanged(false)
    }

    companion object {
        fun buildWebSocketUrl(baseHttpUrl: String, patientId: String): String {
            val trimmed = baseHttpUrl.trim().trimEnd('/')
            val wsBase = when {
                trimmed.startsWith("https://") -> "wss://" + trimmed.removePrefix("https://")
                trimmed.startsWith("http://") -> "ws://" + trimmed.removePrefix("http://")
                else -> "ws://$trimmed"
            }
            return "$wsBase/ws/pendant/$patientId"
        }
    }
}

