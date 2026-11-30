package com.mitraai.patient.data.remote

import com.mitraai.patient.data.model.*
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

interface MitraApiService {

    @GET("api/v1/health")
    suspend fun health(): HealthResponse

    @GET("api/v1/patients/{patientId}/bootstrap")
    suspend fun getBootstrap(@Path("patientId") patientId: String): PatientBootstrapBundle

    @POST("api/v1/patients/{patientId}/telemetry")
    suspend fun sendTelemetry(
        @Path("patientId") patientId: String,
        @Body req: TelemetryRequest
    ): PatientProfile

    @POST("api/v1/patients/{patientId}/events/anonymized")
    suspend fun recordAnonymizedEvent(
        @Path("patientId") patientId: String,
        @Body req: AnonymizedEventRequest
    ): Map<String, Any>

    @POST("api/v1/patients/{patientId}/events/sync-batch")
    suspend fun syncOfflineBatch(
        @Path("patientId") patientId: String,
        @Body req: OfflineSyncBatchRequest
    ): SyncBatchResponse

    @POST("api/v1/patients/{patientId}/medications/verify-log")
    suspend fun verifyMedication(
        @Path("patientId") patientId: String,
        @Body req: MedVerifyRequest
    ): MedVerifyResponse

    @POST("api/v1/patients/{patientId}/routines/{taskId}/complete")
    suspend fun completeRoutine(
        @Path("patientId") patientId: String,
        @Path("taskId") taskId: String
    ): RoutineTask

    @POST("api/v1/patients/{patientId}/routines")
    suspend fun addRoutine(
        @Path("patientId") patientId: String,
        @Body task: RoutineTask
    ): RoutineTask

    @PUT("api/v1/patients/{patientId}/routines/{taskId}")
    suspend fun updateRoutine(
        @Path("patientId") patientId: String,
        @Path("taskId") taskId: String,
        @Body task: RoutineTask
    ): RoutineTask

    @POST("api/v1/patients/{patientId}/routines/{taskId}/toggle-completed")
    suspend fun toggleRoutineCompleted(
        @Path("patientId") patientId: String,
        @Path("taskId") taskId: String
    ): RoutineTask

    @DELETE("api/v1/patients/{patientId}/routines/{taskId}")
    suspend fun deleteRoutine(
        @Path("patientId") patientId: String,
        @Path("taskId") taskId: String
    ): Map<String, Any>

    @POST("api/v1/patients/{patientId}/navigation/safe-return")
    suspend fun evaluateSafeReturn(
        @Path("patientId") patientId: String,
        @Body req: SafeReturnRequest
    ): SafeReturnResponse

    @POST("api/v1/patients/{patientId}/emergency/sos")
    suspend fun triggerSos(
        @Path("patientId") patientId: String,
        @Body req: SosEmergencyRequest
    ): AlertEvent

    @POST("api/v1/patients/{patientId}/pendant/pair")
    suspend fun pairPendant(
        @Path("patientId") patientId: String,
        @Body body: Map<String, String>
    ): PatientProfile

    @POST("api/v1/patients/{patientId}/trust/delegate")
    suspend fun delegateTrust(
        @Path("patientId") patientId: String,
        @Body req: DelegatedTrustRequest
    ): PatientProfile

    @POST("api/v1/patients/{patientId}/routines/{taskId}/snooze")
    suspend fun snoozeRoutine(
        @Path("patientId") patientId: String,
        @Path("taskId") taskId: String
    ): RoutineTask

    @POST("api/v1/patients/{patientId}/safety/hazard")
    suspend fun reportHazard(
        @Path("patientId") patientId: String,
        @Body req: HazardAlertRequest
    ): AlertEvent

    @POST("api/v1/patients/{patientId}/safety/phone-separation")
    suspend fun reportPhoneSeparation(
        @Path("patientId") patientId: String,
        @Body req: PhoneSeparationRequest
    ): AlertEvent

    @POST("api/v1/patients/{patientId}/hydration")
    suspend fun logHydration(@Path("patientId") patientId: String): PatientProfile

