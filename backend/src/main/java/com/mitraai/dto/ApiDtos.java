package com.mitraai.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.List;

public class ApiDtos {

    public record TelemetryRequest(
            @NotBlank String connectivityMode,
            @NotBlank String currentRoom,
            int batteryPercent,
            double latitude,
            double longitude,
            double accelMagnitudeG,
            int doorLingerMinutes
    ) {}

    public record MedVerifyRequest(
            @NotBlank String ocrExtractedText,
            @NotBlank String currentSlot,
            String aiInferencePath,
            long latencyMs
    ) {}

    public record MedVerifyResponse(
            String status, // VERIFIED_CORRECT, WRONG_SLOT, ALREADY_TAKEN, UNRECOGNIZED
            String matchedMedicine,
            String matchedDosage,
            String spokenGuidance,
            String logId,
            String safeAmount,
            String safetyKnowledgeNote
    ) {}

    public record SafeReturnRequest(
            double currentLatitude,
            double currentLongitude
    ) {}

    public record SafeReturnStep(
            int stepNumber,
            String landmarkName,
            String visualCue,
            String spokenDirection
    ) {}

    public record SafeReturnResponse(
            boolean outsideSafeZone,
            double distanceFromHomeMeters,
            String status,
            String caregiverAlertMessage,
            List<SafeReturnStep> steps
    ) {}

    public record SosEmergencyRequest(
            @NotBlank String triggerSource, // IMU_FALL_IMPACT, VOICE_HELP_CRY, PHYSICAL_BUTTON, CAREGIVER_REMOTE
            double peakGImpact,
            double latitude,
            double longitude,
            String extraNote
    ) {}

    public record AnonymizedEventRequest(
            @NotBlank String intentCategory,
            String agitationLevel,
            String vocalEmotionState,
            int repetitionCountToday,
            @NotBlank String aiEngineUsed,
            long latencyMs,
            String summaryNote
    ) {}

    public record DelegatedTrustRequest(
            boolean confirmed,
            String primaryInHomeCaregiverName,
            String primaryInHomeCaregiverPhone,
            String secondaryCaregiverName,
            String secondaryCaregiverPhone,
            Boolean scheduleEditingEnabled,
            Boolean geofenceEditingEnabled,
            Boolean medicineEditingEnabled
    ) {}

    public record HazardAlertRequest(
            @NotBlank String hazardType, // ROAD_TRAFFIC, BALCONY_EDGE, STAIRCASE_EDGE
            String verbalCheckResponse,
            boolean unresponsive,
            double latitude,
            double longitude
    ) {}

    public record PhoneSeparationRequest(
            int bleRssiDbm,
            boolean disconnected
    ) {}

    public record OfflineSyncBatchRequest(
            List<AnonymizedEventRequest> events,
            List<MedVerifyRequest> medLogs,
            String latestRoom,
            int batteryPercent
    ) {}

    public record DailyDigestResponse(
            String patientId,
            String date,
            String overallCognitiveState,
            double medicationAdherencePct,
            int totalVerifiedDoses,
            int totalPrescribedDoses,
            int stepsToday,
            int hydrationGlassesToday,
            int hydrationTargetGlasses,
            int repetitiveQueriesCount,
            int agitationSpikesCount,
            boolean sundowningRiskFlag,
            int wanderingEventsCount,
            int emergencyAlertsCount,
            int onDeviceInferenceCount,
            int cloudInferenceCount,
            List<Double> stabilityCurvePoints,
            String clinicalNarrative,
            int overallStabilityScore,
            int concerningQuestionsCount,
            int emotionalImbalanceEvents,
            String peakAgitationWindow,
            List<Integer> hourlyRepetitionCounts,
            List<String> topRecurringThemes,
            double sleepHoursLastNight,
            int resistanceToCareCount
    ) {}

    public record SopDefinition(
            String sopCode,
            String title,
            String triggerCondition,
            String aiAction,
            String appAction,
            String escalationRule,
            String severity
    ) {}

    public record AiChatRequest(
            String query,
            List<String> conversationHistory,
            String imageBase64,
            String apiKeyOverride
    ) {}

    public record AiChatResponse(
            String spokenReply,
            String engineUsed,
            String intentAction,
            String targetRoute,
            String scheduleMutationJson,
            String safetySummary,
            boolean piiSafe
    ) {}

    public record PatientBootstrapBundle(
            Object patient,
            Object guardrailConfig,
            List<?> familyMembers,
            List<?> memoryCards,
            List<?> prescriptions,
            List<?> medicationLogs,
            List<?> householdObjects,
            List<?> routineTasks,
            List<?> geofences,
            List<?> landmarks,
            List<?> voiceNotes,
            List<?> caretakers,
            List<SopDefinition> sopDefinitions
    ) {}
}

