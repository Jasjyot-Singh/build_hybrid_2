package com.mitraai.service;

import com.mitraai.dto.ApiDtos.*;
import com.mitraai.entity.*;
import com.mitraai.repository.*;
import com.mitraai.ws.PendantWebSocketHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class PatientOrchestratorService {

    private final PatientRepository patientRepo;
    private final HybridGuardrailConfigRepository configRepo;
    private final FamilyMemberRepository familyRepo;
    private final MemoryCardRepository memoryRepo;
    private final PrescriptionRepository rxRepo;
    private final MedicationLogRepository medLogRepo;
    private final HouseholdObjectRepository objRepo;
    private final RoutineTaskRepository routineRepo;
    private final GeofenceZoneRepository geofenceRepo;
    private final LandmarkRepository landmarkRepo;
    private final CaregiverVoiceNoteRepository voiceNoteRepo;
    private final AnonymizedEventRepository eventRepo;
    private final AlertEventRepository alertRepo;
    private final CaregiverProfileRepository caregiverRepo;
    private final MedicationVerificationService medService;
    private final NavigationAndSafetyService navSafetyService;
    private final AlertSopRegistryService sopRegistry;
    private final PendantWebSocketHandler wsHandler;

    public PatientOrchestratorService(
            PatientRepository patientRepo,
            HybridGuardrailConfigRepository configRepo,
            FamilyMemberRepository familyRepo,
            MemoryCardRepository memoryRepo,
            PrescriptionRepository rxRepo,
            MedicationLogRepository medLogRepo,
            HouseholdObjectRepository objRepo,
            RoutineTaskRepository routineRepo,
            GeofenceZoneRepository geofenceRepo,
            LandmarkRepository landmarkRepo,
            CaregiverVoiceNoteRepository voiceNoteRepo,
            AnonymizedEventRepository eventRepo,
            AlertEventRepository alertRepo,
            CaregiverProfileRepository caregiverRepo,
            MedicationVerificationService medService,
            NavigationAndSafetyService navSafetyService,
            AlertSopRegistryService sopRegistry,
            PendantWebSocketHandler wsHandler) {
        this.patientRepo = patientRepo;
        this.configRepo = configRepo;
        this.familyRepo = familyRepo;
        this.memoryRepo = memoryRepo;
        this.rxRepo = rxRepo;
        this.medLogRepo = medLogRepo;
        this.objRepo = objRepo;
        this.routineRepo = routineRepo;
        this.geofenceRepo = geofenceRepo;
        this.landmarkRepo = landmarkRepo;
        this.voiceNoteRepo = voiceNoteRepo;
        this.eventRepo = eventRepo;
        this.alertRepo = alertRepo;
        this.caregiverRepo = caregiverRepo;
        this.medService = medService;
        this.navSafetyService = navSafetyService;
        this.sopRegistry = sopRegistry;
        this.wsHandler = wsHandler;
    }

    public PatientBootstrapBundle getBootstrapBundle(String patientId) {
        Patient patient = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        HybridGuardrailConfig cfg = configRepo.findByPatientId(patientId).orElse(null);
        return new PatientBootstrapBundle(
                patient,
                cfg,
                familyRepo.findByPatientId(patientId),
                memoryRepo.findByPatientIdOrderByCreatedAtDesc(patientId),
                rxRepo.findByPatientId(patientId),
                medLogRepo.findByPatientIdOrderByTakenAtDesc(patientId),
                objRepo.findByPatientId(patientId),
                routineRepo.findByPatientIdOrderByScheduledTimeAsc(patientId),
                geofenceRepo.findByPatientIdAndActiveTrue(patientId),
                landmarkRepo.findByPatientIdOrderByOrderFromHomeAsc(patientId),
                voiceNoteRepo.findByPatientIdOrderByCreatedAtDesc(patientId),
                caregiverRepo.findByPatientIdOrderByPrimaryContactDescFullNameAsc(patientId),
                sopRegistry.getAllSops()
        );
    }

    @Transactional
    public Patient ingestTelemetry(String patientId, TelemetryRequest req) {
        Patient p = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        p.setConnectivityMode(req.connectivityMode());
        p.setCurrentRoom(req.currentRoom());
        p.setBatteryPercent(req.batteryPercent());
        p.setLastLatitude(req.latitude());
        p.setLastLongitude(req.longitude());
        p.setLastHeartbeatAt(Instant.now());

        if (req.doorLingerMinutes() >= 3) {
            AlertEvent linger = new AlertEvent();
            linger.setId("alt_" + UUID.randomUUID().toString().substring(0, 8));
            linger.setPatientId(patientId);
            linger.setAlertType("DOOR_LINGERING");
            linger.setSeverity("MEDIUM");
            linger.setMessage(p.getPreferredName() + " has been standing near the Main Door for " + req.doorLingerMinutes() + " minutes.");
            linger.setLatitude(req.latitude());
            linger.setLongitude(req.longitude());
            linger.setAcknowledged(false);
            linger.setCreatedAt(Instant.now());
            alertRepo.save(linger);
            wsHandler.broadcastEvent(patientId, "DOOR_LINGERING", linger);
        }

        if (req.accelMagnitudeG() >= 3.5) {
            navSafetyService.triggerSos(patientId, new SosEmergencyRequest(
                    "IMU_FALL_IMPACT", req.accelMagnitudeG(), req.latitude(), req.longitude(),
                    "High-G fall impact detected automatically from pendant IMU."
            ));
        }

        Patient saved = patientRepo.save(p);
        wsHandler.broadcastEvent(patientId, "TELEMETRY_HEARTBEAT", saved);
        return saved;
    }

    @Transactional
    public AnonymizedEvent recordAnonymizedEvent(String patientId, AnonymizedEventRequest req) {
        AnonymizedEvent ev = new AnonymizedEvent();
        ev.setId("evt_" + UUID.randomUUID().toString().substring(0, 8));
        ev.setPatientId(patientId);
        ev.setIntentCategory(req.intentCategory());
        ev.setAgitationLevel(req.agitationLevel() != null ? req.agitationLevel() : "CALM");
        ev.setVocalEmotionState(req.vocalEmotionState() != null ? req.vocalEmotionState() : "CALM");
        ev.setRepetitionCountToday(req.repetitionCountToday());
        ev.setAiEngineUsed(req.aiEngineUsed());
        ev.setLatencyMs(req.latencyMs());
        ev.setPiiUploaded(false);
        ev.setSummaryNote(req.summaryNote());
        ev.setOccurredAt(Instant.now());
        AnonymizedEvent saved = eventRepo.save(ev);
        wsHandler.broadcastEvent(patientId, "HYBRID_AI_EVENT", saved);
        return saved;
    }

    @Transactional
    public int syncOfflineBatch(String patientId, OfflineSyncBatchRequest batch) {
        int synced = 0;
        if (batch.events() != null) {
            for (AnonymizedEventRequest e : batch.events()) {
                recordAnonymizedEvent(patientId, e);
                synced++;
            }
        }
        if (batch.medLogs() != null) {
            for (MedVerifyRequest m : batch.medLogs()) {
                medService.verifyAndLog(patientId, m);
                synced++;
            }
        }
        patientRepo.findById(patientId).ifPresent(p -> {
            p.setConnectivityMode("ONLINE_HYBRID");
            if (batch.latestRoom() != null && !batch.latestRoom().isBlank()) {
                p.setCurrentRoom(batch.latestRoom());
            }
            if (batch.batteryPercent() > 0) {
                p.setBatteryPercent(batch.batteryPercent());
            }
            p.setLastHeartbeatAt(Instant.now());
            patientRepo.save(p);
        });
        return synced;
    }

    @Transactional
    public HybridGuardrailConfig updateConfig(String patientId, HybridGuardrailConfig incoming) {
        HybridGuardrailConfig cfg = configRepo.findByPatientId(patientId)
                .orElseGet(() -> {
                    HybridGuardrailConfig created = new HybridGuardrailConfig();
                    created.setId("cfg_" + UUID.randomUUID().toString().substring(0, 8));
                    created.setPatientId(patientId);
                    return created;
                });
        cfg.setHybridModeGeneral(incoming.getHybridModeGeneral());
        cfg.setStrictPrivacyOnDevice(incoming.isStrictPrivacyOnDevice());
        cfg.setFaceConfidenceThreshold(incoming.getFaceConfidenceThreshold());
        cfg.setProactiveCheckinIntervalMins(incoming.getProactiveCheckinIntervalMins());
        cfg.setFallImmobilityTimeoutSec(incoming.getFallImmobilityTimeoutSec());
        cfg.setWanderingRadiusMeters(incoming.getWanderingRadiusMeters());
        cfg.setUpdatedAt(Instant.now());
        HybridGuardrailConfig saved = configRepo.save(cfg);
        wsHandler.broadcastEvent(patientId, "CONFIG_UPDATED", saved);
        return saved;
    }

    @Transactional
    public Patient delegateTrust(String patientId, DelegatedTrustRequest req) {
        Patient p = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        p.setDelegatedTrustConfirmed(req.confirmed());
        if (req.primaryInHomeCaregiverName() != null && !req.primaryInHomeCaregiverName().isBlank()) {
            p.setPrimaryInHomeCaregiverName(req.primaryInHomeCaregiverName());
        }
        if (req.primaryInHomeCaregiverPhone() != null && !req.primaryInHomeCaregiverPhone().isBlank()) {
            p.setPrimaryInHomeCaregiverPhone(req.primaryInHomeCaregiverPhone());
        }
        if (req.secondaryCaregiverName() != null && !req.secondaryCaregiverName().isBlank()) {
            p.setSecondaryCaregiverName(req.secondaryCaregiverName());
            p.setCaregiverName(req.secondaryCaregiverName());
        }
        if (req.secondaryCaregiverPhone() != null && !req.secondaryCaregiverPhone().isBlank()) {
            p.setSecondaryCaregiverPhone(req.secondaryCaregiverPhone());
            p.setEmergencyPhone(req.secondaryCaregiverPhone());
        }
        if (req.scheduleEditingEnabled() != null) p.setScheduleEditingEnabled(req.scheduleEditingEnabled());
        if (req.geofenceEditingEnabled() != null) p.setGeofenceEditingEnabled(req.geofenceEditingEnabled());
        if (req.medicineEditingEnabled() != null) p.setMedicineEditingEnabled(req.medicineEditingEnabled());
        Patient saved = patientRepo.save(p);
        wsHandler.broadcastEvent(patientId, "DELEGATED_TRUST_UPDATED", saved);
        return saved;
    }

    @Transactional
    public Patient logHydrationGlass(String patientId) {
        Patient p = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        p.setHydrationGlassesToday(p.getHydrationGlassesToday() + 1);
        Patient saved = patientRepo.save(p);
        wsHandler.broadcastEvent(patientId, "HYDRATION_LOGGED", saved);
        return saved;
    }

    @Transactional
    public Patient swapEmergencyHierarchy(String patientId) {
        Patient p = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        String oldPrimaryName = p.getPrimaryInHomeCaregiverName();
        String oldPrimaryPhone = p.getPrimaryInHomeCaregiverPhone();
        p.setPrimaryInHomeCaregiverName(p.getSecondaryCaregiverName());
        p.setPrimaryInHomeCaregiverPhone(p.getSecondaryCaregiverPhone());
        p.setSecondaryCaregiverName(oldPrimaryName);
        p.setSecondaryCaregiverPhone(oldPrimaryPhone);
        if (oldPrimaryName != null) p.setCaregiverName(oldPrimaryName);
        if (oldPrimaryPhone != null) p.setEmergencyPhone(oldPrimaryPhone);
        Patient saved = patientRepo.save(p);
        wsHandler.broadcastEvent(patientId, "TRUST_HIERARCHY_SWAPPED", saved);
        return saved;
    }

    @Transactional
    public RoutineTask snoozeRoutineTask(String patientId, String taskId) {
        RoutineTask task = routineRepo.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Routine task not found: " + taskId));
        task.setSnoozeCountToday(task.getSnoozeCountToday() + 1);
        task.setLastSnoozedAt(Instant.now());
        RoutineTask saved = routineRepo.save(task);

        if (task.isCriticalMedication() && task.getSnoozeCountToday() >= 3) {
            AlertEvent alert = new AlertEvent();
            alert.setId("snz_" + UUID.randomUUID().toString().substring(0, 8));
            alert.setPatientId(patientId);
            alert.setAlertType("SNOOZED_CRITICAL_MED");
            alert.setSeverity("HIGH");
            alert.setMessage("Polite Persistence escalated: '" + task.getTitle() + "' snoozed " + task.getSnoozeCountToday() + " times today.");
            alert.setAcknowledged(false);
            alert.setCreatedAt(Instant.now());
            alertRepo.save(alert);
            wsHandler.broadcastEvent(patientId, "SNOOZED_CRITICAL_MED", alert);
        }
        return saved;
    }
}

