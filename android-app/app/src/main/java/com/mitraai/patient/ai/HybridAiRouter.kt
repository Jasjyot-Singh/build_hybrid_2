package com.mitraai.patient.ai

import android.graphics.Bitmap
import android.util.Base64
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.InferenceSource
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.content
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.mitraai.patient.BuildConfig
import com.mitraai.patient.data.model.*
import com.mitraai.patient.data.remote.MitraApiService
import com.mitraai.patient.service.MitraScreenBridge
import com.mitraai.patient.service.ScreenSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class MitraRouteTier {
    ONLY_ON_DEVICE,
    PREFER_ON_DEVICE,
    ONLY_IN_CLOUD
}

enum class VocalEmotionState(val label: String, val speechRate: Float, val pitch: Float) {
    CALM("Calm Friendly Cadence", 1.0f, 1.0f),
    FATIGUED("Gentle Whisper (15% Slower)", 0.85f, 0.90f),
    AGITATED("Soothing Maternal Tone (15% Slower)", 0.85f, 0.90f)
}

enum class VoiceAppAction {
    NONE,
    COMPLETE_ROUTINE,
    NAVIGATE,
    GO_BACK,
    SCAN_MEDICINE,
    EDIT_MEDICINE_SLOT,
    DELETE_MEDICINE,
    ADD_MEDICINE,
    TOGGLE_MED_TAKEN,
    ADD_KNOWN_PERSON,
    TRIGGER_SAFE_RETURN,
    TRIGGER_DISTRESS_CHECK,
    IDENTIFY_FACE_IN_VIEW,
    READ_SCREEN,
    TAP_SCREEN_ELEMENT,
    OPEN_PHONE_APP,
    CALL_PERSON,
    ACCEPT_ALERT
}

data class AiExecutionResult(
    val responseText: String,
    val engineLabel: String,
    val isOnDevice: Boolean,
    val latencyMs: Long,
    val piiUploaded: Boolean,
    val vocalEmotion: VocalEmotionState = VocalEmotionState.CALM,
    val intentAction: VoiceAppAction = VoiceAppAction.NONE,
    val targetRoute: String = "",
    val scheduleMutationSlot: String = "",
    val actionParameter: String = ""
)

@OptIn(PublicPreviewAPI::class)
class HybridAiRouter {

    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .build()

