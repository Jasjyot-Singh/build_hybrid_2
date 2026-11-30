package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "household_objects")
public class HouseholdObject {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String objectName;

    private String aliasesCsv;
    private String lastKnownLocation;
    private String lastSeenRoom;
    private Instant updatedAt;

    public HouseholdObject() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getObjectName() { return objectName; }
    public void setObjectName(String objectName) { this.objectName = objectName; }
    public String getAliasesCsv() { return aliasesCsv; }
    public void setAliasesCsv(String aliasesCsv) { this.aliasesCsv = aliasesCsv; }
    public String getLastKnownLocation() { return lastKnownLocation; }
    public void setLastKnownLocation(String lastKnownLocation) { this.lastKnownLocation = lastKnownLocation; }
    public String getLastSeenRoom() { return lastSeenRoom; }
    public void setLastSeenRoom(String lastSeenRoom) { this.lastSeenRoom = lastSeenRoom; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}

