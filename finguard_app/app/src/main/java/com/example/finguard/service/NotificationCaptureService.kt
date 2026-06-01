package com.example.finguard.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.repository.DataCaptureRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Layer 1 — Social / Email notification capture.
 *
 * NotificationListenerService is system-managed: Android restarts it automatically
 * if the process is killed, so it is inherently resilient.
 *
 * Monitored platforms:
 *   - WhatsApp  (com.whatsapp)
 *   - Instagram (com.instagram.android)
 *   - Gmail     (com.google.android.gm)
 *
 * Each notification is persisted and the pipeline is triggered via
 * DataCaptureRepository.captureAndTrigger(), which uses KEEP-policy
 * WorkManager so concurrent notifications never spawn duplicate workers.
 */
class NotificationCaptureService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val monitoredPackages = mapOf(
        "com.whatsapp"          to "WHATSAPP",
        "com.instagram.android" to "INSTAGRAM",
        "com.google.android.gm" to "GMAIL"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return

        val platform = monitoredPackages[sbn.packageName] ?: return

        val extras = sbn.notification.extras
        val title = extras.getString(Notification.EXTRA_TITLE) ?: "Unknown Sender"
        val text  = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return

        val type = if (sbn.packageName == "com.google.android.gm") "EMAIL" else "SOCIAL_MEDIA"

        Log.d("NotificationCapture", "Captured $platform notification from $title")

        scope.launch {
            try {
                val db = AppDatabase.getDatabase(applicationContext)
                val repository = DataCaptureRepository(db.communicationDao(), applicationContext)
                repository.captureAndTrigger(
                    type       = type,
                    platform   = platform,
                    senderId   = title,
                    senderName = title,
                    content    = text
                )
            } catch (e: Exception) {
                Log.e("NotificationCapture", "Error capturing notification", e)
            }
        }
    }
}
