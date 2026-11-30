package com.mitraai.patient.service

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig

/**
 * On-device speech pre-processing backed by Sherpa-ONNX + ONNX Runtime:
 * 1) Silero Neural VAD (silero_vad.onnx) to distinguish real human speech from TV/music/noise (<1 ms/frame).
 * 2) Sherpa-ONNX Zipformer KeywordSpotter (assets/sherpa-kws/) for ultra-low-power wake words
 *    (@HEY_MITRA, @MITRA, @HELP_ME, @BACHAO, @NAMASTE).
 */
class OnDeviceSpeechEngines(context: Context) {

    private var vad: Vad? = null
    private var keywordSpotter: KeywordSpotter? = null
    private var kwsStream: OnlineStream? = null

    val sileroAvailable: Boolean
        get() = vad != null

    val kwsAvailable: Boolean
        get() = keywordSpotter != null && kwsStream != null

    init {
        val assetManager = context.assets
        runCatching {
            val vadConfig = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = "silero_vad.onnx",
                    threshold = 0.50f,
                    minSilenceDuration = 0.55f,
                    minSpeechDuration = 0.25f,
                    windowSize = 512,
                    maxSpeechDuration = 10.0f
                ),
                sampleRate = SAMPLE_RATE,
                numThreads = 1,
                provider = "cpu",
                debug = false
            )
            vad = Vad(assetManager, vadConfig)
        }.onFailure { err ->
            Log.w(TAG, "Silero VAD init failed, will fall back to adaptive RMS VAD: ${err.message}")
            vad = null
        }

        runCatching {
            val kwsConfig = KeywordSpotterConfig(
                featConfig = FeatureConfig(
                    sampleRate = SAMPLE_RATE,
                    featureDim = 80,
                    dither = 0.0f
                ),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "sherpa-kws/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                        decoder = "sherpa-kws/decoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                        joiner = "sherpa-kws/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx"
                    ),
                    tokens = "sherpa-kws/tokens.txt",
                    numThreads = 1,
                    debug = false,
                    provider = "cpu",
                    modelType = "zipformer2"
                ),
                maxActivePaths = 4,
                keywordsFile = "sherpa-kws/keywords.txt",
                keywordsScore = 1.5f,
                keywordsThreshold = 0.25f,
                numTrailingBlanks = 2
            )
            val spotter = KeywordSpotter(assetManager, kwsConfig)
            keywordSpotter = spotter
            kwsStream = spotter.createStream("")
        }.onFailure { err ->
            Log.w(TAG, "Sherpa-ONNX KWS init failed: ${err.message}")
            keywordSpotter = null
            kwsStream = null
        }
    }

    /**
     * Feeds a 16 kHz normalized [-1f, 1f] chunk into Silero VAD and returns true while speech is active.
     */
    fun processVadFrame(floatSamples: FloatArray): Boolean {
        val engine = vad ?: return false
        engine.acceptWaveform(floatSamples)
        return engine.isSpeechDetected()
    }

    /**
     * Pops the next completed Silero VAD speech segment (16 kHz normalized floats), or null if none ready.
     */
    fun pollCompletedSpeechSegment(): FloatArray? {
        val engine = vad ?: return null
        if (engine.empty()) return null
        val segment = engine.front()
        engine.pop()
        return segment.samples
    }

    /**
     * Flushes and resets pending Silero VAD state (e.g., while Mitra TTS is speaking to prevent self-echo).
     */
    fun resetVad() {
        runCatching { vad?.clear() }
        runCatching { vad?.reset() }
    }

    /**
     * Feeds a 16 kHz normalized [-1f, 1f] chunk to Sherpa-ONNX KWS and returns normalized tag
     * (e.g., "HEY_MITRA", "MITRA", "HELP_ME", "BACHAO", "NAMASTE") if spotted.
     */
    fun detectKeyword(floatSamples: FloatArray): String? {
        val spotter = keywordSpotter ?: return null
        val stream = kwsStream ?: return null
        stream.acceptWaveform(floatSamples, SAMPLE_RATE)
        while (spotter.isReady(stream)) {
            spotter.decode(stream)
        }
        val raw = spotter.getResult(stream).keyword.trim()
        if (raw.isBlank()) return null
        spotter.reset(stream)
        return normalizeKeywordTag(raw)
    }

    fun resetKeywordStream() {
        val spotter = keywordSpotter ?: return
        val stream = kwsStream ?: return
        runCatching { spotter.reset(stream) }
    }

    fun release() {
        runCatching { vad?.release() }
        vad = null
        runCatching { kwsStream?.release() }
        kwsStream = null
        runCatching { keywordSpotter?.release() }
        keywordSpotter = null
    }

    companion object {
        private const val TAG = "OnDeviceSpeechEngines"
        const val SAMPLE_RATE = 16000

        fun pcm16ToFloatArray(pcm: ShortArray, length: Int = pcm.size): FloatArray {
            val n = length.coerceAtMost(pcm.size)
            val out = FloatArray(n)
            for (i in 0 until n) {
                out[i] = pcm[i] / 32768.0f
            }
            return out
        }

        fun floatToPcm16Array(samples: FloatArray): ShortArray {
            val out = ShortArray(samples.size)
            for (i in samples.indices) {
                val clamped = (samples[i] * 32767.0f).coerceIn(-32768.0f, 32767.0f)
                out[i] = clamped.toInt().toShort()
            }
            return out
        }

        fun normalizeKeywordTag(rawKeyword: String): String {
            val clean = rawKeyword.trim().uppercase()
            return when {
                clean.contains("BACHAO") || clean.contains("BA CH A O") -> "BACHAO"
                clean.contains("HELP") -> "HELP_ME"
                clean.contains("HEY_MITRA") || clean.contains("HEY MITRA") || clean.contains("HE Y") -> "HEY_MITRA"
                clean.contains("NAMASTE") || clean.contains("NA MA S TE") -> "NAMASTE"
                clean.contains("MITRA") -> "MITRA"
                else -> clean.removePrefix("@").trim()
            }
        }

        fun isEmergencyKeyword(tag: String): Boolean {
            val norm = tag.uppercase()
            return norm == "BACHAO" || norm == "HELP_ME"
        }
    }
}

