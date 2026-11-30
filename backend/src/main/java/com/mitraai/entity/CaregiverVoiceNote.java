package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "caregiver_voice_notes")
public class CaregiverVoiceNote {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    private String senderName;
    private String senderRelationship;

    @Column(length = 1000, nullable = false)
    private String messageText;

    private String scheduledTime;
    private boolean playedToday;
    private Instant createdAt;

    public CaregiverVoiceNote() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getSenderName() { return senderName; }
    public void setSenderName(String senderName) { this.senderName = senderName; }
    public String getSenderRelationship() { return senderRelationship; }
    public void setSenderRelationship(String senderRelationship) { this.senderRelationship = senderRelationship; }
    public String getMessageText() { return messageText; }
    public void setMessageText(String messageText) { this.messageText = messageText; }
    public String getScheduledTime() { return scheduledTime; }
    public void setScheduledTime(String scheduledTime) { this.scheduledTime = scheduledTime; }
    public boolean isPlayedToday() { return playedToday; }
    public void setPlayedToday(boolean playedToday) { this.playedToday = playedToday; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}

