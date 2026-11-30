package com.mitraai.patient.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestore
import com.mitraai.patient.BuildConfig
import com.mitraai.patient.ai.*
import com.mitraai.patient.ble.BleConnectionState
import com.mitraai.patient.ble.PendantBleManager
import com.mitraai.patient.ble.PendantLedState
import com.mitraai.patient.data.local.OfflineSyncStore
import com.mitraai.patient.data.model.*
import com.mitraai.patient.data.remote.MitraApiService
import com.mitraai.patient.data.remote.PendantWebSocketClient
import com.mitraai.patient.data.remote.RetrofitClient
import com.mitraai.patient.safety.AlertSopCode
import com.mitraai.patient.safety.DispatchedSosAlertSummary
import com.mitraai.patient.safety.MitraAlertNotifier
import com.mitraai.patient.safety.MitraAlertStateBus
import com.mitraai.patient.service.MitraScreenBridge
import com.mitraai.patient.service.MitraVoiceBus
import com.mitraai.patient.service.MitraVoiceForegroundService
import com.mitraai.patient.ui.theme.AppUiLanguage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class FaceMatchResult(
    val memberName: String,
    val relationship: String,
    val confidence: Double,
    val isUncertain: Boolean,
    val whisperText: String,
    val engineLabel: String,
    val latencyMs: Long
)

data class CaretakerAiChatMessage(
    val id: String,
    val sender: String, // "CARETAKER" or "AI_AGENT"
    val category: String, // "DIRECTIVE", "ALERT_BROADCAST", "MED_UPDATE", "SCHEDULE_UPDATE", "CLINICAL_NOTE"
    val text: String,
    val timestamp: String
)

data class MitraUiState(
    val backendUrl: String = BuildConfig.DEFAULT_BACKEND_URL,
    val patientId: String = "pat_dadaji_01",
    val backendConnected: Boolean = false,
    val wsConnected: Boolean = false,
    val offlineBunkerMode: Boolean = false,
    val selectedLanguage: String = "Hindi + English (Auto)",
    val appUiLanguageCode: String = "en",
    val lastDetectedVoiceLanguage: String = "English",
    val dynamicUiTranslations: Map<String, String> = emptyMap(),
    val isFrontCamera: Boolean = false,

    // Profile, Multi-Caretaker & Hardware Onboarding
    val activeRole: String? = null, // "ELDER" or "CARETAKER"
    val activeCaretaker: CaregiverProfile? = null,
    val caretakers: List<CaregiverProfile> = emptyList(),
    val hardwarePairedOnce: Boolean = false,
    val hardwareCameraUrl: String = "http://192.168.4.1/stream",
    val useHardwareCameraFeed: Boolean = false,
    val runtimeGeminiKey: String = BuildConfig.GEMINI_API_KEY,

    // Always-On Background AI + Schedule Reminders + Voice App Operator
    val backgroundVoiceListening: Boolean = false,
    val wakeWordGateEnabled: Boolean = false,
    val geminiLiveStreamingEnabled: Boolean = true,
    val voicePipelineStatus: String = "Silero VAD + Sherpa KWS + Gemini Live",
    val lastWakeWordSpotted: String? = null,
    val currentScreenRoute: String = "home",
    val activeReminderTask: RoutineTask? = null,
    val reminderSilencedIds: Set<String> = emptySet(),
    val conversationHistory: List<String> = emptyList(),
    val lastExecutedVoiceAction: String? = null,

    // Telemetry & Domain State
    val currentRoom: String = "Living Room",
    val batteryPercent: Int = 88,
    val doorLingerMinutes: Int = 0,
    val patient: PatientProfile = PatientProfile(),
    val config: HybridGuardrailConfig = HybridGuardrailConfig(),
    val familyMembers: List<FamilyMember> = emptyList(),
    val memoryCards: List<MemoryCard> = emptyList(),
    val prescriptions: List<Prescription> = emptyList(),
    val medicationLogs: List<MedicationLog> = emptyList(),
    val householdObjects: List<HouseholdObject> = emptyList(),
    val routineTasks: List<RoutineTask> = emptyList(),
    val geofences: List<GeofenceZone> = emptyList(),
    val landmarks: List<Landmark> = emptyList(),
    val voiceNotes: List<CaregiverVoiceNote> = emptyList(),
    val sopDefinitions: List<SopDefinition> = AlertSopCode.defaultDefinitions(),
    val dailyDigest: DailyDigestResponse = DailyDigestResponse(),
    val exportedReportText: String? = null,
    val exportedPdfUri: String? = null,
    val exportedPdfFileName: String? = null,
    val tier1AlertEnabled: Boolean = true,
    val tier2AlertEnabled: Boolean = true,
    val voiceReminderMode: String = "AI_VOICE",

    // Hybrid AI Outputs & Live Vision
    val lastAiEngine: String = "GEMINI_HYBRID_READY",
    val lastAiOnDevice: Boolean = true,
    val lastAiLatencyMs: Long = 0,
    val lastVocalEmotion: VocalEmotionState = VocalEmotionState.CALM,
    val lastUserQuery: String = "Namaste Mitra, how is my schedule today?",
    val lastSpokenReply: String = "Namaste Dadaji! I am right here with you. Tap to speak or enable Always-On Background Listening.",
    val isProcessingAi: Boolean = false,
    val repetitionCounter: Int = 1,
    val lastFaceMatch: FaceMatchResult? = null,
    val liveVisionSummary: LiveVisionFrameSummary = LiveVisionFrameSummary(),
    val lastCapturedBitmap: Bitmap? = null,
    val lastMedVerify: MedVerifyResponse? = null,
    val lastObjectResult: String? = null,

    // SOP Alerts & Always-On Safe Return Co-Pilot
    val homeLatitude: Double = 26.846723,
    val homeLongitude: Double = 80.946198,
    val safePlaceDetectionActive: Boolean = false,
    val safeReturnCoPilotActive: Boolean = false,
    val safeReturnCameraChecking: Boolean = false,
    val safeReturnStabilized: Boolean = false,
    val safeReturnState: SafeReturnResponse? = null,
    val currentNavStepIndex: Int = 0,
    val hazardAlertActive: Boolean = false,
    val activeHazardMessage: String? = null,
    val phoneSeparationWarning: String? = null,
    val sosCheckInActive: Boolean = false,
    val activeSosSopCode: String? = null,
    val sosActive: Boolean = false,
    val sosStatusMessage: String = "",
    val dispatchedSosSummary: DispatchedSosAlertSummary? = null,
    val alertRequiresAcceptance: Boolean = false,
    val caretakerAiMessages: List<CaretakerAiChatMessage> = emptyList(),
    val activeCaretakerGuidancePrompt: String = "",
    val lastVerificationStatus: String? = null,
    val statusBanner: String = "Ready"
)

class MitraViewModel(application: Application) : AndroidViewModel(application) {

    private val store = OfflineSyncStore(application)
    private val aiRouter = HybridAiRouter()

    private val _navigationRequests = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val navigationRequests = _navigationRequests.asSharedFlow()

    private val _spokenEvents = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val spokenEvents = _spokenEvents.asSharedFlow()

    private val _uiState = MutableStateFlow(
        MitraUiState(
            backendUrl = store.getBackendUrl(BuildConfig.DEFAULT_BACKEND_URL),
            hardwarePairedOnce = store.isHardwarePaired(),
            hardwareCameraUrl = store.getHardwareCameraUrl(),
            runtimeGeminiKey = store.getGeminiApiKey(BuildConfig.GEMINI_API_KEY),
            wakeWordGateEnabled = store.isWakeWordGateEnabled(),
            geminiLiveStreamingEnabled = store.isGeminiLiveStreamingEnabled(),
            appUiLanguageCode = store.loadAppUiLanguage("en"),
            lastDetectedVoiceLanguage = store.loadLastDetectedLanguage("English"),
            activeRole = store.getActiveRole(),
            homeLatitude = store.loadHomeLatitude(),
            homeLongitude = store.loadHomeLongitude()
        )
    )
    val uiState: StateFlow<MitraUiState> = _uiState.asStateFlow()

    private var api: MitraApiService = RetrofitClient.create(_uiState.value.backendUrl)

    private val bleManager: PendantBleManager = PendantBleManager(
        context = application,
        onButtonTap = {
            askVoiceAssistant("Where am I?")
        },
        onHardwareSos = { peakG ->
            if (peakG >= 3.5) {
                triggerFallOrDistressCheckIn(AlertSopCode.SOP_01_FALL_IMPACT.code, peakG)
            } else {
                triggerSosEmergency("HARDWARE_PENDANT_SOS", peakG)
            }
        },
        onHardwareVoiceText = { text ->
            // Hardware pendant microphone voice arrives here -> processed by AI -> spoken answer sent back to hardware
            askVoiceAssistant(text)
        },
        onTelemetryPacket = { pkt ->
            simulatePendantTelemetry(pkt.room, pkt.doorLingerMinutes, pkt.accelMagnitudeG)
        }
    )
    val bleState: StateFlow<BleConnectionState> = bleManager.state

