package com.mitraai.patient.safety

import com.mitraai.patient.data.model.SopDefinition

enum class AlertSopCode(
    val code: String,
    val title: String,
    val checkInQuestion: String,
    val immediateDirective: String
) {
    SOP_01_FALL_IMPACT(
        code = "SOP_01_FALL_IMPACT",
        title = "Fall / Impact Sensor Check-In",
        checkInQuestion = "Have you fallen, Dadaji? Are you okay? Say I am fine or press Stop.",
        immediateDirective = "Trigger 15s accelerometer+gyroscope check-in before activating 90dB SOS."
    ),
    SOP_02_VOICE_DISTRESS_SOS(
        code = "SOP_02_VOICE_DISTRESS_SOS",
        title = "Voice Distress & Panic Detection",
        checkInQuestion = "Dadaji, I heard distress in your voice. Are you okay? Do you want me to call for help?",
        immediateDirective = "Slow speech cadence 0.85x, verify wellbeing, activate single-button SOS if distress continues."
    ),
    SOP_03_ROAD_PANIC_SAFE_RETURN(
        code = "SOP_03_ROAD_PANIC_SAFE_RETURN",
        title = "Road / Panic Co-Pilot Safe Return",
        checkInQuestion = "Stop calmly, Dadaji. Step onto the safe footpath away from the road first.",
        immediateDirective = "Stabilize off road first, then turn on background Safe Return Google Maps voice navigation home."
    ),
    SOP_04_GEOFENCE_BREACH(
        code = "SOP_04_GEOFENCE_BREACH",
        title = "Safe Zone Perimeter Breach",
        checkInQuestion = "Dadaji, you stepped outside your safe zone. Follow my voice toward home.",
        immediateDirective = "Activate Safe Return Google Maps route & send Tier 2 alert."
    ),
    SOP_05_SHARP_OR_HAZARD_PROXIMITY(
        code = "SOP_05_SHARP_OR_HAZARD_PROXIMITY",
        title = "Sharp Object & Environmental Hazard",
        checkInQuestion = "Careful Dadaji — there is a hazard right ahead. Please step back safely.",
        immediateDirective = "Draw hazard box on camera feed & escalate if unresponsive for 10s."
    ),
    SOP_06_BLE_PHONE_SEPARATION(
        code = "SOP_06_BLE_PHONE_SEPARATION",
        title = "Pendant-Phone BLE Separation (Tier 1)",
        checkInQuestion = "Dadaji, aap apna phone table par bhool gaye hain, kripya saath le lijiye.",
        immediateDirective = "Sound pendant chime and alert In-Home Caregiver."
    ),
    SOP_07_CRITICAL_MED_SAFETY(
        code = "SOP_07_CRITICAL_MED_SAFETY",
        title = "Medication Safety & Schedule Escalation",
        checkInQuestion = "Wait Dadaji, this strip does not match your current safe medication schedule.",
        immediateDirective = "Consult AI safety knowledge, block incorrect tablet, speak safe dose & log alert."
    );

    companion object {
        fun defaultDefinitions(): List<SopDefinition> = entries.map {
            SopDefinition(
                sopCode = it.code,
                title = it.title,
                triggerCondition = it.immediateDirective,
                aiAction = it.checkInQuestion,
                appAction = "Executes coordinated UI + Voice + Pendant response",
                escalationRule = "Escalates per Tier 1 (In-Home) -> Tier 2 (Remote) hierarchy",
                severity = if (it.ordinal <= 1 || it.ordinal == 4) "CRITICAL" else "HIGH"
            )
        }
    }
}

