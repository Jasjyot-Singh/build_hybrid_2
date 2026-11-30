package com.mitraai.patient.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mitraai.patient.data.model.*
import com.mitraai.patient.safety.DispatchedSosAlertSummary

class OfflineSyncStore(context: Context) {
    private val prefs = context.getSharedPreferences("mitra_offline_store", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun saveBackendUrl(url: String) {
        prefs.edit().putString("backend_url", url).apply()
    }

    fun getBackendUrl(defaultUrl: String): String {
        return prefs.getString("backend_url", defaultUrl) ?: defaultUrl
    }

    fun setHardwarePaired(paired: Boolean) {
        prefs.edit().putBoolean("hardware_paired", paired).apply()
    }

    fun isHardwarePaired(): Boolean = prefs.getBoolean("hardware_paired", false)

    fun saveHardwareCameraUrl(url: String) {
        prefs.edit().putString("hardware_camera_url", url).apply()
    }

    fun getHardwareCameraUrl(): String = prefs.getString("hardware_camera_url", "http://192.168.4.1/stream") ?: "http://192.168.4.1/stream"

    fun saveGeminiApiKey(key: String) {
        prefs.edit().putString("gemini_api_key", key.trim()).apply()
    }

    fun getGeminiApiKey(defaultKey: String = ""): String {
        val saved = prefs.getString("gemini_api_key", null)
        return if (saved.isNullOrBlank()) defaultKey else saved
    }

    fun saveActiveRole(role: String, caretakerId: String? = null) {
        prefs.edit().putString("active_role", role).putString("active_caretaker_id", caretakerId).apply()
    }

    fun getActiveRole(): String? = prefs.getString("active_role", null)

    fun getActiveCaretakerId(): String? = prefs.getString("active_caretaker_id", null)

    fun saveBundle(bundle: PatientBootstrapBundle) {
        prefs.edit().putString("bootstrap_bundle", gson.toJson(bundle)).apply()
    }

    fun loadBundle(): PatientBootstrapBundle? {
        val raw = prefs.getString("bootstrap_bundle", null) ?: return null
        return try {
            gson.fromJson(raw, PatientBootstrapBundle::class.java)
        } catch (_: Exception) {
            null
        }
    }

    fun queueAnonymizedEvent(event: AnonymizedEventRequest) {
        val list = getQueuedEvents().toMutableList()
        list.add(event)
        prefs.edit().putString("queued_events", gson.toJson(list)).apply()
    }

    fun getQueuedEvents(): List<AnonymizedEventRequest> {
        val raw = prefs.getString("queued_events", null) ?: return emptyList()
        val type = object : TypeToken<List<AnonymizedEventRequest>>() {}.type
        return gson.fromJson(raw, type) ?: emptyList()
    }

    fun queueMedLog(med: MedVerifyRequest) {
        val list = getQueuedMedLogs().toMutableList()
        list.add(med)
        prefs.edit().putString("queued_meds", gson.toJson(list)).apply()
    }

    fun getQueuedMedLogs(): List<MedVerifyRequest> {
        val raw = prefs.getString("queued_meds", null) ?: return emptyList()
        val type = object : TypeToken<List<MedVerifyRequest>>() {}.type
        return gson.fromJson(raw, type) ?: emptyList()
    }

    fun clearQueues() {
        prefs.edit()
            .remove("queued_events")
            .remove("queued_meds")
            .apply()
    }

    fun saveActiveSosAlert(summary: DispatchedSosAlertSummary?) {
        if (summary == null) {
            prefs.edit().remove("active_sos_summary").apply()
        } else {
            prefs.edit().putString("active_sos_summary", gson.toJson(summary)).apply()
        }
    }

    fun loadActiveSosAlert(): DispatchedSosAlertSummary? {
        val raw = prefs.getString("active_sos_summary", null) ?: return null
        return runCatching { gson.fromJson(raw, DispatchedSosAlertSummary::class.java) }.getOrNull()
    }

    fun saveHomeLocation(lat: Double, lng: Double) {
        prefs.edit()
            .putString("home_lat", lat.toString())
            .putString("home_lng", lng.toString())
            .apply()
    }

    fun loadHomeLatitude(defaultLat: Double = 26.846723): Double =
        prefs.getString("home_lat", null)?.toDoubleOrNull() ?: defaultLat

    fun loadHomeLongitude(defaultLng: Double = 80.946198): Double =
        prefs.getString("home_lng", null)?.toDoubleOrNull() ?: defaultLng

    fun saveRoutines(tasks: List<RoutineTask>) {
        prefs.edit().putString("cached_routines", gson.toJson(tasks)).apply()
    }

    fun loadRoutines(): List<RoutineTask> {
        val raw = prefs.getString("cached_routines", null) ?: return emptyList()
        val type = object : TypeToken<List<RoutineTask>>() {}.type
        return runCatching { gson.fromJson<List<RoutineTask>>(raw, type) }.getOrNull() ?: emptyList()
    }

    fun saveSelectedLanguage(lang: String) {
        prefs.edit().putString("selected_lang", lang).apply()
    }

    fun loadSelectedLanguage(defaultLang: String = "Hindi + English (Auto)"): String =
        prefs.getString("selected_lang", defaultLang) ?: defaultLang

    fun saveLastDetectedLanguage(lang: String) {
        prefs.edit().putString("last_detected_lang", lang).apply()
    }

    fun loadLastDetectedLanguage(defaultLang: String = "English"): String =
        prefs.getString("last_detected_lang", defaultLang) ?: defaultLang

    fun setWakeWordGateEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("wake_word_gate_enabled", enabled).apply()
    }

    fun isWakeWordGateEnabled(): Boolean = prefs.getBoolean("wake_word_gate_enabled", false)

    fun setGeminiLiveStreamingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("gemini_live_streaming_enabled", enabled).apply()
    }

    fun isGeminiLiveStreamingEnabled(): Boolean = prefs.getBoolean("gemini_live_streaming_enabled", true)

    fun saveAppUiLanguage(code: String) {
        prefs.edit().putString("app_ui_language", code).apply()
    }

    fun loadAppUiLanguage(defaultCode: String = "en"): String =
        prefs.getString("app_ui_language", defaultCode) ?: defaultCode

    fun pendingCount(): Int = getQueuedEvents().size + getQueuedMedLogs().size
}

