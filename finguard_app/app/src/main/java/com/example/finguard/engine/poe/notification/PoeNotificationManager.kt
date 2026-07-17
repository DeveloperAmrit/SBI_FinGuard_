package com.example.finguard.engine.poe.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.finguard.R
import com.example.finguard.data.local.dao.PatternDao
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.engine.poe.EvidenceBundler
import com.example.finguard.engine.poe.PatternMatch
import com.example.finguard.engine.poe.PatternType
import org.json.JSONArray

/**
 * Notification system for POE pattern detections.
 *
 * Creates severity-based notifications:
 *  - **CRITICAL** → High-priority notification with alarm sound + vibration
 *  - **HIGH**     → High-priority notification with default sound
 *  - **MEDIUM**   → Standard notification
 *
 * ## Notification Channels (Android 8+)
 *  - `poe_critical` — Full importance, alarm sound, lights, vibration
 *  - `poe_high`     — High importance, default sound
 *  - `poe_medium`   — Default importance, silent
 *
 * ## Grouping
 * When multiple patterns are detected in a single scan, they are grouped
 * under a summary notification to avoid notification spam.
 */
object PoeNotificationManager {

    private const val TAG = "PoeNotification"
    private const val GROUP_KEY = "com.example.finguard.POE_PATTERNS"
    private const val CHANNEL_CRITICAL = "poe_critical"
    private const val CHANNEL_HIGH = "poe_high"
    private const val CHANNEL_MEDIUM = "poe_medium"
    // Calm channel used when the UHE reports the user is stressed/vulnerable —
    // no alarm siren, no red-alert, gentle wording ("calm notifications").
    private const val CHANNEL_CALM = "poe_calm"
    private const val SUMMARY_NOTIFICATION_ID = 9000

    /**
     * Send notifications for newly detected patterns.
     * Queries active patterns and sends appropriate notifications.
     */
    suspend fun notifyNewPatterns(context: Context, patternDao: PatternDao) {
        ensureChannelsCreated(context)

        val highConfidence = patternDao.getHighConfidenceActivePatterns()
        // Also include patterns that were escalated and confirmed by cloud
        val cloudConfirmed = patternDao.getUnreportedConfirmedPatterns()
        val allActive = highConfidence + cloudConfirmed

        if (allActive.isEmpty()) return

        // Send individual notifications for each pattern
        for ((index, pattern) in allActive.take(5).withIndex()) {
            sendPatternNotification(context, pattern, SUMMARY_NOTIFICATION_ID + index + 1)
        }

        // Send summary notification if multiple patterns
        if (allActive.size > 1) {
            sendSummaryNotification(context, allActive)
        }
    }

    /**
     * Send a single notification for a detected pattern.
     */
    private fun sendPatternNotification(context: Context, pattern: PatternEntity, notificationId: Int) {
        // Calm mode: when the user appears vulnerable (UHE elevated), never use the
        // alarm siren — use a gentle channel and reassuring wording instead.
        val calm = com.example.finguard.engine.uhe.UheContextHolder.isElevated

        val channelId = when {
            calm -> CHANNEL_CALM
            pattern.severity == "CRITICAL" -> CHANNEL_CRITICAL
            pattern.severity == "HIGH" -> CHANNEL_HIGH
            else -> CHANNEL_MEDIUM
        }

        val patternType = try {
            PatternType.valueOf(pattern.patternType)
        } catch (e: Exception) { null }

        val title = if (calm) "🛡️ FinGuard is protecting you"
            else "⚠️ ${patternType?.displayName ?: pattern.patternType}"
        val confidencePercent = (pattern.confidence * 100).toInt()
        val shortSummary = pattern.evidenceSummary.lines().firstOrNull()
            ?.removePrefix("• ") ?: "Suspicious pattern detected"

        val priority = when {
            calm -> NotificationCompat.PRIORITY_DEFAULT
            pattern.severity == "CRITICAL" -> NotificationCompat.PRIORITY_MAX
            pattern.severity == "HIGH" -> NotificationCompat.PRIORITY_HIGH
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(shortSummary)
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("${pattern.evidenceSummary}\n\nConfidence: $confidencePercent%"))
            .setPriority(priority)
            .setGroup(GROUP_KEY)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)

        if (pattern.severity == "CRITICAL" && !calm) {
            builder.setVibrate(longArrayOf(0, 500, 200, 500, 200, 500))
            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            builder.setSound(alarmSound)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            Log.d(TAG, "Notification sent: ${pattern.patternType} (severity=${pattern.severity})")
            // Voice notifications: read the alert aloud (no-op unless the user enabled it).
            val spoken = (if (calm) "FinGuard is protecting you. " else "FinGuard fraud alert. ") + shortSummary
            com.example.finguard.accessibility.SpeechAnnouncer.announce(context, spoken)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission not granted: ${e.message}")
        }
    }

    /**
     * Send a summary notification grouping all pattern detections.
     */
    private fun sendSummaryNotification(context: Context, patterns: List<PatternEntity>) {
        val criticalCount = patterns.count { it.severity == "CRITICAL" }
        val highCount = patterns.count { it.severity == "HIGH" }

        val channelId = when {
            criticalCount > 0 -> CHANNEL_CRITICAL
            highCount > 0 -> CHANNEL_HIGH
            else -> CHANNEL_MEDIUM
        }

        val title = "🛡️ FinGuard: ${patterns.size} fraud pattern(s) detected"
        val summary = buildString {
            if (criticalCount > 0) append("$criticalCount CRITICAL, ")
            if (highCount > 0) append("$highCount HIGH, ")
            val otherCount = patterns.size - criticalCount - highCount
            if (otherCount > 0) append("$otherCount other")
            if (endsWith(", ")) setLength(length - 2)
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(NotificationCompat.InboxStyle().also { style ->
                for (pattern in patterns.take(5)) {
                    val patternType = try {
                        PatternType.valueOf(pattern.patternType)
                    } catch (e: Exception) { null }
                    style.addLine("${pattern.severity}: ${patternType?.displayName ?: pattern.patternType}")
                }
                if (patterns.size > 5) {
                    style.addLine("... and ${patterns.size - 5} more")
                }
                style.setBigContentTitle(title)
                style.setSummaryText("FinGuard Pattern Alert")
            })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setAutoCancel(true)

        try {
            NotificationManagerCompat.from(context).notify(SUMMARY_NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission not granted: ${e.message}")
        }
    }

    /**
     * Create notification channels (required on Android 8+).
     */
    private fun ensureChannelsCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Critical channel — alarm sound, vibration, lights
        val critical = NotificationChannel(
            CHANNEL_CRITICAL,
            "Critical Fraud Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Active scam detected — immediate danger of financial loss"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 500)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build()
            )
            enableLights(true)
            lightColor = 0xFFFF0000.toInt()  // Red
        }

        // High channel — default sound
        val high = NotificationChannel(
            CHANNEL_HIGH,
            "High Priority Fraud Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Suspicious fraud pattern detected — review recommended"
            enableVibration(true)
        }

        // Medium channel — silent
        val medium = NotificationChannel(
            CHANNEL_MEDIUM,
            "Fraud Pattern Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Possible fraud pattern detected — informational"
        }

        // Calm channel — gentle, no alarm sound (used when UHE reports stress).
        val calm = NotificationChannel(
            CHANNEL_CALM,
            "Calm Protection Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Gentle, reassuring alerts shown when you may be under stress."
            enableVibration(false)
            setSound(null, null)
        }

        manager.createNotificationChannels(listOf(critical, high, medium, calm))
    }
}
