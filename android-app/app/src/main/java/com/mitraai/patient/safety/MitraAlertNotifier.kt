package com.mitraai.patient.safety

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.mitraai.patient.MainActivity
import com.mitraai.patient.data.model.CaregiverProfile
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class DispatchedSosAlertSummary(
    val alertType: String,
    val alertReason: String,
    val elderName: String,
    val recipientsText: String,
    val locationText: String,
    val mapsLink: String,
    val lastMessage: String,
    val timestamp: String,
    val acceptedByCaretaker: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

object MitraAlertStateBus {
    private val _pendingAcceptance = MutableStateFlow(false)
    val pendingAcceptance = _pendingAcceptance.asStateFlow()

    private val _openAlertRouteRequests = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val openAlertRouteRequests = _openAlertRouteRequests.asSharedFlow()

    @Volatile
    var lastDispatchedSummary: DispatchedSosAlertSummary? = null
        private set

    @Volatile
    var lastCaretakerList: List<CaregiverProfile> = emptyList()
        private set

    fun markDispatched(summary: DispatchedSosAlertSummary, caretakers: List<CaregiverProfile>) {
        lastDispatchedSummary = summary
        lastCaretakerList = caretakers
        _pendingAcceptance.value = true
    }

    fun markAccepted() {
        _pendingAcceptance.value = false
        lastDispatchedSummary = lastDispatchedSummary?.copy(acceptedByCaretaker = true)
    }

    fun requestOpenRoute(route: String) {
        if (route.isNotBlank()) _openAlertRouteRequests.tryEmit(route)
    }

    fun requestOpenCaretakerAlertPage() {
        _openAlertRouteRequests.tryEmit("caregiver_sos_alert")
    }
}

class MitraAlertAcceptReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MitraAlertNotifier.ACTION_ACCEPT_ALERT -> {
                MitraAlertNotifier.acceptAndClearNotification(context)
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MitraAlertNotifier.EXTRA_TARGET_ROUTE, "caregiver_sos_alert")
                }
                runCatching { context.startActivity(openIntent) }
            }
            MitraAlertNotifier.ACTION_REPOST_IF_UNACCEPTED -> {
                val summary = MitraAlertStateBus.lastDispatchedSummary
                if (MitraAlertStateBus.pendingAcceptance.value && summary != null) {
                    MitraAlertNotifier.sendHighPriorityAlertNotification(
                        context,
                        summary,
                        MitraAlertStateBus.lastCaretakerList
                    )
                }
            }
        }
    }
}

object MitraAlertNotifier {
    private const val CHANNEL_ID = "mitra_sop_sos_alerts_silent_v3"
    private const val NOTIF_ID = 9110
    const val ACTION_ACCEPT_ALERT = "com.mitraai.patient.ACTION_ACCEPT_SOS_ALERT"
    const val ACTION_REPOST_IF_UNACCEPTED = "com.mitraai.patient.ACTION_REPOST_SOS_ALERT"
    const val EXTRA_TARGET_ROUTE = "mitra_open_route"

    fun areNotificationsAllowed(context: Context): Boolean {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) mgr.areNotificationsEnabled() else true
    }

    fun sendHighPriorityAlertNotification(
        context: Context,
        summary: DispatchedSosAlertSummary,
        caretakers: List<CaregiverProfile>
    ) {
        MitraAlertStateBus.markDispatched(summary, caretakers)
        try {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Mitra Silent SOS Caretaker Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Persistent silent SOS alerts shown to caretakers until explicitly accepted"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(true)
                }
                mgr.createNotificationChannel(channel)
            }

            val openIntent = PendingIntent.getActivity(
                context,
                911,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_TARGET_ROUTE, "caregiver_sos_alert")
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val acceptIntent = PendingIntent.getBroadcast(
                context,
                912,
                Intent(context, MitraAlertAcceptReceiver::class.java).apply { action = ACTION_ACCEPT_ALERT },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val repostIntent = PendingIntent.getBroadcast(
                context,
                913,
                Intent(context, MitraAlertAcceptReceiver::class.java).apply { action = ACTION_REPOST_IF_UNACCEPTED },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val bodyText = "SOS has been alerted by your elder (${summary.elderName}).\n" +
                "Reason: ${summary.alertReason}\n" +
                "Live Location: ${summary.locationText}\n" +
                "Tap 'Accept Alert' below to acknowledge and clear."

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("SOS Alert: ${summary.elderName}")
                .setContentText("Reason: ${summary.alertReason} • Tap Accept Alert")
                .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setOngoing(true)
                .setAutoCancel(false)
                .setDeleteIntent(repostIntent)
                .setContentIntent(openIntent)
                .addAction(android.R.drawable.ic_menu_view, "Accept Alert", acceptIntent)
                .build()

            notification.flags = notification.flags or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR
            mgr.notify(NOTIF_ID, notification)
        } catch (_: Exception) {
        }
    }

    fun acceptAndClearNotification(context: Context) {
        MitraAlertStateBus.markAccepted()
        try {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            mgr.cancel(NOTIF_ID)
        } catch (_: Exception) {
        }
    }
}
