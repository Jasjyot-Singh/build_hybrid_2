package com.mitraai.patient.data.model

data class PatientProfile(
    val id: String = "pat_dadaji_01",
    val fullName: String = "Rameshwar Sharma",
    val preferredName: String = "Dadaji",
    val primaryLanguage: String = "hi-IN",
    val emergencyPhone: String = "+919876543210",
    val caregiverName: String = "Priya Sharma",
    val pendantUdid: String = "MITRA-PENDANT-01",
    val connectivityMode: String = "ONLINE_HYBRID",
    val currentRoom: String = "Living Room",
    val batteryPercent: Int = 88,
    val lastLatitude: Double = 26.846723,
    val lastLongitude: Double = 80.946198,
    val wandering: Boolean = false,
    val delegatedTrustConfirmed: Boolean = true,
    val primaryInHomeCaregiverName: String? = "Meera Sharma",
    val primaryInHomeCaregiverPhone: String? = "+919876500111",
    val secondaryCaregiverName: String? = "Priya Sharma",
    val secondaryCaregiverPhone: String? = "+919876543210",
    val bleRssiDbm: Int = -62,
    val hydrationGlassesToday: Int = 4,
    val hydrationTargetGlasses: Int = 6,
    val stepsToday: Int = 3420,
    val scheduleEditingEnabled: Boolean = true,
    val geofenceEditingEnabled: Boolean = true,
    val medicineEditingEnabled: Boolean = true
)

data class HybridGuardrailConfig(
    val id: String = "cfg_01",
    val patientId: String = "pat_dadaji_01",
    val hybridModeGeneral: String = "PREFER_ON_DEVICE",
    val strictPrivacyOnDevice: Boolean = true,
    val faceConfidenceThreshold: Double = 0.85,
    val proactiveCheckinIntervalMins: Int = 90,
    val fallImmobilityTimeoutSec: Int = 15,
    val wanderingRadiusMeters: Double = 300.0
)

data class FamilyMember(
    val id: String,
    val patientId: String,
    val name: String,
    val relationship: String,
    val city: String?,
    val localFeatureHash: String?,
    val whisperSummary: String?,
    val sharedMemories: String?,
    val photoBase64: String? = null,
    val voiceSampleNote: String? = null
)

data class CaregiverProfile(
    val id: String,
    val patientId: String,
    val fullName: String,
    val role: String,
    val phone: String,
    val email: String? = null,
    val canEditSchedule: Boolean = true,
    val canEditGeofence: Boolean = true,
    val canEditMedicines: Boolean = true,
    val primaryContact: Boolean = false
)

data class MemoryCard(
    val id: String,
    val patientId: String,
    val title: String,
    val storyScript: String,
    val tagsCsv: String?,
    val relatedMemberId: String?,
    val createdByAiMode: String?
)

data class Prescription(
    val id: String,
    val patientId: String,
    val medicineName: String,
    val dosage: String,
    val timingSlot: String,
    val mealInstruction: String?,
    val ocrKeywordsCsv: String?,
    val criticalAlertIfMissed: Boolean,
    val takenToday: Boolean = false,
    val tabletCountPerDose: Int = 1,
    val safetyNotes: String? = null
)

data class MedicationLog(
    val id: String,
    val patientId: String,
    val prescriptionId: String?,
    val medicineName: String,
    val verificationType: String,
    val aiInferencePath: String?,
    val latencyMs: Long,
    val notes: String?,
    val takenAt: String?
)

data class HouseholdObject(
    val id: String,
    val patientId: String,
    val objectName: String,
    val aliasesCsv: String?,
    val lastKnownLocation: String,
    val lastSeenRoom: String
)

data class RoutineTask(
    val id: String,
    val patientId: String,
    val title: String,
    val scheduledTime: String,
    val category: String,
    val promptText: String,
    val completedToday: Boolean,
    val criticalMedication: Boolean = false,
    val snoozeCountToday: Int = 0
)

data class GeofenceZone(
    val id: String,
    val patientId: String,
    val name: String,
    val centerLat: Double,
    val centerLng: Double,
    val radiusMeters: Double,
    val active: Boolean
)

data class Landmark(
    val id: String,
    val patientId: String,
    val name: String,
    val visualCue: String,
    val directionHome: String,
    val latitude: Double,
    val longitude: Double,
    val orderFromHome: Int
)

data class CaregiverVoiceNote(
    val id: String,
    val patientId: String,
    val senderName: String,
    val senderRelationship: String,
    val messageText: String,
    val scheduledTime: String,
    val playedToday: Boolean
)

data class PatientBootstrapBundle(
    val patient: PatientProfile,
    val guardrailConfig: HybridGuardrailConfig?,
    val familyMembers: List<FamilyMember> = emptyList(),
    val memoryCards: List<MemoryCard> = emptyList(),
    val prescriptions: List<Prescription> = emptyList(),
    val medicationLogs: List<MedicationLog> = emptyList(),
    val householdObjects: List<HouseholdObject> = emptyList(),
    val routineTasks: List<RoutineTask> = emptyList(),
    val geofences: List<GeofenceZone> = emptyList(),
    val landmarks: List<Landmark> = emptyList(),
    val voiceNotes: List<CaregiverVoiceNote> = emptyList(),
    val caretakers: List<CaregiverProfile> = emptyList(),
    val sopDefinitions: List<SopDefinition> = emptyList()
)

