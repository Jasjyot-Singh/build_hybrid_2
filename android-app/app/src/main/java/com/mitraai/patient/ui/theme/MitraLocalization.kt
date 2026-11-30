package com.mitraai.patient.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppUiLanguage(
    val code: String,
    val englishName: String,
    val nativeLabel: String,
    val voiceLocaleTag: String
) {
    ENGLISH("en", "English", "English", "en-IN"),
    HINDI("hi", "Hindi", "हिन्दी (Hindi)", "hi-IN"),
    AUTO("auto", "Auto", "ऑटो / Auto (Voice)", "hi-IN"),
    PUNJABI("pa", "Punjabi", "ਪੰਜਾਬੀ (Punjabi)", "pa-IN"),
    MARATHI("mr", "Marathi", "मराठी (Marathi)", "mr-IN"),
    BENGALI("bn", "Bengali", "বাংলা (Bengali)", "bn-IN"),
    GUJARATI("gu", "Gujarati", "ગુજરાતી (Gujarati)", "gu-IN"),
    TAMIL("ta", "Tamil", "தமிழ் (Tamil)", "ta-IN"),
    TELUGU("te", "Telugu", "తెలుగు (Telugu)", "te-IN");

    companion object {
        fun fromCode(code: String?): AppUiLanguage {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
        }

        fun fromVoiceLanguageName(name: String?): AppUiLanguage {
            val low = name?.lowercase().orEmpty()
            return when {
                low.contains("hindi") || low.contains("हिन्दी") -> HINDI
                low.contains("punjabi") || low.contains("ਪੰਜਾਬੀ") -> PUNJABI
                low.contains("marathi") || low.contains("मराठी") -> MARATHI
                low.contains("bengali") || low.contains("বাংলা") -> BENGALI
                low.contains("gujarati") || low.contains("ગુજરાતી") -> GUJARATI
                low.contains("tamil") || low.contains("தமிழ்") -> TAMIL
                low.contains("telugu") || low.contains("తెలుగు") -> TELUGU
                else -> ENGLISH
            }
        }
    }
}

val LocalAppUiLanguage = compositionLocalOf { AppUiLanguage.ENGLISH }
val LocalDynamicTranslations = compositionLocalOf<Map<String, String>> { emptyMap() }
val LocalTranslationRequester = compositionLocalOf<(String) -> Unit> { {} }

object MitraStrings {

