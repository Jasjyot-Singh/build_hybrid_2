package com.mitraai.patient.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.mitraai.patient.BuildConfig
import com.mitraai.patient.MainActivity
import com.mitraai.patient.ai.HybridAiRouter
import com.mitraai.patient.ai.VoiceAppAction
import com.mitraai.patient.data.local.OfflineSyncStore
import com.mitraai.patient.safety.MitraAlertNotifier
import com.mitraai.patient.safety.MitraAlertStateBus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

object MitraVoiceBus {
    private val _transcripts = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val transcripts = _transcripts.asSharedFlow()

    private val _reminderTicks = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val reminderTicks = _reminderTicks.asSharedFlow()

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning = _serviceRunning.asStateFlow()

    private val _pauseForTts = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
    val pauseForTts = _pauseForTts.asSharedFlow()

    private val _foregroundUiActive = MutableStateFlow(false)
    val foregroundUiActive = _foregroundUiActive.asStateFlow()

    private val _voicePipelineStatus = MutableStateFlow("Ready • Zero AudioFocus")
    val voicePipelineStatus = _voicePipelineStatus.asStateFlow()

    private val _lastWakeWordSpotted = MutableStateFlow<String?>(null)
    val lastWakeWordSpotted = _lastWakeWordSpotted.asStateFlow()

    private val _liveEmergencyWakeEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val liveEmergencyWakeEvents = _liveEmergencyWakeEvents.asSharedFlow()

    private val _liveAssistantTurns = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 8)
    val liveAssistantTurns = _liveAssistantTurns.asSharedFlow()

    @Volatile
    private var speakingActive: Boolean = false

    @Volatile
    private var suppressUntilMs: Long = 0L

    private val recentOutgoingNormalized = ArrayDeque<Set<String>>()

    fun recordOutgoingSpeech(text: String) {
        if (text.isBlank()) return
        val words = tokenizeWords(text)
        if (words.isNotEmpty()) {
            synchronized(recentOutgoingNormalized) {
                recentOutgoingNormalized.addLast(words)
                while (recentOutgoingNormalized.size > 6) recentOutgoingNormalized.removeFirst()
            }
        }
    }

    fun onTtsStart(text: String) {
        recordOutgoingSpeech(text)
        speakingActive = true
        val estMs = (text.length * 80L).coerceIn(2500L, 16000L)
        suppressUntilMs = System.currentTimeMillis() + estMs + 2200L
        _pauseForTts.tryEmit(true)
    }

    fun onTtsDone() {
        speakingActive = false
        suppressUntilMs = System.currentTimeMillis() + 2200L
        _pauseForTts.tryEmit(false)
    }

    fun resetSuppressionForTest() {
        speakingActive = false
        suppressUntilMs = 0L
        synchronized(recentOutgoingNormalized) { recentOutgoingNormalized.clear() }
    }

    fun isTtsSpeakingOrCoolingDown(): Boolean {
        return speakingActive || System.currentTimeMillis() < suppressUntilMs
    }

    fun isBlockedOrEcho(transcript: String): Boolean {
        val clean = transcript.trim()
        if (clean.isBlank()) return true
        if (isTtsSpeakingOrCoolingDown()) return true

        val low = clean.lowercase()
        val telltaleMitraPhrases = listOf(
            "i heard you say",
            "right now it is",
            "tell me if you want me",
            "calm friendly cadence",
            "gentle reminder",
            "say hogaya or it is done",
            "glad you are safe dadaji",
            "alarm stopped",
            "i am mitra right here",
            "everything is safe and calm",
            "opening medicine",
            "opening your"
        )
        if (telltaleMitraPhrases.any { low.contains(it) }) return true

        val heardWords = tokenizeWords(clean)
        if (heardWords.size >= 3) {
            synchronized(recentOutgoingNormalized) {
                for (sentWords in recentOutgoingNormalized) {
                    if (sentWords.size >= 3) {
                        val overlap = heardWords.count { it in sentWords }
                        val ratio = overlap.toDouble() / heardWords.size.toDouble()
                        if (ratio >= 0.48) return true
                    }
                }
            }
        }
        return false
    }

    private fun tokenizeWords(text: String): Set<String> {
        return text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
            .toSet()
    }

    fun emitTranscript(text: String) {
        if (!isBlockedOrEcho(text)) {
            _transcripts.tryEmit(text)
        }
    }

    fun emitReminderTick() {
        _reminderTicks.tryEmit(System.currentTimeMillis())
    }

    fun setRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    fun setForegroundUiActive(active: Boolean) {
        _foregroundUiActive.value = active
    }

    fun setPipelineStatus(status: String) {
        _voicePipelineStatus.value = status
    }

    fun emitWakeWord(tag: String) {
        _lastWakeWordSpotted.value = tag
        if (OnDeviceSpeechEngines.isEmergencyKeyword(tag)) {
            _liveEmergencyWakeEvents.tryEmit(tag)
        }
    }

    fun emitLiveAssistantTurn(userText: String, assistantText: String) {
        if (assistantText.isNotBlank()) recordOutgoingSpeech(assistantText)
        _liveAssistantTurns.tryEmit(userText to assistantText)
    }
}

