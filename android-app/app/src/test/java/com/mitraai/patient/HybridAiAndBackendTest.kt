package com.mitraai.patient

import com.mitraai.patient.ai.HybridAiRouter
import com.mitraai.patient.ai.MitraRouteTier
import com.mitraai.patient.ai.VocalEmotionState
import com.mitraai.patient.ai.VoiceAppAction
import com.mitraai.patient.ble.PendantBleManager
import com.mitraai.patient.data.model.*
import com.mitraai.patient.data.remote.PendantWebSocketClient
import com.mitraai.patient.data.remote.RetrofitClient
import com.mitraai.patient.safety.AlertSopCode
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class HybridAiAndBackendTest {

    private val sampleFamily = listOf(
        FamilyMember("fam_1", "pat_dadaji_01", "Rahul Verma", "Grandson", "Pune", "h1",
            "This is Rahul, your grandson from Pune.", "Loves cricket.")
    )
    private val sampleMemories = listOf(
        MemoryCard("mem_1", "pat_dadaji_01", "Roorkee 1974",
            "Dadaji, remember your engineering days at Roorkee in 1974?", "career", "fam_1", "CHROME_NANO")
    )
    private val sampleObjects = listOf(
        HouseholdObject("obj_1", "pat_dadaji_01", "Reading Glasses", "glasses,chashma",
            "On the dining table beside the newspaper", "Living Room")
    )
    private val sampleRoutines = listOf(
        RoutineTask("rt_1", "pat_dadaji_01", "Afternoon Lunch", "01:00 PM", "MEAL",
            "Your warm lunch is on the dining table.", false)
    )
    private val samplePrescriptions = listOf(
        Prescription("rx_1", "pat_dadaji_01", "Telmisartan", "40mg", "MORNING",
            "After breakfast", "TELMA,40", true)
    )

    @Test
    fun hybridRouterHandlesDistressOrientationObjectAndPrivacyScrubbingOffline() = runBlocking {
        val router = HybridAiRouter()

        val distressRes = router.answerVoiceQuery(
            query = "I want to go home, where is my mother?",
            currentRoom = "Living Room",
            offlineBunkerMode = true,
            familyMembers = sampleFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = samplePrescriptions
        )
        assertTrue(distressRes.isOnDevice)
        assertFalse(distressRes.piiUploaded)
        assertTrue(distressRes.responseText.contains("safe", ignoreCase = true))

        val scrubbed = router.scrubToAnonymizedEvent("where is my mother?", distressRes, 5)
        assertEquals("DISTRESS_FAMILY_SEARCH", scrubbed.intentCategory)
        assertEquals("MODERATE", scrubbed.agitationLevel)
        assertEquals(5, scrubbed.repetitionCountToday)

        val objectRes = router.answerVoiceQuery(
            query = "Mera chashma kahan hai?",
            currentRoom = "Living Room",
            offlineBunkerMode = true,
            familyMembers = sampleFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = samplePrescriptions
        )
        assertTrue(objectRes.responseText.contains("dining table", ignoreCase = true))

        val cloudBunkerResult = router.runHybridPrompt(
            tier = MitraRouteTier.ONLY_IN_CLOUD,
            prompt = "Generate navigation",
            offlineBunkerMode = true
        ) { "Fallback cached step" }
        assertEquals("OFFLINE_QUEUE_GUARDRAIL", cloudBunkerResult.engineLabel)
        assertFalse(cloudBunkerResult.piiUploaded)
    }

    @Test
    fun retrofitClientParsesSpringBootBootstrapAndMedicationVerification() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "patient": {
                    "id": "pat_dadaji_01",
                    "fullName": "Rameshwar Sharma",
                    "preferredName": "Dadaji",
                    "primaryLanguage": "hi-IN",
                    "emergencyPhone": "+919876543210",
                    "caregiverName": "Priya Sharma",
                    "pendantUdid": "MITRA-PENDANT-01",
                    "connectivityMode": "ONLINE_HYBRID",
                    "currentRoom": "Living Room",
                    "batteryPercent": 88,
                    "lastLatitude": 26.846723,
                    "lastLongitude": 80.946198,
                    "wandering": false
                  },
                  "familyMembers": [],
                  "memoryCards": [],
                  "prescriptions": [],
                  "medicationLogs": [],
                  "householdObjects": [],
                  "routineTasks": [],
                  "geofences": [],
                  "landmarks": [],
                  "voiceNotes": []
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "status": "VERIFIED_CORRECT",
                  "matchedMedicine": "Telmisartan",
                  "matchedDosage": "40mg",
                  "spokenGuidance": "Yes! This is your Telmisartan 40mg tablet.",
                  "logId": "med_12345"
                }
                """.trimIndent()
            )
        )
        server.start()

        try {
            val api = RetrofitClient.create(server.url("/").toString())
            val boot = api.getBootstrap("pat_dadaji_01")
            assertEquals("Dadaji", boot.patient.preferredName)
            assertEquals("Living Room", boot.patient.currentRoom)

            val verify = api.verifyMedication(
                "pat_dadaji_01",
                MedVerifyRequest("TELMA 40", "MORNING", "GEMINI_NANO_4_ON_DEVICE", 190L)
            )
            assertEquals("VERIFIED_CORRECT", verify.status)
            assertEquals("Telmisartan", verify.matchedMedicine)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun bleHardwarePacketParserAndWebSocketUrlWork() {
        assertEquals("TAP_QUERY", PendantBleManager.parseButtonEvent(byteArrayOf(0x01)))
        assertEquals("SOS_HOLD", PendantBleManager.parseButtonEvent(byteArrayOf(0x02)))
        assertEquals("SOS_HOLD", PendantBleManager.parseButtonEvent("SOS".toByteArray()))

        val pkt = PendantBleManager.parseTelemetryPacket("Main Door|79|4.85|4")
        assertNotNull(pkt)
        assertEquals("Main Door", pkt!!.room)
        assertEquals(79, pkt.batteryPercent)
        assertEquals(4.85, pkt.accelMagnitudeG, 0.01)
        assertEquals(4, pkt.doorLingerMinutes)

        assertEquals(
            "ws://10.0.2.2:8080/ws/pendant/pat_dadaji_01",
            PendantWebSocketClient.buildWebSocketUrl("http://10.0.2.2:8080/", "pat_dadaji_01")
        )
        assertEquals(
            "wss://mitra.example.com/ws/pendant/pat_dadaji_01",
            PendantWebSocketClient.buildWebSocketUrl("https://mitra.example.com", "pat_dadaji_01")
        )
    }

    @Test
    fun emotionModulationAndVisionHazardDetectionWorkOffline() = runBlocking {
        val router = HybridAiRouter()

        val agitated = router.detectVocalEmotion("I am scared, where is my mother?")
        assertEquals(VocalEmotionState.AGITATED, agitated)
        assertEquals(0.85f, agitated.speechRate, 0.01f)
        assertEquals(0.90f, agitated.pitch, 0.01f)

        val fatigued = router.detectVocalEmotion("Mera sar dard kar raha hai")
        assertEquals(VocalEmotionState.FATIGUED, fatigued)
        assertEquals(0.85f, fatigued.speechRate, 0.01f)

        val hazard = router.analyzeVisionHazard("ROAD_TRAFFIC", null, offlineBunkerMode = true)
        assertTrue(hazard.isOnDevice)
        assertTrue(hazard.responseText.contains("road", ignoreCase = true))
        assertEquals(VocalEmotionState.AGITATED, hazard.vocalEmotion)
    }

    @Test
    fun allConversationDomainsAndHinglishPrivacyScrubbingWorkCorrectly() = runBlocking {
        val router = HybridAiRouter()
        val richFamily = listOf(
            FamilyMember("fam_1", "pat_dadaji_01", "Rahul Verma", "Grandson", "Pune", "h1",
                "This is Rahul, your grandson from Pune.", "Loves cricket."),
            FamilyMember("fam_2", "pat_dadaji_01", "Priya Sharma", "Daughter", "Lucknow", "h2",
                "This is Priya, your loving daughter.", "Brings samosas."),
            FamilyMember("fam_3", "pat_dadaji_01", "Amit Kapoor", "Son-in-Law", "Lucknow", "h3",
                "This is Amit, Priya's husband.", "Plays chess with you.")
        )
        val nightPrescriptions = samplePrescriptions + Prescription(
            "rx_2", "pat_dadaji_01", "Metformin", "500mg", "NIGHT",
            "After dinner", "GLYCOMET,500", true
        )

        val multiHopRel = router.answerVoiceQuery(
            query = "Who is my daughter's husband?",
            currentRoom = "Living Room",
            offlineBunkerMode = true,
            familyMembers = richFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = nightPrescriptions
        )
        assertTrue(multiHopRel.responseText.contains("Amit", ignoreCase = true))
        assertTrue(multiHopRel.isOnDevice)
        assertEquals("FACE_IDENTITY_QUERY", router.scrubToAnonymizedEvent("Who is my daughter's husband?", multiHopRel, 1).intentCategory)

        val storyRes = router.answerVoiceQuery(
            query = "Tell me about Roorkee memory",
            currentRoom = "Bedroom",
            offlineBunkerMode = true,
            familyMembers = richFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = nightPrescriptions
        )
        assertTrue(storyRes.responseText.contains("Roorkee", ignoreCase = true))
        assertEquals("MEMORY_REMINISCENCE", router.scrubToAnonymizedEvent("Tell me about Roorkee memory", storyRes, 1).intentCategory)

        val nightMedRes = router.answerVoiceQuery(
            query = "What is my night dawai?",
            currentRoom = "Living Room",
            offlineBunkerMode = true,
            familyMembers = richFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = nightPrescriptions
        )
        assertTrue(nightMedRes.responseText.contains("Metformin", ignoreCase = true))
        assertEquals("MEDICATION_CHECK", router.scrubToAnonymizedEvent("What is my night dawai?", nightMedRes, 1).intentCategory)

        val routineRes = router.answerVoiceQuery(
            query = "What should I do next?",
            currentRoom = "Living Room",
            offlineBunkerMode = true,
            familyMembers = richFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = nightPrescriptions
        )
        assertTrue(routineRes.responseText.contains("Afternoon Lunch", ignoreCase = true))

        val orientationRes = router.answerVoiceQuery(
            query = "Where am I?",
            currentRoom = "Balcony",
            offlineBunkerMode = false,
            familyMembers = richFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = nightPrescriptions
        )
        assertTrue(orientationRes.responseText.contains("Balcony", ignoreCase = true))
        assertTrue(orientationRes.isOnDevice)
        assertEquals("INDOOR_ORIENTATION", router.scrubToAnonymizedEvent("Where am I?", orientationRes, 2).intentCategory)

        val balconyHazard = router.analyzeVisionHazard("BALCONY_EDGE", null, offlineBunkerMode = true)
        assertTrue(balconyHazard.responseText.contains("balcony", ignoreCase = true))
        assertFalse(balconyHazard.piiUploaded)
    }

    @Test
    fun retrofitPart2SafetyHydrationChimeAndBatchSyncWork() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"id":"pat_dadaji_01","preferredName":"Dadaji","hydrationGlassesToday":5,"hydrationTargetGlasses":6,"primaryInHomeCaregiverName":"Priya Sharma","secondaryCaregiverName":"Sunita Devi"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"CHIME_SENT","pendantUdid":"MITRA-HW-884"}"""))
        server.enqueue(MockResponse().setBody("""{"alertType":"HAZARD_DETECTED_ROAD_TRAFFIC","severity":"CRITICAL","message":"Hazard warning sent"}"""))
        server.enqueue(MockResponse().setBody("""{"alertType":"TIER1_PHONE_SEPARATION","severity":"WARNING","message":"BLE -91dBm separation"}"""))
        server.enqueue(MockResponse().setBody("""{"status":"SYNCED","itemsReconciled":2}"""))
        server.start()

        try {
            val api = RetrofitClient.create(server.url("/").toString())
            val hyd = api.logHydration("pat_dadaji_01")
            assertEquals(5, hyd.hydrationGlassesToday)

            val chime = api.soundPendantChime("pat_dadaji_01")
            assertEquals("CHIME_SENT", chime["status"])

            val hazard = api.reportHazard("pat_dadaji_01", HazardAlertRequest("ROAD_TRAFFIC", "No response", true, 26.84, 80.94))
            assertEquals("CRITICAL", hazard.severity)

            val sep = api.reportPhoneSeparation("pat_dadaji_01", PhoneSeparationRequest(-91, true))
            assertEquals("TIER1_PHONE_SEPARATION", sep.alertType)

            val batch = api.syncOfflineBatch("pat_dadaji_01", OfflineSyncBatchRequest(emptyList(), emptyList(), "Kitchen", 85))
            assertEquals("SYNCED", batch.status)
            assertEquals(2, batch.itemsReconciled)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun voiceAppOperatorDistinctAnswersAndSopDefinitionsWork() = runBlocking {
        val router = HybridAiRouter()

        // 1. Voice-driven App Control Actions (Hogaya stops reminder, Scan Med, Edit Schedule, Safe Return, Distress)
        assertEquals(VoiceAppAction.COMPLETE_ROUTINE, router.parseVoiceAction("Hogaya beta").first)
        assertEquals(VoiceAppAction.SCAN_MEDICINE, router.parseVoiceAction("Scan medicine strip now").first)
        assertEquals(VoiceAppAction.IDENTIFY_FACE_IN_VIEW, router.parseVoiceAction("Who is in front of me?").first)
        val editAct = router.parseVoiceAction("Change my medicine schedule to night")
        assertEquals(VoiceAppAction.EDIT_MEDICINE_SLOT, editAct.first)
        assertEquals("NIGHT", editAct.third)
        assertEquals(VoiceAppAction.TRIGGER_SAFE_RETURN, router.parseVoiceAction("I am on a busy road and panicked").first)
        assertEquals(VoiceAppAction.TRIGGER_DISTRESS_CHECK, router.parseVoiceAction("Help I fell down").first)

        // 2. Diverse queries produce distinct non-repetitive contextual replies
        val prompts = listOf(
            "Namaste Mitra",
            "What time is it right now?",
            "Mera chashma kahan hai?",
            "Tell me about Roorkee",
            "I want a glass of paani"
        )
        val replies = prompts.map { q ->
            router.answerVoiceQuery(
                query = q,
                currentRoom = "Living Room",
                offlineBunkerMode = true,
                familyMembers = sampleFamily,
                memoryCards = sampleMemories,
                objects = sampleObjects,
                routines = sampleRoutines,
                prescriptions = samplePrescriptions
            ).responseText
        }
        assertEquals(5, replies.toSet().size)

        // 3. Defined Alert SOP Playbook covers all 7 SOPs
        val sops = AlertSopCode.defaultDefinitions()
        assertEquals(7, sops.size)
        assertEquals("SOP_01_FALL_IMPACT", sops.first().sopCode)
        assertEquals("SOP_07_CRITICAL_MED_SAFETY", sops.last().sopCode)
    }

    @Test
    fun retrofitSupportsCaretakersSopsAiChatAndPrescriptionToggle() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""[{"sopCode":"SOP_01_FALL_IMPACT","title":"Fall Check","triggerCondition":"3.5G","aiAction":"Ask OK","appAction":"SOS","escalationRule":"15s","severity":"CRITICAL"}]"""))
        server.enqueue(MockResponse().setBody("""[{"id":"cg_1","patientId":"pat_dadaji_01","fullName":"Dr. Mehta","role":"DOCTOR","phone":"+919811100222"}]"""))
        server.enqueue(MockResponse().setBody("""{"id":"rx_1","patientId":"pat_dadaji_01","medicineName":"Telmisartan","dosage":"40mg","timingSlot":"NIGHT","mealInstruction":"After dinner","ocrKeywordsCsv":"TELMA","criticalAlertIfMissed":true,"takenToday":true,"tabletCountPerDose":1}"""))
        server.enqueue(MockResponse().setBody("""{"spokenReply":"Done! Marked morning medicine taken.","engineUsed":"GEMINI_2_5_FLASH_LIVE_API","intentAction":"COMPLETE_ROUTINE","targetRoute":"","scheduleMutationJson":"","safetySummary":"","piiSafe":true}"""))
        server.start()

        try {
            val api = RetrofitClient.create(server.url("/").toString())
            val sops = api.listSops()
            assertEquals(1, sops.size)

            val caretakers = api.listCaretakers("pat_dadaji_01")
            assertEquals("Dr. Mehta", caretakers.first().fullName)

            val toggled = api.togglePrescriptionTaken("pat_dadaji_01", "rx_1")
            assertTrue(toggled.takenToday)

            val chat = api.aiChat("pat_dadaji_01", AiChatRequest("Hogaya", emptyList()))
            assertEquals("COMPLETE_ROUTINE", chat.intentAction)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun hindiVoiceAppNavigationAndThreeTargetVisionParserWork() = runBlocking {
        val router = HybridAiRouter()

        // Hindi (Devanagari) commands navigate & control every screen cleanly
        assertEquals(VoiceAppAction.SCAN_MEDICINE, router.parseVoiceAction("दवाई दिखाओ").first)
        assertEquals("medicine", router.parseVoiceAction("दवाई दिखाओ").second)
        assertEquals(VoiceAppAction.IDENTIFY_FACE_IN_VIEW, router.parseVoiceAction("चेहरा दिखाओ कौन है").first)
        assertEquals("face", router.parseVoiceAction("चेहरा दिखाओ").second)
        assertEquals("elder_profile", router.parseVoiceAction("प्रोफ़ाइल खोलो").second)
        assertEquals("caregiver_dashboard", router.parseVoiceAction("मास्टर पेज खोलो").second)
        assertEquals("caregiver_geofence", router.parseVoiceAction("नक्शा दिखाओ").second)
        assertEquals(VoiceAppAction.COMPLETE_ROUTINE, router.parseVoiceAction("हो गया").first)
        assertEquals(VoiceAppAction.GO_BACK, router.parseVoiceAction("वापस जाओ").first)
        assertEquals(VoiceAppAction.GO_BACK, router.parseVoiceAction("go back").first)
        assertEquals("caregiver_profile", router.parseVoiceAction("open caretaker profile").second)
        assertEquals("login", router.parseVoiceAction("switch account").second)
        assertEquals("sos", router.parseVoiceAction("open sos page").second)
        assertEquals(VoiceAppAction.SCAN_MEDICINE, router.parseVoiceAction("open the medicine section in my app in my Mitra AI app and").first)
        assertEquals("medicine", router.parseVoiceAction("open the medicine section in my app in my Mitra AI app and").second)
        assertEquals("face", router.parseVoiceAction("take me to who's this camera").second)
        assertEquals("caregiver_dashboard", router.parseVoiceAction("show me the master dashboard").second)
        assertEquals("caregiver_geofence", router.parseVoiceAction("open the geofence map section").second)
        assertEquals(VoiceAppAction.TRIGGER_SAFE_RETURN, router.parseVoiceAction("मैं सड़क पर भटक गया").first)
        assertEquals("face", router.parseVoiceAction("मैं सड़क पर भटक गया").second)
        assertEquals(VoiceAppAction.DELETE_MEDICINE, router.parseVoiceAction("delete Metformin medicine").first)
        assertEquals(VoiceAppAction.ADD_MEDICINE, router.parseVoiceAction("add Vitamin D3 tablet").first)
        assertEquals(VoiceAppAction.ADD_KNOWN_PERSON, router.parseVoiceAction("add Ramesh Uncle as family person").first)
        assertEquals("caregiver_ai_chat", router.parseVoiceAction("open caretaker ai chat").second)
        assertEquals("caregiver_sos_alert", router.parseVoiceAction("open caretaker sos page").second)
        assertEquals(VoiceAppAction.TRIGGER_DISTRESS_CHECK, router.parseVoiceAction("मदद बचाओ").first)

        // Verify Mitra never emits "I heard ..." parrot fallback & blocks own voice echo
        val navReply = router.answerVoiceQuery(
            query = "open the medicine section in my app in my Mitra AI app and",
            currentRoom = "Living Room",
            offlineBunkerMode = true,
            familyMembers = sampleFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = samplePrescriptions
        )
        assertEquals("medicine", navReply.targetRoute)
        assertFalse(navReply.responseText.contains("I heard", ignoreCase = true))

        com.mitraai.patient.service.MitraVoiceBus.resetSuppressionForTest()
        com.mitraai.patient.service.MitraVoiceBus.recordOutgoingSpeech("Opening Medicine Check now, Dadaji. Hold any tablet strip in front of the camera for a safety check.")
        assertTrue(com.mitraai.patient.service.MitraVoiceBus.isBlockedOrEcho("Opening Medicine Check now Dadaji Hold tablet strip camera"))
        assertFalse(com.mitraai.patient.service.MitraVoiceBus.isBlockedOrEcho("open my profile page"))

        // Cross-app & Accessibility Screen Helper actions (replacing Appium cleanly with native Android APIs)
        assertEquals(VoiceAppAction.READ_SCREEN, router.parseVoiceAction("what is on my screen right now").first)
        assertEquals(VoiceAppAction.TAP_SCREEN_ELEMENT, router.parseVoiceAction("tap Send").first)
        assertEquals("send", router.parseVoiceAction("tap Send").third)
        assertEquals(VoiceAppAction.OPEN_PHONE_APP, router.parseVoiceAction("open WhatsApp").first)
        assertEquals(VoiceAppAction.CALL_PERSON, router.parseVoiceAction("call Priya").first)
        assertEquals("priya", router.parseVoiceAction("call Priya").third)

        val matchedBtn = com.mitraai.patient.service.MitraScreenBridge.findBestMatchingLabel(
            listOf("Cancel Order", "Send Message", "Audio Call"),
            "send"
        )
        assertEquals("Send Message", matchedBtn)
        val snapSummary = com.mitraai.patient.service.MitraScreenBridge.buildReadableScreenSummary(
            com.mitraai.patient.service.ScreenSnapshot(
                packageName = "com.whatsapp",
                appLabel = "WhatsApp",
                visibleTexts = listOf("Priya Sharma", "Are you ready for lunch?"),
                clickableLabels = listOf("Voice Call", "Reply")
            )
        )
        assertTrue(snapSummary.contains("WhatsApp"))
        assertTrue(snapSummary.contains("Priya Sharma"))

        val sosSummary = com.mitraai.patient.safety.DispatchedSosAlertSummary(
            alertType = "Manual Panic SOS Alarm",
            alertReason = "Elder explicitly pressed Emergency SOS button.",
            elderName = "Rameshwar Sharma",
            recipientsText = "Priya Sharma (+919876543210)",
            locationText = "Living Room (26.84672, 80.94620)",
            mapsLink = "https://maps.google.com/?q=26.84672,80.94620",
            lastMessage = "Help me please",
            timestamp = "10:24 PM"
        )
        assertEquals("Manual Panic SOS Alarm", sosSummary.alertType)
        assertEquals("Rameshwar Sharma", sosSummary.elderName)
        assertTrue(sosSummary.recipientsText.contains("Priya"))

        // Hindi response runs in Hindi when queried in Hindi
        val hindiReply = router.answerVoiceQuery(
            query = "नमस्ते मित्रा, मेरा चश्मा कहाँ है?",
            currentRoom = "Living Room",
            offlineBunkerMode = true,
            familyMembers = sampleFamily,
            memoryCards = sampleMemories,
            objects = sampleObjects,
            routines = sampleRoutines,
            prescriptions = samplePrescriptions
        )
        assertTrue(hindiReply.responseText.any { it in '\u0900'..'\u097F' })

        // Focused 3-target live camera JSON parser: PERSON + DANGEROUS_AREA + SHARP_OBJECT
        val visionJson = """
            {
              "spokenWarning": "सावधान! सामने कैंची और सड़क है।",
              "detections": [
                {"category":"PERSON","label":"Rahul Verma","confidence":0.95,"box_2d":[100,200,700,600]},
                {"category":"DANGEROUS_AREA","label":"Busy Road Traffic","confidence":0.91,"box_2d":[650,50,950,950]},
                {"category":"SHARP_OBJECT","label":"Kitchen Scissors","confidence":0.89,"box_2d":[400,620,620,820]}
              ]
            }
        """.trimIndent()
        // Without saved face photos, Mitra never guesses or fabricates a saved identity
        val emptyFolderParsed = com.mitraai.patient.ai.MitraVisionAnalyzer.parseMultimodalVisionJson(
            visionJson, sampleFamily, emptyList()
        )
        assertTrue(emptyFolderParsed.noSavedFacesYet)
        assertNull(emptyFolderParsed.matchedMember)

        // When saved person DOES have a photoBase64, Gemini multimodal match resolves exact identity
        val familyWithPhoto = sampleFamily.map { it.copy(photoBase64 = "ZmFrZV9waG90b19iNjQ=") }
        val parsed = com.mitraai.patient.ai.MitraVisionAnalyzer.parseMultimodalVisionJson(
            visionJson, familyWithPhoto, emptyList()
        )
        assertEquals(3, parsed.boxes.size)
        assertEquals("Rahul Verma", parsed.matchedMember?.name)
        assertEquals(0.1f, parsed.boxes[0].topRatio, 0.01f)
        assertTrue(parsed.boxes[1].isHazard)
        assertEquals("DANGEROUS_AREA", parsed.boxes[1].category)
        assertTrue(parsed.boxes[2].isHazard)
        assertEquals("SHARP_OBJECT", parsed.boxes[2].category)
        assertNotNull(parsed.hazardLabel)

        val safeScanParsed = com.mitraai.patient.ai.MitraVisionAnalyzer.parseMultimodalVisionJson(
            """{"spokenWarning":"Area looks clear","detections":[]}""",
            familyWithPhoto,
            emptyList(),
            includeHazards = true
        )
        assertEquals("SAFE_AREA", safeScanParsed.boxes.first().category)
        assertFalse(safeScanParsed.boxes.first().isHazard)
        assertTrue(safeScanParsed.boxes.first().confidence >= 0.90f)

        val onlineMed = MedVerifyResponse(
            status = "NOT_IN_SCHEDULE",
            matchedMedicine = "Erythromycin Estolate",
            matchedDosage = "500mg",
            spokenGuidance = "This is Erythromycin antibiotic, not in your daily schedule.",
            logId = "ai_online_1",
            safeAmount = "0 tablets — confirm with Doctor first",
            generalUses = "Treats bacterial throat and chest infections",
            whenToTake = "Every 8 hours as prescribed (not in Dadaji's schedule)",
            inSchedule = false
        )
        assertEquals(false, onlineMed.inSchedule)
        assertTrue(onlineMed.generalUses!!.contains("bacterial"))
    }

    @Test
    fun elderLanguageDetectionAndOfflineMedicineHindiTranslationWork() = runBlocking {
        val router = HybridAiRouter()
        assertEquals("Hindi", router.detectElderSpokenLanguage("Hindi + English (Auto)", "मुझे बहुत घबराहट हो रही है", emptyList()))
        assertEquals("Hindi", router.detectElderSpokenLanguage("Hindi + English (Auto)", "Mera chashma kahan hai?", emptyList()))
        assertEquals("Punjabi", router.detectElderSpokenLanguage("Hindi + English (Auto)", "ਮੇਰੀ ਦਵਾਈ ਕਿੱਥੇ ਹੈ", emptyList()))
        assertEquals("English", router.detectElderSpokenLanguage("English (en-IN)", "नमस्ते", emptyList()))

        val translated = router.translateTextToLanguage(
            text = "I could not match this tablet to your prescription list. Please confirm with Priya before swallowing.",
            targetLanguage = "Hindi",
            offlineBunkerMode = true,
            runtimeGeminiKey = ""
        )
        assertTrue(translated.any { it in '\u0900'..'\u097F' })
    }

    @Test
    fun sherpaKwsNormalizationAndGeminiLiveBidiCodecWork() {
        assertEquals("HEY_MITRA", com.mitraai.patient.service.OnDeviceSpeechEngines.normalizeKeywordTag("▁HE Y ▁MI T RA @HEY_MITRA"))
        assertEquals("BACHAO", com.mitraai.patient.service.OnDeviceSpeechEngines.normalizeKeywordTag("@BACHAO"))
        assertTrue(com.mitraai.patient.service.OnDeviceSpeechEngines.isEmergencyKeyword("HELP_ME"))
        assertTrue(com.mitraai.patient.service.OnDeviceSpeechEngines.isEmergencyKeyword("BACHAO"))
        assertFalse(com.mitraai.patient.service.OnDeviceSpeechEngines.isEmergencyKeyword("HEY_MITRA"))

        val samples = shortArrayOf(0, 16384, -16384)
        val floats = com.mitraai.patient.service.OnDeviceSpeechEngines.pcm16ToFloatArray(samples)
        assertEquals(0.5f, floats[1], 0.01f)
        val back = com.mitraai.patient.service.OnDeviceSpeechEngines.floatToPcm16Array(floats)
        assertTrue(kotlin.math.abs(back[1].toInt() - 16384) <= 2)

        val setupJson = com.mitraai.patient.service.GeminiLiveVoiceClient.buildSetupPayloadJson(
            "models/gemini-2.5-flash-native-audio-preview-12-2025",
            "Speak Hindi calmly"
        )
        assertTrue(setupJson.contains("Bidi") || setupJson.contains("responseModalities"))
        assertTrue(setupJson.contains("inputAudioTranscription"))

        val pcmPayload = com.mitraai.patient.service.GeminiLiveVoiceClient.buildPcmChunkPayloadJson(byteArrayOf(1, 2, 3, 4))
        assertTrue(pcmPayload.contains("audio/pcm;rate=16000"))

        val setupComplete = com.mitraai.patient.service.GeminiLiveVoiceClient.parseServerMessageJson("""{"setupComplete":{}}""")
        assertTrue(setupComplete?.setupComplete == true)

        val audioB64 = java.util.Base64.getEncoder().encodeToString(byteArrayOf(10, 20, 30, 40))
        val serverTurn = com.mitraai.patient.service.GeminiLiveVoiceClient.parseServerMessageJson(
            """{"serverContent":{"interrupted":true,"turnComplete":true,"inputTranscription":{"text":"Hey Mitra"},"outputTranscription":{"text":"Namaste Dadaji"},"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"$audioB64"}}]}}}"""
        )
        assertNotNull(serverTurn)
        assertTrue(serverTurn!!.interrupted)
        assertTrue(serverTurn.turnComplete)
        assertEquals("Hey Mitra", serverTurn.inputTranscript)
        assertEquals("Namaste Dadaji", serverTurn.outputTranscript)
        assertEquals(4, serverTurn.audioPcm24k?.size)
    }

    @Test
    fun appWideHindiAndMultiLanguageLocalizationWorks() {
        assertEquals(
            "यह कौन है",
            com.mitraai.patient.ui.theme.MitraStrings.translateStatic(
                "Who's This",
                com.mitraai.patient.ui.theme.AppUiLanguage.HINDI
            )
        )
        assertEquals(
            "ऐप टेक्स्ट की भाषा चुनें",
            com.mitraai.patient.ui.theme.MitraStrings.translateStatic(
                "Select App Text Language",
                com.mitraai.patient.ui.theme.AppUiLanguage.HINDI
            )
        )
        assertEquals(
            "ਦਵਾਈ",
            com.mitraai.patient.ui.theme.MitraStrings.translateStatic(
                "Medicine",
                com.mitraai.patient.ui.theme.AppUiLanguage.PUNJABI
            )
        )
        assertEquals(
            com.mitraai.patient.ui.theme.AppUiLanguage.HINDI,
            com.mitraai.patient.ui.theme.AppUiLanguage.fromVoiceLanguageName("हिन्दी (hi-IN)")
        )
        assertEquals(
            com.mitraai.patient.ui.theme.AppUiLanguage.ENGLISH,
            com.mitraai.patient.ui.theme.AppUiLanguage.fromCode("en")
        )
    }

    @Test
    fun unknownPersonAndMatchedPersonPreserveActualConfidenceInBoundingBox() {
        val existingFastBox = com.mitraai.patient.ai.DetectedBoundingBox(
            leftRatio = 0.2f,
            topRatio = 0.2f,
            rightRatio = 0.6f,
            bottomRatio = 0.7f,
            label = "Unknown Person",
            category = "PERSON",
            confidence = 0.73f,
            isHazard = false
        )
        val parsedUnknown = com.mitraai.patient.ai.MitraVisionAnalyzer.parseMultimodalVisionJson(
            """{"spokenWarning":"","detections":[{"category":"PERSON","label":"Unknown Person","confidence":0.91,"box_2d":[200,200,700,600]}]}""",
            emptyList(),
            listOf(existingFastBox),
            includeHazards = false
        )
        assertEquals(1, parsedUnknown.boxes.size)
        assertEquals(0.91f, parsedUnknown.boxes.first().confidence, 0.001f)
    }
}

