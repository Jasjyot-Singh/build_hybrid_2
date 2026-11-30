package com.mitraai.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "geofence_zones")
public class GeofenceZone {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String name;

    private double centerLat;
    private double centerLng;
    private double radiusMeters;
    private boolean active;

    public GeofenceZone() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public double getCenterLat() { return centerLat; }
    public void setCenterLat(double centerLat) { this.centerLat = centerLat; }
    public double getCenterLng() { return centerLng; }
    public void setCenterLng(double centerLng) { this.centerLng = centerLng; }
    public double getRadiusMeters() { return radiusMeters; }
    public void setRadiusMeters(double radiusMeters) { this.radiusMeters = radiusMeters; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}