    // Complete offline Devanagari Hindi dictionary across all app screens, buttons & badges
    private val hindiMap: Map<String, String> = mapOf(
        // Top bar, Navigation & General
        "Mitra AI" to "मित्रा AI",
        "Tap to Speak" to "बोलने के लिए दबाएं",
        "Thinking..." to "सोच रही हूँ...",
        "Who's This" to "यह कौन है",
        "Medicine Check" to "दवाई जांच",
        "Medicine" to "दवाई",
        "Voice Orb" to "वॉइस ऑर्ब",
        "Profile" to "प्रोफ़ाइल",
        "Elder Profile" to "बुजुर्ग प्रोफ़ाइल",
        "Caretaker Profile" to "केयरटेकर प्रोफ़ाइल",
        "SOS Alert" to "SOS अलर्ट",
        "Master Dashboard" to "मास्टर डैशबोर्ड",
        "Master" to "मुख्य",
        "Caretaker SOS Alert" to "केयरटेकर SOS अलर्ट",
        "AI Agent Chat" to "AI एजेंट चैट",
        "AI Chat" to "AI चैट",
        "Geofence & Maps" to "जियोफेंस और मैप्स",
        "Geofence" to "जियोफेंस",
        "Saved People" to "सहेजे गए लोग",
        "Faces" to "चेहरे",
        "Medicine Schedule" to "दवाई समय-सारणी",
        "Meds" to "दवाइयाँ",
        "Daily Schedule" to "दैनिक दिनचर्या",
        "Daily Summary" to "दैनिक सारांश",
        "Connect Hardware" to "हार्डवेयर जोड़ें",
        "Back" to "पीछे",
        "Send" to "भेजें",
        "Cancel" to "रद्द करें",
        "Save" to "सहेजें",
        "Close" to "बंद करें",
        "Edit" to "बदलें",
        "Delete" to "हटाएं",
        "Home" to "घर",
        "Live" to "लाइव",
        "Offline" to "ऑफ़लाइन",
        "Online" to "ऑनलाइन",

        // Voice Dialog & Quick Actions
        "Type Voice Command or Question" to "वॉइस कमांड या सवाल लिखें",
        "Try: \"open medicine section\", \"open who's this\", \"open geofence\", \"go back\", or ask anything in Hindi/English." to
            "आज़माएं: \"दवाई खोलो\", \"यह कौन है\", \"जियोफेंस खोलो\", \"पीछे जाओ\", या हिन्दी/अंग्रेज़ी में कुछ भी पूछें।",
        "Type command..." to "कमांड लिखें...",
        "Type command or question (Hindi / English)..." to "कमांड या सवाल लिखें (हिन्दी / English)...",
        "Open Medicine" to "दवाई खोलें",
        "Call Priya" to "प्रिया को कॉल करें",
        "Read Screen" to "स्क्रीन पढ़ें",
        "Open WhatsApp" to "व्हाट्सएप खोलें",
        "हो गया (Done)" to "हो गया (पूर्ण)",

        // Onboarding & Hardware Connect
        "Welcome to Mitra AI" to "मित्रा AI में आपका स्वागत है",
        "Select who is using the app today" to "चुनें कि आज ऐप कौन उपयोग कर रहा है",
        "ELDER COMPANION MODE" to "बुजुर्ग साथी मोड",
        "Voice AI, Camera Helper & Medicine Safety" to "वॉइस AI, कैमरा सहायक और दवाई सुरक्षा",
        "Caretaker & Doctor Profiles" to "केयरटेकर और डॉक्टर प्रोफ़ाइल",
        "+ Add Caretaker" to "+ केयरटेकर जोड़ें",
        "Caretaker / Doctor Name" to "केयरटेकर / डॉक्टर का नाम",
        "Phone Number" to "फ़ोन नंबर",
        "Save Caretaker Profile" to "केयरटेकर प्रोफ़ाइल सहेजें",
        "Sign In" to "लॉगिन करें",
        "MITRA PENDANT & CAMERA HARDWARE" to "मित्रा पेंडेंट और कैमरा हार्डवेयर",
        "Connect Your Hardware Pendant" to "अपना हार्डवेयर पेंडेंट जोड़ें",
        "Enables bi-directional pendant microphone & speaker, IMU fall telemetry, and live pendant camera stream." to
            "दो-तरफ़ा पेंडेंट माइक व स्पीकर, गिरने का सेंसर और लाइव कैमरा स्ट्रीम चालू करता है।",
        "Hardware Not Connected" to "हार्डवेयर जुड़ा नहीं है",
        "Ready to Pair" to "जोड़ने के लिए तैयार",
        "Scanning ESP32 BLE Pendants..." to "ESP32 पेंडेंट खोज रहा है...",
        "Tap to Scan Nearby BLE Hardware" to "पास का हार्डवेयर स्कैन करने के लिए दबाएं",
        "Pair" to "जोड़ें",
        "Hardware Camera Stream URL (ESP32-CAM)" to "हार्डवेयर कैमरा URL (ESP32-CAM)",
        "Spring Boot Backend URL" to "बैकएंड सर्वर URL",
        "Continue with Phone Sensors Only" to "केवल फ़ोन सेंसर से आगे बढ़ें",
        "Connect & Continue" to "जोड़ें और आगे बढ़ें",

        // Elder Home Voice Companion
        "Pendant Audio Live" to "पेंडेंट ऑडियो चालू",
        "Phone Mic Mode" to "फ़ोन माइक मोड",
        "BG AI ON" to "बैकग्राउंड AI चालू",
        "Arrived Home" to "घर पहुँच गए",
        "Stop gently, Dadaji. Breathe calmly and move onto the footpath away from vehicles first." to
            "दादाजी, आराम से रुकें। गहरी सांस लें और पहले गाड़ियों से दूर सुरक्षित फुटपाथ पर आ जाएं।",
        "I Am Safe on Footpath — Start Directions Home" to "मैं सुरक्षित जगह पर हूँ — घर का रास्ता बताएं",
        "All schedule tasks complete today" to "आज की सभी दिनचर्या पूरी हो चुकी है",
        "Start Always-On Background Listening" to "हमेशा चालू बैकग्राउंड सुनना शुरू करें",
        "Background AI Listening Active (Even Screen Off)" to "बैकग्राउंड AI सुनना चालू है (स्क्रीन बंद पर भी)",
        "HARDWARE BI-DIRECTIONAL AUDIO STREAM" to "हार्डवेयर दो-तरफ़ा ऑडियो स्ट्रीम",
        "Simulate hardware pendant mic..." to "हार्डवेयर पेंडेंट माइक टेस्ट लिखें...",

        // Who's This & Safe Return Camera
        "Phone Cam" to "फ़ोन कैमरा",
        "Hardware Cam" to "हार्डवेयर कैमरा",
        "Front" to "आगे का",
        "Back" to "पीछे का",
        "SAFETY SCAN: CHECKING SURROUNDINGS" to "सुरक्षा जांच: आसपास देख रही हूँ",
        "SAFE PATHWAY HOME ACTIVE" to "सुरक्षित घर वापसी मार्ग चालू",
        "Arrived" to "पहुँच गए",
        "Stay calm, Dadaji. Camera is checking if you are near traffic or any height danger first." to
            "शांत रहें दादाजी। कैमरा पहले देख रहा है कि आप सड़क या ऊँचाई के खतरे के पास तो नहीं हैं।",
        "Area Looks Safe — Start Directions Home" to "जगह सुरक्षित है — घर का रास्ता शुरू करें",
        "Reached Checkpoint → Next Step" to "पड़ाव पर पहुँचे → अगला कदम",
        "Safe Place & Hazard Scan ON" to "सुरक्षित स्थान व खतरा स्कैन चालू",
        "Face Recognition Mode Active" to "चेहरा पहचान मोड चालू",
        "Checking: Safe Place • Road / Height Danger • Sharp Objects" to
            "जांच चालू: सुरक्षित जगह • सड़क / ऊँचाई खतरा • नुकीली वस्तुएं",
        "Tap here to also activate Safe Place & Sharp Object detection" to
            "सुरक्षित स्थान और नुकीली वस्तु जांच चालू करने के लिए दबाएं",
        "Stop Scan" to "स्कैन बंद करें",
        "Check Safe Area" to "सुरक्षित क्षेत्र जांचें",
        "Saved People Folder Is Empty" to "सहेजे गए लोगों का फ़ोल्डर खाली है",
        "Add a person with a face photo in Saved People to recognize them." to
            "पहचानने के लिए 'सहेजे गए लोग' में फ़ोटो के साथ व्यक्ति जोड़ें।",
        "Unknown Person" to "अज्ञात व्यक्ति",
        "Point Camera at Person" to "कैमरा व्यक्ति की ओर करें",
        "I don't know this person — does not match any saved photo." to
            "मैं इस व्यक्ति को नहीं पहचानती — यह किसी सहेजी गई फ़ोटो से मेल नहीं खाता।",
        "Mitra will announce the person's name and relation aloud once spotted." to
            "पहचान होने पर मित्रा व्यक्ति का नाम और रिश्ता बोलकर बताएगी।",
        "RECOGNIZED PERSON" to "पहचाना गया व्यक्ति",
        "LIVE IDENTITY CHECK" to "लाइव पहचान जांच",
        "Who is this? — Speak Answer Aloud" to "यह कौन है? — बोलकर बताएं",
        "Tap to Enable Real-Time AI Camera" to "लाइव AI कैमरा चालू करने के लिए दबाएं",
        "Detects registered people, dangerous road/heights & sharp objects live" to
            "सहेजे गए लोगों, खतरनाक सड़क/ऊँचाई और नुकीली चीज़ों को लाइव पहचानता है",
        "Open Turn-by-Turn Home Route in Google Maps" to "Google Maps में घर का रास्ता खोलें",
        "Open Turn-by-Turn in Google Maps" to "Google Maps में रास्ता खोलें",

        // Medicine Scanner
        "AI Checking Medicine & Safety..." to "AI दवाई और सुरक्षा जांच रही है...",
        "Tap to Click Picture of Medicine" to "दवाई की फ़ोटो लेने के लिए दबाएं",
        "AI MEDICINE & SAFETY CHECK" to "AI दवाई और सुरक्षा जांच",
        "READY TO SCAN" to "स्कैन के लिए तैयार",
        "Tap Camera" to "कैमरा दबाएं",
        "Belongs in Your Medicine Schedule ✓" to "यह आपकी दवाई सूची में शामिल है ✓",
        "NOT in Your Medicine Schedule ⚠" to "यह आपकी दवाई सूची में नहीं है ⚠",
        "Verify & Read Result Aloud" to "जांचें और बोलकर सुनाएं",
        "Click a medicine strip or say 'Scan medicine'. Mitra checks your schedule & online clinical safety knowledge before reading results aloud." to
            "दवाई के पत्ते की फ़ोटो लें या 'दवाई स्कैन करो' बोलें। मित्रा आपकी समय-सारणी और सुरक्षा जानकारी जांचकर बोलकर सुनाएगी।",

        // Elder Profile & Settings
        "Connect / Manage Pendant Hardware" to "पेंडेंट हार्डवेयर जोड़ें / प्रबंधित करें",
        "Open SOS Alert Screen" to "SOS अलर्ट स्क्रीन खोलें",
        "Always-On Background Voice" to "हमेशा चालू बैकग्राउंड वॉइस",
        "Zero-Focus AudioRecord + AEC (never pauses music/media)" to
            "ज़ीरो-फ़ोकस माइक + शोर रद्दीकरण (संगीत/मीडिया नहीं रोकता)",
        "Wake-Word Gate (Sherpa KWS)" to "वेक-वर्ड गेट (Sherpa KWS)",
        "On-device 'Hey Mitra', 'Namaste', 'Bachao' • lowest battery" to
            "ऑफ़लाइन 'हे मित्रा', 'नमस्ते', 'बचाओ' • सबसे कम बैटरी खपत",
        "Gemini Live Audio Streaming" to "Gemini लाइव ऑडियो स्ट्रीमिंग",
        "BidiGenerateContent WebSocket + native barge-in" to
            "लाइव WebSocket ऑडियो + तुरंत बीच में बोलने की सुविधा",
        "Offline On-Device Privacy Mode" to "ऑफ़लाइन ऑन-डिवाइस गोपनीयता मोड",
        "Force Gemini Nano 4 local inference only" to "केवल फ़ोन के अंदर स्थानीय AI का उपयोग करें",
        "Voice & AI Language" to "वॉइस और AI भाषा",
        "App Display Language / ऐप की भाषा" to "ऐप डिस्प्ले भाषा / App Language",
        "Select App Text Language" to "ऐप टेक्स्ट की भाषा चुनें",
        "Changes written text, buttons & menus across the entire app" to
            "पूरे ऐप के लिखे हुए टेक्स्ट, बटन और मेनू की भाषा बदलता है",
        "Good Day" to "नमस्ते",
        "Dadaji" to "दादाजी",
        "Mitra" to "मित्रा",
        "Call" to "कॉल करें",
        "Reminder" to "रिमाइंडर",
        "say 'Hogaya' to stop" to "रोकने के लिए 'हो गया' बोलें",
        "Schedule" to "दिनचर्या",
        "Voice Action" to "वॉइस कार्य",
        "Next Direction" to "अगला निर्देश",
        "Drag & Pinch Map" to "मैप खींचें और ज़ूम करें",
        "Safe Return Route" to "सुरक्षित घर मार्ग",
        "Safe Area" to "सुरक्षित स्थान",
        "Person" to "व्यक्ति",
        "Sharp Object" to "नुकीली वस्तु",
        "MORNING" to "सुबह",
        "AFTERNOON" to "दोपहर",
        "NIGHT" to "रात",
        "EXERCISE" to "व्यायाम",
        "MEAL" to "भोजन",
        "HYDRATION" to "पानी",
        "MEDICATION" to "दवाई",
        "SOCIAL" to "सामाजिक",
        "Taken Today" to "आज ली गई",
        "Completed Today" to "आज पूर्ण",
        "glasses" to "गिलास",
        "Stability Score" to "स्थिरता स्कोर",
        "Peak Window" to "पीक समय",
        "Primary Themes" to "मुख्य विषय",
        "Verified Doses" to "सत्यापित खुराक",
        "Hydration" to "पानी",
        "PDF Saved" to "PDF सहेजी गई",
        "Safe Amount to Take" to "लेने की सुरक्षित मात्रा",
        "Generally Used For" to "सामान्य उपयोग",
        "When to Take" to "कब लें",
        "Last Wake Word Spotted" to "आखिरी वेक-वर्ड पहचाना गया",
        "Alert Type" to "अलर्ट प्रकार",
        "Notified People" to "सूचित लोग",
        "Location" to "स्थान",
        "Last Voice" to "आखिरी बात",
        "HIGH-PRIORITY ALERT SENT" to "अत्यावश्यक अलर्ट भेजा गया",
        "SOP SAFETY CHECK-IN" to "SOP सुरक्षा जांच",
        "Connected" to "जुड़ा हुआ",
        "Managing" to "देखरेख",
        "Whole-Phone AI Screen Helper" to "पूरे फ़ोन का AI स्क्रीन सहायक",
        "Active ✓" to "सक्रिय ✓",
        "Tap to Enable" to "चालू करने के लिए दबाएं",
        "Manage Accessibility Helper Settings" to "एक्सेसिबिलिटी सहायक सेटिंग्स खोलें",
        "Enable Cross-App Voice Screen Helper" to "क्रॉस-ऐप वॉइस स्क्रीन सहायक चालू करें",
        "Caregiver & Health Tools" to "केयरटेकर और स्वास्थ्य उपकरण",
        "Access all monitoring, map, family face & schedule pages from your profile" to
            "अपनी प्रोफ़ाइल से सभी निगरानी, मैप, चेहरे और दिनचर्या पेज खोलें",
        "Caretaker SOS Alert View" to "केयरटेकर SOS अलर्ट देखें",
        "Caretaker <-> AI Agent Chat" to "केयरटेकर <-> AI एजेंट चैट",
        "Geofence & Live Maps" to "जियोफेंस और लाइव मैप्स",
        "Saved People & Faces" to "सहेजे गए लोग और चेहरे",
        "Medicine Schedule & Tracker" to "दवाई समय-सारणी और ट्रैकर",
        "Daily Emotional Summary" to "दैनिक भावनात्मक सारांश",
        "Switch Profile (Elder / Caretaker / Doctor)" to "प्रोफ़ाइल बदलें (बुजुर्ग / केयरटेकर / डॉक्टर)",

        // SOS Screen
        "SOS EMERGENCY ACTIVE" to "SOS आपातकाल सक्रिय",
        "90 dB Siren & Caregiver Alert Broadcasted" to "90 dB सायरन और केयरटेकर अलर्ट भेज दिया गया",
        "STOP SOS — I AM SAFE" to "SOS बंद करें — मैं सुरक्षित हूँ",
        "Have you fallen or need help, Dadaji?\nAre you okay?" to
            "क्या आप गिर गए हैं या मदद चाहिए दादाजी?\nक्या आप ठीक हैं?",
        "I AM OK — CANCEL" to "मैं ठीक हूँ — रद्द करें",
        "Emergency SOS Ready" to "आपातकालीन SOS तैयार",
        "Press the button below only if you need urgent help. Falls and voice distress automatically ask if you are okay first." to
            "नीचे का बटन तभी दबाएं जब आपको तुरंत मदद चाहिए। गिरने या घबराहट पर मित्रा पहले आपसे पूछती है।",
        "ACTIVATE SOS ALARM" to "SOS अलार्म चालू करें",

        // Caregiver Dashboard & Subpages
        "ACTIVE SOS ALERT — ACTION REQUIRED" to "सक्रिय SOS अलर्ट — तुरंत ध्यान दें",
        "Open SOS" to "SOS खोलें",
        "Live Drop-In" to "लाइव इंटरकॉम",
        "Two-way intercom" to "दो-तरफ़ा बातचीत",
        "Sound Chime" to "घंटी बजाएं",
        "Locate pendant" to "पेंडेंट खोजें",
        "Today's Checklist" to "आज की जांच सूची",
        "Medication Schedule" to "दवाई समय-सारणी",
        "Hydration Logged" to "पानी का रिकॉर्ड",
        "+1 Glass" to "+1 गिलास",
        "Outside Safe Zone" to "सुरक्षित क्षेत्र से बाहर",
        "Inside Home Safe Zone" to "घर के सुरक्षित क्षेत्र के अंदर",
        "Open Map →" to "मैप खोलें →",

        // Geofence Manager
        "Edit Home Geofence Location" to "घर का जियोफेंस स्थान बदलें",
        "Home Lat" to "घर अक्षांश (Lat)",
        "Home Lng" to "घर देशांतर (Lng)",
        "Save Home" to "घर सहेजें",
        "Use Live GPS" to "लाइव GPS उपयोग करें",
        "Test Geofence Breach Alert (Step Outside)" to "जियोफेंस बाहर जाने का अलर्ट टेस्ट करें",
        "Safe Zone Perimeter" to "सुरक्षित क्षेत्र का दायरा",
        "+ Add Zone" to "+ नया क्षेत्र जोड़ें",
        "Zone Name" to "क्षेत्र का नाम",
        "TIER 1 ALERT (SOP-06)" to "टियर 1 अलर्ट (SOP-06)",
        "In-home alert on BLE pendant-phone separation" to "पेंडेंट और फ़ोन दूर होने पर घर में अलर्ट",
        "TIER 2 ALERT (SOP-03 / SOP-04)" to "टियर 2 अलर्ट (SOP-03 / SOP-04)",
        "Remote caregiver alert + Background Safe Return Nav" to "केयरटेकर को अलर्ट + सुरक्षित घर वापसी मार्गदर्शन",

        // Faces Manager
        "Real-time camera AI matches these saved photos & speaks their details aloud in Who's This." to
            "लाइव कैमरा AI इन सहेजी गई फ़ोटो से मिलान करता है और 'यह कौन है' में बोलकर जानकारी बताता है।",
        "No photo saved yet — tap Edit to add photo" to "अभी फ़ोटो नहीं सहेजी — जोड़ने के लिए बदलें दबाएं",
        "Edit Known Person" to "परिचित व्यक्ति बदलें",
        "Add Known Person" to "नया परिचित व्यक्ति जोड़ें",
        "No Photo" to "फ़ोटो नहीं",
        "Remove Photo" to "फ़ोटो हटाएं",
        "Take Photo" to "फ़ोटो खींचें",
        "Gallery" to "गैलरी",
        "Full Name" to "पूरा नाम",
        "Relationship (e.g. Daughter)" to "रिश्ता (जैसे बेटी)",
        "City / Info" to "शहर / जानकारी",
        "Helpful Memory Whisper" to "याद दिलाने वाला संदेश",
        "Voice Note Tag (Optional)" to "वॉइस नोट टैग (वैकल्पिक)",
        "Delete Profile" to "प्रोफ़ाइल हटाएं",
        "Save Changes" to "बदलाव सहेजें",
        "Save Person" to "व्यक्ति सहेजें",

        // Meds & Daily Schedule
        "MEDICINE SCHEDULE & TRACKER" to "दवाई समय-सारणी और ट्रैकर",
        "Voice AI can also edit slots & mark doses" to "वॉइस AI से भी समय बदल सकते हैं और दवाई दर्ज कर सकते हैं",
        "+ Add Med" to "+ दवाई जोड़ें",
        "Medicine Name" to "दवाई का नाम",
        "Dosage (e.g. 5mg)" to "खुराक (जैसे 5mg)",
        "Meal Instruction" to "भोजन निर्देश",
        "Save to Schedule" to "सूची में सहेजें",
        "Status: Taken Today ✓" to "स्थिति: आज ली गई ✓",
        "Status: Not Taken Yet" to "स्थिति: अभी नहीं ली",
        "Taken ✓" to "ली गई ✓",
        "Mark Taken" to "ली गई चिह्नित करें",
        "DAILY SCHEDULE & TRACKER" to "दैनिक दिनचर्या और ट्रैकर",
        "Voice AI also reminds & marks tasks 'Hogaya'" to "वॉइस AI याद दिलाता है और 'हो गया' बोलने पर पूरा करता है",
        "+ Add Task" to "+ कार्य जोड़ें",
        "Activity / Routine Title" to "गतिविधि / कार्य का नाम",
        "Scheduled Time (e.g. 05:30 PM)" to "निर्धारित समय (जैसे 05:30 PM)",
        "Voice Reminder Message (Optional)" to "वॉइस रिमाइंडर संदेश (वैकल्पिक)",
        "Save to Daily Schedule" to "दैनिक दिनचर्या में सहेजें",
        "Status: Completed Today ✓" to "स्थिति: आज पूर्ण ✓",
        "Status: Pending Today" to "स्थिति: आज बाकी",
        "Done ✓" to "पूर्ण ✓",
        "Mark Done" to "पूर्ण करें",
        "Title" to "शीर्षक",
        "Scheduled Time" to "निर्धारित समय",
        "Reminder Message" to "रिमाइंडर संदेश",

        // Daily Summary & Caretaker Profile / SOS / AI Chat
        "DAILY EMOTIONAL & CLINICAL SUMMARY" to "दैनिक भावनात्मक और स्वास्थ्य सारांश",
        "Emotional Imbalances" to "भावनात्मक उतार-चढ़ाव",
        "Forgetting / Repeats" to "भूलना / दोहराए गए सवाल",
        "Concerning Questions" to "चिंताजनक सवाल",
        "Wandering / Sleep" to "भटकना / नींद",
        "24h Emotional Instability Curve" to "24 घंटे भावनात्मक अस्थिरता ग्राफ",
        "Sundowning Risk" to "शाम की बेचैनी जोखिम",
        "Calm Trend" to "शांत स्थिति",
        "Hourly Forgetting & Repetitive Questions" to "प्रति घंटे भूलने व दोहराव की संख्या",
        "Daily Medication & Hydration Adherence" to "दैनिक दवाई और पानी का पालन",
        "Download Summary as PDF" to "सारांश PDF डाउनलोड करें",
        "Open PDF" to "PDF खोलें",
        "Clinical Summary Exported" to "सारांश रिपोर्ट सहेजी गई",
        "ACTIVE CARETAKER / DOCTOR PROFILE" to "सक्रिय केयरटेकर / डॉक्टर प्रोफ़ाइल",
        "Hardware & Pendant Connection" to "हार्डवेयर और पेंडेंट कनेक्शन",
        "Switch Caretaker / Elder Profile" to "केयरटेकर / बुजुर्ग प्रोफ़ाइल बदलें",
        "Phone Notifications Disabled" to "फ़ोन नोटिफिकेशन बंद हैं",
        "Allow notifications for Mitra AI so SOS alerts appear in your phone's top notification drawer." to
            "मित्रा AI के नोटिफिकेशन चालू करें ताकि SOS अलर्ट तुरंत फ़ोन के ऊपर दिखें।",
        "Enable Phone Notifications" to "फ़ोन नोटिफिकेशन चालू करें",
        "No Active SOS Alert" to "कोई सक्रिय SOS अलर्ट नहीं",
        "REASON FOR ALERT" to "अलर्ट का कारण",
        "Accept Alert & Clear Notification" to "अलर्ट स्वीकार करें और नोटिफिकेशन हटाएं",
        "Alert Accepted by Caretaker ✓" to "केयरटेकर द्वारा अलर्ट स्वीकृत ✓",
        "PRIVATE CARETAKER <-> MITRA AI AGENT" to "निजी केयरटेकर <-> मित्रा AI एजेंट",
        "Guide Mitra AI on what to say/remind Dadaji in real time, and view automatic broadcasts (medicines taken, schedule updates, SOS alerts & concerns)." to
            "मित्रा AI को बताएं कि दादाजी से क्या कहना या याद दिलाना है, और दवाइयों, दिनचर्या व SOS अलर्ट की तुरंत सूचना देखें।",
        "Calm & Say I'm Coming" to "शांत करें और कहें मैं आ रही हूँ",
        "Remind Medicine & Water" to "दवाई व पानी याद दिलाएं",
        "Reassure Home Safe" to "घर सुरक्षित होने का भरोसा दें",
        "Command Mitra AI (e.g. Tell Dadaji I'm coming)..." to "मित्रा AI को निर्देश लिखें..."
    )

