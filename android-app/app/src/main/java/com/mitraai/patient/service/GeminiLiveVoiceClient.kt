package com.mitraai.patient.service

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.Base64
import java.util.concurrent.TimeUnit

data class LiveServerUpdate(
    val setupComplete: Boolean = false,
    val interrupted: Boolean = false,
    val turnComplete: Boolean = false,
    val inputTranscript: String = "",
    val outputTranscript: String = "",
    val modelText: String = "",
    val audioPcm24k: ByteArray? = null
)

/**
 * Gemini Multimodal Live API (BidiGenerateContent WebSocket) client for sub-second
 * bidirectional PCM streaming:
 *  - Upstream: 16 kHz 16-bit mono PCM chunks from zero-focus AudioRecord
 *  - Downstream: 24 kHz 16-bit mono PCM AudioTrack using USAGE_ASSISTANT / CONTENT_TYPE_SPEECH
 *    with ZERO AudioFocus grab so background music/media continues undisturbed, plus barge-in flush.
 */
class GeminiLiveVoiceClient(
    private val onSetupReady: (modelId: String) -> Unit = {},
    private val onUserTranscript: (String) -> Unit = {},
    private val onAssistantReplyDone: (userText: String, assistantText: String) -> Unit = { _, _ -> },
    private val onPlaybackStateChanged: (playing: Boolean) -> Unit = {},
    private val onErrorOrClosed: (reason: String) -> Unit = {}
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var audioTrack: AudioTrack? = null
    @Volatile
    var isConnected: Boolean = false
        private set
    @Volatile
    var isSetupComplete: Boolean = false
        private set

    private var activeApiKey: String = ""
    private var activeSystemInstruction: String = ""
    private var modelAttemptIndex: Int = 0

    private val currentUserTurnBuffer = StringBuilder()
    private val currentAssistantTurnBuffer = StringBuilder()

    fun connect(apiKey: String, systemInstruction: String) {
        if (apiKey.isBlank() || apiKey.contains("ReplaceWithYour", ignoreCase = true)) {
            onErrorOrClosed("Gemini API key unavailable")
            return
        }
        activeApiKey = apiKey
        activeSystemInstruction = systemInstruction
        modelAttemptIndex = 0
        openAttempt()
    }

    private fun openAttempt() {
        closeSocketOnly()
        val modelId = CANDIDATE_MODELS.getOrElse(modelAttemptIndex) {
            isConnected = false
            isSetupComplete = false
            onErrorOrClosed("All Gemini Live models failed setup")
            return
        }
        val url = "$BIDI_WS_ENDPOINT?key=$activeApiKey"
        val request = Request.Builder().url(url).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isConnected = true
                isSetupComplete = false
                webSocket.send(buildSetupPayloadJson(modelId, activeSystemInstruction))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handlePayload(text, modelId)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handlePayload(bytes.utf8(), modelId)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (!isSetupComplete && modelAttemptIndex + 1 < CANDIDATE_MODELS.size) {
                    modelAttemptIndex++
                    openAttempt()
                    return
                }
                isConnected = false
                isSetupComplete = false
                onPlaybackStateChanged(false)
                onErrorOrClosed("Closed ($code): $reason")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!isSetupComplete && modelAttemptIndex + 1 < CANDIDATE_MODELS.size) {
                    modelAttemptIndex++
                    openAttempt()
                    return
                }
                isConnected = false
                isSetupComplete = false
                onPlaybackStateChanged(false)
                onErrorOrClosed(t.message ?: "WebSocket failure")
            }
        })
    }

    private fun handlePayload(rawJson: String, modelId: String) {
        val update = parseServerMessageJson(rawJson) ?: return
        if (update.setupComplete) {
            isSetupComplete = true
            onSetupReady(modelId)
            return
        }
        if (update.interrupted) {
            interruptPlayback()
        }
        if (update.inputTranscript.isNotBlank()) {
            currentUserTurnBuffer.append(update.inputTranscript)
            onUserTranscript(currentUserTurnBuffer.toString().trim())
        }
        val replyPiece = update.outputTranscript.ifBlank { update.modelText }
        if (replyPiece.isNotBlank()) {
            currentAssistantTurnBuffer.append(replyPiece)
        }
        update.audioPcm24k?.let { pcm24k ->
            playPcm24k(pcm24k)
        }
        if (update.turnComplete) {
            val uText = currentUserTurnBuffer.toString().trim()
            val aText = currentAssistantTurnBuffer.toString().trim()
            currentUserTurnBuffer.setLength(0)
            currentAssistantTurnBuffer.setLength(0)
            onPlaybackStateChanged(false)
            if (uText.isNotBlank() || aText.isNotBlank()) {
                onAssistantReplyDone(uText, aText)
            }
        }
    }

    fun sendPcm16k(pcm16: ShortArray, length: Int = pcm16.size) {
        val ws = webSocket ?: return
        if (!isConnected || !isSetupComplete || length <= 0) return
        val bytes = shortArrayToLittleEndianBytes(pcm16, length)
        ws.send(buildPcmChunkPayloadJson(bytes))
    }

    fun interruptPlayback() {
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        }
        onPlaybackStateChanged(false)
    }

    private fun playPcm24k(pcm24kBytes: ByteArray) {
        if (pcm24kBytes.isEmpty()) return
        onPlaybackStateChanged(true)
        runCatching {
            val track = ensureAudioTrack()
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            track.write(pcm24kBytes, 0, pcm24kBytes.size, AudioTrack.WRITE_BLOCKING)
        }.onFailure { err ->
            Log.w(TAG, "AudioTrack write error: ${err.message}")
        }
    }

    @Synchronized
    private fun ensureAudioTrack(): AudioTrack {
        val existing = audioTrack
        if (existing != null && existing.state == AudioTrack.STATE_INITIALIZED) return existing
        val minBuf = AudioTrack.getMinBufferSize(
            24000,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        // Zero AudioFocus request: uses USAGE_ASSISTANT so background music continues undisturbed.
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(24000)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf * 2)
            .build()
        audioTrack = track
        return track
    }

    private fun closeSocketOnly() {
        isConnected = false
        isSetupComplete = false
        runCatching { webSocket?.close(1000, "Reconnect") }
        webSocket = null
    }

    fun close() {
        closeSocketOnly()
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
        onPlaybackStateChanged(false)
    }

    companion object {
        private const val TAG = "GeminiLiveVoiceClient"
        private val gson = GsonBuilder().disableHtmlEscaping().create()
        const val BIDI_WS_ENDPOINT =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

        val CANDIDATE_MODELS = listOf(
            "models/gemini-2.5-flash-native-audio-preview-12-2025",
            "models/gemini-2.0-flash-live-001",
            "models/gemini-2.0-flash-exp"
        )

        fun shortArrayToLittleEndianBytes(pcm: ShortArray, length: Int = pcm.size): ByteArray {
            val n = length.coerceAtMost(pcm.size)
            val bytes = ByteArray(n * 2)
            for (i in 0 until n) {
                val s = pcm[i].toInt()
                bytes[i * 2] = (s and 0xFF).toByte()
                bytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
            }
            return bytes
        }

        fun buildSetupPayloadJson(modelName: String, systemInstruction: String): String {
            val setup = linkedMapOf<String, Any>(
                "model" to modelName,
                "generationConfig" to mapOf(
                    "responseModalities" to listOf("AUDIO"),
                    "speechConfig" to mapOf(
                        "voiceConfig" to mapOf(
                            "prebuiltVoiceConfig" to mapOf("voiceName" to "Aoede")
                        )
                    )
                ),
                "inputAudioTranscription" to emptyMap<String, Any>(),
                "outputAudioTranscription" to emptyMap<String, Any>()
            )
            if (systemInstruction.isNotBlank()) {
                setup["systemInstruction"] = mapOf(
                    "parts" to listOf(mapOf("text" to systemInstruction))
                )
            }
            return gson.toJson(mapOf("setup" to setup))
        }

        fun buildPcmChunkPayloadJson(pcm16kBytes: ByteArray): String {
            val b64 = Base64.getEncoder().encodeToString(pcm16kBytes)
            val payload = mapOf(
                "realtimeInput" to mapOf(
                    "mediaChunks" to listOf(
                        mapOf(
                            "mimeType" to "audio/pcm;rate=16000",
                            "data" to b64
                        )
                    )
                )
            )
            return gson.toJson(payload)
        }

        fun parseServerMessageJson(rawJson: String): LiveServerUpdate? {
            if (rawJson.isBlank()) return null
            return runCatching {
                val root = JsonParser.parseString(rawJson).asJsonObject
                if (root.has("setupComplete")) {
                    return LiveServerUpdate(setupComplete = true)
                }
                val serverContent = root.getAsJsonObject("serverContent") ?: return null
                val interrupted = serverContent.get("interrupted")?.asBoolean == true
                val turnComplete = serverContent.get("turnComplete")?.asBoolean == true
                val inTrans = serverContent.getAsJsonObject("inputTranscription")
                    ?.get("text")?.asString?.trim().orEmpty()
                val outTrans = serverContent.getAsJsonObject("outputTranscription")
                    ?.get("text")?.asString?.trim().orEmpty()

                val textSb = StringBuilder()
                var pcmAudio: ByteArray? = null
                val parts = serverContent.getAsJsonObject("modelTurn")?.getAsJsonArray("parts")
                if (parts != null) {
                    for (el in parts) {
                        val obj = el.asJsonObject
                        val isThought = obj.get("thought")?.asBoolean == true
                        if (!isThought && obj.has("text")) {
                            textSb.append(obj.get("text").asString)
                        }
                        if (obj.has("inlineData")) {
                            val inline = obj.getAsJsonObject("inlineData")
                            val mime = inline.get("mimeType")?.asString.orEmpty()
                            val data = inline.get("data")?.asString.orEmpty()
                            if (mime.startsWith("audio/pcm", ignoreCase = true) && data.isNotBlank()) {
                                val decoded = Base64.getDecoder().decode(data)
                                pcmAudio = if (pcmAudio == null) decoded else pcmAudio!! + decoded
                            }
                        }
                    }
                }
                LiveServerUpdate(
                    setupComplete = false,
                    interrupted = interrupted,
                    turnComplete = turnComplete,
                    inputTranscript = inTrans,
                    outputTranscript = outTrans,
                    modelText = textSb.toString().trim(),
                    audioPcm24k = pcmAudio
                )
            }.getOrNull()
        }
    }
}

