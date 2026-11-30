package com.mitraai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mitraai.dto.ApiDtos.AiChatRequest;
import com.mitraai.dto.ApiDtos.AiChatResponse;
import com.mitraai.entity.*;
import com.mitraai.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class GeminiAiService {

    private final PatientRepository patientRepo;
    private final FamilyMemberRepository familyRepo;
    private final PrescriptionRepository rxRepo;
    private final RoutineTaskRepository routineRepo;
    private final MemoryCardRepository memoryRepo;
    private final HouseholdObjectRepository objRepo;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Value("${gemini.api.key:}")
    private String configuredGeminiKey;

    public GeminiAiService(
            PatientRepository patientRepo,
            FamilyMemberRepository familyRepo,
            PrescriptionRepository rxRepo,
            RoutineTaskRepository routineRepo,
            MemoryCardRepository memoryRepo,
            HouseholdObjectRepository objRepo) {
        this.patientRepo = patientRepo;
        this.familyRepo = familyRepo;
        this.rxRepo = rxRepo;
        this.routineRepo = routineRepo;
        this.memoryRepo = memoryRepo;
        this.objRepo = objRepo;
    }

    public boolean isKeyConfigured() {
        String key = (configuredGeminiKey != null && !configuredGeminiKey.isBlank())
                ? configuredGeminiKey.trim()
                : System.getenv("GEMINI_API_KEY");
        return isUsableKey(key);
    }

    private static boolean isUsableKey(String key) {
        if (key == null) return false;
        String k = key.trim();
        if (k.isEmpty()) return false;
        String low = k.toLowerCase(Locale.ROOT);
        return !low.startsWith("your_") && !low.contains("placeholder") && !low.contains("replace_") && !low.equals("changeme");
    }

    public AiChatResponse chatWithContext(String patientId, AiChatRequest req) {
        String apiKey = isUsableKey(req.apiKeyOverride())
                ? req.apiKeyOverride().trim()
                : (isUsableKey(configuredGeminiKey)
                    ? configuredGeminiKey.trim()
                    : System.getenv("GEMINI_API_KEY"));

        Patient patient = patientRepo.findById(patientId).orElse(null);
        List<FamilyMember> family = familyRepo.findByPatientId(patientId);
        List<Prescription> rxList = rxRepo.findByPatientId(patientId);
        List<RoutineTask> routines = routineRepo.findByPatientIdOrderByScheduledTimeAsc(patientId);
        List<HouseholdObject> objects = objRepo.findByPatientId(patientId);
        List<MemoryCard> memories = memoryRepo.findByPatientIdOrderByCreatedAtDesc(patientId);

        if (isUsableKey(apiKey)) {
            try {
                AiChatResponse live = callGeminiApi(apiKey, patient, family, rxList, routines, objects, memories, req);
                if (live != null) return live;
            } catch (Exception ignored) {
                // Fall back to grounded contextual reasoning below
            }
        }
        return contextualGroundedFallback(patient, family, rxList, routines, objects, memories, req, isUsableKey(apiKey));
    }

    private AiChatResponse callGeminiApi(
            String apiKey,
            Patient patient,
            List<FamilyMember> family,
            List<Prescription> rxList,
            List<RoutineTask> routines,
            List<HouseholdObject> objects,
            List<MemoryCard> memories,
            AiChatRequest req) throws Exception {

        String patientName = patient != null ? patient.getPreferredName() : "Dadaji";
        String room = patient != null ? patient.getCurrentRoom() : "Living Room";
        String famCtx = family.stream().map(f -> f.getName() + " (" + f.getRelationship() + ", " + f.getCity() + "): " + f.getWhisperSummary()).collect(Collectors.joining("; "));
        String rxCtx = rxList.stream().map(r -> r.getId() + "|" + r.getMedicineName() + " " + r.getDosage() + " [" + r.getTimingSlot() + "] takenToday=" + r.isTakenToday() + " notes=" + r.getSafetyNotes()).collect(Collectors.joining("; "));
        String rtCtx = routines.stream().map(r -> r.getId() + "|" + r.getScheduledTime() + " " + r.getTitle() + " done=" + r.isCompletedToday()).collect(Collectors.joining("; "));
        String objCtx = objects.stream().map(o -> o.getObjectName() + ": " + o.getLastKnownLocation()).collect(Collectors.joining("; "));
        String historyCtx = req.conversationHistory() != null ? String.join("\n", req.conversationHistory()) : "";

        String sysPrompt = "You are Mitra, an intelligent, deeply caring dementia AI companion & full-app voice operator for " + patientName +
                ". Respond warmly, clearly, naturally in 1-3 sentences matching Hindi/Hinglish/English used by user. NEVER repeat identical generic answers.\n" +
                "Live State -> Room: " + room + "\nFamily: " + famCtx + "\nPrescriptions: " + rxCtx + "\nRoutines: " + rtCtx + "\nObjects: " + objCtx +
                "\nConversation History:\n" + historyCtx +
                "\nRules: When user says 'Hogaya', 'Ho gaya', 'It is done', or 'हो गया', ALWAYS set intentAction='COMPLETE_ROUTINE'." +
                "\n\nReturn strict JSON ONLY with keys: spokenReply, intentAction (NONE|COMPLETE_ROUTINE|EDIT_MEDICINE_SLOT|TOGGLE_MED_TAKEN|NAVIGATE|GO_BACK|TRIGGER_SAFE_RETURN|TRIGGER_DISTRESS_CHECK|SCAN_MEDICINE), targetRoute (home|face|medicine|elder_profile|sos|caregiver_dashboard|caregiver_geofence|caregiver_faces|caregiver_meds|caregiver_daily_summary|caregiver_profile|hardware_connect|login|null), scheduleMutationJson (JSON or empty), safetySummary (string or empty).";

        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(Map.of("text", sysPrompt + "\n\nUser utterance: " + req.query()));
        if (req.imageBase64() != null && !req.imageBase64().isBlank()) {
            parts.add(Map.of("inline_data", Map.of("mime_type", "image/jpeg", "data", req.imageBase64())));
        }

        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("role", "user", "parts", parts)),
                "generationConfig", Map.of("responseMimeType", "application/json", "temperature", 0.5)
        );

        String jsonPayload = mapper.writeValueAsString(body);
        for (String modelId : List.of("gemini-3.1-flash-lite-preview", "gemini-3-flash-preview")) {
            String url = "https://generativelanguage.googleapis.com/v1beta/models/" + modelId + ":generateContent?key=" + apiKey;
            HttpRequest httpReq = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(18))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> resp = http.send(httpReq, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) continue;

            JsonNode root = mapper.readTree(resp.body());
            String rawText = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
            if (rawText.isBlank()) continue;

            JsonNode parsed = mapper.readTree(rawText);
            String qLower = (req.query() == null ? "" : req.query()).toLowerCase(Locale.ROOT).trim();
            boolean isRoutineDone = qLower.contains("hogaya") || qLower.contains("ho gaya") ||
                    qLower.contains("it is done") || qLower.equals("done") ||
                    qLower.contains("हो गया") || qLower.contains("कर लिया");
            String intent = isRoutineDone ? "COMPLETE_ROUTINE" : parsed.path("intentAction").asText("NONE");
            String route = isRoutineDone ? "" : (parsed.path("targetRoute").isNull() ? "" : parsed.path("targetRoute").asText(""));
            return new AiChatResponse(
                    parsed.path("spokenReply").asText(rawText),
                    "GEMINI_LIVE_API_" + modelId.toUpperCase(Locale.ROOT).replace("-", "_"),
                    intent,
                    route,
                    parsed.path("scheduleMutationJson").asText(""),
                    parsed.path("safetySummary").asText(""),
                    true
            );
        }
        return null;
    }

    private AiChatResponse contextualGroundedFallback(
            Patient patient,
            List<FamilyMember> family,
            List<Prescription> rxList,
            List<RoutineTask> routines,
            List<HouseholdObject> objects,
            List<MemoryCard> memories,
            AiChatRequest req,
            boolean hasUsableKey) {

        String q = (req.query() == null ? "" : req.query()).toLowerCase(Locale.ROOT).trim();
        String room = patient != null ? patient.getCurrentRoom() : "Living Room";
        String keyNote = hasUsableKey ? "" : "GEMINI_API_KEY not set — running local grounded fallback.";

        if (q.contains("hogaya") || q.contains("ho gaya") || q.contains("it is done") || q.equals("done") || q.contains("kha li")) {
            return new AiChatResponse(
                    "Shabash Dadaji! I have marked that schedule reminder complete and stopped further alerts for it.",
                    "LOCAL_CONTEXT_AGENT",
                    "COMPLETE_ROUTINE",
                    "",
                    "",
                    "Schedule reminder acknowledged and silenced.",
                    true
            );
        }
        if (q.contains("who is") || q.contains("who's this") || q.contains("kaun") || q.contains("open face") || q.contains("camera")) {
            return new AiChatResponse(
                    "Opening the live Who's This camera so I can identify the person in front of you and scan for any hazards.",
                    "LOCAL_CONTEXT_AGENT",
                    "NAVIGATE",
                    "face",
                    "",
                    "",
                    true
            );
        }
        if (q.contains("scan medicine") || q.contains("check medicine") || q.contains("dawai check") || q.contains("open medicine")) {
            return new AiChatResponse(
                    "Opening the Medicine Scanner. Hold the strip steady so I can check your dosage and safety limits.",
                    "LOCAL_CONTEXT_AGENT",
                    "SCAN_MEDICINE",
                    "medicine",
                    "",
                    "",
                    true
            );
        }
        if ((q.contains("change") || q.contains("edit") || q.contains("move")) && (q.contains("medicine") || q.contains("schedule") || q.contains("night") || q.contains("morning"))) {
            String targetSlot = q.contains("night") ? "NIGHT" : "MORNING";
            return new AiChatResponse(
                    "Got it — I have updated your medicine schedule timing to " + targetSlot + ".",
                    "LOCAL_CONTEXT_AGENT",
                    "EDIT_MEDICINE_SLOT",
                    "caregiver_meds",
                    "{\"slot\":\"" + targetSlot + "\"}",
                    "",
                    true
            );
        }
        if (q.contains("road") || q.contains("lost") || q.contains("panic") || q.contains("ghar jana")) {
            return new AiChatResponse(
                    "Stop right where you are, Dadaji, take a slow breath, and step away from the road onto the safe footpath. I am starting turn-by-turn directions home now.",
                    "LOCAL_CONTEXT_AGENT",
                    "TRIGGER_SAFE_RETURN",
                    "home",
                    "",
                    "SOP_03_ROAD_PANIC_SAFE_RETURN activated",
                    true
            );
        }
        if (q.contains("help") || q.contains("bachao") || q.contains("fell") || q.contains("gir gaya") || q.contains("scared")) {
            return new AiChatResponse(
                    "Dadaji, are you okay? Say 'I am fine' or press Cancel if you do not need emergency help.",
                    "LOCAL_CONTEXT_AGENT",
                    "TRIGGER_DISTRESS_CHECK",
                    "sos",
                    "",
                    "SOP_02_VOICE_DISTRESS_SOS check-in started",
                    true
            );
        }

        // Open-ended contextual answers instead of repeating 1 static sentence
        for (HouseholdObject obj : objects) {
            if (q.contains(obj.getObjectName().toLowerCase(Locale.ROOT)) || (obj.getAliasesCsv() != null && Arrays.stream(obj.getAliasesCsv().split(",")).anyMatch(a -> !a.isBlank() && q.contains(a.trim().toLowerCase(Locale.ROOT))))) {
                return new AiChatResponse("Your " + obj.getObjectName().toLowerCase() + " are " + obj.getLastKnownLocation() + ".", "LOCAL_CONTEXT_AGENT", "NONE", "", "", keyNote, true);
            }
        }
        for (FamilyMember fm : family) {
            if (q.contains(fm.getName().split(" ")[0].toLowerCase(Locale.ROOT)) || q.contains(fm.getRelationship().toLowerCase(Locale.ROOT))) {
                return new AiChatResponse(fm.getWhisperSummary() + " " + (fm.getSharedMemories() != null ? fm.getSharedMemories() : ""), "LOCAL_CONTEXT_AGENT", "NONE", "", "", keyNote, true);
            }
        }
        if (q.contains("time") || q.contains("kitne baje") || q.contains("schedule") || q.contains("next")) {
            String next = routines.stream().filter(r -> !r.isCompletedToday()).map(r -> r.getTitle() + " at " + r.getScheduledTime()).findFirst().orElse("all routines are completed for now");
            return new AiChatResponse("You are in your " + room + ". Next up today is " + next + ".", "LOCAL_CONTEXT_AGENT", "NONE", "", "", keyNote, true);
        }
        if (q.contains("story") || q.contains("memory") || q.contains("roorkee") || q.contains("diwali")) {
            String story = memories.isEmpty() ? "Your family loves sitting with you every evening for tea." : memories.get(0).getStoryScript();
            return new AiChatResponse(story, "LOCAL_CONTEXT_AGENT", "NONE", "", "", keyNote, true);
        }
        return new AiChatResponse(
                "I heard \"" + (req.query() == null ? "you" : req.query()) + "\". You are safe in the " + room + ", and I am listening — ask me about anyone visiting, your medicines, your next routine, or ask me to open any page.",
                "LOCAL_CONTEXT_AGENT",
                "NONE",
                "",
                "",
                keyNote,
                true
        );
    }
}

