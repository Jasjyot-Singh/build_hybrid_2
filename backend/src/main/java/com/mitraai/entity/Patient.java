package com.mitraai.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "patients")
public class Patient {
    @Id
    private String id;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false)
    private String preferredName;

    private String primaryLanguage;
    private String emergencyPhone;
    private String caregiverName;
    private String pendantUdid;
    private String connectivityMode;
    private String currentRoom;
    private int batteryPercent;
    private double lastLatitude;
    private double lastLongitude;
    private boolean wandering;
    private boolean delegatedTrustConfirmed;
    private String primaryInHomeCaregiverName;
    private String primaryInHomeCaregiverPhone;
    private String secondaryCaregiverName;
    private String secondaryCaregiverPhone;
    private int bleRssiDbm;
    private int hydrationGlassesToday;
    private int hydrationTargetGlasses = 6;
    private int stepsToday = 3420;
    private boolean scheduleEditingEnabled = true;
    private boolean geofenceEditingEnabled = true;
    private boolean medicineEditingEnabled = true;
    private Instant lastHeartbeatAt;

    public Patient() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getPreferredName() { return preferredName; }
    public void setPreferredName(String preferredName) { this.preferredName = preferredName; }
    public String getPrimaryLanguage() { return primaryLanguage; }
    public void setPrimaryLanguage(String primaryLanguage) { this.primaryLanguage = primaryLanguage; }
    public String getEmergencyPhone() { return emergencyPhone; }
    public void setEmergencyPhone(String emergencyPhone) { this.emergencyPhone = emergencyPhone; }
    public String getCaregiverName() { return caregiverName; }
    public void setCaregiverName(String caregiverName) { this.caregiverName = caregiverName; }
    public String getPendantUdid() { return pendantUdid; }
    public void setPendantUdid(String pendantUdid) { this.pendantUdid = pendantUdid; }
    public String getConnectivityMode() { return connectivityMode; }
    public void setConnectivityMode(String connectivityMode) { this.connectivityMode = connectivityMode; }
    public String getCurrentRoom() { return currentRoom; }
    public void setCurrentRoom(String currentRoom) { this.currentRoom = currentRoom; }
    public int getBatteryPercent() { return batteryPercent; }
    public void setBatteryPercent(int batteryPercent) { this.batteryPercent = batteryPercent; }
    public double getLastLatitude() { return lastLatitude; }
    public void setLastLatitude(double lastLatitude) { this.lastLatitude = lastLatitude; }
    public double getLastLongitude() { return lastLongitude; }
    public void setLastLongitude(double lastLongitude) { this.lastLongitude = lastLongitude; }
    public boolean isWandering() { return wandering; }
    public void setWandering(boolean wandering) { this.wandering = wandering; }
    public boolean isDelegatedTrustConfirmed() { return delegatedTrustConfirmed; }
    public void setDelegatedTrustConfirmed(boolean delegatedTrustConfirmed) { this.delegatedTrustConfirmed = delegatedTrustConfirmed; }
    public String getPrimaryInHomeCaregiverName() { return primaryInHomeCaregiverName; }
    public void setPrimaryInHomeCaregiverName(String primaryInHomeCaregiverName) { this.primaryInHomeCaregiverName = primaryInHomeCaregiverName; }
    public String getPrimaryInHomeCaregiverPhone() { return primaryInHomeCaregiverPhone; }
    public void setPrimaryInHomeCaregiverPhone(String primaryInHomeCaregiverPhone) { this.primaryInHomeCaregiverPhone = primaryInHomeCaregiverPhone; }
    public String getSecondaryCaregiverName() { return secondaryCaregiverName; }
    public void setSecondaryCaregiverName(String secondaryCaregiverName) { this.secondaryCaregiverName = secondaryCaregiverName; }
    public String getSecondaryCaregiverPhone() { return secondaryCaregiverPhone; }
    public void setSecondaryCaregiverPhone(String secondaryCaregiverPhone) { this.secondaryCaregiverPhone = secondaryCaregiverPhone; }
    public int getBleRssiDbm() { return bleRssiDbm; }
    public void setBleRssiDbm(int bleRssiDbm) { this.bleRssiDbm = bleRssiDbm; }
    public int getHydrationGlassesToday() { return hydrationGlassesToday; }
    public void setHydrationGlassesToday(int hydrationGlassesToday) { this.hydrationGlassesToday = hydrationGlassesToday; }
    public int getHydrationTargetGlasses() { return hydrationTargetGlasses; }
    public void setHydrationTargetGlasses(int hydrationTargetGlasses) { this.hydrationTargetGlasses = hydrationTargetGlasses; }
    public int getStepsToday() { return stepsToday; }
    public void setStepsToday(int stepsToday) { this.stepsToday = stepsToday; }
    public boolean isScheduleEditingEnabled() { return scheduleEditingEnabled; }
    public void setScheduleEditingEnabled(boolean scheduleEditingEnabled) { this.scheduleEditingEnabled = scheduleEditingEnabled; }
    public boolean isGeofenceEditingEnabled() { return geofenceEditingEnabled; }
    public void setGeofenceEditingEnabled(boolean geofenceEditingEnabled) { this.geofenceEditingEnabled = geofenceEditingEnabled; }
    public boolean isMedicineEditingEnabled() { return medicineEditingEnabled; }
    public void setMedicineEditingEnabled(boolean medicineEditingEnabled) { this.medicineEditingEnabled = medicineEditingEnabled; }
    public Instant getLastHeartbeatAt() { return lastHeartbeatAt; }
    public void setLastHeartbeatAt(Instant lastHeartbeatAt) { this.lastHeartbeatAt = lastHeartbeatAt; }
}