    private val wsClient = PendantWebSocketClient(
        onEventReceived = { eventType, payload ->
            when (eventType) {
                "EMERGENCY_SOS", "HAZARD_DETECTED" -> {
                    val snap = _uiState.value
                    val reason = payload.ifBlank { "Emergency SOS triggered by ${snap.patient.fullName} ($eventType)." }
                    val summary = DispatchedSosAlertSummary(
                        alertType = if (eventType == "HAZARD_DETECTED") "Camera Hazard Alert" else "Elder SOS Emergency",
                        alertReason = reason,
                        elderName = snap.patient.fullName,
                        recipientsText = snap.caretakers.joinToString(", ") { "${it.fullName} (${it.phone})" },
                        locationText = "${snap.currentRoom} (${"%.5f".format(snap.patient.lastLatitude)}, ${"%.5f".format(snap.patient.lastLongitude)})",
                        mapsLink = "https://maps.google.com/?q=${"%.5f".format(snap.patient.lastLatitude)},${"%.5f".format(snap.patient.lastLongitude)}",
                        lastMessage = snap.lastUserQuery,
                        timestamp = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date()),
                        acceptedByCaretaker = false
                    )
                    store.saveActiveSosAlert(summary)
                    MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), summary, snap.caretakers)
                    _uiState.update {
                        it.copy(
                            sosActive = true,
                            sosCheckInActive = false,
                            activeSosSopCode = eventType,
                            dispatchedSosSummary = summary,
                            alertRequiresAcceptance = true,
                            sosStatusMessage = reason
                        )
                    }
                    postCaretakerAiBroadcast("ALERT_BROADCAST", "SOS Alert received: $reason")
                    bleManager.sendLedCommand(PendantLedState.RED_SOS)
                }
                "MEMORY_CARD_ADDED", "VOICE_NOTE_ADDED", "CONFIG_UPDATED", "ROUTINE_COMPLETED",
                "PRESCRIPTION_UPDATED", "CARETAKER_ADDED", "HYDRATION_LOGGED",
                "TRUST_HIERARCHY_SWAPPED", "DELEGATED_TRUST_UPDATED" -> {
                    syncWithBackend()
                }
                "PENDANT_CHIME" -> {
                    val msg = "Caregiver sounded the pendant chime to locate you, Dadaji."
                    _uiState.update { it.copy(lastSpokenReply = msg) }
                    _spokenEvents.tryEmit(msg)
                }
            }
        },
        onConnectionChanged = { connected ->
            _uiState.update { it.copy(wsConnected = connected) }
        }
    )

    init {
        loadCachedOrSeededFallback()
        restorePersistedSosIfUnaccepted()
        startRealtimeFirestoreAlertListener()
        syncWithBackend()
        observeVoiceService()
    }

    private fun restorePersistedSosIfUnaccepted() {
        val savedSos = store.loadActiveSosAlert()
        if (savedSos != null && !savedSos.acceptedByCaretaker) {
            MitraAlertStateBus.markDispatched(savedSos, _uiState.value.caretakers)
            _uiState.update {
                it.copy(
                    dispatchedSosSummary = savedSos,
                    alertRequiresAcceptance = true
                )
            }
            MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), savedSos, _uiState.value.caretakers)
        }
    }

    private fun startRealtimeFirestoreAlertListener() {
        runCatching {
            val db = FirebaseFirestore.getInstance()
            db.collection("mitra_alerts").document(_uiState.value.patientId)
                .addSnapshotListener { doc, _ ->
                    if (doc == null || !doc.exists()) return@addSnapshotListener
                    val accepted = doc.getBoolean("acceptedByCaretaker") ?: false
                    val active = doc.getBoolean("active") ?: false
                    val docUpdatedAtMs = doc.getLong("updatedAtMs") ?: 0L
                    val localCreatedAtMs = _uiState.value.dispatchedSosSummary?.createdAtMs ?: 0L
                    if (!active || accepted) {
                        if (_uiState.value.alertRequiresAcceptance && docUpdatedAtMs > localCreatedAtMs) {
                            MitraAlertNotifier.acceptAndClearNotification(getApplication())
                            store.saveActiveSosAlert(null)
                            _uiState.update {
                                it.copy(
                                    alertRequiresAcceptance = false,
                                    dispatchedSosSummary = it.dispatchedSosSummary?.copy(acceptedByCaretaker = true)
                                )
                            }
                        }
                        return@addSnapshotListener
                    }
                    val summary = DispatchedSosAlertSummary(
                        alertType = doc.getString("alertType") ?: "SOS Emergency",
                        alertReason = doc.getString("alertReason") ?: "Elder triggered emergency SOS.",
                        elderName = doc.getString("elderName") ?: _uiState.value.patient.fullName,
                        recipientsText = doc.getString("recipientsText") ?: "",
                        locationText = doc.getString("locationText") ?: "",
                        mapsLink = doc.getString("mapsLink") ?: "",
                        lastMessage = doc.getString("lastMessage") ?: "",
                        timestamp = doc.getString("timestamp") ?: "",
                        acceptedByCaretaker = false,
                        createdAtMs = if (docUpdatedAtMs > 0L) docUpdatedAtMs else System.currentTimeMillis()
                    )
                    val cur = _uiState.value.dispatchedSosSummary
                    if (cur == null || cur.timestamp != summary.timestamp || cur.alertReason != summary.alertReason || cur.acceptedByCaretaker) {
                        store.saveActiveSosAlert(summary)
                        MitraAlertStateBus.markDispatched(summary, _uiState.value.caretakers)
                        _uiState.update {
                            it.copy(
                                dispatchedSosSummary = summary,
                                alertRequiresAcceptance = true,
                                sosStatusMessage = "SOS (${summary.alertType}): ${summary.alertReason}"
                            )
                        }
                        MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), summary, _uiState.value.caretakers)
                        postCaretakerAiBroadcast("ALERT_BROADCAST", "Live Caretaker Alert: ${summary.alertReason} (${summary.locationText})")
                    }
                }
        }
    }

    private fun observeVoiceService() {
        viewModelScope.launch {
            MitraVoiceBus.serviceRunning.collect { running ->
                _uiState.update { it.copy(backgroundVoiceListening = running) }
            }
        }
        viewModelScope.launch {
            MitraVoiceBus.voicePipelineStatus.collect { status ->
                _uiState.update { it.copy(voicePipelineStatus = status) }
            }
        }
        viewModelScope.launch {
            MitraVoiceBus.lastWakeWordSpotted.collect { tag ->
                _uiState.update { it.copy(lastWakeWordSpotted = tag) }
            }
        }
        viewModelScope.launch {
            MitraVoiceBus.liveEmergencyWakeEvents.collect { tag ->
                val state = _uiState.value
                if (!state.sosActive && !state.sosCheckInActive) {
                    val msg = if (tag == "BACHAO") {
                        "दादाजी, मैंने बचाओ सुना! क्या आप ठीक हैं?"
                    } else {
                        "Dadaji, I heard Help Me! Are you okay?"
                    }
                    _uiState.update {
                        it.copy(
                            sosCheckInActive = true,
                            activeSosSopCode = AlertSopCode.SOP_02_VOICE_DISTRESS_SOS.code,
                            lastUserQuery = tag,
                            lastSpokenReply = msg
                        )
                    }
                    _navigationRequests.tryEmit("sos")
                }
            }
        }
        viewModelScope.launch {
            MitraVoiceBus.liveAssistantTurns.collect { (userText, assistantText) ->
                _uiState.update { cur ->
                    val hist = cur.conversationHistory.toMutableList()
                    if (userText.isNotBlank()) hist.add("Dadaji: $userText")
                    if (assistantText.isNotBlank()) hist.add("Mitra: $assistantText")
                    while (hist.size > 16) hist.removeAt(0)
                    cur.copy(
                        lastUserQuery = userText.ifBlank { cur.lastUserQuery },
                        lastSpokenReply = assistantText.ifBlank { cur.lastSpokenReply },
                        conversationHistory = hist,
                        lastAiEngine = "GEMINI_LIVE_BIDI_WS",
                        lastAiOnDevice = false
                    )
                }
            }
        }
        viewModelScope.launch {
            MitraVoiceBus.transcripts.collect { heard ->
                if (!MitraVoiceBus.isBlockedOrEcho(heard)) {
                    askVoiceAssistant(heard, isManualInput = false)
                }
            }
        }
        viewModelScope.launch {
            MitraVoiceBus.reminderTicks.collect {
                evaluateDueScheduleReminder()
            }
        }
        viewModelScope.launch {
            MitraAlertStateBus.pendingAcceptance.collect { pending ->
                _uiState.update { it.copy(alertRequiresAcceptance = pending) }
            }
        }
        viewModelScope.launch {
            MitraAlertStateBus.openAlertRouteRequests.collect { route ->
                if (route.isNotBlank()) _navigationRequests.tryEmit(route)
            }
        }
        if (_uiState.value.caretakerAiMessages.isEmpty()) {
            postCaretakerAiBroadcast(
                "CLINICAL_NOTE",
                "Mitra AI Private Caretaker Channel ready. Today's medicines, schedule completions, distress/SOS alerts, and your live guidance to Dadaji appear here."
            )
        }
    }

    private fun activePreferredLanguage(snap: MitraUiState): String {
        if (snap.conversationHistory.isEmpty() && snap.lastUserQuery == "Namaste Mitra, how is my schedule today?") {
            return store.loadLastDetectedLanguage("English")
        }
        return aiRouter.detectElderSpokenLanguage(snap.selectedLanguage, snap.lastUserQuery, snap.conversationHistory)
    }

    private fun evaluateDueScheduleReminder() {
        val state = _uiState.value
        if (state.sosActive || state.sosCheckInActive) return
        val dueTask = state.routineTasks.firstOrNull { !it.completedToday && it.id !in state.reminderSilencedIds }
            ?: return
        viewModelScope.launch {
            val lang = activePreferredLanguage(state)
            val rawReminder = if (lang.equals("Hindi", ignoreCase = true)) {
                "दादाजी, यह आपका रिमाइंडर है: ${dueTask.title} (${dueTask.scheduledTime})। हो जाए तो 'हो गया' बोलिए।"
            } else {
                "Dadaji, gentle reminder: ${dueTask.title} (${dueTask.scheduledTime}). Say 'Hogaya' or 'It is done' when finished."
            }
            val reminderMsg = aiRouter.translateTextToLanguage(
                rawReminder,
                lang,
                state.offlineBunkerMode,
                state.runtimeGeminiKey
            )
            _uiState.update {
                it.copy(
                    activeReminderTask = dueTask,
                    lastSpokenReply = reminderMsg
                )
            }
            MitraVoiceBus.recordOutgoingSpeech(reminderMsg)
            bleManager.sendVoiceToHardware(reminderMsg)
            _spokenEvents.tryEmit(reminderMsg)
        }
    }

    private var lastAiVisionRunMs: Long = 0L

    private fun loadCachedOrSeededFallback() {
        val cached = store.loadBundle()
        if (cached != null) {
            applyBootstrapBundle(cached, connected = false, banner = "Loaded offline local cache")
        } else {
            // Seed baseline caretakers, family profiles, and prescriptions locally so real-device AI/vision works offline immediately
            _uiState.update {
                it.copy(
                    caretakers = listOf(
                        CaregiverProfile("cg_priya_01", "pat_dadaji_01", "Priya Sharma", "PRIMARY_DAUGHTER", "+919876543210", "priya.sharma@mitra.care", primaryContact = true),
                        CaregiverProfile("cg_sunita_02", "pat_dadaji_01", "Sunita Devi", "IN_HOME_CAREGIVER", "+919876500111", "sunita.care@mitra.care"),
                        CaregiverProfile("cg_dr_mehta_03", "pat_dadaji_01", "Dr. Arvind Mehta", "DOCTOR", "+919811100222", "dr.mehta@neuroclinic.in")
                    ),
                    familyMembers = listOf(
                        FamilyMember("fam_rahul_01", "pat_dadaji_01", "Rahul Verma", "Grandson", "Pune", "hash_rahu", "This is Rahul, your grandson from Pune.", "Visited last Sunday; talks about cricket."),
                        FamilyMember("fam_priya_01", "pat_dadaji_01", "Priya Sharma", "Daughter", "Lucknow", "hash_priy", "This is Priya, your daughter. She calls you every evening.", "Took you to Gomti Riverfront for tea."),
                        FamilyMember("fam_amit_01", "pat_dadaji_01", "Amit Verma", "Son-in-law", "Pune", "hash_amit", "This is Amit, Priya's husband.", "Celebrated Diwali together in Lucknow.")
                    ),
                    prescriptions = listOf(
                        Prescription("rx_telma_40", "pat_dadaji_01", "Telmisartan", "40mg", "MORNING", "After breakfast with water", "TELMISARTAN,TELMA,40,BP", true, false, 1, "Max safe dose: 80mg/day (1 tablet of 40mg per morning). Monitor dizziness."),
                        Prescription("rx_met_500", "pat_dadaji_01", "Metformin", "500mg", "NIGHT", "After dinner with water", "METFORMIN,GLYCOMET,500", true, false, 1, "Max safe dose: 1000mg/day. Take after food only.")
                    ),
                    routineTasks = store.loadRoutines().ifEmpty {
                        listOf(
                            RoutineTask("rt_morning_meds", "pat_dadaji_01", "Morning Telmisartan 40mg", "08:30 AM", "MEDICATION", "Take Telmisartan after breakfast", false, true, 0),
                            RoutineTask("rt_evening_walk", "pat_dadaji_01", "Evening Park Walk", "05:30 PM", "EXERCISE", "Walk with walking stick & pendant", false, false, 0)
                        )
                    },
                    householdObjects = listOf(
                        HouseholdObject("obj_glasses", "pat_dadaji_01", "Reading Glasses", "glasses,chashma,चश्मा", "On the wooden dining table beside the newspaper", "Living Room")
                    )
                )
            }
        }
    }

    fun toggleFrontBackCamera() {
        _uiState.update { it.copy(isFrontCamera = !it.isFrontCamera) }
    }

    fun updateBackendUrl(url: String) {
        store.saveBackendUrl(url)
        api = RetrofitClient.create(url)
        _uiState.update { it.copy(backendUrl = url) }
        syncWithBackend()
    }

    fun saveGeminiApiKey(key: String) {
        store.saveGeminiApiKey(key)
        _uiState.update { it.copy(runtimeGeminiKey = key.trim(), statusBanner = "Gemini AI API key updated") }
    }

    private val pendingTranslationLock = Any()
    private val pendingTranslationQueue = linkedSetOf<String>()
    private val attemptedTranslationKeys = mutableSetOf<String>()
    private var translationBatchJob: Job? = null

    fun effectiveUiLanguage(snap: MitraUiState = _uiState.value): AppUiLanguage {
        val chosen = AppUiLanguage.fromCode(snap.appUiLanguageCode)
        return if (chosen == AppUiLanguage.AUTO) {
            AppUiLanguage.fromVoiceLanguageName(snap.lastDetectedVoiceLanguage)
        } else {
            chosen
        }
    }

    fun setAppUiLanguage(lang: AppUiLanguage) {
        store.saveAppUiLanguage(lang.code)
        val syncedVoiceLabel = when (lang) {
            AppUiLanguage.HINDI -> "हिन्दी (hi-IN)"
            AppUiLanguage.ENGLISH -> "English (en-IN)"
            AppUiLanguage.AUTO -> "Hindi + English (Auto)"
            else -> _uiState.value.selectedLanguage
        }
        store.saveSelectedLanguage(syncedVoiceLabel)
        _uiState.update {
            it.copy(
                appUiLanguageCode = lang.code,
                selectedLanguage = syncedVoiceLabel,
                statusBanner = "Language: ${lang.nativeLabel}"
            )
        }
    }

    fun requestUiTranslation(englishText: String) {
        val snap = _uiState.value
        val target = effectiveUiLanguage(snap)
        if (target == AppUiLanguage.ENGLISH || englishText.isBlank()) return
        val cacheKey = "${target.code}::$englishText"
        if (snap.dynamicUiTranslations.containsKey(cacheKey)) return
        synchronized(pendingTranslationLock) {
            if (!attemptedTranslationKeys.add(cacheKey)) return
            pendingTranslationQueue.add(englishText)
        }
        if (translationBatchJob?.isActive == true) return
        translationBatchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(140L)
            while (true) {
                val batch: List<String> = synchronized(pendingTranslationLock) {
                    if (pendingTranslationQueue.isEmpty()) emptyList()
                    else {
                        val take = pendingTranslationQueue.take(18)
                        take.forEach { pendingTranslationQueue.remove(it) }
                        take
                    }
                }
                if (batch.isEmpty()) break
                val curSnap = _uiState.value
                val curTarget = effectiveUiLanguage(curSnap)
                if (curTarget == AppUiLanguage.ENGLISH) break
                val translated = aiRouter.translateBatchToLanguage(
                    texts = batch,
                    targetLanguage = curTarget.englishName,
                    offlineBunkerMode = curSnap.offlineBunkerMode,
                    runtimeGeminiKey = curSnap.runtimeGeminiKey
                )
                if (translated.isNotEmpty()) {
                    _uiState.update { cur ->
                        val merged = cur.dynamicUiTranslations.toMutableMap()
                        translated.forEach { (orig, trVal) ->
                            merged["${curTarget.code}::$orig"] = trVal
                        }
                        cur.copy(dynamicUiTranslations = merged)
                    }
                }
            }
        }
    }

    fun setLanguage(lang: String) {
        store.saveSelectedLanguage(lang)
        val uiCode = when {
            lang.contains("हिन्दी") || lang.contains("hi-IN") -> AppUiLanguage.HINDI.code
            lang.contains("English (en-IN)") -> AppUiLanguage.ENGLISH.code
            lang.contains("Auto", ignoreCase = true) -> AppUiLanguage.AUTO.code
            else -> _uiState.value.appUiLanguageCode
        }
        store.saveAppUiLanguage(uiCode)
        _uiState.update { it.copy(selectedLanguage = lang, appUiLanguageCode = uiCode) }
    }

    fun loginAsElder(): String {
        store.saveActiveRole("ELDER")
        _uiState.update { it.copy(activeRole = "ELDER") }
        return if (_uiState.value.hardwarePairedOnce || bleState.value.isConnected) "home" else "hardware_connect"
    }

    fun loginAsCaretaker(caretaker: CaregiverProfile): String {
        store.saveActiveRole("CARETAKER", caretaker.id)
        _uiState.update { it.copy(activeRole = "CARETAKER", activeCaretaker = caretaker) }
        val snap = _uiState.value
        val existingSummary = snap.dispatchedSosSummary ?: store.loadActiveSosAlert()
        if (existingSummary != null && !existingSummary.acceptedByCaretaker) {
            _uiState.update { it.copy(dispatchedSosSummary = existingSummary, alertRequiresAcceptance = true) }
            MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), existingSummary, snap.caretakers)
        }
        refreshCaretakerAlertsFromBackend()
        return if (snap.hardwarePairedOnce || bleState.value.isConnected) "caregiver_dashboard" else "hardware_connect"
    }

    fun logoutToLogin() {
        store.saveActiveRole("", null)
        _uiState.update { it.copy(activeRole = null, activeCaretaker = null) }
    }

    fun completeHardwareSetup(deviceName: String, cameraUrl: String, backendUrl: String, useHwCam: Boolean) {
        store.setHardwarePaired(true)
        store.saveHardwareCameraUrl(cameraUrl)
        if (backendUrl != _uiState.value.backendUrl) updateBackendUrl(backendUrl)
        bleManager.simulateHardwareConnected(deviceName)
        _uiState.update {
            it.copy(
                hardwarePairedOnce = true,
                hardwareCameraUrl = cameraUrl,
                useHardwareCameraFeed = useHwCam,
                statusBanner = "Connected to $deviceName"
            )
        }
        viewModelScope.launch {
            try { api.pairPendant(_uiState.value.patientId, mapOf("pendantUdid" to deviceName)) } catch (_: Exception) {}
        }
    }

    fun skipHardwareSetup() {
        store.setHardwarePaired(true)
        _uiState.update { it.copy(hardwarePairedOnce = true, statusBanner = "Running with Phone Sensors & Camera") }
    }

    fun setUseHardwareCameraFeed(useHardware: Boolean) {
        _uiState.update { it.copy(useHardwareCameraFeed = useHardware) }
    }

    fun toggleBackgroundVoiceService(context: Context, enable: Boolean) {
        if (enable) {
            MitraVoiceForegroundService.start(context)
            _uiState.update { it.copy(backgroundVoiceListening = true, statusBanner = "Silero VAD + Sherpa KWS + Gemini Live Active") }
            evaluateDueScheduleReminder()
        } else {
            MitraVoiceForegroundService.stop(context)
            _uiState.update { it.copy(backgroundVoiceListening = false, statusBanner = "Background AI Voice Paused") }
        }
    }

    fun setWakeWordGateEnabled(context: Context, enable: Boolean) {
        store.setWakeWordGateEnabled(enable)
        _uiState.update {
            it.copy(
                wakeWordGateEnabled = enable,
                statusBanner = if (enable) "Wake-Word Gate ON ('Hey Mitra' / 'Bachao')" else "Hands-Free Silero Neural VAD Active"
            )
        }
        if (_uiState.value.backgroundVoiceListening) {
            MitraVoiceForegroundService.refreshConfig(context)
        }
    }

    fun setGeminiLiveStreamingEnabled(context: Context, enable: Boolean) {
        store.setGeminiLiveStreamingEnabled(enable)
        _uiState.update {
            it.copy(
                geminiLiveStreamingEnabled = enable,
                statusBanner = if (enable) "Gemini Live WebSocket Streaming Enabled" else "Silero VAD + REST Hybrid Mode"
            )
        }
        if (_uiState.value.backgroundVoiceListening) {
            MitraVoiceForegroundService.refreshConfig(context)
        }
    }

    fun startDefaultSosListening(context: Context) {
        val hasAudioPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm && !_uiState.value.backgroundVoiceListening) {
            toggleBackgroundVoiceService(context, true)
        }
    }

    fun updateCurrentScreen(route: String) {
        if (_uiState.value.currentScreenRoute != route) {
            lastAutoSpokenFaceId = null
            lastAutoSpokenFaceMs = 0L
        }
        _uiState.update { it.copy(currentScreenRoute = route) }
    }

    fun simulateHardwareMicSpeech(spokenText: String) {
        bleManager.receiveSimulatedHardwareMic(spokenText)
    }

    fun syncWithBackend() {
        if (_uiState.value.offlineBunkerMode) {
            wsClient.disconnect()
            _uiState.update { it.copy(backendConnected = false, wsConnected = false, statusBanner = "BLE Bunker Mode (Offline)") }
            return
        }
        viewModelScope.launch {
            try {
                val bundle = api.getBootstrap(_uiState.value.patientId)
                store.saveBundle(bundle)
                applyBootstrapBundle(bundle, connected = true, banner = "Connected to Spring Boot + Gemini Hybrid")
                wsClient.connect(_uiState.value.backendUrl, _uiState.value.patientId)
                refreshCaretakerAlertsFromBackend()
                refreshDailyDigest()
                flushOfflineQueueIfNeeded()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        backendConnected = false,
                        statusBanner = "Offline / Local Cache Active (${e.javaClass.simpleName})"
                    )
                }
            }
        }
    }

    fun startBleScan() = bleManager.startScan()
    fun stopBleScan() = bleManager.stopScan()

    fun connectBlePendant(address: String) {
        bleManager.connectToDevice(address)
        store.setHardwarePaired(true)
        _uiState.update { it.copy(hardwarePairedOnce = true) }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val updated = api.pairPendant(_uiState.value.patientId, mapOf("pendantUdid" to address))
                    _uiState.update { it.copy(patient = updated) }
                } catch (_: Exception) {}
            }
        }
    }

    fun sendPendantLed(led: PendantLedState) = bleManager.sendLedCommand(led)

    override fun onCleared() {
        wsClient.disconnect()
        bleManager.disconnect()
        super.onCleared()
    }

    private fun applyBootstrapBundle(bundle: PatientBootstrapBundle, connected: Boolean, banner: String) {
        store.saveRoutines(bundle.routineTasks)
        val takenCount = bundle.prescriptions.count { it.takenToday }
        val totalCount = bundle.prescriptions.size
        val medPct = if (totalCount > 0) kotlin.math.round((takenCount * 1000.0) / totalCount) / 10.0 else 0.0
        _uiState.update { cur ->
            val caretakersList = if (bundle.caretakers.isNotEmpty()) bundle.caretakers else cur.caretakers
            val savedCaretakerId = store.getActiveCaretakerId()
            val matchedCaretaker = caretakersList.firstOrNull { it.id == savedCaretakerId } ?: cur.activeCaretaker ?: caretakersList.firstOrNull()
            cur.copy(
                backendConnected = connected,
                patient = bundle.patient,
                currentRoom = bundle.patient.currentRoom,
                batteryPercent = bundle.patient.batteryPercent,
                config = bundle.guardrailConfig ?: HybridGuardrailConfig(),
                familyMembers = bundle.familyMembers,
                memoryCards = bundle.memoryCards,
                prescriptions = bundle.prescriptions,
                medicationLogs = bundle.medicationLogs,
                householdObjects = bundle.householdObjects,
                routineTasks = bundle.routineTasks,
                geofences = bundle.geofences,
                landmarks = bundle.landmarks,
                voiceNotes = bundle.voiceNotes,
                caretakers = caretakersList,
                activeCaretaker = matchedCaretaker,
                sopDefinitions = if (bundle.sopDefinitions.isNotEmpty()) bundle.sopDefinitions else cur.sopDefinitions,
                dailyDigest = cur.dailyDigest.copy(
                    totalVerifiedDoses = takenCount,
                    totalPrescribedDoses = totalCount,
                    medicationAdherencePct = medPct
                ),
                statusBanner = banner
            )
        }
    }

    fun toggleOfflineBunkerMode(enabled: Boolean) {
        _uiState.update {
            it.copy(
                offlineBunkerMode = enabled,
                statusBanner = if (enabled) "BLE Bunker Mode: Strictly On-Device" else "Hybrid Cloud + On-Device Mode"
            )
        }
        if (!enabled) syncWithBackend() else wsClient.disconnect()
    }

    fun askVoiceAssistant(query: String, onReply: (String) -> Unit = {}, isManualInput: Boolean = true) {
        if (!isManualInput && MitraVoiceBus.isBlockedOrEcho(query)) return
        val state = _uiState.value
        val updatedRepetition = if (query.equals(state.lastUserQuery, ignoreCase = true)) state.repetitionCounter + 1 else state.repetitionCounter

        // If SOS check-in or Active SOS is on screen and elder speaks OK/Safe OR Help:
        if (state.sosCheckInActive || state.sosActive) {
            val q = query.lowercase()
            val isOkOrCancel = listOf("fine", "ok", "okay", "theek", "thik", "safe", "cancel", "no problem", "stop sos", "band karo", "ठीक", "सुरक्षित", "बंद", "रोको").any { q.contains(it) }
            val isHelpNeeded = listOf("no", "hurt", "help", "gir", "pain", "bachao", "madad", "sos", "doctor", "ambulance", "मदद", "बचाओ", "दर्द", "गिर", "नहीं").any { q.contains(it) }
            if (isOkOrCancel) {
                cancelSos()
                val okReply = if (q.any { it in '\u0900'..'\u097F' } || q.contains("theek") || q.contains("band")) {
                    "अच्छा हुआ आप ठीक हैं दादाजी। अलार्म बंद कर दिया गया है।"
                } else {
                    "Glad you are safe, Dadaji. SOS alarm stopped."
                }
                MitraVoiceBus.recordOutgoingSpeech(okReply)
                bleManager.sendVoiceToHardware(okReply)
                _spokenEvents.tryEmit(okReply)
                onReply(okReply)
                return
            } else if (isHelpNeeded) {
                _uiState.update { it.copy(lastUserQuery = query) }
                if (state.sosCheckInActive) {
                    triggerSosEmergency(state.activeSosSopCode ?: AlertSopCode.SOP_02_VOICE_DISTRESS_SOS.code, 4.0, onReply)
                } else {
                    postCaretakerAiBroadcast("ALERT_BROADCAST", "ELDER VOICE DURING ACTIVE SOS: \"$query\"")
                    val updatedSummary = state.dispatchedSosSummary?.copy(
                        lastMessage = query,
                        alertReason = "${state.dispatchedSosSummary.alertReason} • Elder voice: \"$query\""
                    )
                    if (updatedSummary != null) {
                        store.saveActiveSosAlert(updatedSummary)
                        _uiState.update { it.copy(dispatchedSosSummary = updatedSummary, alertRequiresAcceptance = true) }
                        MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), updatedSummary, state.caretakers)
                    }
                    val helpReply = if (q.any { it in '\u0900'..'\u097F' } || q.contains("madad") || q.contains("bachao")) {
                        "चिंता मत कीजिए दादाजी, मैंने आपकी आवाज़ और लाइव लोकेशन प्रिया को भेज दी है। मदद आ रही है।"
                    } else {
                        "Stay calm Dadaji, I have sent your message and live location to Priya. Help is on the way."
                    }
                    MitraVoiceBus.recordOutgoingSpeech(helpReply)
                    bleManager.sendVoiceToHardware(helpReply)
                    _spokenEvents.tryEmit(helpReply)
                    onReply(helpReply)
                }
                return
            }
        }

        val detectedQueryLang = aiRouter.detectElderSpokenLanguage("Auto", query, emptyList())
        store.saveLastDetectedLanguage(detectedQueryLang)
        _uiState.update { it.copy(lastDetectedVoiceLanguage = detectedQueryLang) }

        if (state.safeReturnStabilized) {
            val qLow = query.lowercase()
            if (listOf("reached", "arrived", "next", "aa gaya", "pahunch", "aage", "आ गया", "पहुँच", "आगे").any { qLow.contains(it) }) {
                advanceNavigationStep(onReply)
                return
            }
        }

        _uiState.update { it.copy(isProcessingAi = true, lastUserQuery = query, repetitionCounter = updatedRepetition) }
        bleManager.sendLedCommand(PendantLedState.CYAN_THINKING)

        viewModelScope.launch {
            val history = state.conversationHistory + "Dadaji: $query"
            val externalSnap = MitraScreenBridge.captureLiveScreen()
            val result = aiRouter.answerVoiceQuery(
                query = query,
                currentRoom = state.currentRoom,
                offlineBunkerMode = state.offlineBunkerMode,
                familyMembers = state.familyMembers,
                memoryCards = state.memoryCards,
                objects = state.householdObjects,
                routines = state.routineTasks,
                prescriptions = state.prescriptions,
                conversationHistory = history,
                runtimeGeminiKey = state.runtimeGeminiKey,
                backendApi = if (state.offlineBunkerMode) null else api,
                patientId = state.patientId,
                currentAppScreen = state.currentScreenRoute,
                externalScreenContext = externalSnap,
                activeCaretakerGuidance = state.activeCaretakerGuidancePrompt
            )

            // Execute Agentic App Operation requested by AI
            val preMedCount = state.prescriptions.size
            val preFamCount = state.familyMembers.size
            val actionBadge = executeVoiceAction(result, query)

            val scrubbed = aiRouter.scrubToAnonymizedEvent(query, result, updatedRepetition)
            dispatchOrQueueAnonymizedEvent(scrubbed)

            if (updatedRepetition >= 3 || result.vocalEmotion != VocalEmotionState.CALM) {
                postCaretakerAiBroadcast(
                    "CLINICAL_NOTE",
                    "Elder concern detected (${result.vocalEmotion.name}, repeats=$updatedRepetition): Dadaji asked \"$query\" in ${state.currentRoom}."
                )
            }

            // Real-time background post-condition verifier ensures action mutated state cleanly
            scheduleRealTimeVerification(result, query, preMedCount, preFamCount)

            val nextHistory = (history + "Mitra: ${result.responseText}").takeLast(12)
            _uiState.update {
                it.copy(
                    isProcessingAi = false,
                    lastAiEngine = result.engineLabel,
                    lastAiOnDevice = result.isOnDevice,
                    lastAiLatencyMs = result.latencyMs,
                    lastVocalEmotion = result.vocalEmotion,
                    lastSpokenReply = result.responseText,
                    conversationHistory = nextHistory,
                    lastExecutedVoiceAction = actionBadge
                )
            }
            // Record spoken words BEFORE emitting so continuous mic ignores Mitra's own speaker output
            MitraVoiceBus.recordOutgoingSpeech(result.responseText)
            // Bi-directional return audio to connected ESP32 hardware speaker + local TTS
            bleManager.sendVoiceToHardware(result.responseText)
            bleManager.sendLedCommand(PendantLedState.OFF)
            _spokenEvents.tryEmit(result.responseText)
            onReply(result.responseText)
        }
    }

    private suspend fun executeVoiceAction(result: AiExecutionResult, rawQuery: String): String? {
        return when (result.intentAction) {
            VoiceAppAction.COMPLETE_ROUTINE -> {
                val target = _uiState.value.activeReminderTask
                    ?: _uiState.value.routineTasks.firstOrNull { !it.completedToday }
                if (target != null) {
                    if (!_uiState.value.offlineBunkerMode) {
                        try { api.completeRoutine(_uiState.value.patientId, target.id) } catch (_: Exception) {}
                    }
                    _uiState.update { s ->
                        val nextRoutines = s.routineTasks.map { if (it.id == target.id) it.copy(completedToday = true) else it }
                        store.saveRoutines(nextRoutines)
                        s.copy(
                            routineTasks = nextRoutines,
                            activeReminderTask = null,
                            reminderSilencedIds = s.reminderSilencedIds + target.id
                        )
                    }
                    postCaretakerAiBroadcast("SCHEDULE_UPDATE", "Schedule task completed by Dadaji ('Hogaya'): ${target.title} (${target.scheduledTime}).")
                    "Stopped Reminder: ${target.title} marked Hogaya"
                } else {
                    _uiState.update { it.copy(activeReminderTask = null) }
                    "Reminders silenced"
                }
            }
            VoiceAppAction.EDIT_MEDICINE_SLOT -> {
                val slot = result.scheduleMutationSlot.ifBlank { "NIGHT" }
                val targetRx = _uiState.value.prescriptions.firstOrNull { rx ->
                    rawQuery.contains(rx.medicineName, ignoreCase = true)
                } ?: _uiState.value.prescriptions.firstOrNull()
                if (targetRx != null) {
                    val updated = targetRx.copy(timingSlot = slot)
                    updatePrescriptionSchedule(updated)
                    postCaretakerAiBroadcast("MED_UPDATE", "Medicine schedule shifted: ${targetRx.medicineName} -> $slot.")
                    "Schedule Edited: ${targetRx.medicineName} -> $slot"
                } else null
            }
            VoiceAppAction.DELETE_MEDICINE -> {
                val hint = result.actionParameter.ifBlank { rawQuery }
                val deleted = deletePrescriptionByNameOrId(hint)
                _navigationRequests.tryEmit("caregiver_meds")
                if (deleted != null) {
                    postCaretakerAiBroadcast("MED_UPDATE", "Removed medicine from schedule: ${deleted.medicineName} ${deleted.dosage}.")
                    "Deleted Medicine: ${deleted.medicineName}"
                } else {
                    "Could not find medicine matching '$hint' to delete"
                }
            }
            VoiceAppAction.ADD_MEDICINE -> {
                val raw = result.actionParameter.ifBlank { rawQuery }
                    .replace(Regex("^(add|create|new)\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("\\b(medicine|tablet|pill|to schedule|in schedule)\\b", RegexOption.IGNORE_CASE), "")
                    .trim()
                val words = raw.split(Regex("\\s+")).filter { it.isNotBlank() }
                val medName = words.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "Vitamin D3"
                val dose = words.firstOrNull { it.contains("mg", true) || it.contains("ml", true) } ?: "1 tablet"
                val slot = when {
                    rawQuery.contains("night", true) -> "NIGHT"
                    rawQuery.contains("afternoon", true) -> "AFTERNOON"
                    else -> "MORNING"
                }
                addPrescription(medName, dose, slot, "After meal with water", medName.uppercase())
                _navigationRequests.tryEmit("caregiver_meds")
                postCaretakerAiBroadcast("MED_UPDATE", "Added medicine to schedule: $medName $dose [$slot].")
                "Added Medicine: $medName ($slot)"
            }
            VoiceAppAction.TOGGLE_MED_TAKEN -> {
                val targetRx = _uiState.value.prescriptions.firstOrNull { rx ->
                    rawQuery.contains(rx.medicineName, ignoreCase = true) || !rx.takenToday
                } ?: _uiState.value.prescriptions.firstOrNull()
                if (targetRx != null) {
                    togglePrescriptionTaken(targetRx.id)
                    postCaretakerAiBroadcast("MED_UPDATE", "${targetRx.medicineName} ${targetRx.dosage} marked ${if (!targetRx.takenToday) "TAKEN" else "PENDING"} today.")
                    "Marked ${targetRx.medicineName} taken"
                } else null
            }
            VoiceAppAction.ADD_KNOWN_PERSON -> {
                val raw = result.actionParameter.ifBlank { rawQuery }
                val parsedParts = raw.split("|").map { it.trim() }.filter { it.isNotBlank() }
                val (pName, pRel, pCity) = if (parsedParts.size >= 2) {
                    Triple(parsedParts[0], parsedParts[1], parsedParts.getOrElse(2) { "Home" })
                } else {
                    val cleaned = rawQuery
                        .replace(Regex("(add|save|register|new|person|known|family|profile|to saved people|in saved people)", RegexOption.IGNORE_CASE), " ")
                        .replace(Regex("\\s+"), " ").trim()
                    val splitAs = cleaned.split(Regex("\\s+as\\s+", RegexOption.IGNORE_CASE))
                    val name = splitAs.firstOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: "Family Visitor"
                    val rel = splitAs.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } ?: "Relative"
                    Triple(name, rel, "Lucknow")
                }
                addFamilyMember(pName, pRel, pCity, "This is $pName, your $pRel from $pCity.")
                _navigationRequests.tryEmit("caregiver_faces")
                postCaretakerAiBroadcast("SCHEDULE_UPDATE", "Saved new known person profile: $pName ($pRel).")
                "Added Person: $pName ($pRel)"
            }
            VoiceAppAction.SCAN_MEDICINE -> {
                _navigationRequests.tryEmit("medicine")
                "Opened Medicine Scanner"
            }
            VoiceAppAction.IDENTIFY_FACE_IN_VIEW -> {
                _navigationRequests.tryEmit("face")
                val snap = _uiState.value
                val hasSavedPhotos = snap.familyMembers.any { !it.photoBase64.isNullOrBlank() }
                val inView = snap.liveVisionSummary.matchedMember
                if (!hasSavedPhotos) {
                    val emptyMsg = "The Saved People folder is empty with no photos yet. Please add a person with a photo first."
                    _spokenEvents.tryEmit(emptyMsg)
                } else if (inView != null) {
                    runDiscreetFaceWhisper(inView, 0.96)
                } else if (snap.liveVisionSummary.boxes.any { it.category == "PERSON" }) {
                    val unknownMsg = "I don't know this person. They do not match anyone in your Saved People photos."
                    _spokenEvents.tryEmit(unknownMsg)
                }
                "Opened Who's This Live Camera"
            }
            VoiceAppAction.NAVIGATE -> {
                if (result.targetRoute.isNotBlank()) {
                    _navigationRequests.tryEmit(result.targetRoute)
                    "Opened ${result.targetRoute}"
                } else null
            }
            VoiceAppAction.GO_BACK -> {
                _navigationRequests.tryEmit("__BACK__")
                "Going back"
            }
            VoiceAppAction.TRIGGER_SAFE_RETURN -> {
                activateSafeReturnCoPilot("ROAD_OR_WANDERING_PANIC")
                "SOP-03 Camera Safety Check & Safe Return Started"
            }
            VoiceAppAction.ACCEPT_ALERT -> {
                acceptAlertAsCaretaker()
                "Caretaker Accepted Alert"
            }
            VoiceAppAction.TRIGGER_DISTRESS_CHECK -> {
                triggerFallOrDistressCheckIn(AlertSopCode.SOP_02_VOICE_DISTRESS_SOS.code, 0.0)
                "SOP-02 Distress Check-In Opened"
            }
            VoiceAppAction.READ_SCREEN -> {
                val snap = MitraScreenBridge.captureLiveScreen()
                if (snap != null) "Read Screen: ${snap.appLabel}" else "Enable Cross-App Screen Helper in Profile"
            }
            VoiceAppAction.TAP_SCREEN_ELEMENT -> {
                val target = result.actionParameter.trim()
                val ok = when (target) {
                    "scroll_down" -> MitraScreenBridge.scrollScreen(true)
                    "scroll_up" -> MitraScreenBridge.scrollScreen(false)
                    "phone_home" -> MitraScreenBridge.goPhoneHome()
                    else -> if (target.isNotBlank()) MitraScreenBridge.clickElementByVoice(target) else false
                }
                if (ok) "Screen Action: $target" else "Enable Screen Helper in Profile to tap '$target'"
            }
            VoiceAppAction.OPEN_PHONE_APP -> {
                val appQuery = result.actionParameter.ifBlank { rawQuery }
                val (ok, msg) = MitraScreenBridge.launchExternalApp(getApplication(), appQuery)
                if (ok) msg else "Could not open app ($appQuery)"
            }
            VoiceAppAction.CALL_PERSON -> {
                val who = result.actionParameter.ifBlank { rawQuery }.lowercase()
                val matchedCaretaker = _uiState.value.caretakers.firstOrNull {
                    who.contains(it.fullName.substringBefore(" ").lowercase()) ||
                        (who.contains("doctor") && it.role.equals("DOCTOR", ignoreCase = true)) ||
                        (who.contains("daughter") && it.role.contains("DAUGHTER", ignoreCase = true))
                }
                val phone = matchedCaretaker?.phone ?: _uiState.value.patient.emergencyPhone
                val name = matchedCaretaker?.fullName ?: _uiState.value.patient.caregiverName
                MitraScreenBridge.dialPhoneNumber(getApplication(), phone)
                "Dialing $name ($phone)"
            }
            VoiceAppAction.NONE -> null
        }
    }

    private var lastAutoSpokenFaceId: String? = null
    private var lastAutoSpokenFaceMs: Long = 0L
    private var lastSafetyNarrationMs: Long = 0L
    private var lastSafetyNarrationState: String? = null
    private var safeReturnCheckStartedMs: Long = 0L
    private var consecutiveEmptyFaceFrames: Int = 0
    private var lastAiPersonResultMs: Long = 0L
    private var lastAiPersonBox: DetectedBoundingBox? = null
    private val fastVisionInFlight = AtomicBoolean(false)
    private val aiVisionInFlight = AtomicBoolean(false)

    // Live Camera Frame Processing (CameraX + ML Kit Fast Face Boxes + Gemini Multimodal Threat & Person AI)
    fun processLiveCameraFrame(bitmap: Bitmap) {
        if (!fastVisionInFlight.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val stateSnap = _uiState.value
                val fastSummary = MitraVisionAnalyzer.detectFacesFast(bitmap, stateSnap.familyMembers, stateSnap.isFrontCamera)
                val fastPersonFound = fastSummary.boxes.any { it.category == "PERSON" }

                if (!fastPersonFound) {
                    consecutiveEmptyFaceFrames++
                } else {
                    consecutiveEmptyFaceFrames = 0
                }
                val frameNow = System.currentTimeMillis()
                val recentAiBox = lastAiPersonBox?.takeIf { frameNow - lastAiPersonResultMs < 3_500L }

                // Always update live bounding boxes immediately on each analyzed frame without wiping recent AI match/confidence
                _uiState.update { s ->
                    val matched = fastSummary.matchedMember
                    val existingAiBoxes = s.liveVisionSummary.boxes
                    val updatedFastBoxes = if (fastPersonFound && recentAiBox != null && matched == null) {
                        fastSummary.boxes.mapIndexed { idx, fastBox ->
                            if (idx == 0 && fastBox.category == "PERSON") {
                                val blendedConf = (recentAiBox.confidence * 0.65f + fastBox.confidence * 0.35f).coerceIn(0.40f, 0.99f)
                                fastBox.copy(label = recentAiBox.label, confidence = blendedConf)
                            } else fastBox
                        }
                    } else {
                        fastSummary.boxes
                    }
                    val mergedBoxes = when {
                        fastPersonFound -> updatedFastBoxes + existingAiBoxes.filter { it.isHazard }.take(2)
                        existingAiBoxes.any { it.category == "PERSON" } && consecutiveEmptyFaceFrames < 2 -> existingAiBoxes
                        else -> existingAiBoxes.filter { it.isHazard }.take(2)
                    }
                    s.copy(
                        liveVisionSummary = fastSummary.copy(
                            boxes = mergedBoxes,
                            matchedMember = matched ?: if (consecutiveEmptyFaceFrames < 2) s.liveVisionSummary.matchedMember else null,
                            hazardLabel = s.liveVisionSummary.hazardLabel
                        ),
                        lastCapturedBitmap = bitmap,
                        lastFaceMatch = when {
                            matched != null -> FaceMatchResult(
                                memberName = matched.name,
                                relationship = matched.relationship,
                                confidence = fastSummary.boxes.firstOrNull()?.confidence?.toDouble() ?: 0.90,
                                isUncertain = false,
                                whisperText = "${matched.whisperSummary ?: ""} ${matched.sharedMemories ?: ""}".trim(),
                                engineLabel = "MLKIT_FACE_DETECTOR_ON_DEVICE",
                                latencyMs = 28L
                            )
                            fastPersonFound && recentAiBox != null && s.lastFaceMatch != null -> s.lastFaceMatch.copy(
                                confidence = (updatedFastBoxes.firstOrNull()?.confidence ?: recentAiBox.confidence).toDouble()
                            )
                            fastPersonFound || consecutiveEmptyFaceFrames >= 2 -> null
                            else -> s.lastFaceMatch
                        }
                    )
                }

                // Reset auto-spoken face tracker when person steps away so returning or next person speaks right away!
                if (consecutiveEmptyFaceFrames >= 2 && !_uiState.value.liveVisionSummary.boxes.any { it.category == "PERSON" }) {
                    lastAutoSpokenFaceId = null
                    lastAiPersonBox = null
                }

                // Speak fast on-device identity immediately while Who's This screen is active (and repeat periodically while person stays in front)
                val now = System.currentTimeMillis()
                val curState = _uiState.value
                val onFaceScreen = curState.currentScreenRoute == "face"
                if (onFaceScreen && !curState.safeReturnCameraChecking && fastPersonFound &&
                    (fastSummary.noSavedFacesYet || fastSummary.matchedMember != null)
                ) {
                    val fastKey = if (fastSummary.noSavedFacesYet) "EMPTY_FOLDER" else fastSummary.matchedMember!!.id
                    if (fastKey != lastAutoSpokenFaceId || now - lastAutoSpokenFaceMs >= 7_000L) {
                        lastAutoSpokenFaceId = fastKey
                        lastAutoSpokenFaceMs = now
                        val fastSpoken = buildFaceAnnouncementText(
                            matchedMember = fastSummary.matchedMember,
                            noSavedFacesYet = fastSummary.noSavedFacesYet,
                            state = curState
                        )
                        emitIdentitySpeechIfNotSpeaking(fastSpoken)
                    }
                }

                // Periodically (~2.5s) inspect full frame via Firebase AI Logic / Gemini 3.1 for multi-angle People + conditional Safety Scan
                if (now - lastAiVisionRunMs >= 2500L && aiVisionInFlight.compareAndSet(false, true)) {
                    lastAiVisionRunMs = now
                    viewModelScope.launch {
                        try {
                            val latestSnap = _uiState.value
                            val prevHazard = latestSnap.liveVisionSummary.hazardLabel
                            val safetyScanEnabled = latestSnap.safePlaceDetectionActive || latestSnap.safeReturnCoPilotActive
                            val aiSummary = aiRouter.inspectCameraFrameWithAi(
                                bitmap = bitmap,
                                registeredFamily = latestSnap.familyMembers,
                                existingFaceBoxes = fastSummary.boxes,
                                enableHazardDetection = safetyScanEnabled,
                                offlineBunkerMode = latestSnap.offlineBunkerMode,
                                runtimeGeminiKey = latestSnap.runtimeGeminiKey
                            )
                            val aiPerson = aiSummary.boxes.firstOrNull { !it.isHazard && it.category == "PERSON" }
                            if (aiPerson != null) {
                                lastAiPersonBox = aiPerson
                                lastAiPersonResultMs = System.currentTimeMillis()
                            }
                            _uiState.update { s ->
                                val matched = aiSummary.matchedMember
                                s.copy(
                                    liveVisionSummary = aiSummary,
                                    lastFaceMatch = if (matched != null) {
                                        FaceMatchResult(
                                            memberName = matched.name,
                                            relationship = matched.relationship,
                                            confidence = aiSummary.boxes.firstOrNull { !it.isHazard }?.confidence?.toDouble() ?: 0.93,
                                            isUncertain = false,
                                            whisperText = "${matched.whisperSummary ?: ""} ${matched.sharedMemories ?: ""}".trim(),
                                            engineLabel = "HYBRID_GEMINI_VISION",
                                            latencyMs = 120L
                                        )
                                    } else null
                                )
                            }

                            val postState = _uiState.value
                            val matchedMember = aiSummary.matchedMember
                            val personInFrame = aiSummary.boxes.any { it.category == "PERSON" } || fastPersonFound
                            if (postState.currentScreenRoute == "face" && !postState.safeReturnCameraChecking && personInFrame) {
                                val aiNow = System.currentTimeMillis()
                                val key = when {
                                    aiSummary.noSavedFacesYet -> "EMPTY_FOLDER"
                                    matchedMember != null -> matchedMember.id
                                    else -> "UNKNOWN_PERSON"
                                }
                                if (key != lastAutoSpokenFaceId || aiNow - lastAutoSpokenFaceMs >= 7_000L) {
                                    lastAutoSpokenFaceId = key
                                    lastAutoSpokenFaceMs = aiNow
                                    val spokenIdentity = buildFaceAnnouncementText(
                                        matchedMember = matchedMember,
                                        noSavedFacesYet = aiSummary.noSavedFacesYet,
                                        state = postState
                                    )
                                    emitIdentitySpeechIfNotSpeaking(spokenIdentity)
                                }
                            }

                            if (safetyScanEnabled && aiSummary.hazardLabel != null && aiSummary.hazardLabel != prevHazard) {
                                val hazardType = when {
                                    aiSummary.hazardLabel.contains("SHARP") -> "SHARP_OBJECT"
                                    aiSummary.hazardLabel.contains("BALCONY") || aiSummary.hazardLabel.contains("HEIGHT") -> "BALCONY_EDGE"
                                    else -> "ROAD_TRAFFIC"
                                }
                                lastSafetyNarrationState = "UNSAFE:${aiSummary.hazardLabel}"
                                lastSafetyNarrationMs = System.currentTimeMillis()
                                evaluateVisionHazard(hazardType, bitmap)
                            } else if (safetyScanEnabled && postState.currentScreenRoute == "face") {
                                val safeBox = aiSummary.boxes.firstOrNull { it.category == "SAFE_AREA" }
                                val hazardBox = aiSummary.boxes.firstOrNull { it.isHazard }
                                val curStateKey = if (hazardBox != null) "UNSAFE:${hazardBox.label}" else "SAFE"
                                val narNow = System.currentTimeMillis()
                                if (curStateKey != lastSafetyNarrationState || narNow - lastSafetyNarrationMs >= 6_500L) {
                                    lastSafetyNarrationState = curStateKey
                                    lastSafetyNarrationMs = narNow
                                    val lang = activePreferredLanguage(postState)
                                    val isHindi = lang.equals("Hindi", ignoreCase = true)
                                    val pct = ((hazardBox?.confidence ?: safeBox?.confidence ?: 0.93f) * 100).toInt()
                                    val narration = if (hazardBox != null) {
                                        if (isHindi) "सावधान दादाजी! जगह सुरक्षित नहीं है: ${hazardBox.label} ($pct% सटीकता)। कृपया दूर हटिए।"
                                        else "Warning Dadaji! Not safe: ${hazardBox.label} ($pct% confidence). Please step back safely."
                                    } else {
                                        if (isHindi) "आसपास की जगह सुरक्षित है ($pct% सटीकता), कोई धारदार वस्तु या ख़तरा नहीं है।"
                                        else "Surroundings look safe ($pct% accuracy), no sharp objects or road danger detected."
                                    }
                                    val translatedNarration = aiRouter.translateTextToLanguage(
                                        narration,
                                        lang,
                                        postState.offlineBunkerMode,
                                        postState.runtimeGeminiKey
                                    )
                                    emitIdentitySpeechIfNotSpeaking(translatedNarration)
                                }
                                if (postState.safeReturnCameraChecking && aiSummary.hazardLabel == null && now - safeReturnCheckStartedMs >= 3500L) {
                                    confirmSafeOffRoadAndGuideHome()
                                }
                            }
                        } finally {
                            aiVisionInFlight.set(false)
                        }
                    }
                }
            } finally {
                fastVisionInFlight.set(false)
            }
        }
    }

    private fun buildFaceAnnouncementText(
        matchedMember: FamilyMember?,
        noSavedFacesYet: Boolean,
        state: MitraUiState
    ): String {
        val lang = activePreferredLanguage(state)
        val useHindi = lang.equals("Hindi", ignoreCase = true)
        return when {
            noSavedFacesYet -> if (useHindi) {
                "दादाजी, आपके सामने कोई व्यक्ति है, लेकिन सेव किए गए लोगों का फ़ोल्डर अभी खाली है। कृपया फोटो जोड़ें।"
            } else {
                "Dadaji, someone is in front of you, but the Saved People folder is empty. Please ask your caretaker to add saved photos."
            }
            matchedMember != null -> if (useHindi) {
                "आपके सामने ${matchedMember.name} हैं, आपके ${matchedMember.relationship}। ${matchedMember.whisperSummary ?: ""}".trim()
            } else {
                "In front of you is ${matchedMember.name}, your ${matchedMember.relationship} from ${matchedMember.city ?: "home"}. ${matchedMember.whisperSummary ?: ""}".trim()
            }
            else -> if (useHindi) {
                "दादाजी, मैं इस व्यक्ति को नहीं पहचानता। यह आपकी सेव लिस्ट में नहीं हैं।"
            } else {
                "I don't know this person, Dadaji. They are not in your Saved People folder."
            }
        }
    }

    private fun emitIdentitySpeechIfNotSpeaking(spokenIdentity: String) {
        if (spokenIdentity.isBlank()) return
        if (MitraVoiceBus.isTtsSpeakingOrCoolingDown()) return
        MitraVoiceBus.recordOutgoingSpeech(spokenIdentity)
        bleManager.sendVoiceToHardware(spokenIdentity)
        _spokenEvents.tryEmit(spokenIdentity)
    }

    fun scanMedicineFromCamera(bitmap: Bitmap?, fallbackOcrText: String, slot: String, onReply: (String) -> Unit = {}) {
        _uiState.update { it.copy(isProcessingAi = true) }
        viewModelScope.launch {
            val extractedOcr = if (bitmap != null) {
                MitraVisionAnalyzer.extractOcrFromBitmap(bitmap).ifBlank { fallbackOcrText }
            } else {
                fallbackOcrText
            }
            verifyMedicationStripInternal(extractedOcr, slot, bitmap, onReply)
        }
    }

    fun runDiscreetFaceWhisper(
        member: FamilyMember,
        simulatedConfidence: Double,
        snapshot: Bitmap? = null,
        onReply: (String) -> Unit = {}
    ) {
        val threshold = _uiState.value.config.faceConfidenceThreshold
        val uncertain = simulatedConfidence < threshold
        _uiState.update { it.copy(isProcessingAi = true) }

        viewModelScope.launch {
            val prompt = if (uncertain) {
                "Face confidence is $simulatedConfidence (below $threshold). Ask politely in 1 sentence if this is ${member.name}."
            } else {
                "Privately tell Dadaji in 2 warm sentences who this person is: ${member.name} (${member.relationship}). Memory: ${member.whisperSummary} ${member.sharedMemories}"
            }

            val aiRes = aiRouter.runHybridPrompt(
                tier = MitraRouteTier.ONLY_ON_DEVICE,
                prompt = prompt,
                bitmap = snapshot,
                offlineBunkerMode = _uiState.value.offlineBunkerMode,
                runtimeGeminiKey = _uiState.value.runtimeGeminiKey
            ) {
                if (uncertain) {
                    "That looks like it might be ${member.name}. Is that ${member.name}?"
                } else {
                    "${member.whisperSummary ?: "This is ${member.name}, your ${member.relationship}."} ${member.sharedMemories ?: ""}".trim()
                }
            }

            val match = FaceMatchResult(
                memberName = member.name,
                relationship = member.relationship,
                confidence = simulatedConfidence,
                isUncertain = uncertain,
                whisperText = aiRes.responseText,
                engineLabel = aiRes.engineLabel,
                latencyMs = aiRes.latencyMs
            )

            dispatchOrQueueAnonymizedEvent(
                AnonymizedEventRequest(
                    intentCategory = "FACE_IDENTITY_QUERY",
                    agitationLevel = "CALM",
                    repetitionCountToday = _uiState.value.repetitionCounter,
                    aiEngineUsed = aiRes.engineLabel,
                    latencyMs = aiRes.latencyMs,
                    summaryNote = "On-device face whisper; zero image bytes uploaded."
                )
            )

            _uiState.update {
                it.copy(
                    isProcessingAi = false,
                    lastFaceMatch = match,
                    lastAiEngine = aiRes.engineLabel,
                    lastAiOnDevice = true,
                    lastAiLatencyMs = aiRes.latencyMs,
                    lastSpokenReply = aiRes.responseText
                )
            }
            bleManager.sendVoiceToHardware(aiRes.responseText)
            _spokenEvents.tryEmit(aiRes.responseText)
            onReply(aiRes.responseText)
        }
    }

    fun verifyMedicationStrip(
        ocrText: String,
        currentSlot: String,
        snapshot: Bitmap? = null,
        onReply: (String) -> Unit = {}
    ) {
        _uiState.update { it.copy(isProcessingAi = true) }
        viewModelScope.launch {
            verifyMedicationStripInternal(ocrText, currentSlot, snapshot, onReply)
        }
    }

    private suspend fun verifyMedicationStripInternal(
        ocrText: String,
        currentSlot: String,
        snapshot: Bitmap?,
        onReply: (String) -> Unit
    ) {
        val snap = _uiState.value
        val preferredLang = activePreferredLanguage(snap)
        val onlineAiResult = if (!snap.offlineBunkerMode) {
            aiRouter.inspectMedicineWithInternetAi(
                bitmap = snapshot,
                ocrText = ocrText,
                currentSlot = currentSlot,
                prescriptions = snap.prescriptions,
                preferredLanguage = preferredLang,
                offlineBunkerMode = snap.offlineBunkerMode,
                runtimeGeminiKey = snap.runtimeGeminiKey
            )
        } else null

        val req = MedVerifyRequest(
            ocrExtractedText = onlineAiResult?.matchedMedicine?.takeIf { it.isNotBlank() } ?: ocrText,
            currentSlot = currentSlot,
            aiInferencePath = if (onlineAiResult != null) "GEMINI_ONLINE_CLINICAL_VISION" else "LOCAL_GUARDRAIL",
            latencyMs = 180L
        )

        val rawResponse = if (onlineAiResult != null) {
            // Also log verification to backend silently when online
            if (!snap.offlineBunkerMode) {
                viewModelScope.launch {
                    try { api.verifyMedication(snap.patientId, req) } catch (_: Exception) {}
                }
            }
            onlineAiResult
        } else if (!snap.offlineBunkerMode) {
            try {
                api.verifyMedication(snap.patientId, req)
            } catch (_: Exception) {
                verifyMedicationLocally(req)
            }
        } else {
            store.queueMedLog(req)
            verifyMedicationLocally(req)
        }

        val isHindi = preferredLang.equals("Hindi", ignoreCase = true)
        val usesLabel = if (isHindi) "सामान्य उपयोग:" else "Generally used for:"
        val timeLabel = if (isHindi) "लेने का समय:" else "Timing:"

        val localizedGuidance = aiRouter.translateTextToLanguage(
            rawResponse.spokenGuidance,
            preferredLang,
            snap.offlineBunkerMode,
            snap.runtimeGeminiKey
        )
        val localizedUses = rawResponse.generalUses?.let {
            aiRouter.translateTextToLanguage(it, preferredLang, snap.offlineBunkerMode, snap.runtimeGeminiKey)
        }
        val localizedWhen = rawResponse.whenToTake?.let {
            aiRouter.translateTextToLanguage(it, preferredLang, snap.offlineBunkerMode, snap.runtimeGeminiKey)
        }
        val localizedSafeAmt = rawResponse.safeAmount?.let {
            aiRouter.translateTextToLanguage(it, preferredLang, snap.offlineBunkerMode, snap.runtimeGeminiKey)
        }
        val localizedNote = rawResponse.safetyKnowledgeNote?.let {
            aiRouter.translateTextToLanguage(it, preferredLang, snap.offlineBunkerMode, snap.runtimeGeminiKey)
        }

        val localOrBackend = rawResponse.copy(
            spokenGuidance = localizedGuidance,
            generalUses = localizedUses,
            whenToTake = localizedWhen,
            safeAmount = localizedSafeAmt,
            safetyKnowledgeNote = localizedNote
        )

        val rawCombinedSpeech = buildString {
            append(localOrBackend.spokenGuidance)
            if (!localOrBackend.generalUses.isNullOrBlank() && !localOrBackend.spokenGuidance.contains(localOrBackend.generalUses.take(15), true)) {
                append(" $usesLabel ${localOrBackend.generalUses}.")
            }
            if (!localOrBackend.whenToTake.isNullOrBlank() && !localOrBackend.spokenGuidance.contains(localOrBackend.whenToTake.take(15), true)) {
                append(" $timeLabel ${localOrBackend.whenToTake}.")
            }
            if (!localOrBackend.safetyKnowledgeNote.isNullOrBlank()) {
                append(" ")
                append(localOrBackend.safetyKnowledgeNote)
            }
        }

        val combinedSpeech = aiRouter.translateTextToLanguage(
            rawCombinedSpeech,
            preferredLang,
            snap.offlineBunkerMode,
            snap.runtimeGeminiKey
        )

        _uiState.update { cur ->
            val updatedRx = if (localOrBackend.status == "VERIFIED_CORRECT") {
                cur.prescriptions.map { rx ->
                    if (rx.medicineName.contains(localOrBackend.matchedMedicine, ignoreCase = true) ||
                        localOrBackend.matchedMedicine.contains(rx.medicineName, ignoreCase = true)
                    ) {
                        rx.copy(takenToday = true)
                    } else rx
                }
            } else {
                cur.prescriptions
            }
            cur.copy(
                isProcessingAi = false,
                prescriptions = updatedRx,
                dailyDigest = syncDigestMedicationFromPrescriptions(updatedRx, cur.dailyDigest),
                lastMedVerify = localOrBackend,
                lastAiEngine = req.aiInferencePath,
                lastAiOnDevice = onlineAiResult == null,
                lastAiLatencyMs = req.latencyMs,
                lastSpokenReply = combinedSpeech
            )
        }
        postCaretakerAiBroadcast(
            "MED_UPDATE",
            "Medicine Check (${localOrBackend.status}): ${localOrBackend.matchedMedicine} ${localOrBackend.matchedDosage} — In Schedule=${localOrBackend.inSchedule ?: (localOrBackend.status == "VERIFIED_CORRECT")} — ${localOrBackend.spokenGuidance}"
        )
        MitraVoiceBus.recordOutgoingSpeech(combinedSpeech)
        bleManager.sendVoiceToHardware(combinedSpeech)
        _spokenEvents.tryEmit(combinedSpeech)
        onReply(combinedSpeech)
    }

    private fun verifyMedicationLocally(req: MedVerifyRequest): MedVerifyResponse {
        val norm = req.ocrExtractedText.uppercase()
        val matched = _uiState.value.prescriptions.firstOrNull { rx ->
            norm.contains(rx.medicineName.uppercase()) ||
                (rx.ocrKeywordsCsv ?: "").split(",").any { kw -> kw.isNotBlank() && norm.contains(kw.trim().uppercase()) }
        } ?: return MedVerifyResponse(
            "UNRECOGNIZED", "Unknown Strip", "-",
            "I could not match this tablet to your prescription list. Please confirm with Priya before swallowing.", null,
            "0 tablets (Blocked)",
            "AI Clinical Safety Check: Unmatched strip blocked to avoid human error."
        )

        if (matched.takenToday) {
            return MedVerifyResponse(
                "ALREADY_TAKEN", matched.medicineName, matched.dosage,
                "You already took ${matched.medicineName} ${matched.dosage} today. Do not take another tablet.", null,
                "0 extra tablets",
                "AI Clinical Safety Check: Prevented duplicate daily dose."
            )
        }

        if (!matched.timingSlot.equals(req.currentSlot, ignoreCase = true)) {
            return MedVerifyResponse(
                "WRONG_SLOT", matched.medicineName, matched.dosage,
                "Wait! This is ${matched.medicineName} ${matched.dosage}, scheduled for ${matched.timingSlot}, not ${req.currentSlot}.", null,
                "0 tablets now (Keep for ${matched.timingSlot})",
                "AI Clinical Safety Check: ${matched.safetyNotes ?: "Timing slot mismatch blocked."}"
            )
        }
        val safeAmt = "${matched.tabletCountPerDose} tablet (${matched.dosage})"
        return MedVerifyResponse(
            "VERIFIED_CORRECT", matched.medicineName, matched.dosage,
            "Safe to take: $safeAmt of ${matched.medicineName} ${matched.mealInstruction ?: ""}.",
            "offline_queued",
            safeAmt,
            matched.safetyNotes ?: "AI Clinical Safety Check: Matches daily safe limit (${matched.tabletCountPerDose} tablet per dose)."
        )
    }

    fun toggleSafePlaceDetection(enable: Boolean) {
        _uiState.update { s ->
            s.copy(
                safePlaceDetectionActive = enable,
                liveVisionSummary = if (!enable) {
                    s.liveVisionSummary.copy(
                        boxes = s.liveVisionSummary.boxes.filter { !it.isHazard },
                        hazardLabel = null
                    )
                } else s.liveVisionSummary,
                hazardAlertActive = if (!enable) false else s.hazardAlertActive,
                activeHazardMessage = if (!enable) null else s.activeHazardMessage
            )
        }
    }

    fun updateHomeLocation(lat: Double, lng: Double) {
        store.saveHomeLocation(lat, lng)
        lastGeofenceBreachAlerted = false
        _uiState.update {
            it.copy(
                homeLatitude = lat,
                homeLongitude = lng,
                statusBanner = "Home geofence updated (${"%.4f".format(lat)}, ${"%.4f".format(lng)})"
            )
        }
        checkWanderingNavigation(_uiState.value.patient.lastLatitude, _uiState.value.patient.lastLongitude) {}
    }

    // Background Always-On Safe Return Co-Pilot:
    // Phase 1 = Open Who's This camera + Safe Area/Hazard scan + alert caretaker in plain language;
    // Phase 2 = Guide elder step-by-step home in their spoken language + Google Maps Home destination!
    fun activateSafeReturnCoPilot(reason: String, onReply: (String) -> Unit = {}) {
        safeReturnCheckStartedMs = System.currentTimeMillis()
        val snap = _uiState.value
        val preferredLang = activePreferredLanguage(snap)
        val stabilizeMsg = if (preferredLang.equals("Hindi", ignoreCase = true)) {
            "घबराइए मत दादाजी, मैं आपके साथ हूँ। पहले मैं कैमरा खोलकर देख रही हूँ कि आसपास कोई सड़क, ऊँचाई या तेज़ वस्तु तो नहीं है, फिर आपको घर का रास्ता बताऊँगी।"
        } else {
            val enMsg = "Calm down Dadaji, I am right here with you. I am opening the camera first to check if you are in a safe place away from traffic, heights, or sharp objects before guiding you home."
            enMsg
        }
        _uiState.update {
            it.copy(
                safeReturnCoPilotActive = true,
                safeReturnCameraChecking = true,
                safeReturnStabilized = false,
                safePlaceDetectionActive = true,
                lastVocalEmotion = VocalEmotionState.AGITATED,
                lastSpokenReply = stabilizeMsg
            )
        }
        MitraVoiceBus.recordOutgoingSpeech(stabilizeMsg)
        bleManager.sendVoiceToHardware(stabilizeMsg)
        _spokenEvents.tryEmit(stabilizeMsg)
        _navigationRequests.tryEmit("face")

        val elderQuery = snap.lastUserQuery.ifBlank { "Dadaji felt scared and lost" }
        val plainProblem = when {
            reason.contains("ROAD", ignoreCase = true) ->
                "Dadaji may be near traffic or a road danger."
            else ->
                "Dadaji felt scared and confused about where he is (he said: \"$elderQuery\")."
        }
        val plainAiAction = "Right now: Mitra opened the live safety camera to check for road traffic, heights, or sharp objects and is preparing step-by-step walking directions home."
        dispatchCaretakerAlert(
            alertTypeLabel = "Lost & Disorientation Safety Alert",
            alertReason = "$plainProblem $plainAiAction",
            plainChatProblem = plainProblem,
            plainChatAction = plainAiAction,
            activateSirenUi = false
        )
        onReply(stabilizeMsg)
        val lat = snap.patient.lastLatitude
        val lng = snap.patient.lastLongitude
        checkWanderingNavigation(lat, lng) {}
    }

    fun confirmSafeOffRoadAndGuideHome(onReply: (String) -> Unit = {}) {
        val snap = _uiState.value
        val preferredLang = activePreferredLanguage(snap)
        val rawSteps = snap.safeReturnState?.steps.orEmpty().ifEmpty {
            localSafeReturnFallback(snap.patient.lastLatitude, snap.patient.lastLongitude).steps.ifEmpty {
                listOf(
                    SafeReturnStep(1, "Yellow Grocery Shop", "40m straight ahead", "Walk 40 meters straight toward Yellow Grocery Shop"),
                    SafeReturnStep(2, "Big Banyan Tree", "In 100m", "Turn right at Big Banyan Tree toward Home"),
                    SafeReturnStep(3, "Home Gate", "50m ahead", "Walk 50 meters straight to reach Home safely")
                )
            }
        }
        val firstStep = rawSteps.first()
        viewModelScope.launch {
            val msg = aiRouter.formatSingleCheckpointGuidance(
                stepIndex = 0,
                totalSteps = rawSteps.size,
                step = firstStep,
                preferredLanguage = preferredLang,
                offlineBunkerMode = snap.offlineBunkerMode,
                runtimeGeminiKey = snap.runtimeGeminiKey
            )
            _uiState.update {
                it.copy(
                    safeReturnCameraChecking = false,
                    safeReturnStabilized = true,
                    currentNavStepIndex = 0,
                    safeReturnState = (it.safeReturnState ?: SafeReturnResponse(true, 400.0, "NAVIGATION_ACTIVE", null, rawSteps)).copy(steps = rawSteps),
                    lastVocalEmotion = VocalEmotionState.CALM,
                    lastSpokenReply = msg
                )
            }
            postCaretakerAiBroadcast(
                "ALERT_BROADCAST",
                "Safety update: Dadaji's surroundings look safe. Guiding him one checkpoint at a time in $preferredLang — Current Step 1/${rawSteps.size}: ${firstStep.spokenDirection}"
            )
            MitraVoiceBus.recordOutgoingSpeech(msg)
            bleManager.sendVoiceToHardware(msg)
            _spokenEvents.tryEmit(msg)
            onReply(msg)
        }
    }

    fun advanceNavigationStep(onReply: (String) -> Unit = {}) {
        viewModelScope.launch {
            val snap = _uiState.value
            val steps = snap.safeReturnState?.steps.orEmpty()
            val nextIdx = snap.currentNavStepIndex + 1
            val preferredLang = activePreferredLanguage(snap)
            if (steps.isEmpty() || nextIdx >= steps.size) {
                val arrivedRaw = if (preferredLang.equals("Hindi", ignoreCase = true)) {
                    "शाबाश दादाजी! आप अपने घर पहुँच गए हैं और बिल्कुल सुरक्षित हैं।"
                } else {
                    "Well done Dadaji! You have arrived safely at Home."
                }
                val arrivedMsg = aiRouter.translateTextToLanguage(arrivedRaw, preferredLang, snap.offlineBunkerMode, snap.runtimeGeminiKey)
                _uiState.update {
                    it.copy(
                        safeReturnCoPilotActive = false,
                        safeReturnCameraChecking = false,
                        safeReturnStabilized = false,
                        safePlaceDetectionActive = false,
                        currentNavStepIndex = 0,
                        lastSpokenReply = arrivedMsg
                    )
                }
                MitraVoiceBus.recordOutgoingSpeech(arrivedMsg)
                bleManager.sendVoiceToHardware(arrivedMsg)
                _spokenEvents.tryEmit(arrivedMsg)
                onReply(arrivedMsg)
                return@launch
            }
            val nextStep = steps[nextIdx]
            val msg = aiRouter.formatSingleCheckpointGuidance(
                stepIndex = nextIdx,
                totalSteps = steps.size,
                step = nextStep,
                preferredLanguage = preferredLang,
                offlineBunkerMode = snap.offlineBunkerMode,
                runtimeGeminiKey = snap.runtimeGeminiKey
            )
            _uiState.update { it.copy(currentNavStepIndex = nextIdx, lastSpokenReply = msg) }
            MitraVoiceBus.recordOutgoingSpeech(msg)
            bleManager.sendVoiceToHardware(msg)
            _spokenEvents.tryEmit(msg)
            onReply(msg)
        }
    }

    fun stopSafeReturnCoPilot() {
        _uiState.update {
            it.copy(
                safeReturnCoPilotActive = false,
                safeReturnCameraChecking = false,
                safeReturnStabilized = false,
                safePlaceDetectionActive = false,
                lastSpokenReply = "Welcome safely home, Dadaji!"
            )
        }
    }

    private var checkInAutoEscalateJob: Job? = null

    fun triggerFallOrDistressCheckIn(sopCode: String, peakG: Double, onReply: (String) -> Unit = {}) {
        if (_uiState.value.sosActive) return
        val checkQ = if (sopCode == AlertSopCode.SOP_01_FALL_IMPACT.code) {
            AlertSopCode.SOP_01_FALL_IMPACT.checkInQuestion
        } else {
            AlertSopCode.SOP_02_VOICE_DISTRESS_SOS.checkInQuestion
        }
        _uiState.update {
            it.copy(
                sosCheckInActive = true,
                activeSosSopCode = sopCode,
                sosActive = false,
                lastVocalEmotion = VocalEmotionState.AGITATED,
                lastSpokenReply = checkQ
            )
        }
        MitraVoiceBus.recordOutgoingSpeech(checkQ)
        bleManager.sendVoiceToHardware(checkQ)
        _spokenEvents.tryEmit(checkQ)
        _navigationRequests.tryEmit("sos")
        onReply(checkQ)
        checkInAutoEscalateJob?.cancel()
        checkInAutoEscalateJob = viewModelScope.launch {
            delay(15_500L)
            if (_uiState.value.sosCheckInActive && !_uiState.value.sosActive) {
                triggerSosEmergency(sopCode, peakG.coerceAtLeast(3.8))
            }
        }
    }

    fun evaluateVisionHazard(hazardType: String, snapshot: Bitmap? = null, onReply: (String) -> Unit = {}) {
        viewModelScope.launch {
            val snap = _uiState.value
            val preferredLang = aiRouter.detectElderSpokenLanguage(snap.selectedLanguage, snap.lastUserQuery, snap.conversationHistory)
            val rawRes = aiRouter.analyzeVisionHazard(hazardType, snapshot, snap.offlineBunkerMode, snap.runtimeGeminiKey)
            val localizedWarning = when {
                preferredLang.equals("Hindi", ignoreCase = true) -> when {
                    hazardType.contains("SHARP", ignoreCase = true) ->
                        "रुकिए दादाजी! सामने तेज़ चाकू या धारदार चीज़ है। कृपया इससे दूर हट जाइए और सुरक्षित जगह पर खड़े हो जाइए।"
                    hazardType.contains("BALCONY", ignoreCase = true) || hazardType.contains("HEIGHT", ignoreCase = true) ->
                        "रुकिए दादाजी! आगे ऊँचाई या किनारा है। कृपया तुरंत पीछे हटिए और सुरक्षित जगह पर आ जाइए।"
                    else ->
                        "सावधान दादाजी! सामने व्यस्त सड़क और गाड़ियाँ हैं। कृपया किनारे से पीछे हटकर सुरक्षित जगह पर आ जाइए।"
                }
                else -> aiRouter.translateTextToLanguage(rawRes.responseText, preferredLang, snap.offlineBunkerMode, snap.runtimeGeminiKey)
            }
            val humanHazardName = when {
                hazardType.contains("SHARP", ignoreCase = true) -> "a sharp object nearby (like a knife or scissors)"
                hazardType.contains("BALCONY", ignoreCase = true) || hazardType.contains("HEIGHT", ignoreCase = true) -> "an open balcony, stairs, or height edge"
                else -> "busy road traffic nearby"
            }
            _uiState.update {
                it.copy(
                    hazardAlertActive = true,
                    activeHazardMessage = localizedWarning,
                    lastAiEngine = rawRes.engineLabel,
                    lastAiOnDevice = rawRes.isOnDevice,
                    lastAiLatencyMs = rawRes.latencyMs,
                    lastVocalEmotion = rawRes.vocalEmotion,
                    lastSpokenReply = localizedWarning
                )
            }
            dispatchCaretakerAlert(
                alertTypeLabel = "Camera Safety Hazard Alert",
                alertReason = "Camera spotted $humanHazardName near Dadaji. Mitra told him aloud to step back safely.",
                plainChatProblem = "Mitra's safety camera spotted $humanHazardName right in front of Dadaji.",
                plainChatAction = "Right now: Mitra is warning Dadaji aloud to step away to a safe spot before continuing.",
                activateSirenUi = false
            )
            if (!snap.offlineBunkerMode) {
                try {
                    api.reportHazard(
                        snap.patientId,
                        HazardAlertRequest(hazardType, "Warning spoken to elder", false, snap.patient.lastLatitude, snap.patient.lastLongitude)
                    )
                } catch (_: Exception) {}
            }
            MitraVoiceBus.recordOutgoingSpeech(localizedWarning)
            bleManager.sendVoiceToHardware(localizedWarning)
            _spokenEvents.tryEmit(localizedWarning)
            onReply(localizedWarning)
        }
    }

    fun clearHazardSafe() {
        _uiState.update {
            it.copy(
                hazardAlertActive = false,
                activeHazardMessage = null,
                lastVocalEmotion = VocalEmotionState.CALM,
                lastSpokenReply = "Thank you for stepping back safely, Dadaji."
            )
        }
    }

    fun escalateHazardUnresponsive(hazardType: String, onReply: (String) -> Unit = {}) {
        val msg = "Urgent alert sent to Priya with live location because you did not respond near $hazardType."
        _uiState.update { it.copy(activeHazardMessage = msg, lastSpokenReply = msg) }
        _spokenEvents.tryEmit(msg)
        onReply(msg)
        triggerSosEmergency("ROAD_HAZARD_$hazardType", 0.0)
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    api.reportHazard(_uiState.value.patientId, HazardAlertRequest(hazardType, "No response in 10s", true, 26.849, 80.948))
                } catch (_: Exception) {}
            }
        }
    }

    fun simulateBlePhoneSeparation(rssiDbm: Int, onReply: (String) -> Unit = {}) {
        val separated = rssiDbm < -85
        val msg = if (separated) {
            "Dadaji, aap apna phone table par bhool gaye hain, kripya saath le lijiye! In-Home Caregiver notified."
        } else {
            "Pendant BLE signal is strong ($rssiDbm dBm). Phone is with you."
        }
        _uiState.update {
            it.copy(
                phoneSeparationWarning = if (separated) msg else null,
                patient = it.patient.copy(bleRssiDbm = rssiDbm),
                lastSpokenReply = msg
            )
        }
        _spokenEvents.tryEmit(msg)
        onReply(msg)
        if (separated && !_uiState.value.offlineBunkerMode) {
            viewModelScope.launch {
                try { api.reportPhoneSeparation(_uiState.value.patientId, PhoneSeparationRequest(rssiDbm, true)) } catch (_: Exception) {}
            }
        }
    }

    @Volatile
    private var lastGeofenceBreachAlerted: Boolean = false

    private fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
            kotlin.math.sin(dLng / 2) * kotlin.math.sin(dLng / 2)
        return 2 * r * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
    }

    fun checkWanderingNavigation(lat: Double, lng: Double, onReply: (String) -> Unit = {}) {
        viewModelScope.launch {
            val snap = _uiState.value
            val localEval = localSafeReturnFallback(lat, lng)
            val backendEval = if (!snap.offlineBunkerMode) {
                try {
                    api.evaluateSafeReturn(snap.patientId, SafeReturnRequest(lat, lng))
                } catch (_: Exception) {
                    localEval
                }
            } else {
                localEval
            }
            // Respect user-editable Home Geofence coordinates & live distance on real device GPS!
            val response = if (localEval.outsideSafeZone && !backendEval.outsideSafeZone) {
                localEval
            } else {
                backendEval.copy(
                    outsideSafeZone = localEval.outsideSafeZone || backendEval.outsideSafeZone,
                    distanceFromHomeMeters = localEval.distanceFromHomeMeters
                )
            }

            val preferredLang = activePreferredLanguage(snap)
            val stepsList = response.steps
            val curStep = stepsList.getOrNull(snap.currentNavStepIndex) ?: stepsList.firstOrNull()
            val spoken = if (response.outsideSafeZone && curStep != null) {
                aiRouter.formatSingleCheckpointGuidance(
                    stepIndex = snap.currentNavStepIndex.coerceIn(0, (stepsList.size - 1).coerceAtLeast(0)),
                    totalSteps = stepsList.size,
                    step = curStep,
                    preferredLanguage = preferredLang,
                    offlineBunkerMode = snap.offlineBunkerMode,
                    runtimeGeminiKey = snap.runtimeGeminiKey
                )
            } else {
                val safeEn = "You are right inside your safe home zone, Dadaji."
                if (preferredLang.equals("Hindi", ignoreCase = true)) "दादाजी, आप अपने सुरक्षित घर के दायरे में ही हैं।"
                else aiRouter.translateTextToLanguage(safeEn, preferredLang, snap.offlineBunkerMode, snap.runtimeGeminiKey)
            }

            // Auto-advance checkpoint if elder has moved >=35m closer while live navigation is active
            val prevDist = snap.safeReturnState?.distanceFromHomeMeters
            val curDist = response.distanceFromHomeMeters
            val shouldAdvanceCheckpoint = snap.safeReturnStabilized &&
                response.outsideSafeZone &&
                prevDist != null &&
                (prevDist - curDist) >= 35.0 &&
                snap.currentNavStepIndex + 1 < stepsList.size

            _uiState.update {
                it.copy(
                    safeReturnState = response,
                    patient = it.patient.copy(wandering = response.outsideSafeZone),
                    safeReturnCoPilotActive = response.outsideSafeZone || it.safeReturnCoPilotActive,
                    lastSpokenReply = spoken
                )
            }
            if (shouldAdvanceCheckpoint) {
                advanceNavigationStep(onReply)
            }
            if (response.outsideSafeZone) {
                if (!lastGeofenceBreachAlerted) {
                    lastGeofenceBreachAlerted = true
                    val distInt = response.distanceFromHomeMeters.toInt()
                    val radInt = snap.config.wanderingRadiusMeters.toInt()
                    val problem = "Dadaji stepped outside his safe home boundary (${distInt}m away from Home, limit is ${radInt}m)."
                    val aiDoing = "Right now: Mitra activated Safe Return Home guidance and marked the route home on the map."
                    dispatchCaretakerAlert(
                        alertTypeLabel = "Geofence Safe-Zone Alert",
                        alertReason = "$problem $aiDoing",
                        plainChatProblem = problem,
                        plainChatAction = aiDoing,
                        activateSirenUi = false
                    )
                }
            } else {
                lastGeofenceBreachAlerted = false
            }
            onReply(spoken)
        }
    }

    private fun localSafeReturnFallback(lat: Double, lng: Double): SafeReturnResponse {
        val snap = _uiState.value
        val distMeters = haversineMeters(lat, lng, snap.homeLatitude, snap.homeLongitude)
        val outside = distMeters > snap.config.wanderingRadiusMeters
        val steps = if (outside) {
            snap.landmarks.sortedByDescending { it.orderFromHome }.mapIndexed { idx, lm ->
                SafeReturnStep(idx + 1, lm.name, lm.visualCue, lm.directionHome)
            }.ifEmpty {
                listOf(
                    SafeReturnStep(1, "Main Safe Landmark", "40m straight ahead", "Walk 40 meters straight ahead, then turn toward your Home location."),
                    SafeReturnStep(2, "Home Safe Zone", "In 100m • Safe path", "Turn right toward your Home safe zone.")
                )
            }
        } else emptyList()
        return SafeReturnResponse(outside, distMeters, if (outside) "NAVIGATION_ACTIVE" else "INSIDE_SAFE_ZONE", null, steps)
    }

    private fun dispatchCaretakerAlert(
        alertTypeLabel: String,
        alertReason: String,
        plainChatProblem: String,
        plainChatAction: String,
        activateSirenUi: Boolean
    ) {
        val snap = _uiState.value
        val caretakers = snap.caretakers
        val recipients = caretakers.joinToString(", ") { "${it.fullName} (${it.phone})" }
            .ifBlank { "${snap.patient.caregiverName} (${snap.patient.emergencyPhone})" }
        val lat = snap.patient.lastLatitude
        val lng = snap.patient.lastLongitude
        val mapsLink = "https://maps.google.com/?q=${"%.5f".format(lat)},${"%.5f".format(lng)}"
        val lastMsg = snap.lastUserQuery.ifBlank { alertTypeLabel }
        val locationLabel = "${snap.currentRoom} (${"%.5f".format(lat)}, ${"%.5f".format(lng)})"
        val timeLabel = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val createdAtMs = System.currentTimeMillis()
        val summary = DispatchedSosAlertSummary(
            alertType = alertTypeLabel,
            alertReason = alertReason,
            elderName = snap.patient.fullName,
            recipientsText = recipients,
            locationText = locationLabel,
            mapsLink = mapsLink,
            lastMessage = lastMsg,
            timestamp = timeLabel,
            acceptedByCaretaker = false,
            createdAtMs = createdAtMs
        )
        _uiState.update {
            it.copy(
                sosActive = if (activateSirenUi) true else it.sosActive,
                sosCheckInActive = if (activateSirenUi) false else it.sosCheckInActive,
                dispatchedSosSummary = summary,
                alertRequiresAcceptance = true,
                sosStatusMessage = "$alertTypeLabel: $alertReason"
            )
        }
        postCaretakerAiBroadcast(
            "ALERT_BROADCAST",
            "What happened: $plainChatProblem\n$plainChatAction\nLocation: $locationLabel ($mapsLink)"
        )
        store.saveActiveSosAlert(summary)
        MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), summary, caretakers)
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("mitra_alerts")
                .document(snap.patientId)
                .set(
                    mapOf(
                        "active" to true,
                        "acceptedByCaretaker" to false,
                        "updatedAtMs" to createdAtMs,
                        "alertType" to summary.alertType,
                        "alertReason" to summary.alertReason,
                        "elderName" to summary.elderName,
                        "recipientsText" to summary.recipientsText,
                        "locationText" to summary.locationText,
                        "mapsLink" to summary.mapsLink,
                        "lastMessage" to summary.lastMessage,
                        "timestamp" to summary.timestamp
                    )
                )
        }
    }

    fun simulatePendantTelemetry(room: String, doorLingerMins: Int, accelG: Double) {
        _uiState.update { it.copy(currentRoom = room, doorLingerMinutes = doorLingerMins) }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    api.sendTelemetry(
                        _uiState.value.patientId,
                        TelemetryRequest("ONLINE_HYBRID", room, _uiState.value.batteryPercent, 26.846723, 80.946198, accelG, doorLingerMins)
                    )
                } catch (_: Exception) {}
            }
            if (accelG >= 3.5) {
                triggerFallOrDistressCheckIn(AlertSopCode.SOP_01_FALL_IMPACT.code, accelG)
            }
        }
    }

    fun updateLiveLocation(lat: Double, lng: Double) {
        _uiState.update { s ->
            s.copy(
                patient = s.patient.copy(lastLatitude = lat, lastLongitude = lng)
            )
        }
        checkWanderingNavigation(lat, lng) {}
    }

    fun triggerSosEmergency(source: String, peakG: Double, onReply: (String) -> Unit = {}) {
        val snap = _uiState.value
        val caretakers = snap.caretakers
        val recipients = caretakers.joinToString(", ") { "${it.fullName} (${it.phone})" }
            .ifBlank { "${snap.patient.caregiverName} (${snap.patient.emergencyPhone})" }
        val lat = snap.patient.lastLatitude ?: 26.846723
        val lng = snap.patient.lastLongitude ?: 80.946198
        val mapsLink = "https://maps.google.com/?q=${"%.5f".format(lat)},${"%.5f".format(lng)}"
        val alertTypeLabel = when {
            source.contains("FALL", ignoreCase = true) || source.contains("SOP_01") -> "Fall Impact Emergency (Peak ${"%.1f".format(peakG)}g)"
            source.contains("VOICE", ignoreCase = true) || source.contains("SOP_02") -> "Voice Distress Emergency"
            source.contains("ROAD", ignoreCase = true) || source.contains("GEOFENCE", ignoreCase = true) -> "Road Hazard / Wandering Alert"
            else -> "Manual Panic SOS Alarm"
        }
        val lastMsg = snap.lastUserQuery.ifBlank { "Pressed SOS / Emergency assistance needed" }
        val alertReason = when {
            source.contains("FALL", ignoreCase = true) || source.contains("SOP_01") ->
                "High-impact fall detected (${"%.1f".format(peakG)}g) and Dadaji did not cancel the safety check-in."
            source.contains("VOICE", ignoreCase = true) || source.contains("SOP_02") ->
                "Dadaji asked for urgent help / expressed severe distress by voice (\"$lastMsg\")."
            source.contains("GEOFENCE", ignoreCase = true) ->
                "Dadaji stepped outside the ${snap.config.wanderingRadiusMeters.toInt()}m Home Safe Zone geofence."
            source.contains("ROAD", ignoreCase = true) ->
                "Live camera detected road traffic or height hazard near Dadaji."
            else ->
                "Elder explicitly pressed or commanded the Emergency SOS button."
        }
        val locationLabel = "${snap.currentRoom} (${"%.5f".format(lat)}, ${"%.5f".format(lng)})"
        val timeLabel = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date())

        val createdAtMs = System.currentTimeMillis()
        val summary = DispatchedSosAlertSummary(
            alertType = alertTypeLabel,
            alertReason = alertReason,
            elderName = snap.patient.fullName,
            recipientsText = recipients,
            locationText = locationLabel,
            mapsLink = mapsLink,
            lastMessage = lastMsg,
            timestamp = timeLabel,
            acceptedByCaretaker = false,
            createdAtMs = createdAtMs
        )
        val msg = "SOS Alert ($alertTypeLabel) sent to $recipients. Reason: $alertReason Location: $locationLabel."
        checkInAutoEscalateJob?.cancel()

        _uiState.update {
            it.copy(
                sosActive = true,
                sosCheckInActive = false,
                activeSosSopCode = source,
                sosStatusMessage = msg,
                dispatchedSosSummary = summary,
                alertRequiresAcceptance = true,
                lastSpokenReply = msg
            )
        }
        postCaretakerAiBroadcast(
            "ALERT_BROADCAST",
            "What happened: Emergency SOS ($alertTypeLabel) triggered — $alertReason\nRight now: Mitra is sounding the local SOS alarm, keeping the mic open for Dadaji, and sharing his live location ($mapsLink)."
        )
        store.saveActiveSosAlert(summary)
        MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), summary, caretakers)
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("mitra_alerts")
                .document(snap.patientId)
                .set(
                    mapOf(
                        "active" to true,
                        "acceptedByCaretaker" to false,
                        "updatedAtMs" to createdAtMs,
                        "alertType" to summary.alertType,
                        "alertReason" to summary.alertReason,
                        "elderName" to summary.elderName,
                        "recipientsText" to summary.recipientsText,
                        "locationText" to summary.locationText,
                        "mapsLink" to summary.mapsLink,
                        "lastMessage" to summary.lastMessage,
                        "timestamp" to summary.timestamp
                    )
                )
        }
        bleManager.sendLedCommand(PendantLedState.RED_SOS)
        MitraVoiceBus.recordOutgoingSpeech(msg)
        _spokenEvents.tryEmit(msg)
        onReply(msg)

        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    api.triggerSos(
                        snap.patientId,
                        SosEmergencyRequest(
                            triggerSource = alertTypeLabel,
                            peakGImpact = peakG,
                            latitude = lat,
                            longitude = lng,
                            extraNote = "Recipients=$recipients | LastVoice=$lastMsg | Map=$mapsLink"
                        )
                    )
                } catch (_: Exception) {}
            }
        }
    }

    fun cancelSos() {
        checkInAutoEscalateJob?.cancel()
        bleManager.sendLedCommand(PendantLedState.OFF)
        _uiState.update {
            it.copy(
                sosActive = false,
                sosCheckInActive = false,
                activeSosSopCode = null,
                hazardAlertActive = false,
                sosStatusMessage = "",
                lastVocalEmotion = VocalEmotionState.CALM,
                lastSpokenReply = "Glad you are safe, Dadaji. Alarm stopped."
            )
        }
        postCaretakerAiBroadcast("ALERT_BROADCAST", "Elder tapped STOP SOS (I AM SAFE). Caretaker confirmation still pending until you tap Accept Alert.")
    }

    private fun dispatchOrQueueAnonymizedEvent(event: AnonymizedEventRequest) {
        if (_uiState.value.offlineBunkerMode) {
            store.queueAnonymizedEvent(event)
            return
        }
        viewModelScope.launch {
            try {
                api.recordAnonymizedEvent(_uiState.value.patientId, event)
            } catch (_: Exception) {
                store.queueAnonymizedEvent(event)
            }
        }
    }

    fun flushOfflineQueueIfNeeded() {
        val events = store.getQueuedEvents()
        val meds = store.getQueuedMedLogs()
        if ((events.isEmpty() && meds.isEmpty()) || _uiState.value.offlineBunkerMode) return
        viewModelScope.launch {
            try {
                api.syncOfflineBatch(
                    _uiState.value.patientId,
                    OfflineSyncBatchRequest(events, meds, _uiState.value.currentRoom, _uiState.value.batteryPercent)
                )
                store.clearQueues()
                refreshDailyDigest()
            } catch (_: Exception) {}
        }
    }

    fun refreshDailyDigest() {
        if (_uiState.value.offlineBunkerMode) return
        viewModelScope.launch {
            try {
                val digest = api.getDailyDigest(_uiState.value.patientId)
                _uiState.update { it.copy(dailyDigest = digest) }
            } catch (_: Exception) {}
        }
    }

    fun logHydrationGlass() {
        _uiState.update { it.copy(patient = it.patient.copy(hydrationGlassesToday = it.patient.hydrationGlassesToday + 1)) }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val updated = api.logHydration(_uiState.value.patientId)
                    _uiState.update { it.copy(patient = updated) }
                    refreshDailyDigest()
                } catch (_: Exception) {}
            }
        }
    }

    fun soundPendantChime(onReply: (String) -> Unit = {}) {
        val msg = "Mitra pendant chime active. Dadaji, I am right here."
        _uiState.update { it.copy(statusBanner = "Chime triggered on ${_uiState.value.patient.pendantUdid}", lastSpokenReply = msg) }
        onReply(msg)
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try { api.soundPendantChime(_uiState.value.patientId) } catch (_: Exception) {}
            }
        }
    }

    fun addFamilyMember(
        name: String,
        relationship: String,
        city: String,
        whisper: String,
        photoBase64: String? = null,
        voiceSampleNote: String? = null
    ) {
        if (name.isBlank()) return
        val member = FamilyMember(
            id = "fam_${System.currentTimeMillis()}",
            patientId = _uiState.value.patientId,
            name = name,
            relationship = relationship,
            city = city,
            localFeatureHash = "hash_${name.lowercase().take(4)}",
            whisperSummary = whisper.ifBlank { "This is $name, your $relationship from $city." },
            sharedMemories = whisper,
            photoBase64 = photoBase64,
            voiceSampleNote = voiceSampleNote
        )
        // Update local UI state immediately so voice commands & real-time verifier see it instantaneously
        _uiState.update { it.copy(familyMembers = it.familyMembers + member) }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.addFamilyMember(_uiState.value.patientId, member)
                    _uiState.update { s ->
                        s.copy(familyMembers = s.familyMembers.map { if (it.id == member.id) saved else it })
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun acceptAlertAsCaretaker() {
        MitraAlertNotifier.acceptAndClearNotification(getApplication())
        store.saveActiveSosAlert(null)
        _uiState.update { s ->
            s.copy(
                alertRequiresAcceptance = false,
                dispatchedSosSummary = s.dispatchedSosSummary?.copy(acceptedByCaretaker = true),
                statusBanner = "SOS Alert Accepted by Caretaker ✓"
            )
        }
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("mitra_alerts")
                .document(_uiState.value.patientId)
                .update(mapOf("acceptedByCaretaker" to true, "active" to false, "updatedAtMs" to System.currentTimeMillis()))
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val alerts = api.listAlerts(_uiState.value.patientId)
                    alerts.filter { !it.acknowledged }.forEach { al ->
                        api.acknowledgeAlert(_uiState.value.patientId, al.id)
                    }
                } catch (_: Exception) {}
            }
        }
        postCaretakerAiBroadcast("ALERT_BROADCAST", "Caretaker accepted the SOS alert and notification was cleared.")
    }

    fun refreshCaretakerAlertsFromBackend() {
        if (_uiState.value.offlineBunkerMode) return
        viewModelScope.launch {
            try {
                val alerts = api.listAlerts(_uiState.value.patientId)
                val open = alerts.firstOrNull { !it.acknowledged } ?: return@launch
                val snap = _uiState.value
                val summary = DispatchedSosAlertSummary(
                    alertType = open.alertType.replace("_", " "),
                    alertReason = open.message,
                    elderName = snap.patient.fullName,
                    recipientsText = snap.caretakers.joinToString(", ") { "${it.fullName} (${it.phone})" },
                    locationText = "${snap.currentRoom} (${"%.5f".format(open.latitude)}, ${"%.5f".format(open.longitude)})",
                    mapsLink = "https://maps.google.com/?q=${"%.5f".format(open.latitude)},${"%.5f".format(open.longitude)}",
                    lastMessage = snap.lastUserQuery,
                    timestamp = open.createdAt?.takeLast(8) ?: "Just now",
                    acceptedByCaretaker = false
                )
                store.saveActiveSosAlert(summary)
                MitraAlertStateBus.markDispatched(summary, snap.caretakers)
                _uiState.update {
                    it.copy(
                        dispatchedSosSummary = summary,
                        alertRequiresAcceptance = true,
                        sosStatusMessage = open.message
                    )
                }
                MitraAlertNotifier.sendHighPriorityAlertNotification(getApplication(), summary, snap.caretakers)
            } catch (_: Exception) {}
        }
    }

    fun updateFamilyMember(updated: FamilyMember) {
        _uiState.update { s ->
            s.copy(familyMembers = s.familyMembers.map { if (it.id == updated.id) updated else it })
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.updateFamilyMember(_uiState.value.patientId, updated.id, updated)
                    _uiState.update { s ->
                        s.copy(familyMembers = s.familyMembers.map { if (it.id == saved.id) saved else it })
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun deleteFamilyMember(famId: String) {
        _uiState.update { s ->
            s.copy(familyMembers = s.familyMembers.filterNot { it.id == famId })
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try { api.deleteFamilyMember(_uiState.value.patientId, famId) } catch (_: Exception) {}
            }
        }
    }

    fun sendCaretakerDirective(directive: String, onSpeakToElder: (String) -> Unit = {}) {
        if (directive.isBlank()) return
        val nowTime = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val userMsg = CaretakerAiChatMessage("cgmsg_${System.currentTimeMillis()}", "CARETAKER", "DIRECTIVE", directive, nowTime)
        _uiState.update { s ->
            s.copy(
                caretakerAiMessages = s.caretakerAiMessages + userMsg,
                activeCaretakerGuidancePrompt = directive
            )
        }
        viewModelScope.launch {
            val snap = _uiState.value
            val (relayToElder, confirmToCaretaker) = aiRouter.processCaretakerDirective(
                directive = directive,
                elderName = snap.patient.preferredName,
                prescriptions = snap.prescriptions,
                routines = snap.routineTasks,
                activeAlertReason = snap.dispatchedSosSummary?.alertReason ?: "",
                offlineBunkerMode = snap.offlineBunkerMode,
                runtimeGeminiKey = snap.runtimeGeminiKey
            )
            MitraVoiceBus.recordOutgoingSpeech(relayToElder)
            bleManager.sendVoiceToHardware(relayToElder)
            _spokenEvents.tryEmit(relayToElder)
            onSpeakToElder(relayToElder)

            val aiConfirm = CaretakerAiChatMessage(
                id = "aimsg_${System.currentTimeMillis()}",
                sender = "AI_AGENT",
                category = "DIRECTIVE",
                text = "$confirmToCaretaker\nSpoken to ${snap.patient.preferredName}: \"$relayToElder\"",
                timestamp = nowTime
            )
            _uiState.update { s ->
                s.copy(
                    caretakerAiMessages = s.caretakerAiMessages + aiConfirm,
                    lastSpokenReply = relayToElder
                )
            }
        }
    }

    private fun postCaretakerAiBroadcast(category: String, text: String) {
        val nowTime = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val msg = CaretakerAiChatMessage("bc_${System.currentTimeMillis()}_${_uiState.value.caretakerAiMessages.size}", "AI_AGENT", category, text, nowTime)
        _uiState.update { s ->
            s.copy(caretakerAiMessages = (s.caretakerAiMessages + msg).takeLast(50))
        }
    }

    fun deletePrescriptionByNameOrId(hint: String): Prescription? {
        val q = hint.lowercase()
        val target = _uiState.value.prescriptions.firstOrNull { rx ->
            rx.id.equals(hint, ignoreCase = true) ||
                q.contains(rx.medicineName.lowercase()) ||
                (rx.ocrKeywordsCsv ?: "").split(",").any { it.isNotBlank() && q.contains(it.trim().lowercase()) }
        } ?: return null

        _uiState.update { s ->
            s.copy(prescriptions = s.prescriptions.filterNot { it.id == target.id })
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try { api.deletePrescription(_uiState.value.patientId, target.id) } catch (_: Exception) {}
            }
        }
        return target
    }

    private fun scheduleRealTimeVerification(
        result: AiExecutionResult,
        rawQuery: String,
        preMedCount: Int,
        preFamCount: Int
    ) {
        if (result.intentAction == VoiceAppAction.NONE) return
        viewModelScope.launch {
            delay(350L)
            val snap = _uiState.value
            val status: String = when (result.intentAction) {
                VoiceAppAction.DELETE_MEDICINE -> {
                    val stillExists = snap.prescriptions.any { rawQuery.contains(it.medicineName, ignoreCase = true) }
                    if (!stillExists && snap.prescriptions.size < preMedCount) "Verified ✓: Medicine removed from schedule"
                    else "⚠ Verifier: Medicine was not removed — check exact medicine name"
                }
                VoiceAppAction.ADD_MEDICINE -> {
                    if (snap.prescriptions.size > preMedCount) "Verified ✓: New medicine added (${snap.prescriptions.last().medicineName})"
                    else "⚠ Verifier: New medicine did not persist"
                }
                VoiceAppAction.ADD_KNOWN_PERSON -> {
                    if (snap.familyMembers.size > preFamCount) "Verified ✓: Known person saved (${snap.familyMembers.last().name})"
                    else "⚠ Verifier: New person profile not saved"
                }
                VoiceAppAction.NAVIGATE, VoiceAppAction.SCAN_MEDICINE, VoiceAppAction.IDENTIFY_FACE_IN_VIEW -> {
                    val expected = result.targetRoute
                    if (expected.isBlank() || snap.currentScreenRoute == expected) "Verified ✓: Screen switched to $expected"
                    else "⚠ Verifier: Navigation target '$expected' pending"
                }
                else -> "Verified ✓: ${result.intentAction.name}"
            }
            _uiState.update { it.copy(lastVerificationStatus = status) }
            if (status.startsWith("⚠")) {
                postCaretakerAiBroadcast("CLINICAL_NOTE", status)
            }
        }
    }

    fun addCaretaker(name: String, role: String, phone: String, email: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val cg = CaregiverProfile("cg_${System.currentTimeMillis()}", _uiState.value.patientId, name, role, phone, email)
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.addCaretaker(_uiState.value.patientId, cg)
                    _uiState.update { it.copy(caretakers = it.caretakers + saved) }
                    return@launch
                } catch (_: Exception) {}
            }
            _uiState.update { it.copy(caretakers = it.caretakers + cg) }
        }
    }

    private fun syncDigestMedicationFromPrescriptions(
        prescriptions: List<Prescription>,
        digest: DailyDigestResponse
    ): DailyDigestResponse {
        val taken = prescriptions.count { it.takenToday }
        val total = prescriptions.size
        val pct = if (total > 0) kotlin.math.round((taken * 1000.0) / total) / 10.0 else 0.0
        return digest.copy(
            totalVerifiedDoses = taken,
            totalPrescribedDoses = total,
            medicationAdherencePct = pct
        )
    }

    fun addPrescription(name: String, dosage: String, slot: String, meal: String, keywords: String, safetyNotes: String = "") {
        if (name.isBlank()) return
        val rx = Prescription(
            id = "rx_${System.currentTimeMillis()}",
            patientId = _uiState.value.patientId,
            medicineName = name,
            dosage = dosage,
            timingSlot = slot,
            mealInstruction = meal,
            ocrKeywordsCsv = keywords.ifBlank { name.uppercase() },
            criticalAlertIfMissed = true,
            takenToday = false,
            tabletCountPerDose = 1,
            safetyNotes = safetyNotes.ifBlank { "Max 1 dose per $slot slot. Verify tablet strength before administering." }
        )
        _uiState.update {
            val nextRx = it.prescriptions + rx
            it.copy(prescriptions = nextRx, dailyDigest = syncDigestMedicationFromPrescriptions(nextRx, it.dailyDigest))
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.addPrescription(_uiState.value.patientId, rx)
                    _uiState.update { s ->
                        val nextRx = s.prescriptions.map { if (it.id == rx.id) saved else it }
                        s.copy(prescriptions = nextRx, dailyDigest = syncDigestMedicationFromPrescriptions(nextRx, s.dailyDigest))
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun updatePrescriptionSchedule(updated: Prescription) {
        _uiState.update { s ->
            val nextRx = s.prescriptions.map { if (it.id == updated.id) updated else it }
            s.copy(prescriptions = nextRx, dailyDigest = syncDigestMedicationFromPrescriptions(nextRx, s.dailyDigest))
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.updatePrescription(_uiState.value.patientId, updated.id, updated)
                    _uiState.update { s ->
                        val nextRx = s.prescriptions.map { if (it.id == saved.id) saved else it }
                        s.copy(prescriptions = nextRx, dailyDigest = syncDigestMedicationFromPrescriptions(nextRx, s.dailyDigest))
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun togglePrescriptionTaken(rxId: String) {
        _uiState.update { s ->
            val nextRx = s.prescriptions.map { if (it.id == rxId) it.copy(takenToday = !it.takenToday) else it }
            s.copy(prescriptions = nextRx, dailyDigest = syncDigestMedicationFromPrescriptions(nextRx, s.dailyDigest))
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.togglePrescriptionTaken(_uiState.value.patientId, rxId)
                    _uiState.update { s ->
                        val nextRx = s.prescriptions.map { if (it.id == saved.id) saved else it }
                        s.copy(prescriptions = nextRx, dailyDigest = syncDigestMedicationFromPrescriptions(nextRx, s.dailyDigest))
                    }
                    refreshDailyDigest()
                } catch (_: Exception) {}
            }
        }
    }

    fun addRoutineTask(title: String, scheduledTime: String, category: String, promptText: String) {
        if (title.isBlank()) return
        val task = RoutineTask(
            id = "rt_${System.currentTimeMillis()}",
            patientId = _uiState.value.patientId,
            title = title.trim(),
            scheduledTime = scheduledTime.ifBlank { "09:00 AM" }.trim(),
            category = category.ifBlank { "ROUTINE" },
            promptText = promptText.ifBlank { "Dadaji, gentle reminder for ${title.trim()}." },
            completedToday = false,
            criticalMedication = category.equals("MEDICATION", ignoreCase = true),
            snoozeCountToday = 0
        )
        _uiState.update {
            val next = it.routineTasks + task
            store.saveRoutines(next)
            it.copy(routineTasks = next)
        }
        postCaretakerAiBroadcast("SCHEDULE_UPDATE", "Added to Daily Schedule: ${task.title} at ${task.scheduledTime}.")
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.addRoutine(_uiState.value.patientId, task)
                    _uiState.update { s ->
                        val next = s.routineTasks.map { if (it.id == task.id) saved else it }
                        store.saveRoutines(next)
                        s.copy(routineTasks = next)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun updateRoutineTask(updated: RoutineTask) {
        _uiState.update { s ->
            val next = s.routineTasks.map { if (it.id == updated.id) updated else it }
            store.saveRoutines(next)
            s.copy(routineTasks = next)
        }
        postCaretakerAiBroadcast("SCHEDULE_UPDATE", "Updated Daily Schedule task: ${updated.title} (${updated.scheduledTime}).")
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.updateRoutine(_uiState.value.patientId, updated.id, updated)
                    _uiState.update { s ->
                        val next = s.routineTasks.map { if (it.id == saved.id) saved else it }
                        store.saveRoutines(next)
                        s.copy(routineTasks = next)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun toggleRoutineTaskCompleted(taskId: String) {
        _uiState.update { s ->
            val next = s.routineTasks.map { if (it.id == taskId) it.copy(completedToday = !it.completedToday) else it }
            store.saveRoutines(next)
            s.copy(routineTasks = next)
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try {
                    val saved = api.toggleRoutineCompleted(_uiState.value.patientId, taskId)
                    _uiState.update { s ->
                        val next = s.routineTasks.map { if (it.id == saved.id) saved else it }
                        store.saveRoutines(next)
                        s.copy(routineTasks = next)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun deleteRoutineTask(taskId: String) {
        _uiState.update { s ->
            val next = s.routineTasks.filterNot { it.id == taskId }
            store.saveRoutines(next)
            s.copy(routineTasks = next)
        }
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try { api.deleteRoutine(_uiState.value.patientId, taskId) } catch (_: Exception) {}
            }
        }
    }

    fun addGeofence(name: String, radiusMeters: Double) {
        if (name.isBlank()) return
        val snap = _uiState.value
        viewModelScope.launch {
            val zone = GeofenceZone("geo_${System.currentTimeMillis()}", snap.patientId, name, snap.homeLatitude, snap.homeLongitude, radiusMeters, true)
            if (!snap.offlineBunkerMode) {
                try {
                    val saved = api.addGeofence(snap.patientId, zone)
                    _uiState.update { it.copy(geofences = it.geofences + saved) }
                    return@launch
                } catch (_: Exception) {}
            }
            _uiState.update { it.copy(geofences = it.geofences + zone) }
        }
    }

    fun updateWanderingRadius(radiusMeters: Double) {
        val updatedCfg = _uiState.value.config.copy(wanderingRadiusMeters = radiusMeters)
        _uiState.update { it.copy(config = updatedCfg) }
        checkWanderingNavigation(_uiState.value.patient.lastLatitude, _uiState.value.patient.lastLongitude) {}
        viewModelScope.launch {
            if (!_uiState.value.offlineBunkerMode) {
                try { api.updateConfig(_uiState.value.patientId, updatedCfg) } catch (_: Exception) {}
            }
        }
    }

    fun setTierAlerts(tier1: Boolean, tier2: Boolean) {
        _uiState.update { it.copy(tier1AlertEnabled = tier1, tier2AlertEnabled = tier2) }
    }

    fun exportClinicalSummary() {
        viewModelScope.launch {
            val snap = _uiState.value
            val d = snap.dailyDigest
            val takenMeds = snap.prescriptions.count { it.takenToday }
            val totalMeds = snap.prescriptions.size
            val medPct = if (totalMeds > 0) (takenMeds * 100 / totalMeds) else 0
            val doneTasks = snap.routineTasks.count { it.completedToday }
            val totalTasks = snap.routineTasks.size

            val summaryLines = mutableListOf(
                "MITRA AI - DAILY CLINICAL & EMOTIONAL SUMMARY",
                "Patient: ${snap.patient.fullName} | Date: ${d.date}",
                "Overall Stability Score: ${d.overallStabilityScore} / 10 (${d.overallCognitiveState})",
                "Peak Window: ${d.peakAgitationWindow}",
                "------------------------------------------------------------",
                "EMOTIONAL & BEHAVIORAL METRICS:",
                "Emotional Imbalances: ${d.emotionalImbalanceEvents}",
                "Forgetting / Repetitive Queries: ${d.repetitiveQueriesCount}",
                "Concerning Questions: ${d.concerningQuestionsCount}",
                "Wandering Events: ${d.wanderingEventsCount} | Sleep Last Night: ${d.sleepHoursLastNight}h",
                "------------------------------------------------------------",
                "DAILY MEDICATION & HYDRATION ADHERENCE:",
                "Verified Doses Today: $takenMeds / $totalMeds ($medPct%)",
                "Hydration: ${snap.patient.hydrationGlassesToday} / ${snap.patient.hydrationTargetGlasses} glasses"
            )
            snap.prescriptions.forEach { rx ->
                summaryLines.add("  - ${rx.medicineName} ${rx.dosage} [${rx.timingSlot}]: ${if (rx.takenToday) "TAKEN" else "PENDING"}")
            }
            summaryLines.add("------------------------------------------------------------")
            summaryLines.add("DAILY SCHEDULE ($doneTasks / $totalTasks completed today):")
            snap.routineTasks.forEach { rt ->
                summaryLines.add("  - ${rt.scheduledTime} ${rt.title}: ${if (rt.completedToday) "DONE" else "PENDING"}")
            }

            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.getDefault()).format(java.util.Date())
            val fileName = "Mitra_Daily_Summary_$stamp.pdf"
            val savedUriStr = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                createAndSaveSummaryPdf(fileName, summaryLines)
            }

            val dialogText = buildString {
                if (savedUriStr != null) {
                    appendLine("PDF downloaded to Downloads/$fileName ✓")
                    appendLine()
                } else {
                    appendLine("Generated summary report:")
                    appendLine()
                }
                summaryLines.forEach { appendLine(it) }
            }
            _uiState.update {
                it.copy(
                    exportedReportText = dialogText,
                    exportedPdfUri = savedUriStr,
                    exportedPdfFileName = fileName
                )
            }
        }
    }

    private fun createAndSaveSummaryPdf(fileName: String, lines: List<String>): String? {
        return runCatching {
            val ctx = getApplication<Application>()
            val doc = android.graphics.pdf.PdfDocument()
            val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            val titlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(21, 93, 212)
                textSize = 16f
                isFakeBoldText = true
            }
            val bodyPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(22, 24, 29)
                textSize = 11.5f
            }

            var y = 48f
            lines.forEachIndexed { idx, line ->
                if (y > 800f) return@forEachIndexed
                val paint = if (idx == 0 || line.endsWith(":")) titlePaint else bodyPaint
                canvas.drawText(line, 36f, y, paint)
                y += if (idx == 0) 26f else 18f
            }
            doc.finishPage(page)

            val savedUri: String? = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out -> doc.writeTo(out) }
                    values.clear()
                    values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri.toString()
                } else null
            } else {
                @Suppress("DEPRECATION")
                val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                val file = java.io.File(dir, fileName)
                java.io.FileOutputStream(file).use { out -> doc.writeTo(out) }
                android.net.Uri.fromFile(file).toString()
            }
            doc.close()
            savedUri
        }.getOrNull()
    }

    fun clearExportedReport() {
        _uiState.update { it.copy(exportedReportText = null, exportedPdfUri = null, exportedPdfFileName = null) }
    }
}
