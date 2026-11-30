package com.mitraai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:mitratest;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class MitraBackendIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String PATIENT_ID = "pat_dadaji_01";

    @Test
    void healthAndBootstrapReturnSeededData() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/bootstrap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.preferredName").value("Dadaji"))
                .andExpect(jsonPath("$.familyMembers", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$.memoryCards", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$.prescriptions", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$.landmarks", hasSize(greaterThanOrEqualTo(2))));
    }

    @Test
    void medicationVerificationHandlesCorrectWrongSlotAndDuplicate() throws Exception {
        String wrongSlotPayload = """
                {
                  "ocrExtractedText": "METFORMIN 500 MG GLYCOMET",
                  "currentSlot": "MORNING",
                  "aiInferencePath": "GEMINI_NANO_ON_DEVICE",
                  "latencyMs": 240
                }
                """;
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/medications/verify-log")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongSlotPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WRONG_SLOT"));

        String validMorningPayload = """
                {
                  "ocrExtractedText": "TELMISARTAN TABLETS IP 40 MG TELMA 40",
                  "currentSlot": "MORNING",
                  "aiInferencePath": "GEMINI_NANO_ON_DEVICE",
                  "latencyMs": 210
                }
                """;
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/medications/verify-log")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validMorningPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERIFIED_CORRECT"))
                .andExpect(jsonPath("$.matchedMedicine").value("Telmisartan"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/medications/verify-log")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validMorningPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_TAKEN"));
    }

    @Test
    void wanderingGeofenceAndLandmarkSafeReturnWorks() throws Exception {
        String insidePayload = """
                { "currentLatitude": 26.846800, "currentLongitude": 80.946200 }
                """;
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/navigation/safe-return")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(insidePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outsideSafeZone").value(false))
                .andExpect(jsonPath("$.status").value("INSIDE_SAFE_ZONE"));

        String outsidePayload = """
                { "currentLatitude": 26.854000, "currentLongitude": 80.953000 }
                """;
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/navigation/safe-return")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(outsidePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outsideSafeZone").value(true))
                .andExpect(jsonPath("$.status").value("NAVIGATION_ACTIVE"))
                .andExpect(jsonPath("$.steps", hasSize(greaterThanOrEqualTo(3))));
    }

    @Test
    void offlineBatchSyncTelemetrySosAndClinicalDigestWork() throws Exception {
        String batchPayload = """
                {
                  "latestRoom": "Kitchen",
                  "batteryPercent": 81,
                  "events": [
                    {
                      "intentCategory": "DISTRESS_FAMILY_SEARCH",
                      "agitationLevel": "MODERATE",
                      "repetitionCountToday": 6,
                      "aiEngineUsed": "ONLY_ON_DEVICE_GEMINI_NANO_4",
                      "latencyMs": 190,
                      "summaryNote": "Calmed offline in BLE Bunker Mode"
                    }
                  ],
                  "medLogs": []
                }
                """;
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/events/sync-batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SYNCED"))
                .andExpect(jsonPath("$.itemsReconciled").value(1));

        String sosPayload = """
                {
                  "triggerSource": "IMU_FALL_IMPACT",
                  "peakGImpact": 4.8,
                  "latitude": 26.846810,
                  "longitude": 80.946350,
                  "extraNote": "Test fall trigger"
                }
                """;
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/emergency/sos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sosPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertType").value("FALL_SOS"))
                .andExpect(jsonPath("$.severity").value("CRITICAL"));

        mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/digest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sundowningRiskFlag").value(true))
                .andExpect(jsonPath("$.onDeviceInferenceCount", greaterThanOrEqualTo(1)));
    }

    @Test
    void hardwarePairingCrudAndGuardrailConfigWork() throws Exception {
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/pendant/pair")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pendantUdid\":\"MITRA-ESP32-AA:BB:CC\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendantUdid").value("MITRA-ESP32-AA:BB:CC"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/landmarks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Post Office\",\"visualCue\":\"Blue box\",\"directionHome\":\"Turn left\",\"orderFromHome\":3,\"latitude\":26.848,\"longitude\":80.947}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Post Office"));

        mockMvc.perform(put("/api/v1/patients/" + PATIENT_ID + "/config")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hybridModeGeneral\":\"PREFER_ON_DEVICE\",\"strictPrivacyOnDevice\":true,\"faceConfidenceThreshold\":0.88,\"proactiveCheckinIntervalMins\":60,\"fallImmobilityTimeoutSec\":12,\"wanderingRadiusMeters\":250.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.faceConfidenceThreshold").value(0.88));
    }

    @Test
    void part2DelegatedTrustPolitePersistenceHazardAndBleSeparationWork() throws Exception {
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/trust/delegate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\":true,\"primaryInHomeCaregiverName\":\"Meera Sharma\",\"primaryInHomeCaregiverPhone\":\"+919876500111\",\"secondaryCaregiverName\":\"Priya Sharma\",\"secondaryCaregiverPhone\":\"+919876543210\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.delegatedTrustConfirmed").value(true))
                .andExpect(jsonPath("$.primaryInHomeCaregiverName").value("Meera Sharma"));

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/routines/rt_morning_meds/snooze"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/safety/hazard")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hazardType\":\"ROAD_TRAFFIC\",\"verbalCheckResponse\":\"confused\",\"unresponsive\":true,\"latitude\":26.849,\"longitude\":80.948}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertType").value("HAZARD_DETECTED_ROAD_TRAFFIC"))
                .andExpect(jsonPath("$.severity").value("CRITICAL"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/safety/phone-separation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bleRssiDbm\":-91,\"disconnected\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertType").value("TIER1_PHONE_SEPARATION"));

        mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.alertType == 'SNOOZED_CRITICAL_MED')]", hasSize(greaterThanOrEqualTo(1))));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/hydration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hydrationGlassesToday").value(5));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/trust/swap-order"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primaryInHomeCaregiverName").value("Priya Sharma"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/pendant/chime"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHIME_SENT"));

        mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/digest/export"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("MITRA / SMRITI AI")));
    }

    @Test
    void telemetryAutoFallUnrecognizedMedCrudAlertsAndPrivacyAuditWork() throws Exception {
        // 1. Telemetry with 4.9G impact + door lingering auto-generates FALL_SOS and DOOR_LINGERING alerts
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/telemetry")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"connectivityMode\":\"ONLINE_HYBRID\",\"currentRoom\":\"Main Door\",\"batteryPercent\":77,\"latitude\":26.8469,\"longitude\":80.9463,\"accelMagnitudeG\":4.9,\"doorLingerMinutes\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentRoom").value("Main Door"))
                .andExpect(jsonPath("$.batteryPercent").value(77));

        // 2. Unrecognized medicine OCR check returns UNRECOGNIZED without recording false verification
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/medications/verify-log")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ocrExtractedText\":\"UNKNOWN BLUE CAPSULE 650\",\"currentSlot\":\"MORNING\",\"aiInferencePath\":\"GEMINI_NANO_ON_DEVICE\",\"latencyMs\":180}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNRECOGNIZED"));

        // 3. Object Location update, Family, Memory, Prescription, Geofence & VoiceNote CRUD endpoints
        String bootJson = mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/bootstrap"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String firstObjId = objectMapper.readTree(bootJson).get("householdObjects").get(0).get("id").asText();

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/objects/" + firstObjId + "/location")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\":\"Beside the living room lamp\",\"room\":\"Living Room\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastKnownLocation").value("Beside the living room lamp"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/family")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kavita Verma\",\"relationship\":\"Niece\",\"city\":\"Delhi\",\"whisperSummary\":\"This is Kavita, your niece.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Kavita Verma"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/memories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Morning Walk Club\",\"storyScript\":\"Dadaji, you led the Lodi Garden laughter club!\",\"tagsCsv\":\"friends\",\"createdByAiMode\":\"CHROME_GEMINI_NANO_4\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Morning Walk Club"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/voice-notes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"senderName\":\"Priya\",\"senderRelationship\":\"Daughter\",\"scheduledTime\":\"07:00 PM\",\"messageText\":\"Papa, khana garam kha lena!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.senderName").value("Priya"));

        // 4. Verify zero-PII enforcement across recorded anonymized events
        mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/events/anonymized"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].piiUploaded", everyItem(is(false))));

        // 5. Verify alerts generated by telemetry are present and contain FALL_SOS / DOOR_LINGERING
        String alertsJson = mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.alertType == 'FALL_SOS')]", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$[?(@.alertType == 'DOOR_LINGERING')]", hasSize(greaterThanOrEqualTo(1))))
                .andReturn().getResponse().getContentAsString();

        var alertsNode = objectMapper.readTree(alertsJson);
        String firstAlertId = alertsNode.get(0).get("id").asText();
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/alerts/" + firstAlertId + "/acknowledge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledged").value(true));
    }

    @Test
    void multiCaretakerSopRegistryScheduleEditDailySummaryAnalyticsAndAiChatWork() throws Exception {
        // 1. Defined Alert SOP Playbook returns all 7 SOP types
        mockMvc.perform(get("/api/v1/sops"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)))
                .andExpect(jsonPath("$[0].sopCode").value("SOP_01_FALL_IMPACT"));

        // 2. Multiple Caretakers for Single Elder (GET + POST)
        mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/caretakers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(3))));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/caretakers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Vikram Sharma\",\"role\":\"FAMILY_MEMBER\",\"phone\":\"+919911223344\",\"email\":\"vikram@mitra.care\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Vikram Sharma"));

        // 3. Edit Medicine Schedule & Daily Tracker Toggle directly in Prescription
        mockMvc.perform(put("/api/v1/patients/" + PATIENT_ID + "/prescriptions/rx_telma_40")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dosage\":\"40mg\",\"timingSlot\":\"NIGHT\",\"mealInstruction\":\"After dinner\",\"takenToday\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timingSlot").value("NIGHT"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/prescriptions/rx_telma_40/toggle-taken"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.takenToday").value(true));

        // 4. AI Chat Operator handles Hogaya & Road Panic dynamically
        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"Hogaya\",\"conversationHistory\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intentAction").value("COMPLETE_ROUTINE"));

        mockMvc.perform(post("/api/v1/patients/" + PATIENT_ID + "/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"I am on a road and lost\",\"conversationHistory\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intentAction").value("TRIGGER_SAFE_RETURN"));

        // 5. Daily Summary clinical emotional analytics fields populated cleanly
        mockMvc.perform(get("/api/v1/patients/" + PATIENT_ID + "/digest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallStabilityScore", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.peakAgitationWindow", not(emptyOrNullString())))
                .andExpect(jsonPath("$.hourlyRepetitionCounts", hasSize(6)))
                .andExpect(jsonPath("$.topRecurringThemes", hasSize(greaterThanOrEqualTo(1))));
    }
}

