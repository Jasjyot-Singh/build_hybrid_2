package com.mitraai.controller;

import com.mitraai.dto.ApiDtos.*;
import com.mitraai.entity.*;
import com.mitraai.repository.*;
import com.mitraai.service.*;
import com.mitraai.ws.PendantWebSocketHandler;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
public class MitraApiController {

    private final PatientOrchestratorService orchestrator;
    private final MedicationVerificationService medService;
    private final NavigationAndSafetyService navSafetyService;
    private final ClinicalDigestService digestService;
    private final FamilyMemberRepository familyRepo;
    private final MemoryCardRepository memoryRepo;
    private final PrescriptionRepository rxRepo;
    private final MedicationLogRepository medLogRepo;
    private final HouseholdObjectRepository objRepo;
    private final RoutineTaskRepository routineRepo;
    private final GeofenceZoneRepository geofenceRepo;
    private final LandmarkRepository landmarkRepo;
    private final PatientRepository patientRepo;
    private final AnonymizedEventRepository eventRepo;
    private final AlertEventRepository alertRepo;
    private final CaregiverVoiceNoteRepository voiceNoteRepo;
    private final CaregiverProfileRepository caregiverRepo;
    private final AlertSopRegistryService sopRegistry;
    private final GeminiAiService geminiAiService;
    private final PendantWebSocketHandler wsHandler;

    public MitraApiController(
            PatientOrchestratorService orchestrator,
            MedicationVerificationService medService,
            NavigationAndSafetyService navSafetyService,
            ClinicalDigestService digestService,
            FamilyMemberRepository familyRepo,
            MemoryCardRepository memoryRepo,
            PrescriptionRepository rxRepo,
            MedicationLogRepository medLogRepo,
            HouseholdObjectRepository objRepo,
            RoutineTaskRepository routineRepo,
            GeofenceZoneRepository geofenceRepo,
            LandmarkRepository landmarkRepo,
            PatientRepository patientRepo,
            AnonymizedEventRepository eventRepo,
            AlertEventRepository alertRepo,
            CaregiverVoiceNoteRepository voiceNoteRepo,
            CaregiverProfileRepository caregiverRepo,
            AlertSopRegistryService sopRegistry,
            GeminiAiService geminiAiService,
            PendantWebSocketHandler wsHandler) {
        this.orchestrator = orchestrator;
        this.medService = medService;
        this.navSafetyService = navSafetyService;
        this.digestService = digestService;
        this.familyRepo = familyRepo;
        this.memoryRepo = memoryRepo;
        this.rxRepo = rxRepo;
        this.medLogRepo = medLogRepo;
        this.objRepo = objRepo;
        this.routineRepo = routineRepo;
        this.geofenceRepo = geofenceRepo;
        this.landmarkRepo = landmarkRepo;
        this.patientRepo = patientRepo;
        this.eventRepo = eventRepo;
        this.alertRepo = alertRepo;
        this.voiceNoteRepo = voiceNoteRepo;
        this.caregiverRepo = caregiverRepo;
        this.sopRegistry = sopRegistry;
        this.geminiAiService = geminiAiService;
        this.wsHandler = wsHandler;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        boolean keyOk = geminiAiService.isKeyConfigured();
        return Map.of(
                "status", "UP",
                "service", "mitra-hybrid-backend",
                "geminiKeyConfigured", keyOk,
                "cloudAiStatus", keyOk ? "CONFIGURED" : "KEY_NOT_SET",
                "timestamp", Instant.now().toString()
        );
    }

    @GetMapping("/patients/{patientId}/bootstrap")
    public PatientBootstrapBundle bootstrap(@PathVariable String patientId) {
        return orchestrator.getBootstrapBundle(patientId);
    }

    @PostMapping("/patients/{patientId}/telemetry")
    public Patient telemetry(@PathVariable String patientId, @Valid @RequestBody TelemetryRequest req) {
        return orchestrator.ingestTelemetry(patientId, req);
    }

    @PostMapping("/patients/{patientId}/events/anonymized")
    public AnonymizedEvent recordEvent(@PathVariable String patientId, @Valid @RequestBody AnonymizedEventRequest req) {
        return orchestrator.recordAnonymizedEvent(patientId, req);
    }

    @GetMapping("/patients/{patientId}/events/anonymized")
    public List<AnonymizedEvent> listEvents(@PathVariable String patientId) {
        return eventRepo.findByPatientIdOrderByOccurredAtDesc(patientId);
    }

