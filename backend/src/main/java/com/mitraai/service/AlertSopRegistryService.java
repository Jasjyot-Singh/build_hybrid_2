package com.mitraai.service;

import com.mitraai.dto.ApiDtos.SopDefinition;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AlertSopRegistryService {

    public List<SopDefinition> getAllSops() {
        return List.of(
                new SopDefinition(
                        "SOP_01_FALL_IMPACT",
                        "Fall / Impact Sensor Check-In",
                        "Accelerometer > 3.5G + Gyroscope spike (ESP32 Pendant or Phone IMU)",
                        "Asks calm check-in: 'Have you fallen, Dadaji? Are you okay?' and monitors spoken reply.",
                        "Opens SOS screen with 15s ring. Once active, displays ONLY single Stop SOS button & flashes Red LED.",
                        "CRITICAL: Escalates to FALL_SOS + 90dB Siren if negative reply or no response in 15s.",
                        "CRITICAL"
                ),
                new SopDefinition(
                        "SOP_02_VOICE_DISTRESS_SOS",
                        "Voice Distress & Panic Detection",
                        "Spoken panic keywords ('help', 'bachao', 'scared') or acute vocal agitation",
                        "Responds in 0.85x calming voice cadence and verifies if emergency assistance is required.",
                        "Switches into dedicated SOS screen; once active removes extra controls leaving only Stop SOS.",
                        "CRITICAL: Escalates immediately to Caregiver SOS alert if confirmed or unacknowledged.",
                        "CRITICAL"
                ),
                new SopDefinition(
                        "SOP_03_ROAD_PANIC_SAFE_RETURN",
                        "Road / Panic Co-Pilot Safe Return",
                        "Vision/GPS detects dangerous road proximity OR wandering panic outside Home zone",
                        "Phase 1: Calms elder & guides onto footpath. Phase 2: Speaks turn-by-turn home landmark route.",
                        "Automatically enables always-on Safe Return Co-Pilot & Google Maps Next-Direction UI overlay.",
                        "HIGH: Alerts primary + remote caretakers with live GPS & active route progress.",
                        "HIGH"
                ),
                new SopDefinition(
                        "SOP_04_GEOFENCE_BREACH",
                        "Safe Zone Perimeter Breach",
                        "Live GPS exceeds wanderingRadiusMeters around Home Geofence",
                        "Delivers gentle reassuring orientation prompt and activates voice Safe Return instructions.",
                        "Activates Google Maps Safe Return navigation overlay & sends Tier 2 caregiver ping.",
                        "HIGH: Continues periodic landmark prompts until inside Home Geofence.",
                        "HIGH"
                ),
                new SopDefinition(
                        "SOP_05_SHARP_OR_HAZARD_PROXIMITY",
                        "Sharp Object & Environmental Hazard",
                        "Real-time camera AI identifies knife/scissors, open stairs, balcony edge, or vehicle traffic",
                        "Issues immediate calm hazard instruction naming the detected object & requesting verbal check-in.",
                        "Highlights live camera bounding box in warning coral/crimson on Who's This screen.",
                        "CRITICAL: Escalates to urgent Caregiver alert after 10s unresponsiveness.",
                        "CRITICAL"
                ),
                new SopDefinition(
                        "SOP_06_BLE_PHONE_SEPARATION",
                        "Pendant-Phone BLE Separation (Tier 1)",
                        "BLE RSSI drops below -85 dBm or GATT drops unexpectedly",
                        "Speaks immediate reminder through pendant/app so elder picks up phone before leaving.",
                        "Pulses pendant chime + shows separation warning badge.",
                        "WARNING: Notifies 1st In-Home Caregiver for physical assistance.",
                        "WARNING"
                ),
                new SopDefinition(
                        "SOP_07_CRITICAL_MED_SAFETY",
                        "Medication Safety & Schedule Escalation",
                        "Wrong slot, duplicate tablet, unrecognized strip, or 3x routine snooze",
                        "Applies AI clinical safety knowledge to calculate safe amount and explain why dose is blocked.",
                        "Reads complete safety report aloud and displays summary card below camera.",
                        "WARNING: Notifies Caretakers and Care Physician; flags adherence log.",
                        "WARNING"
                )
        );
    }
}

