package com.mitraai.service;

import com.mitraai.dto.ApiDtos.*;
import com.mitraai.entity.*;
import com.mitraai.repository.*;
import com.mitraai.ws.PendantWebSocketHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class NavigationAndSafetyService {

    private final PatientRepository patientRepo;
    private final GeofenceZoneRepository geofenceRepo;
    private final LandmarkRepository landmarkRepo;
    private final AlertEventRepository alertRepo;
    private final PendantWebSocketHandler wsHandler;

    public NavigationAndSafetyService(
            PatientRepository patientRepo,
            GeofenceZoneRepository geofenceRepo,
            LandmarkRepository landmarkRepo,
            AlertEventRepository alertRepo,
            PendantWebSocketHandler wsHandler) {
        this.patientRepo = patientRepo;
        this.geofenceRepo = geofenceRepo;
        this.landmarkRepo = landmarkRepo;
        this.alertRepo = alertRepo;
        this.wsHandler = wsHandler;
    }

    @Transactional
    public SafeReturnResponse evaluateSafeReturn(String patientId, SafeReturnRequest req) {
        Patient patient = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        List<GeofenceZone> zones = geofenceRepo.findByPatientIdAndActiveTrue(patientId);
        if (zones.isEmpty()) {
            return new SafeReturnResponse(false, 0.0, "NO_GEOFENCE_CONFIGURED", null, List.of());
        }

        GeofenceZone home = zones.get(0);
        double distanceMeters = haversineMeters(
                home.getCenterLat(), home.getCenterLng(),
                req.currentLatitude(), req.currentLongitude()
        );
        boolean outside = distanceMeters > home.getRadiusMeters();

        patient.setLastLatitude(req.currentLatitude());
        patient.setLastLongitude(req.currentLongitude());
        patient.setWandering(outside);
        patientRepo.save(patient);

        if (!outside) {
            return new SafeReturnResponse(
                    false,
                    Math.round(distanceMeters),
                    "INSIDE_SAFE_ZONE",
                    null,
                    List.of()
            );
        }

        List<Landmark> landmarks = landmarkRepo.findByPatientIdOrderByOrderFromHomeAsc(patientId).stream()
                .sorted(Comparator.comparingInt(Landmark::getOrderFromHome).reversed())
                .toList();

        List<SafeReturnStep> steps = new ArrayList<>();
        int stepIdx = 1;
        for (Landmark lm : landmarks) {
            steps.add(new SafeReturnStep(stepIdx++, lm.getName(), lm.getVisualCue(), lm.getDirectionHome()));
        }
        steps.add(new SafeReturnStep(stepIdx, "Home Gate", "Blue House Gate", "You have arrived safely at your home gate. Let us step inside."));

        String alertMsg = patient.getPreferredName() + " is " + Math.round(distanceMeters) +
                "m away from safe zone (" + home.getName() + "). Safe-Return Landmark Navigation initiated.";

        AlertEvent alert = new AlertEvent();
        alert.setId("alt_" + UUID.randomUUID().toString().substring(0, 8));
        alert.setPatientId(patientId);
        alert.setAlertType("WANDERING_BREACH");
        alert.setSeverity("HIGH");
        alert.setMessage(alertMsg);
        alert.setLatitude(req.currentLatitude());
        alert.setLongitude(req.currentLongitude());
        alert.setAcknowledged(false);
        alert.setCreatedAt(Instant.now());
        alertRepo.save(alert);

        wsHandler.broadcastEvent(patientId, "WANDERING_BREACH", alert);

        return new SafeReturnResponse(
                true,
                Math.round(distanceMeters),
                "NAVIGATION_ACTIVE",
                alertMsg,
                steps
        );
    }

    @Transactional
    public AlertEvent triggerSos(String patientId, SosEmergencyRequest req) {
        Patient patient = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));

        AlertEvent alert = new AlertEvent();
        alert.setId("sos_" + UUID.randomUUID().toString().substring(0, 8));
        alert.setPatientId(patientId);
        alert.setAlertType("FALL_SOS");
        alert.setSeverity("CRITICAL");
        alert.setMessage(
                "CRITICAL SOS (" + req.triggerSource() + ") for " + patient.getPreferredName() +
                        ". PeakG=" + req.peakGImpact() + ". Bystander 85dB alarm active. Contact: " + patient.getEmergencyPhone()
        );
        alert.setLatitude(req.latitude() != 0 ? req.latitude() : patient.getLastLatitude());
        alert.setLongitude(req.longitude() != 0 ? req.longitude() : patient.getLastLongitude());
        alert.setAcknowledged(false);
        alert.setCreatedAt(Instant.now());

        AlertEvent saved = alertRepo.save(alert);
        wsHandler.broadcastEvent(patientId, "EMERGENCY_SOS", saved);
        return saved;
    }

    @Transactional
    public AlertEvent reportVisionHazard(String patientId, HazardAlertRequest req) {
        Patient patient = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));

        AlertEvent alert = new AlertEvent();
        alert.setId("haz_" + UUID.randomUUID().toString().substring(0, 8));
        alert.setPatientId(patientId);
        alert.setAlertType("HAZARD_DETECTED_" + req.hazardType());
        alert.setSeverity(req.unresponsive() ? "CRITICAL" : "HIGH");
        alert.setMessage(
                "Vision Hazard (" + req.hazardType() + ") detected for " + patient.getPreferredName() +
                        (req.unresponsive() ? " — Unresponsive after 10s check-in!" : " — Verbal check: " + req.verbalCheckResponse())
        );
        alert.setLatitude(req.latitude() != 0 ? req.latitude() : patient.getLastLatitude());
        alert.setLongitude(req.longitude() != 0 ? req.longitude() : patient.getLastLongitude());
        alert.setAcknowledged(false);
        alert.setCreatedAt(Instant.now());

        AlertEvent saved = alertRepo.save(alert);
        wsHandler.broadcastEvent(patientId, "HAZARD_DETECTED", saved);
        return saved;
    }

    @Transactional
    public AlertEvent reportPhoneSeparation(String patientId, PhoneSeparationRequest req) {
        Patient patient = patientRepo.findById(patientId)
                .orElseThrow(() -> new IllegalArgumentException("Patient not found: " + patientId));
        patient.setBleRssiDbm(req.bleRssiDbm());
        patientRepo.save(patient);

        AlertEvent alert = new AlertEvent();
        alert.setId("sep_" + UUID.randomUUID().toString().substring(0, 8));
        alert.setPatientId(patientId);
        alert.setAlertType("TIER1_PHONE_SEPARATION");
        alert.setSeverity("HIGH");
        String inHome = patient.getPrimaryInHomeCaregiverName() != null ? patient.getPrimaryInHomeCaregiverName() : "In-Home Caregiver";
        alert.setMessage(
                "Tier 1 Alert to " + inHome + ": " + patient.getPreferredName() +
                        " walked out of phone BLE range (RSSI=" + req.bleRssiDbm() + " dBm, disconnected=" + req.disconnected() + ")."
        );
        alert.setLatitude(patient.getLastLatitude());
        alert.setLongitude(patient.getLastLongitude());
        alert.setAcknowledged(false);
        alert.setCreatedAt(Instant.now());

        AlertEvent saved = alertRepo.save(alert);
        wsHandler.broadcastEvent(patientId, "TIER1_PHONE_SEPARATION", saved);
        return saved;
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }
}