    private val panjabiCore: Map<String, String> = mapOf(
        "Tap to Speak" to "ਬੋਲਣ ਲਈ ਦਬਾਓ",
        "Who's This" to "ਇਹ ਕੌਣ ਹੈ",
        "Medicine" to "ਦਵਾਈ",
        "Profile" to "ਪ੍ਰੋਫ਼ਾਈਲ",
        "Elder Profile" to "ਬਜ਼ੁਰਗ ਪ੍ਰੋਫ਼ਾਈਲ",
        "Select App Text Language" to "ਐਪ ਦੀ ਭਾਸ਼ਾ ਚੁਣੋ",
        "Voice Orb" to "ਵੌਇਸ ਔਰਬ"
    )

    fun translateStatic(englishText: String, targetLang: AppUiLanguage): String? {
        return when (targetLang) {
            AppUiLanguage.ENGLISH -> englishText
            AppUiLanguage.HINDI -> hindiMap[englishText]
            AppUiLanguage.PUNJABI -> panjabiCore[englishText]
            else -> null
        }
    }
}

@Composable
fun tr(englishText: String): String {
    val lang = LocalAppUiLanguage.current
    if (lang == AppUiLanguage.ENGLISH || englishText.isBlank()) return englishText
    MitraStrings.translateStatic(englishText, lang)?.let { return it }
    val cache = LocalDynamicTranslations.current
    val cacheKey = "${lang.code}::$englishText"
    cache[cacheKey]?.let { return it }
    val requester = LocalTranslationRequester.current
    SideEffect {
        requester(englishText)
    }
    return englishText
}

