package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "memory_cards")
public class MemoryCard {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String title;

    @Column(length = 2000, nullable = false)
    private String storyScript;

    private String tagsCsv;
    private String relatedMemberId;
    private String createdByAiMode;
    private Instant createdAt;

    public MemoryCard() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getStoryScript() { return storyScript; }
    public void setStoryScript(String storyScript) { this.storyScript = storyScript; }
    public String getTagsCsv() { return tagsCsv; }
    public void setTagsCsv(String tagsCsv) { this.tagsCsv = tagsCsv; }
    public String getRelatedMemberId() { return relatedMemberId; }
    public void setRelatedMemberId(String relatedMemberId) { this.relatedMemberId = relatedMemberId; }
    public String getCreatedByAiMode() { return createdByAiMode; }
    public void setCreatedByAiMode(String createdByAiMode) { this.createdByAiMode = createdByAiMode; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}