data class SopDefinition(
    val sopCode: String,
    val title: String,
    val triggerCondition: String,
    val aiAction: String,
    val appAction: String,
    val escalationRule: String,
    val severity: String
)

data class AiChatRequest(
    val query: String,
    val conversationHistory: List<String> = emptyList(),
    val imageBase64: String? = null,
    val apiKeyOverride: String? = null
)

data class AiChatResponse(
    val spokenReply: String,
    val engineUsed: String,
    val intentAction: String = "NONE",
    val targetRoute: String = "",
    val scheduleMutationJson: String = "",
    val safetySummary: String = "",
    val piiSafe: Boolean = true
)

data class TelemetryRequest(
    val connectivityMode: String,
    val currentRoom: String,
    val batteryPercent: Int,
    val latitude: Double,
    val longitude: Double,
    val accelMagnitudeG: Double,
    val doorLingerMinutes: Int
)

data class MedVerifyRequest(
    val ocrExtractedText: String,
    val currentSlot: String,
    val aiInferencePath: String,
    val latencyMs: Long
)

data class MedVerifyResponse(
    val status: String,
    val matchedMedicine: String,
    val matchedDosage: String,
    val spokenGuidance: String,
    val logId: String?,
    val safeAmount: String? = "1 tablet",
    val safetyKnowledgeNote: String? = null,
    val generalUses: String? = null,
    val whenToTake: String? = null,
    val inSchedule: Boolean? = null
)

data class SafeReturnRequest(
    val currentLatitude: Double,
    val currentLongitude: Double
)

data class SafeReturnStep(
    val stepNumber: Int,
    val landmarkName: String,
    val visualCue: String,
    val spokenDirection: String
)

data class SafeReturnResponse(
    val outsideSafeZone: Boolean,
    val distanceFromHomeMeters: Double,
    val status: String,
    val caregiverAlertMessage: String?,
    val steps: List<SafeReturnStep> = emptyList()
)

data class SosEmergencyRequest(
    val triggerSource: String,
    val peakGImpact: Double,
    val latitude: Double,
    val longitude: Double,
    val extraNote: String
)

data class AlertEvent(
    val id: String,
    val patientId: String,
    val alertType: String,
    val severity: String,
    val message: String,
    val latitude: Double,
    val longitude: Double,
    val acknowledged: Boolean,
    val createdAt: String?
)

data class AnonymizedEventRequest(
    val intentCategory: String,
    val agitationLevel: String,
    val vocalEmotionState: String = "CALM",
    val repetitionCountToday: Int,
    val aiEngineUsed: String,
    val latencyMs: Long,
    val summaryNote: String
)

data class DelegatedTrustRequest(
    val confirmed: Boolean,
    val primaryInHomeCaregiverName: String,
    val primaryInHomeCaregiverPhone: String,
    val secondaryCaregiverName: String,
    val secondaryCaregiverPhone: String,
    val scheduleEditingEnabled: Boolean? = null,
    val geofenceEditingEnabled: Boolean? = null,
    val medicineEditingEnabled: Boolean? = null
)

data class DailyDigestResponse(
    val patientId: String = "pat_dadaji_01",
    val date: String = "2026-11-27",
    val overallCognitiveState: String = "CALM_AND_ORIENTED",
    val medicationAdherencePct: Double = 0.0,
    val totalVerifiedDoses: Int = 0,
    val totalPrescribedDoses: Int = 0,
    val stepsToday: Int = 3420,
    val hydrationGlassesToday: Int = 4,
    val hydrationTargetGlasses: Int = 6,
    val repetitiveQueriesCount: Int = 12,
    val agitationSpikesCount: Int = 0,
    val sundowningRiskFlag: Boolean = false,
    val wanderingEventsCount: Int = 0,
    val emergencyAlertsCount: Int = 0,
    val onDeviceInferenceCount: Int = 4,
    val cloudInferenceCount: Int = 0,
    val stabilityCurvePoints: List<Double> = listOf(0.18, 0.22, 0.20, 0.28, 0.78, 0.22),
    val clinicalNarrative: String = "",
    val overallStabilityScore: Int = 8,
    val concerningQuestionsCount: Int = 2,
    val emotionalImbalanceEvents: Int = 1,
    val peakAgitationWindow: String = "5:00 PM – 6:30 PM (Sundowning Window)",
    val hourlyRepetitionCounts: List<Int> = listOf(1, 2, 1, 3, 4, 2),
    val topRecurringThemes: List<String> = listOf("Family arrivals", "Temporal checks", "Medicine reassurance"),
    val sleepHoursLastNight: Double = 7.2,
    val resistanceToCareCount: Int = 0
)

data class HazardAlertRequest(
    val hazardType: String,
    val verbalCheckResponse: String,
    val unresponsive: Boolean,
    val latitude: Double,
    val longitude: Double
)

data class PhoneSeparationRequest(
    val bleRssiDbm: Int,
    val disconnected: Boolean
)

data class OfflineSyncBatchRequest(
    val events: List<AnonymizedEventRequest>,
    val medLogs: List<MedVerifyRequest>,
    val latestRoom: String,
    val batteryPercent: Int
)

data class SyncBatchResponse(
    val status: String,
    val itemsReconciled: Int
)

data class HealthResponse(
    val status: String,
    val service: String,
    val timestamp: String
)