    @PostMapping("/patients/{patientId}/events/sync-batch")
    public Map<String, Object> syncBatch(@PathVariable String patientId, @RequestBody OfflineSyncBatchRequest batch) {
        int count = orchestrator.syncOfflineBatch(patientId, batch);
        return Map.of("status", "SYNCED", "itemsReconciled", count);
    }

    @PostMapping("/patients/{patientId}/medications/verify-log")
    public MedVerifyResponse verifyMedication(@PathVariable String patientId, @Valid @RequestBody MedVerifyRequest req) {
        return medService.verifyAndLog(patientId, req);
    }

    @GetMapping("/patients/{patientId}/medications/logs")
    public List<MedicationLog> listMedLogs(@PathVariable String patientId) {
        return medLogRepo.findByPatientIdOrderByTakenAtDesc(patientId);
    }

    @PostMapping("/patients/{patientId}/prescriptions")
    public Prescription addPrescription(@PathVariable String patientId, @RequestBody Prescription rx) {
        if (rx.getId() == null || rx.getId().isBlank()) {
            rx.setId("rx_" + UUID.randomUUID().toString().substring(0, 8));
        }
        rx.setPatientId(patientId);
        return rxRepo.save(rx);
    }

    @PutMapping("/patients/{patientId}/prescriptions/{rxId}")
    public ResponseEntity<Prescription> updatePrescription(
            @PathVariable String patientId,
            @PathVariable String rxId,
            @RequestBody Prescription updated) {
        return rxRepo.findById(rxId)
                .map(rx -> {
                    if (updated.getMedicineName() != null) rx.setMedicineName(updated.getMedicineName());
                    if (updated.getDosage() != null) rx.setDosage(updated.getDosage());
                    if (updated.getTimingSlot() != null) rx.setTimingSlot(updated.getTimingSlot());
                    if (updated.getMealInstruction() != null) rx.setMealInstruction(updated.getMealInstruction());
                    if (updated.getSafetyNotes() != null) rx.setSafetyNotes(updated.getSafetyNotes());
                    if (updated.getTabletCountPerDose() > 0) rx.setTabletCountPerDose(updated.getTabletCountPerDose());
                    rx.setTakenToday(updated.isTakenToday());
                    Prescription saved = rxRepo.save(rx);
                    wsHandler.broadcastEvent(patientId, "PRESCRIPTION_UPDATED", saved);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/patients/{patientId}/prescriptions/{rxId}/toggle-taken")
    public ResponseEntity<Prescription> togglePrescriptionTaken(
            @PathVariable String patientId,
            @PathVariable String rxId) {
        return rxRepo.findById(rxId)
                .map(rx -> {
                    rx.setTakenToday(!rx.isTakenToday());
                    Prescription saved = rxRepo.save(rx);
                    wsHandler.broadcastEvent(patientId, "PRESCRIPTION_UPDATED", saved);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/patients/{patientId}/prescriptions/{rxId}")
    public ResponseEntity<Map<String, Object>> deletePrescription(
            @PathVariable String patientId,
            @PathVariable String rxId) {
        if (!rxRepo.existsById(rxId)) {
            return ResponseEntity.notFound().build();
        }
        rxRepo.deleteById(rxId);
        wsHandler.broadcastEvent(patientId, "PRESCRIPTION_UPDATED", Map.of("deletedId", rxId));
        return ResponseEntity.ok(Map.of("deletedId", rxId, "status", "DELETED"));
    }

    @GetMapping("/sops")
    public List<SopDefinition> listSops() {
        return sopRegistry.getAllSops();
    }

    @GetMapping("/patients/{patientId}/caretakers")
    public List<CaregiverProfile> listCaretakers(@PathVariable String patientId) {
        return caregiverRepo.findByPatientIdOrderByPrimaryContactDescFullNameAsc(patientId);
    }

    @PostMapping("/patients/{patientId}/caretakers")
    public CaregiverProfile addCaretaker(@PathVariable String patientId, @RequestBody CaregiverProfile cg) {
        if (cg.getId() == null || cg.getId().isBlank()) {
            cg.setId("cg_" + UUID.randomUUID().toString().substring(0, 8));
        }
        cg.setPatientId(patientId);
        CaregiverProfile saved = caregiverRepo.save(cg);
        wsHandler.broadcastEvent(patientId, "CARETAKER_ADDED", saved);
        return saved;
    }

    @PostMapping("/patients/{patientId}/ai/chat")
    public AiChatResponse aiChat(@PathVariable String patientId, @RequestBody AiChatRequest req) {
        return geminiAiService.chatWithContext(patientId, req);
    }

    @PostMapping("/patients/{patientId}/family")
    public FamilyMember addFamilyMember(@PathVariable String patientId, @RequestBody FamilyMember fm) {
        if (fm.getId() == null || fm.getId().isBlank()) {
            fm.setId("fam_" + UUID.randomUUID().toString().substring(0, 8));
        }
        fm.setPatientId(patientId);
        return familyRepo.save(fm);
    }

    @PutMapping("/patients/{patientId}/family/{famId}")
    public ResponseEntity<FamilyMember> updateFamilyMember(
            @PathVariable String patientId,
            @PathVariable String famId,
            @RequestBody FamilyMember updated) {
        return familyRepo.findById(famId)
                .map(fm -> {
                    if (updated.getName() != null) fm.setName(updated.getName());
                    if (updated.getRelationship() != null) fm.setRelationship(updated.getRelationship());
                    if (updated.getCity() != null) fm.setCity(updated.getCity());
                    if (updated.getWhisperSummary() != null) fm.setWhisperSummary(updated.getWhisperSummary());
                    if (updated.getSharedMemories() != null) fm.setSharedMemories(updated.getSharedMemories());
                    if (updated.getPhotoBase64() != null) fm.setPhotoBase64(updated.getPhotoBase64());
                    if (updated.getVoiceSampleNote() != null) fm.setVoiceSampleNote(updated.getVoiceSampleNote());
                    return ResponseEntity.ok(familyRepo.save(fm));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/patients/{patientId}/family/{famId}")
    public ResponseEntity<Map<String, Object>> deleteFamilyMember(
            @PathVariable String patientId,
            @PathVariable String famId) {
        if (!familyRepo.existsById(famId)) return ResponseEntity.notFound().build();
        familyRepo.deleteById(famId);
        return ResponseEntity.ok(Map.of("deletedId", famId, "status", "DELETED"));
    }

    @PostMapping("/patients/{patientId}/memories")
    public MemoryCard addMemoryCard(@PathVariable String patientId, @RequestBody MemoryCard card) {
        if (card.getId() == null || card.getId().isBlank()) {
            card.setId("mem_" + UUID.randomUUID().toString().substring(0, 8));
        }
        card.setPatientId(patientId);
        card.setCreatedAt(Instant.now());
        MemoryCard saved = memoryRepo.save(card);
        wsHandler.broadcastEvent(patientId, "MEMORY_CARD_ADDED", saved);
        return saved;
    }

    @PostMapping("/patients/{patientId}/routines")
    public RoutineTask addRoutine(@PathVariable String patientId, @RequestBody RoutineTask task) {
        if (task.getId() == null || task.getId().isBlank()) {
            task.setId("rt_" + UUID.randomUUID().toString().substring(0, 8));
        }
        task.setPatientId(patientId);
        RoutineTask saved = routineRepo.save(task);
        wsHandler.broadcastEvent(patientId, "ROUTINE_COMPLETED", saved);
        return saved;
    }

    @PutMapping("/patients/{patientId}/routines/{taskId}")
    public ResponseEntity<RoutineTask> updateRoutine(
            @PathVariable String patientId,
            @PathVariable String taskId,
            @RequestBody RoutineTask incoming) {
        return routineRepo.findById(taskId)
                .map(existing -> {
                    existing.setTitle(incoming.getTitle());
                    existing.setScheduledTime(incoming.getScheduledTime());
                    existing.setCategory(incoming.getCategory());
                    existing.setPromptText(incoming.getPromptText());
                    existing.setCriticalMedication(incoming.isCriticalMedication());
                    existing.setCompletedToday(incoming.isCompletedToday());
                    RoutineTask saved = routineRepo.save(existing);
                    wsHandler.broadcastEvent(patientId, "ROUTINE_COMPLETED", saved);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/patients/{patientId}/routines/{taskId}/toggle-completed")
    public ResponseEntity<RoutineTask> toggleRoutineCompleted(
            @PathVariable String patientId,
            @PathVariable String taskId) {
        return routineRepo.findById(taskId)
                .map(task -> {
                    boolean next = !task.isCompletedToday();
                    task.setCompletedToday(next);
                    task.setCompletedAt(next ? Instant.now() : null);
                    RoutineTask saved = routineRepo.save(task);
                    wsHandler.broadcastEvent(patientId, "ROUTINE_COMPLETED", saved);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/patients/{patientId}/routines/{taskId}")
    public ResponseEntity<Map<String, Object>> deleteRoutine(
            @PathVariable String patientId,
            @PathVariable String taskId) {
        if (!routineRepo.existsById(taskId)) return ResponseEntity.notFound().build();
        routineRepo.deleteById(taskId);
        wsHandler.broadcastEvent(patientId, "ROUTINE_COMPLETED", Map.of("deletedId", taskId));
        return ResponseEntity.ok(Map.of("deletedId", taskId, "status", "DELETED"));
    }

    @PostMapping("/patients/{patientId}/routines/{taskId}/complete")
    public ResponseEntity<RoutineTask> completeRoutine(@PathVariable String patientId, @PathVariable String taskId) {
        return routineRepo.findById(taskId)
                .map(task -> {
                    task.setCompletedToday(true);
                    task.setCompletedAt(Instant.now());
                    RoutineTask saved = routineRepo.save(task);
                    wsHandler.broadcastEvent(patientId, "ROUTINE_COMPLETED", saved);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/patients/{patientId}/objects/{objectId}/location")
    public ResponseEntity<HouseholdObject> updateObjectLocation(
            @PathVariable String patientId,
            @PathVariable String objectId,
            @RequestBody Map<String, String> body) {
        return objRepo.findById(objectId)
                .map(obj -> {
                    obj.setLastKnownLocation(body.getOrDefault("location", obj.getLastKnownLocation()));
                    obj.setLastSeenRoom(body.getOrDefault("room", obj.getLastSeenRoom()));
                    obj.setUpdatedAt(Instant.now());
                    return ResponseEntity.ok(objRepo.save(obj));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/patients/{patientId}/navigation/safe-return")
    public SafeReturnResponse safeReturn(@PathVariable String patientId, @RequestBody SafeReturnRequest req) {
        return navSafetyService.evaluateSafeReturn(patientId, req);
    }

    @PostMapping("/patients/{patientId}/emergency/sos")
    public AlertEvent triggerSos(@PathVariable String patientId, @Valid @RequestBody SosEmergencyRequest req) {
        return navSafetyService.triggerSos(patientId, req);
    }

    @GetMapping("/patients/{patientId}/alerts")
    public List<AlertEvent> listAlerts(@PathVariable String patientId) {
        return alertRepo.findByPatientIdOrderByCreatedAtDesc(patientId);
    }

    @PostMapping("/patients/{patientId}/alerts/{alertId}/acknowledge")
    public ResponseEntity<AlertEvent> acknowledgeAlert(@PathVariable String patientId, @PathVariable String alertId) {
        return alertRepo.findById(alertId)
                .map(alert -> {
                    alert.setAcknowledged(true);
                    return ResponseEntity.ok(alertRepo.save(alert));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/patients/{patientId}/digest")
    public DailyDigestResponse dailyDigest(@PathVariable String patientId) {
        return digestService.generateDailyDigest(patientId);
    }

    @PutMapping("/patients/{patientId}/config")
    public HybridGuardrailConfig updateConfig(@PathVariable String patientId, @RequestBody HybridGuardrailConfig cfg) {
        return orchestrator.updateConfig(patientId, cfg);
    }

    @PostMapping("/patients/{patientId}/voice-notes")
    public CaregiverVoiceNote addVoiceNote(@PathVariable String patientId, @RequestBody CaregiverVoiceNote note) {
        if (note.getId() == null || note.getId().isBlank()) {
            note.setId("vn_" + UUID.randomUUID().toString().substring(0, 8));
        }
        note.setPatientId(patientId);
        note.setCreatedAt(Instant.now());
        CaregiverVoiceNote saved = voiceNoteRepo.save(note);
        wsHandler.broadcastEvent(patientId, "VOICE_NOTE_ADDED", saved);
        return saved;
    }

    @PostMapping("/patients/{patientId}/geofences")
    public GeofenceZone addGeofence(@PathVariable String patientId, @RequestBody GeofenceZone zone) {
        if (zone.getId() == null || zone.getId().isBlank()) {
            zone.setId("geo_" + UUID.randomUUID().toString().substring(0, 8));
        }
        zone.setPatientId(patientId);
        zone.setActive(true);
        return geofenceRepo.save(zone);
    }

    @PostMapping("/patients/{patientId}/landmarks")
    public Landmark addLandmark(@PathVariable String patientId, @RequestBody Landmark landmark) {
        if (landmark.getId() == null || landmark.getId().isBlank()) {
            landmark.setId("lm_" + UUID.randomUUID().toString().substring(0, 8));
        }
        landmark.setPatientId(patientId);
        return landmarkRepo.save(landmark);
    }

    @PostMapping("/patients/{patientId}/objects")
    public HouseholdObject addObject(@PathVariable String patientId, @RequestBody HouseholdObject obj) {
        if (obj.getId() == null || obj.getId().isBlank()) {
            obj.setId("obj_" + UUID.randomUUID().toString().substring(0, 8));
        }
        obj.setPatientId(patientId);
        obj.setUpdatedAt(Instant.now());
        return objRepo.save(obj);
    }

    @PostMapping("/patients/{patientId}/pendant/pair")
    public ResponseEntity<Patient> pairPendant(@PathVariable String patientId, @RequestBody Map<String, String> body) {
        return patientRepo.findById(patientId)
                .map(p -> {
                    String udid = body.getOrDefault("pendantUdid", p.getPendantUdid());
                    p.setPendantUdid(udid);
                    p.setLastHeartbeatAt(Instant.now());
                    Patient saved = patientRepo.save(p);
                    wsHandler.broadcastEvent(patientId, "PENDANT_PAIRED", saved);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/patients/{patientId}/trust/delegate")
    public Patient delegateTrust(@PathVariable String patientId, @RequestBody DelegatedTrustRequest req) {
        return orchestrator.delegateTrust(patientId, req);
    }

    @PostMapping("/patients/{patientId}/routines/{taskId}/snooze")
    public RoutineTask snoozeRoutine(@PathVariable String patientId, @PathVariable String taskId) {
        return orchestrator.snoozeRoutineTask(patientId, taskId);
    }

    @PostMapping("/patients/{patientId}/safety/hazard")
    public AlertEvent reportHazard(@PathVariable String patientId, @Valid @RequestBody HazardAlertRequest req) {
        return navSafetyService.reportVisionHazard(patientId, req);
    }

    @PostMapping("/patients/{patientId}/safety/phone-separation")
    public AlertEvent reportPhoneSeparation(@PathVariable String patientId, @RequestBody PhoneSeparationRequest req) {
        return navSafetyService.reportPhoneSeparation(patientId, req);
    }

    @PostMapping("/patients/{patientId}/hydration")
    public Patient logHydration(@PathVariable String patientId) {
        return orchestrator.logHydrationGlass(patientId);
    }

    @PostMapping("/patients/{patientId}/trust/swap-order")
    public Patient swapEmergencyOrder(@PathVariable String patientId) {
        return orchestrator.swapEmergencyHierarchy(patientId);
    }

    @PostMapping("/patients/{patientId}/pendant/chime")
    public Map<String, Object> soundPendantChime(@PathVariable String patientId) {
        wsHandler.broadcastEvent(patientId, "PENDANT_CHIME", Map.of("message", "Caregiver activated locate chime"));
        return Map.of("status", "CHIME_SENT", "patientId", patientId);
    }

    @GetMapping("/patients/{patientId}/digest/export")
    public ResponseEntity<String> exportClinicalSummary(@PathVariable String patientId) {
        DailyDigestResponse d = digestService.generateDailyDigest(patientId);
        String report = "MITRA / SMRITI AI — CLINICAL COGNITIVE SUMMARY\n"
                + "Date: " + d.date() + "\n"
                + "Patient ID: " + d.patientId() + "\n"
                + "Cognitive State: " + d.overallCognitiveState() + "\n"
                + "Medication Adherence: " + d.medicationAdherencePct() + "% (" + d.totalVerifiedDoses() + "/" + d.totalPrescribedDoses() + ")\n"
                + "Steps Today: " + d.stepsToday() + " | Hydration: " + d.hydrationGlassesToday() + "/" + d.hydrationTargetGlasses() + " glasses\n"
                + "Repetitive Queries: " + d.repetitiveQueriesCount() + " | Agitation Spikes: " + d.agitationSpikesCount() + "\n"
                + "Sundowning Risk: " + d.sundowningRiskFlag() + " | Wandering Events: " + d.wanderingEventsCount() + "\n"
                + "On-Device Inferences: " + d.onDeviceInferenceCount() + " | Cloud Inferences: " + d.cloudInferenceCount() + "\n\n"
                + "Summary: " + d.clinicalNarrative() + "\n";
        return ResponseEntity.ok(report);
    }
}

