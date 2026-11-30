package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "anonymized_events")
public class AnonymizedEvent {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String intentCategory;

    private String agitationLevel;
    private String vocalEmotionState;
    private int repetitionCountToday;
    private String aiEngineUsed;
    private long latencyMs;
    private boolean piiUploaded;
    private String summaryNote;
    private Instant occurredAt;

    public AnonymizedEvent() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getIntentCategory() { return intentCategory; }
    public void setIntentCategory(String intentCategory) { this.intentCategory = intentCategory; }
    public String getAgitationLevel() { return agitationLevel; }
    public void setAgitationLevel(String agitationLevel) { this.agitationLevel = agitationLevel; }
    public String getVocalEmotionState() { return vocalEmotionState; }
    public void setVocalEmotionState(String vocalEmotionState) { this.vocalEmotionState = vocalEmotionState; }
    public int getRepetitionCountToday() { return repetitionCountToday; }
    public void setRepetitionCountToday(int repetitionCountToday) { this.repetitionCountToday = repetitionCountToday; }
    public String getAiEngineUsed() { return aiEngineUsed; }
    public void setAiEngineUsed(String aiEngineUsed) { this.aiEngineUsed = aiEngineUsed; }
    public long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    public boolean isPiiUploaded() { return piiUploaded; }
    public void setPiiUploaded(boolean piiUploaded) { this.piiUploaded = piiUploaded; }
    public String getSummaryNote() { return summaryNote; }
    public void setSummaryNote(String summaryNote) { this.summaryNote = summaryNote; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }
}

