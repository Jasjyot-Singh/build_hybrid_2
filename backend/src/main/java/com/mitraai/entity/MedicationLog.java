package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "medication_logs")
public class MedicationLog {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    private String prescriptionId;
    private String medicineName;
    private String verificationType; // OCR_VERIFIED, SELF_REPORTED, MISSED_DOSE
    private String aiInferencePath;  // GEMINI_NANO_ON_DEVICE, CLOUD_GEMINI_FALLBACK
    private long latencyMs;
    private String notes;
    private Instant takenAt;

    public MedicationLog() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(String prescriptionId) { this.prescriptionId = prescriptionId; }
    public String getMedicineName() { return medicineName; }
    public void setMedicineName(String medicineName) { this.medicineName = medicineName; }
    public String getVerificationType() { return verificationType; }
    public void setVerificationType(String verificationType) { this.verificationType = verificationType; }
    public String getAiInferencePath() { return aiInferencePath; }
    public void setAiInferencePath(String aiInferencePath) { this.aiInferencePath = aiInferencePath; }
    public long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getTakenAt() { return takenAt; }
    public void setTakenAt(Instant takenAt) { this.takenAt = takenAt; }
}

