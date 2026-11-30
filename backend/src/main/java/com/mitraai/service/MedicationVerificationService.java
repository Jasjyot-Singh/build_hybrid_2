package com.mitraai.service;

import com.mitraai.dto.ApiDtos.MedVerifyRequest;
import com.mitraai.dto.ApiDtos.MedVerifyResponse;
import com.mitraai.entity.MedicationLog;
import com.mitraai.entity.Prescription;
import com.mitraai.repository.MedicationLogRepository;
import com.mitraai.repository.PrescriptionRepository;
import com.mitraai.ws.PendantWebSocketHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class MedicationVerificationService {

    private final PrescriptionRepository rxRepo;
    private final MedicationLogRepository medLogRepo;
    private final PendantWebSocketHandler wsHandler;

    public MedicationVerificationService(
            PrescriptionRepository rxRepo,
            MedicationLogRepository medLogRepo,
            PendantWebSocketHandler wsHandler) {
        this.rxRepo = rxRepo;
        this.medLogRepo = medLogRepo;
        this.wsHandler = wsHandler;
    }

    @Transactional
    public MedVerifyResponse verifyAndLog(String patientId, MedVerifyRequest req) {
        String normalized = req.ocrExtractedText().toUpperCase(Locale.ROOT);
        List<Prescription> prescriptions = rxRepo.findByPatientId(patientId);

        Prescription matched = null;
        for (Prescription rx : prescriptions) {
            boolean matchesName = normalized.contains(rx.getMedicineName().toUpperCase(Locale.ROOT));
            boolean matchesKeywords = rx.getOcrKeywordsCsv() != null && Arrays.stream(rx.getOcrKeywordsCsv().split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .anyMatch(kw -> normalized.contains(kw.toUpperCase(Locale.ROOT)));
            if (matchesName || matchesKeywords) {
                matched = rx;
                break;
            }
        }

        if (matched == null) {
            return new MedVerifyResponse(
                    "UNRECOGNIZED",
                    "Unknown Strip",
                    "-",
                    "I could not match this medicine strip to your prescription list. Please ask Priya before taking it.",
                    null,
                    "0 tablets (Blocked)",
                    "AI Clinical Safety Check: Unmatched medication blocked to prevent accidental overdose or wrong-drug ingestion."
            );
        }

        // Check if already taken today
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        final String matchedId = matched.getId();
        boolean alreadyTakenToday = matched.isTakenToday() || medLogRepo.findByPatientIdOrderByTakenAtDesc(patientId).stream()
                .filter(log -> matchedId.equals(log.getPrescriptionId()))
                .filter(log -> "OCR_VERIFIED".equals(log.getVerificationType()))
                .anyMatch(log -> log.getTakenAt() != null &&
                        log.getTakenAt().atZone(ZoneOffset.UTC).toLocalDate().equals(today));

        if (alreadyTakenToday) {
            return new MedVerifyResponse(
                    "ALREADY_TAKEN",
                    matched.getMedicineName(),
                    matched.getDosage(),
                    "You already took your " + matched.getMedicineName() + " " + matched.getDosage() + " dose today. Do not take an extra tablet.",
                    null,
                    "0 extra tablets",
                    "AI Clinical Safety Check: Duplicate-dose protection active. Maximum daily scheduled limit already met."
            );
        }

        if (!matched.getTimingSlot().equalsIgnoreCase(req.currentSlot())) {
            return new MedVerifyResponse(
                    "WRONG_SLOT",
                    matched.getMedicineName(),
                    matched.getDosage(),
                    "Wait! This is " + matched.getMedicineName() + " " + matched.getDosage() + ", which is scheduled for " + matched.getTimingSlot() + ", not " + req.currentSlot() + ".",
                    null,
                    "0 tablets now (Save for " + matched.getTimingSlot() + ")",
                    "AI Clinical Safety Check: Wrong time-slot blocked. " + (matched.getSafetyNotes() != null ? matched.getSafetyNotes() : "Follow prescribed slot timing.")
            );
        }

        matched.setTakenToday(true);
        rxRepo.save(matched);

        MedicationLog log = new MedicationLog();
        log.setId("med_" + UUID.randomUUID().toString().substring(0, 8));
        log.setPatientId(patientId);
        log.setPrescriptionId(matched.getId());
        log.setMedicineName(matched.getMedicineName() + " " + matched.getDosage());
        log.setVerificationType("OCR_VERIFIED");
        log.setAiInferencePath(req.aiInferencePath() != null ? req.aiInferencePath() : "GEMINI_NANO_ON_DEVICE");
        log.setLatencyMs(req.latencyMs() > 0 ? req.latencyMs() : 280);
        log.setNotes("Verified strip via OCR: " + matched.getMealInstruction());
        log.setTakenAt(Instant.now());
        MedicationLog saved = medLogRepo.save(log);

        wsHandler.broadcastEvent(patientId, "MEDICATION_VERIFIED", saved);

        String safeAmt = Math.max(matched.getTabletCountPerDose(), 1) + " tablet (" + matched.getDosage() + ")";
        String safetyNote = matched.getSafetyNotes() != null && !matched.getSafetyNotes().isBlank()
                ? matched.getSafetyNotes()
                : "AI Clinical Safety Check: Safe single dose verified against Dr. Sharma's prescription. Avoid doubling dose.";

        return new MedVerifyResponse(
                "VERIFIED_CORRECT",
                matched.getMedicineName(),
                matched.getDosage(),
                "Yes! This is your " + matched.getMedicineName() + " " + matched.getDosage() + " tablet. Safe amount: " + safeAmt + " " + matched.getMealInstruction() + ".",
                saved.getId(),
                safeAmt,
                safetyNote
        );
    }
}

