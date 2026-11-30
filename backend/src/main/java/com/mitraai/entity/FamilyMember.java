package com.mitraai.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "family_members")
public class FamilyMember {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String relationship;

    private String city;
    private String localFeatureHash;

    @Column(length = 1000)
    private String whisperSummary;

    @Column(length = 1000)
    private String sharedMemories;

    @Lob
    @Column(length = 250000)
    private String photoBase64;

    @Column(length = 2000)
    private String voiceSampleNote;

    public FamilyMember() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRelationship() { return relationship; }
    public void setRelationship(String relationship) { this.relationship = relationship; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getLocalFeatureHash() { return localFeatureHash; }
    public void setLocalFeatureHash(String localFeatureHash) { this.localFeatureHash = localFeatureHash; }
    public String getWhisperSummary() { return whisperSummary; }
    public void setWhisperSummary(String whisperSummary) { this.whisperSummary = whisperSummary; }
    public String getSharedMemories() { return sharedMemories; }
    public void setSharedMemories(String sharedMemories) { this.sharedMemories = sharedMemories; }
    public String getPhotoBase64() { return photoBase64; }
    public void setPhotoBase64(String photoBase64) { this.photoBase64 = photoBase64; }
    public String getVoiceSampleNote() { return voiceSampleNote; }
    public void setVoiceSampleNote(String voiceSampleNote) { this.voiceSampleNote = voiceSampleNote; }
}

