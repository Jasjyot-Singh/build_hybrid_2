package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "caregiver_profiles")
public class CaregiverProfile {

    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false)
    private String role; // PRIMARY_DAUGHTER, IN_HOME_CAREGIVER, DOCTOR, FAMILY_CO_CARETAKER

    @Column(nullable = false)
    private String phone;

    private String email;
    private boolean canEditSchedule = true;
    private boolean canEditGeofence = true;
    private boolean canEditMedicines = true;
    private boolean primaryContact = false;
    private Instant createdAt = Instant.now();

    public CaregiverProfile() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public boolean isCanEditSchedule() { return canEditSchedule; }
    public void setCanEditSchedule(boolean canEditSchedule) { this.canEditSchedule = canEditSchedule; }
    public boolean isCanEditGeofence() { return canEditGeofence; }
    public void setCanEditGeofence(boolean canEditGeofence) { this.canEditGeofence = canEditGeofence; }
    public boolean isCanEditMedicines() { return canEditMedicines; }
    public void setCanEditMedicines(boolean canEditMedicines) { this.canEditMedicines = canEditMedicines; }
    public boolean isPrimaryContact() { return primaryContact; }
    public void setPrimaryContact(boolean primaryContact) { this.primaryContact = primaryContact; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}

