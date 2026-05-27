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

class NotificationCaptureService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Platforms we are interested in monitoring
    private val monitoredPackages = mapOf(
        "com.whatsapp" to "WHATSAPP",
        "com.instagram.android" to "INSTAGRAM",
        "com.google.android.gm" to "GMAIL"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn?.let { notification ->
            val packageName = notification.packageName
            val platform = monitoredPackages[packageName] ?: return // Ignore if not monitored

            val extras = notification.notification.extras
            val title = extras.getString(Notification.EXTRA_TITLE) ?: "Unknown Sender"
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return

            // Basic dedup logic or group matching could be added here
            
            val type = if (packageName == "com.google.android.gm") "EMAIL" else "SOCIAL_MEDIA"
            
            Log.d("NotificationCapture", "Captured $platform notification from $title")

            scope.launch {
                try {
                    val db = AppDatabase.getDatabase(applicationContext)
                    val repository = DataCaptureRepository(db.communicationDao())
                    
                    repository.captureMessage(
                        type = type,
                        platform = platform,
                        senderId = title, // Usually Name or Phone Number for social notifications
                        senderName = title,
                        content = text
                    )
                } catch (e: Exception) {
                    Log.e("NotificationCapture", "Error capturing notification", e)
                }
            }
        }
    }
}
