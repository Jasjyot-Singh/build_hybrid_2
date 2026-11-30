package com.mitraai.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "prescriptions")
public class Prescription {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String medicineName;

    @Column(nullable = false)
    private String dosage;

    @Column(nullable = false)
    private String timingSlot;

    private String mealInstruction;

    @Column(length = 500)
    private String ocrKeywordsCsv;

    private boolean criticalAlertIfMissed;
    private boolean takenToday = false;
    private int tabletCountPerDose = 1;

    @Column(length = 1000)
    private String safetyNotes;

    public Prescription() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getMedicineName() { return medicineName; }
    public void setMedicineName(String medicineName) { this.medicineName = medicineName; }
    public String getDosage() { return dosage; }
    public void setDosage(String dosage) { this.dosage = dosage; }
    public String getTimingSlot() { return timingSlot; }
    public void setTimingSlot(String timingSlot) { this.timingSlot = timingSlot; }
    public String getMealInstruction() { return mealInstruction; }
    public void setMealInstruction(String mealInstruction) { this.mealInstruction = mealInstruction; }
    public String getOcrKeywordsCsv() { return ocrKeywordsCsv; }
    public void setOcrKeywordsCsv(String ocrKeywordsCsv) { this.ocrKeywordsCsv = ocrKeywordsCsv; }
    public boolean isCriticalAlertIfMissed() { return criticalAlertIfMissed; }
    public void setCriticalAlertIfMissed(boolean criticalAlertIfMissed) { this.criticalAlertIfMissed = criticalAlertIfMissed; }
    public boolean isTakenToday() { return takenToday; }
    public void setTakenToday(boolean takenToday) { this.takenToday = takenToday; }
    public int getTabletCountPerDose() { return tabletCountPerDose; }
    public void setTabletCountPerDose(int tabletCountPerDose) { this.tabletCountPerDose = tabletCountPerDose; }
    public String getSafetyNotes() { return safetyNotes; }
    public void setSafetyNotes(String safetyNotes) { this.safetyNotes = safetyNotes; }
}

