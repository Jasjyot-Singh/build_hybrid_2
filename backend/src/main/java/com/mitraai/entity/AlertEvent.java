package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "alert_events")
public class AlertEvent {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String alertType; // FALL_SOS, BYSTANDER_ALARM, WANDERING_BREACH, MISSED_MEDICATION, DOOR_LINGERING

    private String severity;  // CRITICAL, HIGH, MEDIUM
    @Column(length = 1000)
    private String message;
    private double latitude;
    private double longitude;
    private boolean acknowledged;
    private Instant createdAt;

    public AlertEvent() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getAlertType() { return alertType; }
    public void setAlertType(String alertType) { this.alertType = alertType; }
    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public boolean isAcknowledged() { return acknowledged; }
    public void setAcknowledged(boolean acknowledged) { this.acknowledged = acknowledged; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}