    @POST("api/v1/patients/{patientId}/trust/swap-order")
    suspend fun swapEmergencyOrder(@Path("patientId") patientId: String): PatientProfile

    @POST("api/v1/patients/{patientId}/pendant/chime")
    suspend fun soundPendantChime(@Path("patientId") patientId: String): Map<String, Any>

    @GET("api/v1/patients/{patientId}/digest")
    suspend fun getDailyDigest(@Path("patientId") patientId: String): DailyDigestResponse

    @GET("api/v1/patients/{patientId}/digest/export")
    suspend fun exportClinicalSummary(@Path("patientId") patientId: String): String

    @POST("api/v1/patients/{patientId}/family")
    suspend fun addFamilyMember(@Path("patientId") patientId: String, @Body member: FamilyMember): FamilyMember

    @PUT("api/v1/patients/{patientId}/family/{famId}")
    suspend fun updateFamilyMember(
        @Path("patientId") patientId: String,
        @Path("famId") famId: String,
        @Body member: FamilyMember
    ): FamilyMember

    @DELETE("api/v1/patients/{patientId}/family/{famId}")
    suspend fun deleteFamilyMember(
        @Path("patientId") patientId: String,
        @Path("famId") famId: String
    ): Map<String, Any>

    @GET("api/v1/patients/{patientId}/alerts")
    suspend fun listAlerts(@Path("patientId") patientId: String): List<AlertEvent>

    @POST("api/v1/patients/{patientId}/alerts/{alertId}/acknowledge")
    suspend fun acknowledgeAlert(
        @Path("patientId") patientId: String,
        @Path("alertId") alertId: String
    ): AlertEvent

    @POST("api/v1/patients/{patientId}/memories")
    suspend fun addMemoryCard(@Path("patientId") patientId: String, @Body card: MemoryCard): MemoryCard

    @POST("api/v1/patients/{patientId}/prescriptions")
    suspend fun addPrescription(@Path("patientId") patientId: String, @Body rx: Prescription): Prescription

    @PUT("api/v1/patients/{patientId}/prescriptions/{rxId}")
    suspend fun updatePrescription(
        @Path("patientId") patientId: String,
        @Path("rxId") rxId: String,
        @Body rx: Prescription
    ): Prescription

    @POST("api/v1/patients/{patientId}/prescriptions/{rxId}/toggle-taken")
    suspend fun togglePrescriptionTaken(
        @Path("patientId") patientId: String,
        @Path("rxId") rxId: String
    ): Prescription

    @DELETE("api/v1/patients/{patientId}/prescriptions/{rxId}")
    suspend fun deletePrescription(
        @Path("patientId") patientId: String,
        @Path("rxId") rxId: String
    ): Map<String, Any>

    @GET("api/v1/patients/{patientId}/caretakers")
    suspend fun listCaretakers(@Path("patientId") patientId: String): List<CaregiverProfile>

    @POST("api/v1/patients/{patientId}/caretakers")
    suspend fun addCaretaker(@Path("patientId") patientId: String, @Body caretaker: CaregiverProfile): CaregiverProfile

    @GET("api/v1/sops")
    suspend fun listSops(): List<SopDefinition>

    @POST("api/v1/patients/{patientId}/ai/chat")
    suspend fun aiChat(@Path("patientId") patientId: String, @Body req: AiChatRequest): AiChatResponse

    @POST("api/v1/patients/{patientId}/geofences")
    suspend fun addGeofence(@Path("patientId") patientId: String, @Body zone: GeofenceZone): GeofenceZone

    @POST("api/v1/patients/{patientId}/voice-notes")
    suspend fun addVoiceNote(@Path("patientId") patientId: String, @Body note: CaregiverVoiceNote): CaregiverVoiceNote

    @PUT("api/v1/patients/{patientId}/config")
    suspend fun updateConfig(@Path("patientId") patientId: String, @Body cfg: HybridGuardrailConfig): HybridGuardrailConfig
}

object RetrofitClient {
    fun create(baseUrl: String): MitraApiService {
        val normalizedUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()

        return Retrofit.Builder()
            .baseUrl(normalizedUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(MitraApiService::class.java)
    }
}

