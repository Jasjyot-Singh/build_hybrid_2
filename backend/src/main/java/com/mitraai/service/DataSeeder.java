package com.mitraai.service;

import com.mitraai.entity.*;
import com.mitraai.repository.*;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
public class DataSeeder implements CommandLineRunner {

    public static final String DEMO_PATIENT_ID = "pat_dadaji_01";

    private final PatientRepository patientRepo;
    private final FamilyMemberRepository familyRepo;
    private final MemoryCardRepository memoryRepo;
    private final PrescriptionRepository rxRepo;
    private final MedicationLogRepository medLogRepo;
    private final HouseholdObjectRepository objRepo;
    private final RoutineTaskRepository routineRepo;
    private final GeofenceZoneRepository geofenceRepo;
    private final LandmarkRepository landmarkRepo;
    private final AnonymizedEventRepository eventRepo;
    private final CaregiverVoiceNoteRepository voiceNoteRepo;
    private final HybridGuardrailConfigRepository configRepo;
    private final CaregiverProfileRepository caregiverRepo;

    public DataSeeder(
            PatientRepository patientRepo,
            FamilyMemberRepository familyRepo,
            MemoryCardRepository memoryRepo,
            PrescriptionRepository rxRepo,
            MedicationLogRepository medLogRepo,
            HouseholdObjectRepository objRepo,
            RoutineTaskRepository routineRepo,
            GeofenceZoneRepository geofenceRepo,
            LandmarkRepository landmarkRepo,
            AnonymizedEventRepository eventRepo,
            CaregiverVoiceNoteRepository voiceNoteRepo,
            HybridGuardrailConfigRepository configRepo,
            CaregiverProfileRepository caregiverRepo) {
        this.patientRepo = patientRepo;
        this.familyRepo = familyRepo;
        this.memoryRepo = memoryRepo;
        this.rxRepo = rxRepo;
        this.medLogRepo = medLogRepo;
        this.objRepo = objRepo;
        this.routineRepo = routineRepo;
        this.geofenceRepo = geofenceRepo;
        this.landmarkRepo = landmarkRepo;
        this.eventRepo = eventRepo;
        this.voiceNoteRepo = voiceNoteRepo;
        this.configRepo = configRepo;
        this.caregiverRepo = caregiverRepo;
    }