/**
 * Always-on foreground microphone + autonomous AI service that stays alive even when
 * the app moves to background or is closed, answering queries by voice (own TTS + HybridAiRouter)
 * and launching Mitra AI to any requested page or external phone app.
 */
class MitraVoiceForegroundService : Service(), TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var speechRecognizer: SpeechRecognizer? = null
    private var restartJob: Job? = null
    private var reminderJob: Job? = null
    private var audioVadJob: Job? = null
    private var serviceTts: TextToSpeech? = null
    private var serviceTtsReady: Boolean = false
    private lateinit var store: OfflineSyncStore
    private val aiRouter = HybridAiRouter()
    private val bgConversationHistory = mutableListOf<String>()

    private var onDeviceEngines: OnDeviceSpeechEngines? = null
    private var geminiLiveClient: GeminiLiveVoiceClient? = null
    @Volatile
    private var liveAudioPlaying: Boolean = false
    @Volatile
    private var wakeWindowUntilMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        store = OfflineSyncStore(this)
        serviceTts = TextToSpeech(this, this)
        onDeviceEngines = OnDeviceSpeechEngines(this)
        createNotificationChannel()
        scope.launch {
            MitraVoiceBus.pauseForTts.collect { speaking ->
                if (speaking) {
                    restartJob?.cancel()
                    try { speechRecognizer?.cancel() } catch (_: Exception) {}
                } else if (audioVadJob?.isActive != true) {
                    scheduleRecognizerRestart(1200L)
                }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            serviceTts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            serviceTts?.language = Locale("hi", "IN")
            serviceTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { MitraVoiceBus.onTtsStart("") }
                override fun onDone(utteranceId: String?) { MitraVoiceBus.onTtsDone() }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { MitraVoiceBus.onTtsDone() }
                override fun onError(utteranceId: String?, errorCode: Int) { MitraVoiceBus.onTtsDone() }
            })
            serviceTtsReady = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_CONFIG -> {
                if (MitraVoiceBus.serviceRunning.value) {
                    refreshLiveStreamingConnection()
                    updatePipelineStatusLabel()
                }
                return START_STICKY
            }
        }

        startForeground(NOTIF_ID, buildNotification("Silero VAD + Sherpa KWS + Zero-Focus Mic Active"))
        MitraVoiceBus.setRunning(true)
        val effectiveKey = store.getGeminiApiKey(BuildConfig.GEMINI_API_KEY)
        val hasAudioPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm) {
            refreshLiveStreamingConnection()
            startZeroFocusAudioRecordLoop()
        } else {
            MitraVoiceBus.setPipelineStatus("SpeechRecognizer Fallback • Grant Mic Permission")
            startContinuousRecognition()
        }
        startScheduleReminderLoop()
        return START_STICKY
    }

    private fun refreshLiveStreamingConnection() {
        val wantLive = store.isGeminiLiveStreamingEnabled()
        val effectiveKey = store.getGeminiApiKey(BuildConfig.GEMINI_API_KEY)
        val validKey = effectiveKey.isNotBlank() && !effectiveKey.contains("ReplaceWithYour", ignoreCase = true)
        if (!wantLive || !validKey) {
            geminiLiveClient?.close()
            geminiLiveClient = null
            updatePipelineStatusLabel()
            return
        }
        if (geminiLiveClient?.isConnected == true) {
            updatePipelineStatusLabel()
            return
        }
        geminiLiveClient?.close()
        val bundle = store.loadBundle()
        val elderName = bundle?.patient?.preferredName ?: "Dadaji"
        val medsSummary = bundle?.prescriptions?.joinToString(", ") { "${it.medicineName} (${it.timingSlot})" }.orEmpty()
        val systemPrompt = "You are Mitra AI, a warm, calm, caring elder-care companion speaking with $elderName. " +
            "Always reply concisely in the exact language $elderName speaks (Hindi, English, Hinglish, or regional Indian language). " +
            "Today's medicines: ${medsSummary.ifBlank { "check Medicine tab" }}. Keep answers comforting and under 2 short sentences."

        geminiLiveClient = GeminiLiveVoiceClient(
            onSetupReady = { modelId ->
                Log.i(TAG, "Gemini Live connected: $modelId")
                updatePipelineStatusLabel(liveConnected = true)
            },
            onUserTranscript = { partialOrFull ->
                if (partialOrFull.isNotBlank()) {
                    wakeWindowUntilMs = System.currentTimeMillis() + WAKE_WINDOW_MS
                }
            },
            onAssistantReplyDone = { userText, assistantText ->
                scope.launch {
                    if (userText.isNotBlank()) {
                        bgConversationHistory.add("Dadaji: $userText")
                        val detectedLang = aiRouter.detectElderSpokenLanguage("Auto", userText, bgConversationHistory)
                        store.saveLastDetectedLanguage(detectedLang)
                    }
                    if (assistantText.isNotBlank()) {
                        bgConversationHistory.add("Mitra: $assistantText")
                    }
                    while (bgConversationHistory.size > 12) bgConversationHistory.removeAt(0)

                    MitraVoiceBus.emitLiveAssistantTurn(userText, assistantText)
                    if (userText.isNotBlank()) {
                        val actionCheck = aiRouter.parseVoiceAction(userText.lowercase())
                        if (actionCheck.first != VoiceAppAction.NONE) {
                            executeVoiceAction(actionCheck.first, actionCheck.second, actionCheck.third, userText, assistantText)
                        }
                    }
                }
            },
            onPlaybackStateChanged = { playing ->
                liveAudioPlaying = playing
            },
            onErrorOrClosed = { reason ->
                Log.w(TAG, "Gemini Live fallback to Silero+REST: $reason")
                liveAudioPlaying = false
                updatePipelineStatusLabel(liveConnected = false)
            }
        ).also { client ->
            client.connect(effectiveKey, systemPrompt)
        }
        updatePipelineStatusLabel(liveConnected = false)
    }

    private fun updatePipelineStatusLabel(liveConnected: Boolean = geminiLiveClient?.isSetupComplete == true) {
        val silero = if (onDeviceEngines?.sileroAvailable == true) "Silero VAD ✓" else "Adaptive RMS"
        val kws = if (onDeviceEngines?.kwsAvailable == true) "Sherpa KWS ✓" else "KWS Off"
        val gate = if (store.isWakeWordGateEnabled()) "Wake Gate ('Hey Mitra')" else "Hands-Free"
        val live = when {
            !store.isGeminiLiveStreamingEnabled() -> "REST Hybrid"
            liveConnected -> "Gemini Live WS ✓"
            else -> "Live Connecting / REST Fallback"
        }
        MitraVoiceBus.setPipelineStatus("$silero • $kws • $gate • $live • Zero Focus")
    }

    /**
     * Continuous non-interrupting AudioRecord loop (16 kHz mono PCM, UNPROCESSED/VOICE_RECOGNITION + AEC + NoiseSuppressor):
     * - Never requests AudioFocus, so YouTube / Spotify / in-app media playback stays undisturbed.
     * - Runs Sherpa-ONNX KeywordSpotter + Silero Neural VAD frame-by-frame (512 samples = 32 ms).
     * - Streams verified speech over Gemini Live BidiGenerateContent WebSocket when connected,
     *   or dispatches clean Silero speech segments to HybridAiRouter REST + zero-focus TTS.
     */
    private fun startZeroFocusAudioRecordLoop() {
        audioVadJob?.cancel()
        audioVadJob = scope.launch(Dispatchers.IO) {
            val sampleRate = OnDeviceSpeechEngines.SAMPLE_RATE
            val audioMgr = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val supportsUnprocessed = audioMgr?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            val preferredSource = if (supportsUnprocessed && AcousticEchoCanceler.isAvailable()) {
                MediaRecorder.AudioSource.UNPROCESSED
            } else {
                MediaRecorder.AudioSource.VOICE_RECOGNITION
            }
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            var recorder = runCatching {
                AudioRecord(
                    preferredSource,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull()
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder?.release() }
                recorder = runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                }.getOrNull()
            }

            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder?.release() }
                withContext(Dispatchers.Main) { startContinuousRecognition() }
                return@launch
            }

            val aec = runCatching {
                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()
            val ns = runCatching {
                if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true } else null
            }.getOrNull()

            withContext(Dispatchers.Main) { updatePipelineStatusLabel() }

            val frameSize = 512 // Exact 32ms window required by Silero VAD v5 @ 16kHz
            val frame = ShortArray(frameSize)
            val preRoll = ArrayDeque<ShortArray>(16) // ~500ms pre-roll before VAD trigger
            val rmsFallbackBuf = mutableListOf<ShortArray>()
            var rmsInSpeech = false
            var rmsSpeechStreak = 0
            var rmsSilenceStreak = 0
            var noiseFloor = 220.0
            var wasSileroSpeaking = false
            var liveHangoverFrames = 0
            var lastReconnectAttemptMs = 0L

            try {
                recorder.startRecording()
                while (isActive && MitraVoiceBus.serviceRunning.value) {
                    val read = recorder.read(frame, 0, frameSize)
                    if (read <= 0) {
                        delay(16L)
                        continue
                    }

                    val engines = onDeviceEngines
                    val floatFrame = OnDeviceSpeechEngines.pcm16ToFloatArray(frame, read)

                    // 1) Always run on-device Sherpa-ONNX KeywordSpotter in RAM (tiny CPU, zero network).
                    // Works even during Live playback (barge-in) or offline for emergency "Bachao" / "Help Me".
                    val spottedTag = runCatching { engines?.detectKeyword(floatFrame) }.getOrNull()
                    if (!spottedTag.isNullOrBlank()) {
                        MitraVoiceBus.emitWakeWord(spottedTag)
                        geminiLiveClient?.interruptPlayback()
                        wakeWindowUntilMs = System.currentTimeMillis() + WAKE_WINDOW_MS
                        if (OnDeviceSpeechEngines.isEmergencyKeyword(spottedTag)) {
                            withContext(Dispatchers.Main) {
                                handleEmergencyWakeWord(spottedTag)
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                updatePipelineStatusLabel()
                            }
                        }
                    }

                    // Suppress self-echo only while local Android TTS is speaking
                    if (MitraVoiceBus.isTtsSpeakingOrCoolingDown()) {
                        engines?.resetVad()
                        rmsInSpeech = false
                        rmsFallbackBuf.clear()
                        preRoll.clear()
                        wasSileroSpeaking = false
                        continue
                    }

                    // Maintain rolling 500ms pre-roll so wake words / first syllables are preserved
                    val copyFrame = frame.copyOf(read)
                    preRoll.addLast(copyFrame)
                    while (preRoll.size > 15) preRoll.removeFirst()

                    // Periodic auto-reconnect for Gemini Live if enabled and disconnected
                    val nowMs = System.currentTimeMillis()
                    if (store.isGeminiLiveStreamingEnabled() &&
                        geminiLiveClient?.isConnected != true &&
                        nowMs - lastReconnectAttemptMs > 15_000L
                    ) {
                        lastReconnectAttemptMs = nowMs
                        withContext(Dispatchers.Main) { refreshLiveStreamingConnection() }
                    }

                    val wakeGateEnabled = store.isWakeWordGateEnabled()
                    val gateOpen = !wakeGateEnabled || (nowMs < wakeWindowUntilMs)

                    // 2) Silero Neural VAD (preferred) or adaptive RMS fallback
                    if (engines != null && engines.sileroAvailable) {
                        val isSpeech = engines.processVadFrame(floatFrame)
                        val liveReady = store.isGeminiLiveStreamingEnabled() &&
                            geminiLiveClient?.isSetupComplete == true

                        if (liveReady && gateOpen) {
                            if (isSpeech) {
                                if (!wasSileroSpeaking) {
                                    // Flush pre-roll to Live socket at speech onset
                                    for (pr in preRoll) {
                                        geminiLiveClient?.sendPcm16k(pr)
                                    }
                                    preRoll.clear()
                                    if (liveAudioPlaying) geminiLiveClient?.interruptPlayback()
                                }
                                geminiLiveClient?.sendPcm16k(copyFrame)
                                liveHangoverFrames = 14
                            } else if (liveHangoverFrames > 0) {
                                geminiLiveClient?.sendPcm16k(copyFrame)
                                liveHangoverFrames--
                            }
                            wasSileroSpeaking = isSpeech
                            // Drain completed Silero segments so internal queue never grows stale
                            while (engines.pollCompletedSpeechSegment() != null) { /* streamed via Live */ }
                        } else {
                            wasSileroSpeaking = isSpeech
                            while (true) {
                                val segFloats = engines.pollCompletedSpeechSegment() ?: break
                                if (!gateOpen || segFloats.size < 4800) continue
                                val pcm16 = OnDeviceSpeechEngines.floatToPcm16Array(segFloats)
                                val wavBytes = encodePcmToWav(pcm16, sampleRate)
                                dispatchWavSegmentToHybridAi(wavBytes)
                            }
                        }
                    } else {
                        // Adaptive RMS VAD fallback when Silero asset could not load
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val s = frame[i].toDouble()
                            sumSq += s * s
                        }
                        val rms = sqrt(sumSq / read.coerceAtLeast(1))
                        val startThresh = (noiseFloor * 2.7).coerceIn(550.0, 2600.0)
                        val endThresh = startThresh * 0.72

                        if (!rmsInSpeech) {
                            noiseFloor = noiseFloor * 0.96 + rms.coerceAtMost(900.0) * 0.04
                            if (rms > startThresh) {
                                rmsSpeechStreak++
                                if (rmsSpeechStreak >= 5) {
                                    rmsInSpeech = true
                                    rmsSilenceStreak = 0
                                    rmsFallbackBuf.clear()
                                    preRoll.forEach { rmsFallbackBuf.add(it) }
                                    preRoll.clear()
                                }
                            } else {
                                rmsSpeechStreak = 0
                            }
                        } else {
                            rmsFallbackBuf.add(copyFrame)
                            if (rms < endThresh) rmsSilenceStreak++ else rmsSilenceStreak = 0
                            if (rmsSilenceStreak >= 26 || rmsFallbackBuf.size >= 312) {
                                val totalShorts = rmsFallbackBuf.sumOf { it.size }
                                val pcm = ShortArray(totalShorts)
                                var offset = 0
                                for (chunk in rmsFallbackBuf) {
                                    System.arraycopy(chunk, 0, pcm, offset, chunk.size)
                                    offset += chunk.size
                                }
                                rmsFallbackBuf.clear()
                                rmsInSpeech = false
                                rmsSpeechStreak = 0
                                rmsSilenceStreak = 0
                                if (gateOpen && totalShorts >= 4800) {
                                    dispatchWavSegmentToHybridAi(encodePcmToWav(pcm, sampleRate))
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                runCatching { aec?.release() }
                runCatching { ns?.release() }
            }
        }
    }

    private suspend fun dispatchWavSegmentToHybridAi(wavBytes: ByteArray) {
        val key = store.getGeminiApiKey(BuildConfig.GEMINI_API_KEY)
        val heard = aiRouter.transcribeAudioClipToText(key, wavBytes)
        if (!heard.isNullOrBlank() && !MitraVoiceBus.isBlockedOrEcho(heard)) {
            wakeWindowUntilMs = System.currentTimeMillis() + WAKE_WINDOW_MS
            withContext(Dispatchers.Main) {
                if (MitraVoiceBus.foregroundUiActive.value) {
                    MitraVoiceBus.emitTranscript(heard)
                } else {
                    handleBackgroundVoiceQuery(heard)
                }
            }
        }
    }

    private fun handleEmergencyWakeWord(tag: String) {
        val urgentMsg = if (tag == "BACHAO") {
            "दादाजी, मैं सुन रही हूँ! मदद अलर्ट खोल रही हूँ, आप शांत रहिए।"
        } else {
            "I heard Help Me! Opening emergency support right away, stay calm."
        }
        speakFromBackgroundService(urgentMsg, isUrgentSos = true)
        if (MitraVoiceBus.foregroundUiActive.value) {
            MitraAlertStateBus.requestOpenRoute("sos")
        } else {
            launchAppToRoute("sos", urgentMsg)
        }
    }

    private fun encodePcmToWav(pcm: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = pcm.size * 2
        val totalSize = 36 + dataSize
        val out = ByteArrayOutputStream(44 + dataSize)
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        }
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeIntLE(totalSize)
        out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
        writeIntLE(16)
        writeShortLE(1) // PCM
        writeShortLE(1) // Mono
        writeIntLE(sampleRate)
        writeIntLE(sampleRate * 2)
        writeShortLE(2)
        writeShortLE(16)
        out.write("data".toByteArray(Charsets.US_ASCII))
        writeIntLE(dataSize)
        for (s in pcm) {
            val v = s.toInt()
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }
        return out.toByteArray()
    }

    private fun startContinuousRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        val backoff = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 450L else 80L
                        scheduleRecognizerRestart(backoff)
                    }
                    override fun onResults(results: Bundle?) {
                        val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!heard.isNullOrBlank() && !MitraVoiceBus.isBlockedOrEcho(heard)) {
                            if (MitraVoiceBus.foregroundUiActive.value) {
                                MitraVoiceBus.emitTranscript(heard)
                            } else {
                                handleBackgroundVoiceQuery(heard)
                            }
                        }
                        scheduleRecognizerRestart(80L)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
            if (!MitraVoiceBus.isTtsSpeakingOrCoolingDown()) {
                launchRecognizerIntent()
            } else {
                scheduleRecognizerRestart(1200L)
            }
        } catch (_: Exception) {
        }
    }

    private fun handleBackgroundVoiceQuery(query: String) {
        scope.launch {
            val bundle = store.loadBundle()
            val cachedRoutines = store.loadRoutines().ifEmpty { bundle?.routineTasks ?: emptyList() }
            val runtimeKey = store.getGeminiApiKey(BuildConfig.GEMINI_API_KEY)
            val snap = MitraScreenBridge.captureLiveScreen()
            bgConversationHistory.add("Dadaji: $query")
            val detectedLang = aiRouter.detectElderSpokenLanguage("Auto", query, bgConversationHistory)
            store.saveLastDetectedLanguage(detectedLang)
            val result = aiRouter.answerVoiceQuery(
                query = query,
                currentRoom = bundle?.patient?.currentRoom ?: "Living Room",
                offlineBunkerMode = false,
                familyMembers = bundle?.familyMembers ?: emptyList(),
                memoryCards = bundle?.memoryCards ?: emptyList(),
                objects = bundle?.householdObjects ?: emptyList(),
                routines = cachedRoutines,
                prescriptions = bundle?.prescriptions ?: emptyList(),
                conversationHistory = bgConversationHistory.takeLast(8),
                runtimeGeminiKey = runtimeKey,
                patientId = bundle?.patient?.id ?: "pat_dadaji_01",
                currentAppScreen = "background",
                externalScreenContext = snap
            )
            bgConversationHistory.add("Mitra: ${result.responseText}")
            while (bgConversationHistory.size > 12) bgConversationHistory.removeAt(0)

            speakFromBackgroundService(result.responseText, isUrgentSos = result.intentAction == VoiceAppAction.TRIGGER_DISTRESS_CHECK)

            executeVoiceAction(
                action = result.intentAction,
                targetRoute = result.targetRoute,
                actionParam = result.actionParameter,
                query = query,
                replyText = result.responseText
            )
        }
    }

    private fun executeVoiceAction(
        action: VoiceAppAction,
        targetRoute: String,
        actionParam: String,
        query: String,
        replyText: String
    ) {
        val bundle = store.loadBundle()
        val cachedRoutines = store.loadRoutines().ifEmpty { bundle?.routineTasks ?: emptyList() }
        when (action) {
            VoiceAppAction.OPEN_PHONE_APP -> {
                MitraScreenBridge.launchExternalApp(this@MitraVoiceForegroundService, actionParam.ifBlank { query })
            }
            VoiceAppAction.CALL_PERSON -> {
                val who = actionParam.ifBlank { query }.lowercase()
                val matched = bundle?.caretakers?.firstOrNull { who.contains(it.fullName.substringBefore(" ").lowercase()) }
                val phone = matched?.phone ?: bundle?.patient?.emergencyPhone ?: "+919876543210"
                MitraScreenBridge.dialPhoneNumber(this@MitraVoiceForegroundService, phone)
            }
            VoiceAppAction.COMPLETE_ROUTINE -> {
                val target = cachedRoutines.firstOrNull { !it.completedToday }
                if (target != null) {
                    store.saveRoutines(cachedRoutines.map { if (it.id == target.id) it.copy(completedToday = true) else it })
                }
                MitraVoiceBus.emitTranscript(query)
            }
            VoiceAppAction.TAP_SCREEN_ELEMENT -> {
                val target = actionParam.trim()
                when (target) {
                    "scroll_down" -> MitraScreenBridge.scrollScreen(true)
                    "scroll_up" -> MitraScreenBridge.scrollScreen(false)
                    "phone_home" -> MitraScreenBridge.goPhoneHome()
                    else -> if (target.isNotBlank()) MitraScreenBridge.clickElementByVoice(target)
                }
            }
            VoiceAppAction.NAVIGATE,
            VoiceAppAction.SCAN_MEDICINE,
            VoiceAppAction.IDENTIFY_FACE_IN_VIEW,
            VoiceAppAction.TRIGGER_SAFE_RETURN,
            VoiceAppAction.TRIGGER_DISTRESS_CHECK,
            VoiceAppAction.ACCEPT_ALERT,
            VoiceAppAction.ADD_MEDICINE,
            VoiceAppAction.EDIT_MEDICINE_SLOT,
            VoiceAppAction.DELETE_MEDICINE,
            VoiceAppAction.ADD_KNOWN_PERSON -> {
                val resolvedRoute = targetRoute.ifBlank {
                    when (action) {
                        VoiceAppAction.SCAN_MEDICINE -> "medicine"
                        VoiceAppAction.IDENTIFY_FACE_IN_VIEW, VoiceAppAction.TRIGGER_SAFE_RETURN -> "face"
                        VoiceAppAction.TRIGGER_DISTRESS_CHECK -> "sos"
                        VoiceAppAction.ACCEPT_ALERT -> "caregiver_sos_alert"
                        else -> "home"
                    }
                }
                launchAppToRoute(resolvedRoute, replyText.ifBlank { "Opening $resolvedRoute" })
            }
            else -> {}
        }
    }

    private var urgentFocusRequest: AudioFocusRequest? = null

    private fun speakFromBackgroundService(text: String, isUrgentSos: Boolean = false) {
        if (text.isBlank()) return
        MitraVoiceBus.onTtsStart(text)
        if (serviceTtsReady) {
            val audioMgr = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (isUrgentSos && audioMgr != null) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                urgentFocusRequest = req
                audioMgr.requestAudioFocus(req)
            } else {
                urgentFocusRequest?.let { req ->
                    audioMgr?.abandonAudioFocusRequest(req)
                    urgentFocusRequest = null
                }
            }
            val locale = when {
                text.any { it in '\u0A00'..'\u0A7F' } -> Locale("pa", "IN")
                text.any { it in '\u0980'..'\u09FF' } -> Locale("bn", "IN")
                text.any { it in '\u0B80'..'\u0BFF' } -> Locale("ta", "IN")
                text.any { it in '\u0C00'..'\u0C7F' } -> Locale("te", "IN")
                text.any { it in '\u0A80'..'\u0AFF' } -> Locale("gu", "IN")
                text.any { it in '\u0900'..'\u097F' } ||
                    listOf("dadaji", "namaste", "dawai", "theek", "madad").any { text.contains(it, ignoreCase = true) } -> Locale("hi", "IN")
                else -> Locale("en", "IN")
            }
            serviceTts?.language = locale
            serviceTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mitra_bg_utterance")
        }
    }

    private fun launchAppToRoute(route: String, subtitle: String) {
        MitraAlertStateBus.requestOpenRoute(route)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(MitraAlertNotifier.EXTRA_TARGET_ROUTE, route)
        }
        val launched = runCatching { startActivity(openIntent) }.isSuccess
        // Also update / post clickable notification shortcut in case OEM Android 14+ restricts background startActivity
        runCatching {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return@runCatching
            val pi = PendingIntent.getActivity(
                this,
                2027,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notif = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Mitra AI → Open $route")
                .setContentText(subtitle.take(90))
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(pi)
                .setOngoing(true)
                .build()
            mgr.notify(NOTIF_ID, notif)
            if (!launched) pi.send()
        }
    }

    private fun launchRecognizerIntent() {
        val audioMgr = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (MitraVoiceBus.isTtsSpeakingOrCoolingDown() || audioMgr?.isMusicActive == true) {
            scheduleRecognizerRestart(1800L)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 30_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 60_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 30_000L)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
        }
    }

    private fun scheduleRecognizerRestart(delayMs: Long) {
        restartJob?.cancel()
        restartJob = scope.launch {
            delay(delayMs)
            if (MitraVoiceBus.serviceRunning.value) {
                launchRecognizerIntent()
            }
        }
    }

    private fun startScheduleReminderLoop() {
        reminderJob?.cancel()
        reminderJob = scope.launch {
            delay(8_000L)
            while (isActive && MitraVoiceBus.serviceRunning.value) {
                MitraVoiceBus.emitReminderTick()
                delay(45_000L)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (MitraVoiceBus.serviceRunning.value) {
            runCatching { start(applicationContext) }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        MitraVoiceBus.setRunning(false)
        MitraVoiceBus.setPipelineStatus("Stopped")
        audioVadJob?.cancel()
        restartJob?.cancel()
        reminderJob?.cancel()
        geminiLiveClient?.close()
        geminiLiveClient = null
        onDeviceEngines?.release()
        onDeviceEngines = null
        urgentFocusRequest?.let { req ->
            (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.abandonAudioFocusRequest(req)
            urgentFocusRequest = null
        }
        speechRecognizer?.destroy()
        speechRecognizer = null
        serviceTts?.stop()
        serviceTts?.shutdown()
        serviceTts = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val chan = NotificationChannel(
                CHANNEL_ID,
                "Mitra Always-On AI Listener",
                NotificationManager.IMPORTANCE_LOW
            )
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(chan)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Mitra AI Care Companion")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        private const val TAG = "MitraVoiceFgService"
        const val CHANNEL_ID = "mitra_voice_bg_channel"
        const val NOTIF_ID = 2026
        const val WAKE_WINDOW_MS = 22_000L
        const val ACTION_START = "com.mitraai.patient.ACTION_START_BG_VOICE"
        const val ACTION_STOP = "com.mitraai.patient.ACTION_STOP_BG_VOICE"
        const val ACTION_REFRESH_CONFIG = "com.mitraai.patient.ACTION_REFRESH_BG_VOICE_CFG"

        fun start(context: Context) {
            val intent = Intent(context, MitraVoiceForegroundService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun refreshConfig(context: Context) {
            val intent = Intent(context, MitraVoiceForegroundService::class.java).apply { action = ACTION_REFRESH_CONFIG }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MitraVoiceForegroundService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}

