package com.mitraai.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "landmarks")
public class Landmark {
    @Id
    private String id;

    @Column(nullable = false)
    private String patientId;

    @Column(nullable = false)
    private String name;

    private String visualCue;
    private String directionHome;
    private double latitude;
    private double longitude;
    private int orderFromHome;

    public Landmark() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getVisualCue() { return visualCue; }
    public void setVisualCue(String visualCue) { this.visualCue = visualCue; }
    public String getDirectionHome() { return directionHome; }
    public void setDirectionHome(String directionHome) { this.directionHome = directionHome; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public int getOrderFromHome() { return orderFromHome; }
    public void setOrderFromHome(int orderFromHome) { this.orderFromHome = orderFromHome; }
}