    @Override
    public void run(String... args) {
        if (patientRepo.existsById(DEMO_PATIENT_ID)) {
            return;
        }

        Patient p = new Patient();
        p.setId(DEMO_PATIENT_ID);
        p.setFullName("Rameshwar Sharma");
        p.setPreferredName("Dadaji");
        p.setPrimaryLanguage("hi-IN");
        p.setCaregiverName("Priya Sharma");
        p.setEmergencyPhone("+919876543210");
        p.setPendantUdid("MITRA-HW-884");
        p.setConnectivityMode("ONLINE_HYBRID");
        p.setCurrentRoom("Living Room");
        p.setBatteryPercent(84);
        p.setLastLatitude(26.846723);
        p.setLastLongitude(80.946198);
        p.setWandering(false);
        p.setDelegatedTrustConfirmed(true);
        p.setPrimaryInHomeCaregiverName("Sunita Devi");
        p.setPrimaryInHomeCaregiverPhone("+919876500111");
        p.setSecondaryCaregiverName("Priya Sharma");
        p.setSecondaryCaregiverPhone("+919876543210");
        p.setBleRssiDbm(-62);
        p.setHydrationGlassesToday(4);
        p.setHydrationTargetGlasses(6);
        p.setStepsToday(3420);
        p.setLastHeartbeatAt(Instant.now());
        patientRepo.save(p);

        HybridGuardrailConfig cfg = new HybridGuardrailConfig();
        cfg.setId("cfg_01");
        cfg.setPatientId(DEMO_PATIENT_ID);
        cfg.setHybridModeGeneral("PREFER_ON_DEVICE");
        cfg.setStrictPrivacyOnDevice(true);
        cfg.setFaceConfidenceThreshold(0.85);
        cfg.setProactiveCheckinIntervalMins(90);
        cfg.setFallImmobilityTimeoutSec(15);
        cfg.setWanderingRadiusMeters(300.0);
        cfg.setUpdatedAt(Instant.now());
        configRepo.save(cfg);

        FamilyMember rahul = new FamilyMember();
        rahul.setId("fam_rahul_01");
        rahul.setPatientId(DEMO_PATIENT_ID);
        rahul.setName("Rahul Verma");
        rahul.setRelationship("Grandson");
        rahul.setCity("Pune");
        rahul.setLocalFeatureHash("face_rahul_v1");
        rahul.setWhisperSummary("This is Rahul, your grandson from Pune. He visited last Sunday and brought your favorite kaju katli.");
        rahul.setSharedMemories("Loves playing carrom and talking about Indian cricket with you.");
        familyRepo.save(rahul);

        FamilyMember priya = new FamilyMember();
        priya.setId("fam_priya_01");
        priya.setPatientId(DEMO_PATIENT_ID);
        priya.setName("Priya Sharma");
        priya.setRelationship("Daughter");
        priya.setCity("Lucknow");
        priya.setLocalFeatureHash("face_priya_v1");
        priya.setWhisperSummary("This is Priya, your daughter. She lives nearby and calls you every evening.");
        priya.setSharedMemories("Took you to Gomti Riverfront last month for evening tea.");
        familyRepo.save(priya);

        FamilyMember amit = new FamilyMember();
        amit.setId("fam_amit_01");
        amit.setPatientId(DEMO_PATIENT_ID);
        amit.setName("Amit Verma");
        amit.setRelationship("Son-in-law");
        amit.setCity("Pune");
        amit.setLocalFeatureHash("face_amit_v1");
        amit.setWhisperSummary("This is Amit, Priya's husband. He works as an engineer in Pune.");
        amit.setSharedMemories("You celebrated Diwali together in Lucknow.");
        familyRepo.save(amit);

        MemoryCard m1 = new MemoryCard();
        m1.setId("mem_roorkee_1974");
        m1.setPatientId(DEMO_PATIENT_ID);
        m1.setTitle("Roorkee Canal Project 1974");
        m1.setStoryScript("Dadaji, remember your engineering days at Roorkee in 1974? You led the canal project with pride and always enjoyed hot masala chai by the site.");
        m1.setTagsCsv("career,roorkee,1974");
        m1.setRelatedMemberId("fam_priya_01");
        m1.setCreatedByAiMode("CHROME_NANO_DRAFT");
        m1.setCreatedAt(Instant.now().minus(2, ChronoUnit.DAYS));
        memoryRepo.save(m1);

        MemoryCard m2 = new MemoryCard();
        m2.setId("mem_diwali_lucknow");
        m2.setPatientId(DEMO_PATIENT_ID);
        m2.setTitle("Diwali Celebration in Lucknow");
        m2.setStoryScript("Last Diwali in Lucknow, Priya, Amit, and Rahul decorated the verandah with clay diyas and you shared stories from your childhood.");
        m2.setTagsCsv("family,diwali,lucknow");
        m2.setRelatedMemberId("fam_rahul_01");
        m2.setCreatedByAiMode("CLOUD_GEMINI_VERIFIED");
        m2.setCreatedAt(Instant.now().minus(1, ChronoUnit.DAYS));
        memoryRepo.save(m2);

        Prescription rx1 = new Prescription();
        rx1.setId("rx_telma_40");
        rx1.setPatientId(DEMO_PATIENT_ID);
        rx1.setMedicineName("Telmisartan");
        rx1.setDosage("40mg");
        rx1.setTimingSlot("MORNING");
        rx1.setMealInstruction("After breakfast with water");
        rx1.setOcrKeywordsCsv("TELMISARTAN,TELMA,40,BP");
        rx1.setCriticalAlertIfMissed(true);
        rx1.setTabletCountPerDose(1);
        rx1.setSafetyNotes("Max safe dose: 80mg/day (1 tablet of 40mg per morning). Monitor dizziness before standing up.");
        rxRepo.save(rx1);

        Prescription rx2 = new Prescription();
        rx2.setId("rx_metformin_500");
        rx2.setPatientId(DEMO_PATIENT_ID);
        rx2.setMedicineName("Metformin");
        rx2.setDosage("500mg");
        rx2.setTimingSlot("NIGHT");
        rx2.setMealInstruction("After dinner");
        rx2.setOcrKeywordsCsv("METFORMIN,GLYCOMET,500,SUGAR");
        rx2.setCriticalAlertIfMissed(true);
        rxRepo.save(rx2);

        Prescription rx3 = new Prescription();
        rx3.setId("rx_ecosprin_75");
        rx3.setPatientId(DEMO_PATIENT_ID);
        rx3.setMedicineName("Ecosprin");
        rx3.setDosage("75mg");
        rx3.setTimingSlot("AFTERNOON");
        rx3.setMealInstruction("After lunch • Swallow whole");
        rx3.setOcrKeywordsCsv("ECOSPRIN,ASPIRIN,75");
        rx3.setCriticalAlertIfMissed(false);
        rxRepo.save(rx3);

        HouseholdObject o1 = new HouseholdObject();
        o1.setId("obj_glasses");
        o1.setPatientId(DEMO_PATIENT_ID);
        o1.setObjectName("Reading Glasses");
        o1.setAliasesCsv("glasses,chashma,spectacles");
        o1.setLastKnownLocation("On the dining table, right beside the morning newspaper");
        o1.setLastSeenRoom("Living Room");
        o1.setUpdatedAt(Instant.now());
        objRepo.save(o1);

        HouseholdObject o2 = new HouseholdObject();
        o2.setId("obj_cane");
        o2.setPatientId(DEMO_PATIENT_ID);
        o2.setObjectName("Walking Stick");
        o2.setAliasesCsv("stick,cane,chhadi");
        o2.setLastKnownLocation("Leaning next to the wooden shoe rack by the main door");
        o2.setLastSeenRoom("Main Door");
        o2.setUpdatedAt(Instant.now());
        objRepo.save(o2);

        HouseholdObject o3 = new HouseholdObject();
        o3.setId("obj_keys");
        o3.setPatientId(DEMO_PATIENT_ID);
        o3.setObjectName("House Keys");
        o3.setAliasesCsv("keys,chabi");
        o3.setLastKnownLocation("In the brass bowl on the hallway console table");
        o3.setLastSeenRoom("Hallway");
        o3.setUpdatedAt(Instant.now());
        objRepo.save(o3);

        RoutineTask t1 = new RoutineTask();
        t1.setId("rt_morning_meds");
        t1.setPatientId(DEMO_PATIENT_ID);
        t1.setTitle("Morning Blood Pressure Tablet");
        t1.setScheduledTime("08:30 AM");
        t1.setCategory("MEDICATION");
        t1.setPromptText("Good morning Dadaji! Have you finished breakfast? Let us verify your morning Telmisartan tablet.");
        t1.setCompletedToday(false);
        t1.setCriticalMedication(true);
        t1.setSnoozeCountToday(0);
        routineRepo.save(t1);

        RoutineTask t2 = new RoutineTask();
        t2.setId("rt_lunch");
        t2.setPatientId(DEMO_PATIENT_ID);
        t2.setTitle("Afternoon Lunch & Hydration");
        t2.setScheduledTime("01:00 PM");
        t2.setCategory("MEAL");
        t2.setPromptText("It is 1:00 PM. Your warm lunch is served on the dining table.");
        t2.setCompletedToday(false);
        routineRepo.save(t2);

        RoutineTask t3 = new RoutineTask();
        t3.setId("rt_visitor_rahul");
        t3.setPatientId(DEMO_PATIENT_ID);
        t3.setTitle("Grandson Rahul Visiting");
        t3.setScheduledTime("05:00 PM");
        t3.setCategory("FAMILY_VISIT");
        t3.setPromptText("Remember, your grandson Rahul is visiting this evening at 5 PM. Would you like to hear about him?");
        t3.setCompletedToday(false);
        routineRepo.save(t3);

        GeofenceZone gz = new GeofenceZone();
        gz.setId("geo_home_01");
        gz.setPatientId(DEMO_PATIENT_ID);
        gz.setName("Home Safe Zone");
        gz.setCenterLat(26.846723);
        gz.setCenterLng(80.946198);
        gz.setRadiusMeters(500.0);
        gz.setActive(true);
        geofenceRepo.save(gz);

        Landmark l1 = new Landmark();
        l1.setId("lm_01");
        l1.setPatientId(DEMO_PATIENT_ID);
        l1.setName("Yellow Grocery Shop");
        l1.setVisualCue("40m ahead • Keep walking straight");
        l1.setDirectionHome("Walk towards the yellow grocery shop");
        l1.setLatitude(26.849500);
        l1.setLongitude(80.948800);
        l1.setOrderFromHome(2);
        landmarkRepo.save(l1);

        Landmark l2 = new Landmark();
        l2.setId("lm_02");
        l2.setPatientId(DEMO_PATIENT_ID);
        l2.setName("Big Banyan Tree");
        l2.setVisualCue("In 90m • Shaded footpath");
        l2.setDirectionHome("Turn right at the Big Banyan Tree toward Shanti Nivas");
        l2.setLatitude(26.847300);
        l2.setLongitude(80.946600);
        l2.setOrderFromHome(1);
        landmarkRepo.save(l2);

        CaregiverVoiceNote vn = new CaregiverVoiceNote();
        vn.setId("vn_01");
        vn.setPatientId(DEMO_PATIENT_ID);
        vn.setSenderName("Priya");
        vn.setSenderRelationship("Daughter");
        vn.setMessageText("Good morning Papa! Drink plenty of water today. Rahul and I are coming to see you this evening with fresh sweets.");
        vn.setScheduledTime("09:00 AM");
        vn.setPlayedToday(false);
        vn.setCreatedAt(Instant.now().minus(3, ChronoUnit.HOURS));
        voiceNoteRepo.save(vn);

        AnonymizedEvent ev = new AnonymizedEvent();
        ev.setId("evt_seed_01");
        ev.setPatientId(DEMO_PATIENT_ID);
        ev.setIntentCategory("INDOOR_ORIENTATION");
        ev.setAgitationLevel("CALM");
        ev.setRepetitionCountToday(1);
        ev.setAiEngineUsed("ONLY_ON_DEVICE_GEMINI_NANO_4");
        ev.setLatencyMs(185);
        ev.setPiiUploaded(false);
        ev.setSummaryNote("Morning orientation query resolved offline via BLE room beacon.");
        ev.setOccurredAt(Instant.now().minus(2, ChronoUnit.HOURS));
        eventRepo.save(ev);

        CaregiverProfile cg1 = new CaregiverProfile();
        cg1.setId("cg_priya_01");
        cg1.setPatientId(DEMO_PATIENT_ID);
        cg1.setFullName("Priya Sharma");
        cg1.setRole("PRIMARY_DAUGHTER");
        cg1.setPhone("+919876543210");
        cg1.setEmail("priya.sharma@mitra.care");
        cg1.setPrimaryContact(true);
        caregiverRepo.save(cg1);

        CaregiverProfile cg2 = new CaregiverProfile();
        cg2.setId("cg_sunita_02");
        cg2.setPatientId(DEMO_PATIENT_ID);
        cg2.setFullName("Sunita Devi");
        cg2.setRole("IN_HOME_CAREGIVER");
        cg2.setPhone("+919876500111");
        cg2.setEmail("sunita.care@mitra.care");
        cg2.setPrimaryContact(false);
        caregiverRepo.save(cg2);

        CaregiverProfile cg3 = new CaregiverProfile();
        cg3.setId("cg_dr_mehta_03");
        cg3.setPatientId(DEMO_PATIENT_ID);
        cg3.setFullName("Dr. Arvind Mehta");
        cg3.setRole("DOCTOR");
        cg3.setPhone("+919811100222");
        cg3.setEmail("dr.mehta@neuroclinic.in");
        cg3.setCanEditGeofence(false);
        cg3.setPrimaryContact(false);
        caregiverRepo.save(cg3);
    }
}