    private fun buildModel(tier: MitraRouteTier): GenerativeModel? {
        return try {
            val mode = when (tier) {
                MitraRouteTier.ONLY_ON_DEVICE -> InferenceMode.ONLY_ON_DEVICE
                MitraRouteTier.PREFER_ON_DEVICE -> InferenceMode.PREFER_ON_DEVICE
                MitraRouteTier.ONLY_IN_CLOUD -> InferenceMode.ONLY_IN_CLOUD
            }
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = "gemini-3.1-flash-lite-preview",
                onDeviceConfig = OnDeviceConfig(
                    mode = mode,
                    temperature = 0.5f,
                    maxOutputTokens = 320
                )
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeBitmapJpegBase64(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun callDirectGeminiRestWithExtraImages(
        apiKey: String,
        prompt: String,
        liveBitmap: Bitmap,
        referencePhotosBase64: List<Pair<String, String>>,
        expectJson: Boolean = true
    ): String? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || apiKey.contains("ReplaceWithYour", ignoreCase = true)) return@withContext null
        try {
            val parts = mutableListOf<Map<String, Any>>(mapOf("text" to prompt))
            parts.add(mapOf("text" to "IMAGE 1 (LIVE CAMERA FEED):"))
            parts.add(mapOf("inline_data" to mapOf("mime_type" to "image/jpeg", "data" to encodeBitmapJpegBase64(liveBitmap))))
            referencePhotosBase64.take(6).forEachIndexed { idx, (label, b64) ->
                parts.add(mapOf("text" to "REFERENCE PHOTO ${idx + 2} (Saved Person: $label):"))
                parts.add(mapOf("inline_data" to mapOf("mime_type" to "image/jpeg", "data" to b64)))
            }
            val genCfg = mutableMapOf<String, Any>("temperature" to 0.2)
            if (expectJson) genCfg["responseMimeType"] = "application/json"
            val payload = mapOf("contents" to listOf(mapOf("role" to "user", "parts" to parts)), "generationConfig" to genCfg)
            val bodyJson = gson.toJson(payload)
            for (modelId in listOf("gemini-3.1-flash-lite-preview", "gemini-3-flash-preview")) {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey")
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build()
                val text = httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else resp.body?.string()?.let { body ->
                        JsonParser.parseString(body).asJsonObject
                            .getAsJsonArray("candidates")?.get(0)?.asJsonObject
                            ?.getAsJsonObject("content")?.getAsJsonArray("parts")?.get(0)?.asJsonObject
                            ?.get("text")?.asString?.trim()
                    }
                }
                if (!text.isNullOrBlank()) return@withContext text
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun transcribeAudioClipToText(
        apiKey: String,
        wavBytes: ByteArray
    ): String? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || apiKey.contains("ReplaceWithYour", ignoreCase = true) || wavBytes.size <= 44) {
            return@withContext null
        }
        try {
            val audioB64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
            val prompt = "Listen carefully to the human voice in this audio clip. Return ONLY the exact spoken transcript in its original language/script (Devanagari Hindi if Hindi/Hinglish, English if English, or any other language spoken). If there is only silence, background music, TV audio, or noise without clear direct speech, return exactly EMPTY."
            val parts = listOf(
                mapOf("text" to prompt),
                mapOf("inline_data" to mapOf("mime_type" to "audio/wav", "data" to audioB64))
            )
            val payload = mapOf(
                "contents" to listOf(mapOf("role" to "user", "parts" to parts)),
                "generationConfig" to mapOf("temperature" to 0.1, "maxOutputTokens" to 120)
            )
            val bodyJson = gson.toJson(payload)
            for (modelId in listOf("gemini-3.1-flash-lite-preview", "gemini-3-flash-preview")) {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey")
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build()
                val text = httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else resp.body?.string()?.let { body ->
                        JsonParser.parseString(body).asJsonObject
                            .getAsJsonArray("candidates")?.get(0)?.asJsonObject
                            ?.getAsJsonObject("content")?.getAsJsonArray("parts")?.get(0)?.asJsonObject
                            ?.get("text")?.asString?.trim()
                    }
                }
                if (!text.isNullOrBlank()) {
                    return@withContext if (text.equals("EMPTY", ignoreCase = true)) null else text
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun callDirectGeminiRest(
        apiKey: String,
        prompt: String,
        bitmap: Bitmap? = null,
        expectJson: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || apiKey.contains("ReplaceWithYour", ignoreCase = true)) return@withContext null
        try {
            val parts = mutableListOf<Map<String, Any>>(mapOf("text" to prompt))
            if (bitmap != null) {
                parts.add(
                    mapOf(
                        "inline_data" to mapOf(
                            "mime_type" to "image/jpeg",
                            "data" to encodeBitmapJpegBase64(bitmap)
                        )
                    )
                )
            }
            val genCfg = mutableMapOf<String, Any>("temperature" to 0.4)
            if (expectJson) {
                genCfg["responseMimeType"] = "application/json"
            }
            val payload = mapOf(
                "contents" to listOf(mapOf("role" to "user", "parts" to parts)),
                "generationConfig" to genCfg
            )
            val bodyJson = gson.toJson(payload)
            for (modelId in listOf("gemini-3.1-flash-lite-preview", "gemini-3-flash-preview")) {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey")
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build()
                val text = httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else {
                        val body = resp.body?.string()
                        if (body == null) null
                        else {
                            val json = JsonParser.parseString(body).asJsonObject
                            json.getAsJsonArray("candidates")
                                ?.get(0)?.asJsonObject
                                ?.getAsJsonObject("content")
                                ?.getAsJsonArray("parts")
                                ?.get(0)?.asJsonObject
                                ?.get("text")?.asString?.trim()
                        }
                    }
                }
                if (!text.isNullOrBlank()) return@withContext text
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun runHybridPrompt(
        tier: MitraRouteTier,
        prompt: String,
        bitmap: Bitmap? = null,
        offlineBunkerMode: Boolean = false,
        runtimeGeminiKey: String = "",
        expectJson: Boolean = false,
        groundedFallback: () -> String
    ): AiExecutionResult {
        val start = System.currentTimeMillis()
        val effectiveTier = if (offlineBunkerMode && tier == MitraRouteTier.PREFER_ON_DEVICE) {
            MitraRouteTier.ONLY_ON_DEVICE
        } else {
            tier
        }

        if (offlineBunkerMode && effectiveTier == MitraRouteTier.ONLY_IN_CLOUD) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(15L)
            return AiExecutionResult(
                responseText = groundedFallback(),
                engineLabel = "OFFLINE_QUEUE_GUARDRAIL",
                isOnDevice = true,
                latencyMs = latency,
                piiUploaded = false
            )
        }

        val effectiveKey = runtimeGeminiKey.ifBlank { BuildConfig.GEMINI_API_KEY }

        // 1. Firebase AI Logic On-Device Gemini Nano 4 Check (Zero latency fail if unavailable)
        val onDeviceModel = if (effectiveTier != MitraRouteTier.ONLY_IN_CLOUD) {
            buildModel(MitraRouteTier.ONLY_ON_DEVICE)
        } else null
        if (onDeviceModel != null) {
            try {
                val inputContent = content {
                    if (bitmap != null) image(bitmap)
                    text(prompt)
                }
                val response = onDeviceModel.generateContent(inputContent)
                val text = response.text?.trim()
                if (!text.isNullOrEmpty()) {
                    val latency = (System.currentTimeMillis() - start).coerceAtLeast(12L)
                    return AiExecutionResult(
                        responseText = text,
                        engineLabel = "GEMINI_NANO_4_ON_DEVICE",
                        isOnDevice = true,
                        latencyMs = latency,
                        piiUploaded = false
                    )
                }
            } catch (_: Exception) {
            }
        }

        // 2. Direct Gemini 3.1 Flash Lite / Gemini 3 Flash REST API with Strict JSON Mode
        if (!offlineBunkerMode && effectiveTier != MitraRouteTier.ONLY_ON_DEVICE && effectiveKey.isNotBlank()) {
            val geminiText = callDirectGeminiRest(effectiveKey, prompt, bitmap, expectJson)
            if (!geminiText.isNullOrBlank()) {
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(30L)
                return AiExecutionResult(
                    responseText = geminiText,
                    engineLabel = "GEMINI_3_1_FLASH_LITE_LIVE",
                    isOnDevice = false,
                    latencyMs = latency,
                    piiUploaded = true
                )
            }
        }

        // 3. Firebase AI Logic Cloud Fallback (when no local key present)
        val cloudModel = if (!offlineBunkerMode && effectiveTier != MitraRouteTier.ONLY_ON_DEVICE) {
            buildModel(effectiveTier)
        } else null
        if (cloudModel != null) {
            try {
                val inputContent = content {
                    if (bitmap != null) image(bitmap)
                    text(prompt)
                }
                val response = cloudModel.generateContent(inputContent)
                val text = response.text?.trim()
                if (!text.isNullOrEmpty()) {
                    val isLocal = response.inferenceSource == InferenceSource.ON_DEVICE
                    val latency = (System.currentTimeMillis() - start).coerceAtLeast(12L)
                    return AiExecutionResult(
                        responseText = text,
                        engineLabel = if (isLocal) "GEMINI_NANO_4_ON_DEVICE" else "FIREBASE_AI_LOGIC_CLOUD",
                        isOnDevice = isLocal,
                        latencyMs = latency,
                        piiUploaded = !isLocal
                    )
                }
            } catch (_: Exception) {
            }
        }

        // 3. Deterministic Bilingual (Hindi + English) Grounded Guardrail
        val latency = (System.currentTimeMillis() - start).coerceAtLeast(24L)
        return AiExecutionResult(
            responseText = groundedFallback(),
            engineLabel = if (effectiveTier == MitraRouteTier.ONLY_ON_DEVICE || offlineBunkerMode) {
                "LOCAL_NANO_GUARDRAIL_ENGINE"
            } else {
                "HYBRID_BILINGUAL_REASONER"
            },
            isOnDevice = true,
            latencyMs = latency,
            piiUploaded = false
        )
    }

    suspend fun answerVoiceQuery(
        query: String,
        currentRoom: String,
        offlineBunkerMode: Boolean,
        familyMembers: List<FamilyMember>,
        memoryCards: List<MemoryCard>,
        objects: List<HouseholdObject>,
        routines: List<RoutineTask>,
        prescriptions: List<Prescription>,
        conversationHistory: List<String> = emptyList(),
        runtimeGeminiKey: String = "",
        backendApi: MitraApiService? = null,
        patientId: String = "pat_dadaji_01",
        currentAppScreen: String = "home",
        externalScreenContext: ScreenSnapshot? = null,
        activeCaretakerGuidance: String = ""
    ): AiExecutionResult {
        val lower = query.lowercase()
        val detectedEmotion = detectVocalEmotion(lower)
        val fallbackAction = parseVoiceAction(lower)

        val isDistress = detectedEmotion != VocalEmotionState.CALM
        val isOrientation = lower.contains("where am i") || lower.contains("kahan hoon") ||
            lower.contains("कहाँ हूँ") || lower.contains("कहां हूं")

        val tier = if (isDistress || isOrientation) {
            MitraRouteTier.ONLY_ON_DEVICE
        } else {
            MitraRouteTier.PREFER_ON_DEVICE
        }

        val effectiveKey = runtimeGeminiKey.ifBlank { BuildConfig.GEMINI_API_KEY }
        val detectedQueryLang = detectElderSpokenLanguage("Auto", query, emptyList())
        val agenticPrompt = buildString {
            appendLine("You are Mitra, a warm, empathetic, multilingual elder-care companion and whole-phone voice agent for Dadaji (Rameshwar Sharma).")
            appendLine("CONVERSATIONAL & SEAMLESS MULTILINGUAL EXCELLENCE:")
            appendLine("- Answer EVERY general or personal question warmly, directly, and naturally like a caring grandchild in 1-3 short, crystal-clear sentences.")
            appendLine("- STRICT LANGUAGE MATCH RULE: Dadaji's current utterance is in $detectedQueryLang (or match the exact language/script of User utterance below). If he spoke Hindi or Hinglish, reply ONLY in natural Devanagari Hindi (हिन्दी). If he spoke English, reply ONLY in English. If he spoke any other language (Punjabi, Marathi, Bengali, Tamil, Telugu, Gujarati, etc.), reply ONLY in that exact language. Zero manual switching needed.")
            appendLine("- NEVER parrot back 'I heard you say...' or repeat generic boilerplate. Directly answer the question or confirm the screen/app action cleanly.")
            if (activeCaretakerGuidance.isNotBlank()) {
                appendLine("CRITICAL CARETAKER LIVE DIRECTIVE (OBEY THIS WITH HIGHEST PRIORITY): $activeCaretakerGuidance")
            }
            appendLine("APP & PHONE CONTROL TOOLS:")
            appendLine("- In-app targetRoute values: home, face, medicine, elder_profile, sos, caregiver_dashboard, caregiver_geofence, caregiver_faces, caregiver_meds, caregiver_daily_schedule, caregiver_daily_summary, caregiver_profile, caregiver_sos_alert, caregiver_ai_chat, hardware_connect, login.")
            appendLine("- Phone & screen actions:")
            appendLine("  * NONE: general conversation / Q&A using live context or world knowledge.")
            appendLine("  * NAVIGATE / GO_BACK: navigate inside Mitra AI.")
            appendLine("  * COMPLETE_ROUTINE: 'hogaya' / 'it is done' / 'हो गया' / 'कर लिया'.")
            appendLine("  * SCAN_MEDICINE / EDIT_MEDICINE_SLOT / DELETE_MEDICINE (put medicine name in actionParameter) / ADD_MEDICINE (put 'Name Dosage Slot' in actionParameter) / TOGGLE_MED_TAKEN.")
            appendLine("  * IDENTIFY_FACE_IN_VIEW / ADD_KNOWN_PERSON (put 'Name|Relationship|City' in actionParameter).")
            appendLine("  * CALL_PERSON: set actionParameter to person name/role (e.g. 'Priya', 'Sunita', 'Dr. Mehta').")
            appendLine("  * OPEN_PHONE_APP: open an external phone app (set actionParameter e.g. 'whatsapp', 'youtube', 'settings', 'clock', 'maps').")
            appendLine("  * READ_SCREEN: summarize the visible External Phone Screen content below.")
            appendLine("  * TAP_SCREEN_ELEMENT: tap a button on screen or scroll (set actionParameter to button label, or 'scroll_down'/'scroll_up'/'phone_home').")
            appendLine("  * TRIGGER_SAFE_RETURN (MUST set targetRoute='face' so camera checks road/height danger first!) / TRIGGER_DISTRESS_CHECK / ACCEPT_ALERT.")
            appendLine("Current Mitra screen: $currentAppScreen | Room: $currentRoom | Time: ${SimpleDateFormat("h:mm a, EEEE", Locale.getDefault()).format(Date())}")
            if (externalScreenContext != null) {
                appendLine("External Phone Screen (${externalScreenContext.appLabel}): text=[${externalScreenContext.visibleTexts.joinToString(" | ")}] | buttons=[${externalScreenContext.clickableLabels.joinToString(", ")}]")
            }
            appendLine("Recent dialogue: ${conversationHistory.takeLast(5).joinToString(" | ")}")
            appendLine("Family: ${familyMembers.joinToString("; ") { "${it.name} (${it.relationship}, ${it.city}): ${it.whisperSummary}" }}")
            appendLine("Routines: ${routines.joinToString("; ") { "${it.scheduledTime} ${it.title} (done=${it.completedToday})" }}")
            appendLine("Prescriptions: ${prescriptions.joinToString("; ") { "${it.medicineName} ${it.dosage} [${it.timingSlot}] taken=${it.takenToday}" }}")
            appendLine("Objects: ${objects.joinToString("; ") { "${it.objectName}: ${it.lastKnownLocation}" }}")
            appendLine("User utterance: \"$query\"")
            appendLine("Respond STRICT JSON ONLY: {\"spokenReply\":\"...\",\"intentAction\":\"...\",\"targetRoute\":\"...\",\"scheduleSlot\":\"MORNING|NIGHT|\",\"actionParameter\":\"...\"}")
        }

        val res = runHybridPrompt(
            tier = tier,
            prompt = agenticPrompt,
            offlineBunkerMode = offlineBunkerMode,
            runtimeGeminiKey = effectiveKey,
            expectJson = true
        ) {
            buildGroundedVoiceReply(query, currentRoom, familyMembers, memoryCards, objects, routines, prescriptions, externalScreenContext)
        }

        // Parse JSON if returned by Gemini / Firebase AI Logic
        val raw = res.responseText.trim()
        if (raw.startsWith("{") || raw.contains("\"spokenReply\"")) {
            try {
                val cleaned = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                val jsonChunk = Regex("\\{[\\s\\S]*\\}").find(cleaned)?.value ?: cleaned
                val obj = JsonParser.parseString(jsonChunk).asJsonObject
                val reply = obj.get("spokenReply")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: raw
                val actStr = obj.get("intentAction")?.takeIf { !it.isJsonNull }?.asString?.uppercase() ?: "NONE"
                val routeStr = obj.get("targetRoute")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                val slotStr = obj.get("scheduleSlot")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                val paramStr = obj.get("actionParameter")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""

                val aiAction = runCatching { VoiceAppAction.valueOf(actStr) }.getOrDefault(fallbackAction.first)
                val finalAction = if (aiAction == VoiceAppAction.NONE && fallbackAction.first != VoiceAppAction.NONE) fallbackAction.first else aiAction
                val finalRoute = routeStr.ifBlank { fallbackAction.second }
                val finalSlot = slotStr.ifBlank { fallbackAction.third }
                val finalParam = paramStr.ifBlank { if (finalAction != VoiceAppAction.EDIT_MEDICINE_SLOT) fallbackAction.third else "" }

                return res.copy(
                    responseText = reply,
                    vocalEmotion = detectedEmotion,
                    intentAction = finalAction,
                    targetRoute = finalRoute,
                    scheduleMutationSlot = finalSlot,
                    actionParameter = finalParam
                )
            } catch (_: Exception) {
            }
        }

        // If on-device fallback ran, also try Spring Boot relay if non-emulator URL configured
        if (!offlineBunkerMode && backendApi != null && res.engineLabel.contains("GUARDRAIL") && tier != MitraRouteTier.ONLY_ON_DEVICE) {
            try {
                val relay = backendApi.aiChat(patientId, AiChatRequest(query, conversationHistory.takeLast(6), apiKeyOverride = effectiveKey.takeIf { it.isNotBlank() }))
                val mappedAct = runCatching { VoiceAppAction.valueOf(relay.intentAction) }.getOrDefault(fallbackAction.first)
                return AiExecutionResult(
                    responseText = relay.spokenReply,
                    engineLabel = relay.engineUsed,
                    isOnDevice = false,
                    latencyMs = 90L,
                    piiUploaded = true,
                    vocalEmotion = detectedEmotion,
                    intentAction = mappedAct,
                    targetRoute = relay.targetRoute.ifBlank { fallbackAction.second },
                    scheduleMutationSlot = fallbackAction.third
                )
            } catch (_: Exception) {
            }
        }

        return res.copy(
            vocalEmotion = detectedEmotion,
            intentAction = fallbackAction.first,
            targetRoute = fallbackAction.second,
            scheduleMutationSlot = if (fallbackAction.first == VoiceAppAction.EDIT_MEDICINE_SLOT) fallbackAction.third else "",
            actionParameter = if (fallbackAction.first != VoiceAppAction.EDIT_MEDICINE_SLOT) fallbackAction.third else ""
        )
    }

    suspend fun processCaretakerDirective(
        directive: String,
        elderName: String,
        prescriptions: List<Prescription>,
        routines: List<RoutineTask>,
        activeAlertReason: String,
        offlineBunkerMode: Boolean,
        runtimeGeminiKey: String
    ): Pair<String, String> {
        val effectiveKey = runtimeGeminiKey.ifBlank { BuildConfig.GEMINI_API_KEY }
        val rxList = prescriptions.joinToString(", ") { "${it.medicineName} ${it.dosage} [${it.timingSlot}]" }
        val prompt = """
            You are Mitra AI coordinating privately with the Caretaker on behalf of $elderName (Dadaji).
            Active alert context: ${activeAlertReason.ifBlank { "Routine monitoring" }}
            Prescriptions: $rxList
            Caretaker instruction: "$directive"
            Generate STRICT JSON ONLY:
            {"relayToElder":"warm 1-2 sentence comforting Hindi/English message to speak aloud to $elderName right now following the caretaker's exact wishes","confirmToCaretaker":"concise confirmation to caretaker of what you relayed/updated"}
        """.trimIndent()
        val res = runHybridPrompt(
            tier = MitraRouteTier.PREFER_ON_DEVICE,
            prompt = prompt,
            offlineBunkerMode = offlineBunkerMode,
            runtimeGeminiKey = effectiveKey,
            expectJson = true
        ) {
            """{"relayToElder":"Dadaji, your caretaker sent a message for you: $directive","confirmToCaretaker":"Understood. I immediately comforted Dadaji and relayed: '$directive'."}"""
        }
        return try {
            val cleaned = res.responseText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val jsonChunk = Regex("\\{[\\s\\S]*\\}").find(cleaned)?.value ?: cleaned
            val obj = JsonParser.parseString(jsonChunk).asJsonObject
            val relay = obj.get("relayToElder")?.asString ?: "Dadaji, help is on the way: $directive"
            val confirm = obj.get("confirmToCaretaker")?.asString ?: "Relayed directly to Dadaji."
            relay to confirm
        } catch (_: Exception) {
            "Dadaji, your caretaker says: $directive" to "Relayed your instruction directly to Dadaji."
        }
    }

    fun detectElderSpokenLanguage(
        selectedLanguage: String,
        lastUserQuery: String,
        conversationHistory: List<String>
    ): String {
        if (selectedLanguage.contains("English Only", ignoreCase = true) ||
            selectedLanguage.equals("English (en-IN)", ignoreCase = true)
        ) {
            return "English"
        }
        if (selectedLanguage.contains("हिन्दी", ignoreCase = true) ||
            selectedLanguage.contains("hi-IN", ignoreCase = true)
        ) {
            return "Hindi"
        }
        val elderUtterances = (listOf(lastUserQuery) + conversationHistory.filter { it.startsWith("Dadaji:", ignoreCase = true) }.takeLast(4))
            .joinToString(" ")
        if (elderUtterances.any { it in '\u0900'..'\u097F' }) return "Hindi"
        if (elderUtterances.any { it in '\u0A00'..'\u0A7F' }) return "Punjabi"
        if (elderUtterances.any { it in '\u0980'..'\u09FF' }) return "Bengali"
        if (elderUtterances.any { it in '\u0B80'..'\u0BFF' }) return "Tamil"
        if (elderUtterances.any { it in '\u0C00'..'\u0C7F' }) return "Telugu"
        if (elderUtterances.any { it in '\u0A80'..'\u0AFF' }) return "Gujarati"
        if (elderUtterances.any { it in '\u0C80'..'\u0CFF' }) return "Kannada"
        if (elderUtterances.any { it in '\u0D00'..'\u0D7F' }) return "Malayalam"

        val low = elderUtterances.lowercase()
        val langRequests = listOf(
            "marathi" to "Marathi",
            "punjabi" to "Punjabi",
            "bengali" to "Bengali",
            "tamil" to "Tamil",
            "telugu" to "Telugu",
            "gujarati" to "Gujarati",
            "kannada" to "Kannada",
            "malayalam" to "Malayalam"
        )
        langRequests.firstOrNull { low.contains(it.first) }?.let { return it.second }

        val hindiMarkers = listOf(
            "kahan", "kaha", "dawai", "dava", "mujhe", "mera", "meri", "kaun", "kon", "kaise", "kyu",
            "kyun", "kab", "hai", "hain", "hoon", "karo", "batao", "chahiye", "ghar", "rasta",
            "namaste", "madad", "bachao", "dard", "theek", "thik", "nahi", "haan", "hogaya", "ho gaya",
            "samajh", "ghabrahat", "khana", "paani", "chashma", "hindi"
        )
        if (hindiMarkers.any { Regex("\\b$it\\b", RegexOption.IGNORE_CASE).containsMatchIn(low) }) {
            return "Hindi"
        }
        return "English"
    }

    private fun needsTranslationToTarget(text: String, targetLanguage: String): Boolean {
        if (text.isBlank() || targetLanguage.equals("English", ignoreCase = true)) return false
        return when (targetLanguage) {
            "Hindi", "Marathi" -> text.count { it in '\u0900'..'\u097F' } < 4
            "Punjabi" -> text.count { it in '\u0A00'..'\u0A7F' } < 4
            "Bengali" -> text.count { it in '\u0980'..'\u09FF' } < 4
            "Tamil" -> text.count { it in '\u0B80'..'\u0BFF' } < 4
            "Telugu" -> text.count { it in '\u0C00'..'\u0C7F' } < 4
            "Gujarati" -> text.count { it in '\u0A80'..'\u0AFF' } < 4
            "Kannada" -> text.count { it in '\u0C80'..'\u0CFF' } < 4
            "Malayalam" -> text.count { it in '\u0D00'..'\u0D7F' } < 4
            else -> text.count { it.code < 128 }.toFloat() / text.length.coerceAtLeast(1) > 0.75f
        }
    }

    suspend fun translateTextToLanguage(
        text: String,
        targetLanguage: String,
        offlineBunkerMode: Boolean,
        runtimeGeminiKey: String
    ): String {
        if (!needsTranslationToTarget(text, targetLanguage)) return text
        val langPrompt = if (targetLanguage.equals("Hindi", ignoreCase = true)) {
            "Hindi using natural conversational Devanagari script (हिन्दी, e.g. 'यह एरिथ्रोमाइसिन 500mg की गोली है...'), keeping medicine brand names clear"
        } else {
            "natural conversational $targetLanguage script, keeping medicine brand names clear"
        }
        val prompt = """
            Translate and convert this elder-care medical guidance warmly and accurately into $langPrompt.
            Preserve every number, dosage, timing, and safety warning faithfully.
            Return ONLY the translated spoken text without quotes or markdown:
            $text
        """.trimIndent()
        val res = runHybridPrompt(
            tier = MitraRouteTier.PREFER_ON_DEVICE,
            prompt = prompt,
            offlineBunkerMode = offlineBunkerMode,
            runtimeGeminiKey = runtimeGeminiKey,
            expectJson = false
        ) {
            if (targetLanguage.equals("Hindi", ignoreCase = true)) {
                offlineHindiMedicalFallback(text)
            } else {
                text
            }
        }
        return res.responseText.trim().ifBlank { text }
    }

    private fun offlineHindiMedicalFallback(englishText: String): String {
        var out = englishText
        val replacements = listOf(
            "I could not match this tablet to your prescription list. Please confirm with Priya before swallowing." to
                "यह दवाई आपके शेड्यूल की दवाइयों में नहीं मिली है। कृपया खाने से पहले प्रिया या डॉक्टर से पूछ लें।",
            "Safe Amount to Take: 0 tablets (Blocked)" to "सुरक्षित खुराक: अभी 0 गोली लें (रोका गया)",
            "AI Clinical Safety Check: Unmatched strip blocked to avoid human error." to
                "सुरक्षा जांच: अनजान दवाई बिना सलाह के न लें।",
            "Generally used for:" to "सामान्य उपयोग:",
            "Timing:" to "लेने का समय:",
            "Safe to take:" to "लेने की सही मात्रा:",
            "Do not take another tablet." to "कृपया एक और गोली न लें।",
            "You already took" to "आप आज पहले ही यह दवाई ले चुके हैं:",
            "Wait! This is" to "रुकिए! यह दवाई"
        )
        replacements.forEach { (en, hi) -> out = out.replace(en, hi, ignoreCase = true) }
        return out
    }

    suspend fun inspectMedicineWithInternetAi(
        bitmap: Bitmap?,
        ocrText: String,
        currentSlot: String,
        prescriptions: List<Prescription>,
        preferredLanguage: String = "English",
        offlineBunkerMode: Boolean,
        runtimeGeminiKey: String
    ): MedVerifyResponse? {
        if (offlineBunkerMode && bitmap == null && ocrText.isBlank()) return null
        val scheduleCtx = prescriptions.joinToString("; ") {
            "${it.medicineName} ${it.dosage} [slot=${it.timingSlot}, meal=${it.mealInstruction ?: "any"}, takenToday=${it.takenToday}]"
        }.ifBlank { "No prescriptions scheduled" }
        val langInstruction = if (preferredLanguage.equals("Hindi", ignoreCase = true)) {
            "Hindi (natural spoken Devanagari script हिन्दी so Hindi TTS reads it fluently; keep medicine name clear)"
        } else {
            preferredLanguage
        }

        val prompt = """
            You are Mitra's clinical pharmacist AI looking at a patient's medicine strip/bottle (attached photo + OCR hint: "$ocrText").
            Patient's current time slot: $currentSlot
            Patient's prescribed medicine schedule: $scheduleCtx
            CRITICAL LANGUAGE REQUIREMENT: The elder is talking in $preferredLanguage. You MUST write `spokenGuidance`, `generalUses`, `whenToTake`, `safeAmount`, and `safetyKnowledgeNote` completely in $langInstruction! Never reply in English when $preferredLanguage is not English.
            Task:
            1) Identify the exact medicine name & strength visible in the photo or OCR (e.g. Erythromycin Estolate 500mg, Telmisartan 40mg, Paracetamol 500mg, etc.).
            2) Using medical pharmacology knowledge, state clearly in $langInstruction:
               - what this medicine is generally used for (`generalUses`)
               - when/how it is typically taken (`whenToTake`, or the patient's scheduled slot if matched)
               - whether this medicine belongs in the patient's prescribed schedule (`inSchedule`: true/false)
               - `safeAmount` (if in schedule & right slot & not takenToday -> 1 tablet (${'$'}dosage); if already taken or wrong slot or NOT in schedule -> 0 tablets — confirm with Caretaker/Doctor first, written in $langInstruction)
               - `status`: "VERIFIED_CORRECT" | "WRONG_SLOT" | "ALREADY_TAKEN" | "NOT_IN_SCHEDULE" | "UNRECOGNIZED"
               - `spokenGuidance`: warm 2-3 sentence spoken answer for Dadaji in $langInstruction naming the medicine, what it is used for, when to take it, and whether it belongs in his schedule.
            Return STRICT JSON ONLY:
            {"medicineName":"...","dosage":"...","status":"...","inSchedule":true,"generalUses":"...","whenToTake":"...","safeAmount":"...","spokenGuidance":"...","safetyKnowledgeNote":"..."}
        """.trimIndent()

        val res = runHybridPrompt(
            tier = MitraRouteTier.PREFER_ON_DEVICE,
            prompt = prompt,
            bitmap = bitmap,
            offlineBunkerMode = offlineBunkerMode,
            runtimeGeminiKey = runtimeGeminiKey,
            expectJson = true
        ) { "" }

        val raw = res.responseText.trim()
        if (!raw.contains("medicineName")) return null
        return try {
            val cleaned = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val jsonChunk = Regex("\\{[\\s\\S]*\\}").find(cleaned)?.value ?: cleaned
            val obj = JsonParser.parseString(jsonChunk).asJsonObject
            val medName = obj.get("medicineName")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
            if (medName.isBlank() || medName.equals("Unknown", ignoreCase = true)) return null
            val dosage = obj.get("dosage")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
            val inSched = obj.get("inSchedule")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
            val status = obj.get("status")?.takeIf { !it.isJsonNull }?.asString?.uppercase()
                ?: if (inSched) "VERIFIED_CORRECT" else "NOT_IN_SCHEDULE"
            val uses = obj.get("generalUses")?.takeIf { !it.isJsonNull }?.asString?.trim()
            val whenTake = obj.get("whenToTake")?.takeIf { !it.isJsonNull }?.asString?.trim()
            val safeAmt = obj.get("safeAmount")?.takeIf { !it.isJsonNull }?.asString?.trim()
            val spoken = obj.get("spokenGuidance")?.takeIf { !it.isJsonNull }?.asString?.trim()
                ?: "Detected $medName $dosage."
            val note = obj.get("safetyKnowledgeNote")?.takeIf { !it.isJsonNull }?.asString?.trim()

            MedVerifyResponse(
                status = status,
                matchedMedicine = medName,
                matchedDosage = dosage,
                spokenGuidance = spoken,
                logId = "ai_online_${System.currentTimeMillis()}",
                safeAmount = safeAmt ?: if (inSched) "1 tablet" else "0 tablets (Not in schedule)",
                safetyKnowledgeNote = note ?: "AI Online Medicine Verification (${res.engineLabel})",
                generalUses = uses,
                whenToTake = whenTake,
                inSchedule = inSched
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun inspectCameraFrameWithAi(
        bitmap: Bitmap,
        registeredFamily: List<FamilyMember>,
        existingFaceBoxes: List<DetectedBoundingBox>,
        enableHazardDetection: Boolean = false,
        offlineBunkerMode: Boolean,
        runtimeGeminiKey: String
    ): LiveVisionFrameSummary {
        val withPhotos = registeredFamily.filter { !it.photoBase64.isNullOrBlank() }
        if (offlineBunkerMode) {
            return LiveVisionFrameSummary(
                boxes = existingFaceBoxes,
                matchedMember = existingFaceBoxes.firstOrNull()?.let { b -> withPhotos.firstOrNull { b.label.contains(it.name, ignoreCase = true) } },
                noSavedFacesYet = withPhotos.isEmpty()
            )
        }
        val refRule = if (withPhotos.isEmpty()) {
            "IMPORTANT: The Saved People photo folder is EMPTY. Therefore you MUST NEVER assign any saved name — label any real human person in IMAGE 1 strictly as \"Unknown Person\"."
        } else {
            val refList = withPhotos.take(6).joinToString(", ") { "${it.name} (${it.relationship})" }
            "STRONG MULTI-ANGLE FACE IDENTITY RULE: Compare real human faces in IMAGE 1 carefully against every attached REFERENCE PHOTO ($refList) across DIFFERENT HEAD ANGLES (front view, left/right 3/4 side profile, tilted head), lighting variations, glasses on/off, and facial hair! Focus on true eye shape, nose bridge, eyebrows, jawline, and facial structure. If the person in IMAGE 1 is the same person as a reference photo even from a different angle, assign their exact saved name! Only label \"Unknown Person\" if they clearly look like a completely different stranger."
        }
        val prompt = if (enableHazardDetection) {
            """
                Analyze IMAGE 1 (LIVE CAMERA FEED) for:
                1) category="PERSON": ONLY real human faces/people (NEVER label walls, bedsheets, bags, chairs, or objects as PERSON!). $refRule
                2) category="DANGEROUS_AREA": busy road with vehicles/traffic, staircase edge, balcony/terrace drop-off, open ledge, or high fall risk.
                3) category="SHARP_OBJECT": knife, scissors, razor/blade, broken glass, or sharp pointed tool.
                4) IMPORTANT: If NO dangerous area AND NO sharp object is visible, you MUST include a box with category="SAFE_AREA", label="Safe Place", confidence=0.94 (0.85..0.99), box_2d=[80,60,920,940].
                Do NOT include harmless furniture, walls, snacks, pillows, or cups as hazards.
                Return STRICT JSON ONLY (estimate honest, real-world confidence between 0.45 and 0.99 based on face sharpness, angle, occlusion, and identity certainty — never hardcode a fixed number):
                {"spokenWarning":"short natural narration: either warn why it is NOT safe or confirm the surroundings are safe","detections":[{"category":"PERSON|DANGEROUS_AREA|SHARP_OBJECT|SAFE_AREA","label":"matched saved name OR Unknown Person OR hazard name OR Safe Place","confidence":0.88,"box_2d":[ymin,xmin,ymax,xmax]}]}
                Coordinates box_2d must be integers 0 to 1000.
            """.trimIndent()
        } else {
            """
                Analyze IMAGE 1 (LIVE CAMERA FEED) STRICTLY for REAL HUMAN PEOPLE ONLY (do NOT detect roads/hazards/objects right now, and NEVER label walls, bedsheets, bags, or random objects as PERSON!).
                $refRule
                Return STRICT JSON ONLY (estimate an honest, varying confidence between 0.45 and 0.99 reflecting actual face visibility, angle, lighting, and match certainty — never hardcode a constant confidence):
                {"spokenWarning":"","detections":[{"category":"PERSON","label":"matched saved name OR Unknown Person","confidence":0.88,"box_2d":[ymin,xmin,ymax,xmax]}]}
                Coordinates box_2d must be integers 0 to 1000. If no real person is visible, return {"spokenWarning":"","detections":[]}.
            """.trimIndent()
        }

        val effectiveKey = runtimeGeminiKey.ifBlank { BuildConfig.GEMINI_API_KEY }
        val galleryRefs = withPhotos.take(6).map { "${it.name} (${it.relationship})" to it.photoBase64!! }
        val rawText = if (galleryRefs.isNotEmpty() && effectiveKey.isNotBlank()) {
            callDirectGeminiRestWithExtraImages(effectiveKey, prompt, bitmap, galleryRefs, expectJson = true)
        } else null

        val responseText = rawText ?: runHybridPrompt(
            tier = MitraRouteTier.PREFER_ON_DEVICE,
            prompt = prompt,
            bitmap = bitmap,
            offlineBunkerMode = offlineBunkerMode,
            runtimeGeminiKey = runtimeGeminiKey,
            expectJson = true
        ) { "" }.responseText

        if (responseText.contains("detections")) {
            return MitraVisionAnalyzer.parseMultimodalVisionJson(
                responseText,
                registeredFamily,
                existingFaceBoxes,
                includeHazards = enableHazardDetection
            )
        }
        return LiveVisionFrameSummary(
            boxes = if (enableHazardDetection && existingFaceBoxes.none { it.isHazard }) {
                existingFaceBoxes + DetectedBoundingBox(
                    leftRatio = 0.06f,
                    topRatio = 0.08f,
                    rightRatio = 0.94f,
                    bottomRatio = 0.92f,
                    label = "Safe Place",
                    category = "SAFE_AREA",
                    confidence = 0.92f,
                    isHazard = false
                )
            } else existingFaceBoxes,
            matchedMember = existingFaceBoxes.firstOrNull()?.let { b -> withPhotos.firstOrNull { b.label.contains(it.name, ignoreCase = true) } },
            noSavedFacesYet = withPhotos.isEmpty()
        )
    }

    suspend fun formatSingleCheckpointGuidance(
        stepIndex: Int,
        totalSteps: Int,
        step: SafeReturnStep,
        preferredLanguage: String,
        offlineBunkerMode: Boolean,
        runtimeGeminiKey: String
    ): String {
        val fallbackEn = "Step ${stepIndex + 1} of $totalSteps: ${step.spokenDirection}. Tell me when you reach ${step.landmarkName}."
        if (preferredLanguage.equals("English", ignoreCase = true)) return fallbackEn
        val prompt = """
            You are Mitra acting like Google Maps live navigation for an elderly person (Dadaji).
            CRITICAL: Speak ONLY this SINGLE next checkpoint instruction right now — DO NOT list future turns or the full route at once!
            Checkpoint ${stepIndex + 1} of $totalSteps:
            - Landmark: ${step.landmarkName} (${step.visualCue})
            - Immediate instruction: ${step.spokenDirection}
            Write 1-2 short, natural spoken sentences in $preferredLanguage (for Hindi use natural Devanagari हिन्दी) giving ONLY this immediate step and telling him to let you know once he reaches ${step.landmarkName}.
            Return ONLY the spoken text.
        """.trimIndent()
        val res = runHybridPrompt(
            tier = MitraRouteTier.PREFER_ON_DEVICE,
            prompt = prompt,
            offlineBunkerMode = offlineBunkerMode,
            runtimeGeminiKey = runtimeGeminiKey,
            expectJson = false
        ) {
            if (preferredLanguage.equals("Hindi", ignoreCase = true)) {
                "दादाजी, चरण ${stepIndex + 1}: अभी ${step.landmarkName} (${step.visualCue}) की तरफ आगे बढ़िए। वहाँ पहुँचकर बताइए।"
            } else {
                fallbackEn
            }
        }
        return res.responseText.trim().ifBlank { fallbackEn }
    }

    fun parseVoiceAction(lowerQuery: String): Triple<VoiceAppAction, String, String> {
        val q = lowerQuery.lowercase().trim()
        val isNavVerb = q.contains("open") || q.contains("go to") || q.contains("show") || q.contains("take me") ||
            q.contains("switch") || q.contains("view") || q.contains("visit") || q.contains("navigate") ||
            q.contains("section") || q.contains("page") || q.contains("screen") || q.contains("tab") ||
            q.contains("kholo") || q.contains("dikhao") || q.contains("chalo") || q.contains("jao") ||
            q.contains("खोलो") || q.contains("दिखाओ") || q.contains("चलो") || q.contains("जाओ")
        val containsHindiMedEdit = q.contains("दवाई") && (q.contains("बदल") || q.contains("रात") || q.contains("सुबह"))
        val hasMedWord = q.contains("medicine") || q.contains("meds") || q.contains("tablet") || q.contains("pill") ||
            q.contains("dawai") || q.contains("दवाई") || q.contains("गोली")
        val isQuestionAboutMed = q.contains("what is") || q.contains("which ") || q.contains("konsi") ||
            q.contains("kaunsi") || q.contains("when ") || q.contains("कब") || q.contains("कौन सी")

        return when {
            q.contains("hogaya") || q.contains("ho gaya") || q.contains("it is done") || q == "done" ||
                q.contains("kha li") || q.contains("कर लिया") || q.contains("हो गया") || q.contains("खा ली") ->
                Triple(VoiceAppAction.COMPLETE_ROUTINE, "", "")

            q.contains("what is on my screen") || q.contains("read screen") || q.contains("read my screen") ||
                q.contains("screen par kya") || q.contains("स्क्रीन पर क्या") || q.contains("स्क्रीन पढ़ो") ->
                Triple(VoiceAppAction.READ_SCREEN, "", "")

            q.contains("scroll down") || q.contains("scroll up") || q.contains("phone home") ||
                q.startsWith("tap ") || q.startsWith("click ") || q.startsWith("press ") -> {
                val param = when {
                    q.contains("scroll down") -> "scroll_down"
                    q.contains("scroll up") -> "scroll_up"
                    q.contains("phone home") -> "phone_home"
                    else -> q.removePrefix("tap ").removePrefix("click ").removePrefix("press ").trim()
                }
                Triple(VoiceAppAction.TAP_SCREEN_ELEMENT, "", param)
            }

            q.contains("whatsapp") || q.contains("youtube") || q.contains("gmail") ||
                q.contains("chrome") || q.contains("phone settings") || q.contains("open settings") ||
                q.contains("alarm") || q.contains("clock") || q.contains("photos") ||
                q.contains("व्हाट्सएप") || q.contains("यूट्यूब") || q.contains("सेटिंग्स") ->
                Triple(VoiceAppAction.OPEN_PHONE_APP, "", q)

            (q.contains("call ") || q.contains("dial ") || q.contains("phone lagao") || q.contains("फ़ोन लगाओ") || q.contains("कॉल करो")) &&
                !q.contains("emergency call button") -> {
                val who = q.replace("call ", "").replace("dial ", "").replace("phone lagao", "").replace("कॉल करो", "").trim()
                Triple(VoiceAppAction.CALL_PERSON, "", who)
            }

            q.contains("go back") || q == "back" || q.contains("previous screen") || q.contains("previous page") ||
                q.contains("wapas") || q.contains("peeche") || q.contains("वापस") || q.contains("पीछे") ->
                Triple(VoiceAppAction.GO_BACK, "", "")

            (q.contains("delete") || q.contains("remove") || q.contains("hatao") || q.contains("मिटाओ") || q.contains("हटाओ")) &&
                (hasMedWord || q.contains("telmisartan") || q.contains("metformin") || q.contains("aspirin") || q.contains("dolo")) ->
                Triple(VoiceAppAction.DELETE_MEDICINE, "caregiver_meds", q)

            (q.contains("add ") || q.contains("create ") || q.contains("jodo") || q.contains("जोड़ो")) && hasMedWord ->
                Triple(VoiceAppAction.ADD_MEDICINE, "caregiver_meds", q)

            (q.contains("change") || q.contains("edit") || q.contains("move") || q.contains("shift") || containsHindiMedEdit) &&
                (hasMedWord || q.contains("schedule")) ->
                Triple(VoiceAppAction.EDIT_MEDICINE_SLOT, "caregiver_meds", if (q.contains("night") || q.contains("रात")) "NIGHT" else "MORNING")

            (q.contains("mark") || q.contains("नोट")) && hasMedWord ->
                Triple(VoiceAppAction.TOGGLE_MED_TAKEN, "caregiver_meds", "")

            q.contains("medicine schedule") || q.contains("med schedule") || q.contains("medical schedule") ||
                q.contains("मेडिकल शेड्यूल") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_meds", "")

            q.contains("daily schedule") || q.contains("routine") || q.contains("daily routine") ||
                q.contains("दिनचर्या") || q.contains("दैनिक शेड्यूल") || (isNavVerb && q.contains("schedule")) ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_daily_schedule", "")

            ((isNavVerb || q.contains("scan") || q.contains("check")) && hasMedWord) ||
                (!isQuestionAboutMed && (q == "dawai" || q == "दवाई" || q == "medicine" || q.contains("dawai check"))) ->
                Triple(VoiceAppAction.SCAN_MEDICINE, "medicine", "")

            (q.contains("add ") || q.contains("save ") || q.contains("register ") || q.contains("जोड़ो")) &&
                (q.contains("person") || q.contains("family") || q.contains("friend") || q.contains("uncle") || q.contains("aunt") || q.contains("as ")) &&
                !q.contains("add person page") ->
                Triple(VoiceAppAction.ADD_KNOWN_PERSON, "caregiver_faces", q)

            q.contains("saved people") || q.contains("known people") || q.contains("faces list") ||
                q.contains("family list") || q.contains("add person") || q.contains("परिवार") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_faces", "")

            q.contains("on a road") || q.contains("busy road") || q.contains("traffic") ||
                (q.contains("lost") && q.contains("outside")) || q.contains("take me home") ||
                q.contains("डेंजरस") || q.contains("रास्ता बताना") ||
                q.contains("सड़क") || q.contains("रास्ता") || q.contains("भटक") || q.contains("घर जाना") ->
                Triple(VoiceAppAction.TRIGGER_SAFE_RETURN, "face", "")

            q.contains("who is in front") || q.contains("who's this") || q.contains("whos this") ||
                q.contains("yeh kaun") || q.contains("ye kaun") || q.contains("कौन है") ||
                ((isNavVerb || q.contains("check")) && (q.contains("camera") || q.contains("face") || q.contains("visitor") || q.contains("चेहरा") || q.contains("कैमरा"))) ->
                Triple(VoiceAppAction.IDENTIFY_FACE_IN_VIEW, "face", "")

            q.contains("ai chat") || q.contains("caretaker chat") || q.contains("caregiver chat") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_ai_chat", "")

            q.contains("caretaker sos") || q.contains("alert page") || q.contains("sos alert page") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_sos_alert", "")

            q.contains("geofence") || q.contains("safe zone") || q.contains("map") || q.contains("location") ||
                q.contains("मैप") || q.contains("नक्शा") || q.contains("लोकेशन") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_geofence", "")

            q.contains("daily summary") || q.contains("summary") || q.contains("report") || q.contains("analytics") ||
                q.contains("समरी") || q.contains("रिपोर्ट") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_daily_summary", "")

            q.contains("master") || q.contains("dashboard") || q.contains("caretaker home") || q.contains("caregiver home") ||
                q.contains("मास्टर") || q.contains("डैशबोर्ड") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_dashboard", "")

            q.contains("hardware") || q.contains("pendant") || q.contains("bluetooth") ||
                q.contains("हार्डवेयर") || q.contains("पेंडेंट") ->
                Triple(VoiceAppAction.NAVIGATE, "hardware_connect", "")

            q.contains("caretaker profile") || q.contains("caregiver profile") || q.contains("doctor profile") ->
                Triple(VoiceAppAction.NAVIGATE, "caregiver_profile", "")

            q.contains("switch account") || q.contains("switch profile") || q.contains("login") ||
                q.contains("logout") || q.contains("sign out") || q.contains("लॉगिन") ->
                Triple(VoiceAppAction.NAVIGATE, "login", "")

            q.contains("profile") || q.contains("प्रोफ़ाइल") || q.contains("प्रोफाइल") ->
                Triple(VoiceAppAction.NAVIGATE, "elder_profile", "")

            (isNavVerb && q.contains("sos")) || q.contains("sos screen") || q.contains("sos page") ||
                q.contains("sos section") || q.contains("एसओएस") ->
                Triple(VoiceAppAction.NAVIGATE, "sos", "")

            (isNavVerb && (q.contains("home") || q.contains("voice orb") || q.contains("tap to speak") || q.contains("main") || q.contains("mitra") || q.contains("the app"))) ||
                q.contains("voice orb") || q.contains("होम") ->
                Triple(VoiceAppAction.NAVIGATE, "home", "")

            q.contains("help") || q.contains("bachao") || q.contains("fell") || q.contains("gir gaya") ||
                q.contains("बचाओ") || q.contains("मदद") || q.contains("गिर गया") ->
                Triple(VoiceAppAction.TRIGGER_DISTRESS_CHECK, "sos", "")

            else -> Triple(VoiceAppAction.NONE, "", "")
        }
    }

    fun detectVocalEmotion(lowerQuery: String): VocalEmotionState {
        return when {
            lowerQuery.contains("mother") || lowerQuery.contains("scared") || lowerQuery.contains("lost") ||
                lowerQuery.contains("maa") || lowerQuery.contains("bachao") || lowerQuery.contains("go home") ||
                lowerQuery.contains("help") || lowerQuery.contains("panic") || lowerQuery.contains("बचाओ") ||
                lowerQuery.contains("मदद") || lowerQuery.contains("माँ") -> VocalEmotionState.AGITATED
            lowerQuery.contains("headache") || lowerQuery.contains("sar dard") || lowerQuery.contains("tired") ||
                lowerQuery.contains("weak") || lowerQuery.contains("thak") || lowerQuery.contains("सिर दर्द") ||
                lowerQuery.contains("थक") -> VocalEmotionState.FATIGUED
            else -> VocalEmotionState.CALM
        }
    }

    suspend fun analyzeVisionHazard(
        hazardType: String,
        bitmap: Bitmap?,
        offlineBunkerMode: Boolean,
        runtimeGeminiKey: String = ""
    ): AiExecutionResult {
        val fallbackPrompt = when {
            hazardType.contains("ROAD") -> "Dadaji, road traffic hazard ahead! दादाजी, सामने सड़क पर वाहन हैं — कृपया सुरक्षित फुटपाथ पर आ जाइए।"
            hazardType.contains("BALCONY") || hazardType.contains("HEIGHT") -> "Dadaji, balcony height hazard ahead! दादाजी, आप ऊँचाई के पास हैं — कृपया दो कदम पीछे आइए।"
            hazardType.contains("SHARP") -> "Careful Dadaji, sharp object ahead! सावधान दादाजी — सामने नुकीली चीज़ है, कृपया हाथ पीछे रखें।"
            else -> "Dadaji, danger detected ahead. Please step back carefully."
        }
        val res = runHybridPrompt(
            tier = MitraRouteTier.PREFER_ON_DEVICE,
            prompt = "Inspect camera frame for $hazardType (sharp object OR dangerous road/heighted area). Reply in 1 calm Hindi/English safety warning.",
            bitmap = bitmap,
            offlineBunkerMode = offlineBunkerMode,
            runtimeGeminiKey = runtimeGeminiKey
        ) { fallbackPrompt }
        return res.copy(vocalEmotion = VocalEmotionState.AGITATED)
    }

    fun buildGroundedVoiceReply(
        query: String,
        currentRoom: String,
        familyMembers: List<FamilyMember>,
        memoryCards: List<MemoryCard>,
        objects: List<HouseholdObject>,
        routines: List<RoutineTask>,
        prescriptions: List<Prescription>,
        externalScreenContext: ScreenSnapshot? = null
    ): String {
        val q = query.lowercase().trim()
        val isHindi = q.any { it in '\u0900'..'\u097F' } ||
            listOf("kahan", "kaun", "dawai", "chashma", "namaste", "hogaya", "madad", "bachao", "batao", "kholo").any { q.contains(it) }
        val timeNow = SimpleDateFormat("h:mm a, EEEE", Locale.getDefault()).format(Date())

        if (q.contains("hogaya") || q.contains("ho gaya") || q.contains("it is done") || q == "done" || q.contains("हो गया") || q.contains("खा ली")) {
            return "शाबाश दादाजी! मैंने आपका यह काम पूरा चिह्नित कर दिया है और रिमाइंडर बंद कर दिया है।"
        }
        val (navAct, navRoute, navParam) = parseVoiceAction(q)
        when (navAct) {
            VoiceAppAction.READ_SCREEN -> return MitraScreenBridge.buildReadableScreenSummary(externalScreenContext ?: MitraScreenBridge.latestSnapshot)
            VoiceAppAction.TAP_SCREEN_ELEMENT -> return "Executing screen action: $navParam."
            VoiceAppAction.OPEN_PHONE_APP -> return "Opening requested phone app for you, Dadaji."
            VoiceAppAction.CALL_PERSON -> return "Calling ${navParam.ifBlank { "Priya" }} for you now, Dadaji."
            VoiceAppAction.DELETE_MEDICINE -> return "Removing that medicine from your schedule and verifying in background."
            VoiceAppAction.ADD_MEDICINE -> return "Adding that medicine to your schedule now and verifying."
            VoiceAppAction.ADD_KNOWN_PERSON -> return "Saving that person into your Saved People directory now."
            VoiceAppAction.TRIGGER_SAFE_RETURN -> return if (isHindi) "शांत हो जाइए दादाजी, मैं अभी कैमरा चालू कर रही हूँ ताकि देख सकूँ आप किसी खतरे या सड़क के पास तो नहीं हैं, फिर घर का रास्ता बताऊँगी।" else "Calm down Dadaji, I am opening your camera first to check if you are safe from road or height danger before guiding you home."
            VoiceAppAction.GO_BACK -> return if (isHindi) "ठीक है दादाजी, पिछली स्क्रीन पर वापस जा रहे हैं।" else "Going back to the previous screen, Dadaji."
            VoiceAppAction.SCAN_MEDICINE -> return if (isHindi) "जी दादाजी, दवाई जांचने का कैमरा खोल रही हूँ। कृपया पत्ता सामने रखें।" else "Opening Medicine Check now, Dadaji. Hold any tablet strip in front of the camera for a safety check."
            VoiceAppAction.IDENTIFY_FACE_IN_VIEW -> return if (isHindi) "जी दादाजी, सामने कौन खड़ा है यह देखने के लिए कैमरा खोल रही हूँ।" else "Opening the Who's This live camera for you, Dadaji."
            VoiceAppAction.NAVIGATE -> when (navRoute) {
                "elder_profile" -> return if (isHindi) "आपकी प्रोफ़ाइल और देखभाल विकल्प खोल रही हूँ, दादाजी।" else "Opening your Elder Profile page now, Dadaji."
                "caregiver_profile" -> return "Opening Caretaker Profile now."
                "caregiver_dashboard" -> return "Opening the Caretaker Master Dashboard now."
                "caregiver_geofence" -> return "Opening Geofence & Live Maps now."
                "caregiver_faces" -> return "Opening Saved People & Family Faces now."
                "caregiver_meds" -> return "Opening the Medicine Schedule & Reminders page now."
                "caregiver_daily_summary" -> return "Opening the Daily Emotional & Clinical Summary now."
                "hardware_connect" -> return "Opening Hardware & Pendant Connection settings now."
                "login" -> return "Opening Switch Account & Profiles now."
                "sos" -> return "Opening the Emergency SOS page now."
                "home" -> return if (isHindi) "होम स्क्रीन खोल रही हूँ, दादाजी।" else "Returning to Tap to Speak home screen, Dadaji."
            }
            else -> {}
        }
        if (q.contains("headache") || q.contains("sar dard") || q.contains("सिर दर्द") || q.contains("thak")) {
            return if (isHindi) "दादाजी, कृपया आराम से बैठ जाइए और थोड़ा पानी पीजिए। मैं प्रिया को बता रही हूँ।"
            else "Dadaji, please sit down and rest comfortably in the $currentRoom. I will notify Priya and remind you to drink water."
        }
        if (q.contains("mother") || q.contains("maa") || q.contains("go home") || q.contains("scared") || q.contains("lost") || q.contains("बचाओ") || q.contains("मदद")) {
            return if (isHindi) "आप बिल्कुल सुरक्षित हैं दादाजी, आप अपने घर में ही हैं। क्या मैं प्रिया को फ़ोन लगाऊँ?"
            else "You are safe, Dadaji. You are right at home in your $currentRoom, and I am right beside you."
        }
        if (q.contains("where am i") || q.contains("kahan hoon") || q.contains("कहाँ हूँ")) {
            return if (isHindi) "दादाजी, आप अपने घर के $currentRoom में सुरक्षित हैं।"
            else "You are at home in your $currentRoom, Dadaji. Everything is safe and calm."
        }
        if (q.contains("next") || q.contains("supposed") || q.contains("schedule") || q.contains("शेड्यूल") || q.contains("अगला काम")) {
            val nextTask = routines.firstOrNull { !it.completedToday } ?: routines.firstOrNull()
            if (nextTask != null) {
                return if (isHindi) "दादाजी, आपका अगला काम ${nextTask.scheduledTime} पर ${nextTask.title} है। ${nextTask.promptText}"
                else "Next on your schedule is ${nextTask.title} at ${nextTask.scheduledTime}. ${nextTask.promptText}"
            }
        }
        objects.forEach { obj ->
            val aliases = (obj.aliasesCsv ?: "").split(",").map { it.trim().lowercase() }
            if (q.contains(obj.objectName.lowercase()) || aliases.any { it.isNotEmpty() && q.contains(it) } || q.contains("चश्मा") || q.contains("चाबी")) {
                return if (isHindi) "दादाजी, आपका ${obj.objectName} ${obj.lastKnownLocation} पर रखा है।"
                else "Your ${obj.objectName.lowercase()} are ${obj.lastKnownLocation}."
            }
        }
        if (q.contains("husband") || q.contains("damad") || q.contains("son-in-law") || q.contains("दामाद")) {
            val sonInLaw = familyMembers.firstOrNull { it.relationship.contains("son-in-law", ignoreCase = true) }
            if (sonInLaw != null) {
                return "${sonInLaw.whisperSummary ?: "${sonInLaw.name} is your ${sonInLaw.relationship}."} ${sonInLaw.sharedMemories ?: ""}".trim()
            }
        }
        familyMembers.forEach { fm ->
            val firstName = fm.name.substringBefore(" ").lowercase()
            if (q.contains(fm.name.lowercase()) || (firstName.length >= 3 && q.contains(firstName)) || q.contains(fm.relationship.lowercase())) {
                return "${fm.whisperSummary ?: "${fm.name} is your ${fm.relationship}."} ${fm.sharedMemories ?: ""}".trim()
            }
        }
        if (q.contains("memory") || q.contains("story") || q.contains("kahani") || q.contains("कहानी") || q.contains("roorkee") || q.contains("diwali")) {
            val matchedCard = memoryCards.firstOrNull { card ->
                card.title.lowercase().split(" ").filter { it.length >= 4 }.any { q.contains(it) }
            } ?: memoryCards.firstOrNull()
            if (matchedCard != null) return matchedCard.storyScript
        }
        if (q.contains("dawai") || q.contains("दवाई") || q.contains("medicine") || q.contains("pill") || q.contains("गोली")) {
            val slotFilter = when {
                q.contains("night") || q.contains("raat") || q.contains("रात") -> "NIGHT"
                q.contains("morning") || q.contains("subah") || q.contains("सुबह") -> "MORNING"
                else -> null
            }
            val rx = prescriptions.firstOrNull { slotFilter == null || it.timingSlot.equals(slotFilter, ignoreCase = true) }
                ?: prescriptions.firstOrNull()
            if (rx != null) {
                return if (isHindi && slotFilter == null) "आपकी ${rx.timingSlot} की दवाई ${rx.medicineName} ${rx.dosage} है। स्कैन करने के लिए कैमरा सामने रखें।"
                else "Your ${rx.timingSlot.lowercase()} tablet is ${rx.medicineName} ${rx.dosage} (${rx.mealInstruction ?: ""})."
            }
        }
        if (q.contains("namaste") || q.contains("नमस्ते") || q.contains("hello") || q.contains("hi")) {
            return if (isHindi) "नमस्ते दादाजी! मैं मित्रा हूँ और हमेशा आपके साथ हूँ। बताइए, आपकी क्या मदद करूँ?"
            else "Namaste Dadaji! I am Mitra, right here in your $currentRoom. How can I help you?"
        }
        if (q.contains("time") || q.contains("kitne baje") || q.contains("समय") || q.contains("बजे")) {
            return if (isHindi) "दादाजी, अभी $timeNow हो रहे हैं और आप अपने $currentRoom में हैं।"
            else "Right now it is $timeNow, Dadaji, and you are comfortable at home in your $currentRoom."
        }
        val nextTask = routines.firstOrNull { !it.completedToday } ?: routines.firstOrNull()
        val firstMed = prescriptions.firstOrNull()
        return if (isHindi) {
            "दादाजी, आप बिल्कुल ठीक और सुरक्षित हैं। ${nextTask?.let { "अगला शेड्यूल ${it.scheduledTime} पर ${it.title} है।" } ?: ""} बताइए, और क्या बात करनी है?"
        } else {
            "You are safe at home in your $currentRoom, Dadaji. ${nextTask?.let { "Your next scheduled item is ${it.title} at ${it.scheduledTime}." } ?: firstMed?.let { "Your ${it.timingSlot.lowercase()} tablet is ${it.medicineName} ${it.dosage}." } ?: "Everything on your schedule is up to date."}"
        }
    }

    fun scrubToAnonymizedEvent(
        query: String,
        result: AiExecutionResult,
        repetitionCount: Int
    ): AnonymizedEventRequest {
        val q = query.lowercase()
        val intent = when {
            q.contains("mother") || q.contains("maa") || q.contains("scared") || q.contains("go home") || q.contains("lost") || q.contains("बचाओ") -> "DISTRESS_FAMILY_SEARCH"
            q.contains("headache") || q.contains("sar dard") || q.contains("tired") || q.contains("सिर दर्द") -> "FATIGUE_WELLBEING"
            q.contains("who") || q.contains("kaun") || q.contains("कौन") -> "FACE_IDENTITY_QUERY"
            q.contains("medicine") || q.contains("pill") || q.contains("dawai") || q.contains("दवाई") -> "MEDICATION_CHECK"
            q.contains("glasses") || q.contains("chashma") || q.contains("चश्मा") || q.contains("keys") -> "OBJECT_LOCATOR"
            q.contains("where am i") || q.contains("kahan hoon") || q.contains("कहाँ हूँ") -> "INDOOR_ORIENTATION"
            q.contains("memory") || q.contains("story") || q.contains("roorkee") || q.contains("diwali") || q.contains("कहानी") || q.contains("याद") -> "MEMORY_REMINISCENCE"
            else -> "CONVERSATIONAL_COMPANION"
        }
        val agitation = if (intent == "DISTRESS_FAMILY_SEARCH" || repetitionCount >= 4) "MODERATE" else "CALM"
        return AnonymizedEventRequest(
            intentCategory = intent,
            agitationLevel = agitation,
            vocalEmotionState = result.vocalEmotion.name,
            repetitionCountToday = repetitionCount,
            aiEngineUsed = result.engineLabel,
            latencyMs = result.latencyMs,
            summaryNote = "PII-scrubbed on device; zero raw dialogue uploaded."
        )
    }

    /**
     * Translates a batch of UI / dynamic strings into the requested app display language
     * (Hindi, Punjabi, Marathi, Bengali, Gujarati, Tamil, Telugu) in a single JSON call.
     */
    suspend fun translateBatchToLanguage(
        texts: List<String>,
        targetLanguage: String,
        offlineBunkerMode: Boolean,
        runtimeGeminiKey: String
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val cleanList = texts.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(20)
        if (cleanList.isEmpty() || targetLanguage.equals("English", ignoreCase = true)) {
            return@withContext emptyMap()
        }
        if (offlineBunkerMode || runtimeGeminiKey.isBlank() || runtimeGeminiKey.contains("ReplaceWithYour", ignoreCase = true)) {
            return@withContext emptyMap()
        }
        try {
            val numberedInput = cleanList.mapIndexed { idx, s -> "${idx + 1}. $s" }.joinToString("\n")
            val prompt = """
Translate each numbered English UI/content string below into natural, polite $targetLanguage using its native script (for example Devanagari for Hindi/Marathi, Gurmukhi for Punjabi, Bengali script for Bengali, Gujarati script for Gujarati, Tamil script for Tamil, Telugu script for Telugu).
Keep numbers, metric values, proper names (Mitra, Dadaji, Priya, Telmisartan, Metformin, etc.), and emojis intact.
Return ONLY valid JSON mapping the exact 1-based index string ("1", "2", ...) to the translated string:
{"1":"...","2":"..."}

Strings:
$numberedInput
            """.trimIndent()
            val raw = callDirectGeminiRest(runtimeGeminiKey, prompt, expectJson = true) ?: return@withContext emptyMap()
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return@withContext emptyMap()
            val obj = JsonParser.parseString(raw.substring(start, end + 1)).asJsonObject
            val out = mutableMapOf<String, String>()
            cleanList.forEachIndexed { idx, original ->
                val key = (idx + 1).toString()
                val translated = obj.get(key)?.asString?.trim()
                if (!translated.isNullOrBlank()) {
                    out[original] = translated
                }
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
