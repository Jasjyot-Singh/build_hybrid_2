package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "routine_tasks")
public class RoutineTask {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String title;

    private String scheduledTime;
    private String category;
    private String promptText;
    private boolean completedToday;
    private boolean criticalMedication;
    private int snoozeCountToday;
    private Instant lastSnoozedAt;
    private Instant completedAt;

    public RoutineTask() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getScheduledTime() { return scheduledTime; }
    public void setScheduledTime(String scheduledTime) { this.scheduledTime = scheduledTime; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getPromptText() { return promptText; }
    public void setPromptText(String promptText) { this.promptText = promptText; }
    public boolean isCompletedToday() { return completedToday; }
    public void setCompletedToday(boolean completedToday) { this.completedToday = completedToday; }
    public boolean isCriticalMedication() { return criticalMedication; }
    public void setCriticalMedication(boolean criticalMedication) { this.criticalMedication = criticalMedication; }
    public int getSnoozeCountToday() { return snoozeCountToday; }
    public void setSnoozeCountToday(int snoozeCountToday) { this.snoozeCountToday = snoozeCountToday; }
    public Instant getLastSnoozedAt() { return lastSnoozedAt; }
    public void setLastSnoozedAt(Instant lastSnoozedAt) { this.lastSnoozedAt = lastSnoozedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}

