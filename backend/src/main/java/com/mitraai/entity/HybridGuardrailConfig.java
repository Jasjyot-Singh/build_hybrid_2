package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "hybrid_guardrail_configs")
public class HybridGuardrailConfig {
    @Id
    private String id;

    @Column(nullable = false, unique = true)
    private String patientId;

    private String hybridModeGeneral;        // PREFER_ON_DEVICE, ONLY_ON_DEVICE, ONLY_IN_CLOUD
    private boolean strictPrivacyOnDevice;
    private double faceConfidenceThreshold;  // Default 0.85
    private int proactiveCheckinIntervalMins;
    private int fallImmobilityTimeoutSec;
    private double wanderingRadiusMeters;
    private Instant updatedAt;

    public HybridGuardrailConfig() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getHybridModeGeneral() { return hybridModeGeneral; }
    public void setHybridModeGeneral(String hybridModeGeneral) { this.hybridModeGeneral = hybridModeGeneral; }
    public boolean isStrictPrivacyOnDevice() { return strictPrivacyOnDevice; }
    public void setStrictPrivacyOnDevice(boolean strictPrivacyOnDevice) { this.strictPrivacyOnDevice = strictPrivacyOnDevice; }
    public double getFaceConfidenceThreshold() { return faceConfidenceThreshold; }
    public void setFaceConfidenceThreshold(double faceConfidenceThreshold) { this.faceConfidenceThreshold = faceConfidenceThreshold; }
    public int getProactiveCheckinIntervalMins() { return proactiveCheckinIntervalMins; }
    public void setProactiveCheckinIntervalMins(int proactiveCheckinIntervalMins) { this.proactiveCheckinIntervalMins = proactiveCheckinIntervalMins; }
    public int getFallImmobilityTimeoutSec() { return fallImmobilityTimeoutSec; }
    public void setFallImmobilityTimeoutSec(int fallImmobilityTimeoutSec) { this.fallImmobilityTimeoutSec = fallImmobilityTimeoutSec; }
    public double getWanderingRadiusMeters() { return wanderingRadiusMeters; }
    public void setWanderingRadiusMeters(double wanderingRadiusMeters) { this.wanderingRadiusMeters = wanderingRadiusMeters; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}