@Composable
fun AppLanguageSelectorButton(
    selectedCode: String,
    effectiveLanguage: AppUiLanguage,
    onSelectLanguage: (AppUiLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPicker by remember { mutableStateOf(false) }
    val current = AppUiLanguage.fromCode(selectedCode)
    val label = if (current == AppUiLanguage.AUTO) {
        "${current.nativeLabel} → ${effectiveLanguage.nativeLabel}"
    } else {
        current.nativeLabel
    }

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = BgWhite)
    ) {
        Icon(Icons.Default.Translate, contentDescription = null, tint = CobaltPrimary)
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                tr("App Display Language / ऐप की भाषा"),
                color = InkBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(
                label,
                color = CobaltPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
        }
        Surface(shape = RoundedCornerShape(999.dp), color = SurfaceSoftBlue) {
            Text(
                tr("Edit"),
                color = CobaltPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            containerColor = BgWhite,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        tr("Select App Text Language"),
                        color = InkBlack,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                    Text(
                        tr("Changes written text, buttons & menus across the entire app"),
                        color = InkMuted,
                        fontSize = 12.sp
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppUiLanguage.entries.forEach { langOption ->
                        val isSelected = langOption.code.equals(selectedCode, ignoreCase = true)
                        Surface(
                            onClick = {
                                onSelectLanguage(langOption)
                                showPicker = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) SurfaceSoftBlue else SurfaceGrey,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        langOption.nativeLabel,
                                        color = if (isSelected) CobaltPrimary else InkBlack,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        langOption.englishName,
                                        color = InkMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = CobaltPrimary)
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(tr("Close"), color = InkMuted, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {}
        )
    }
}
