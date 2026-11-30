package com.mitraai.patient

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings

class MitraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
            val appCheck = FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            } else {
                appCheck.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
            }

            // Firebase Authentication (anonymous caregiver/device session)
            val auth = FirebaseAuth.getInstance()
            if (auth.currentUser == null) {
                auth.signInAnonymously()
            }

            // Firebase Remote Config (Live Hybrid AI Guardrails)
            val remoteConfig = FirebaseRemoteConfig.getInstance()
            remoteConfig.setConfigSettingsAsync(
                remoteConfigSettings { minimumFetchIntervalInSeconds = 3600 }
            )
            remoteConfig.setDefaultsAsync(
                mapOf(
                    "hybrid_mode_general" to "PREFER_ON_DEVICE",
                    "strict_privacy_on_device" to true,
                    "face_confidence_threshold" to 0.85,
                    "proactive_checkin_interval_mins" to 90L,
                    "fall_immobility_timeout_sec" to 15L,
                    "wandering_radius_meters" to 300.0
                )
            )
            remoteConfig.fetchAndActivate()

            // Cloud Firestore (Sync clinical audit metadata when provisioned)
            FirebaseFirestore.getInstance()
        } catch (_: Exception) {
            // Safe fallback for unit test / unprovisioned environments
        }
    }
}
