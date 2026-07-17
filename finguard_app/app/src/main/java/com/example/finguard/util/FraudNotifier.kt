package com.example.finguard.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.finguard.R
import com.example.finguard.accessibility.AccessibilityColors
import com.example.finguard.accessibility.SpeechAnnouncer
import com.example.finguard.engine.uhe.UheContextHolder

/**
 * User-facing warnings for the **ASE** pipeline — the piece that was missing:
 * the engines classify SMS / calls / URLs as FRAUD or SUSPICIOUS, and this
 * surfaces that to the user immediately (Attack-1 & Attack-2 "ASE warns you").
 *
 * ## Calm mode
 * When the **UHE** reports the user is emotionally elevated
 * ([UheContextHolder.isElevated]) we deliberately switch to a **calm** channel —
 * no alarm sound, gentle wording, no red-alert — per the product's
 * "calm notifications for stressed users" principle. Otherwise a normal
 * high-priority heads-up warning is shown (which also serves as the real-time
 * in-call warning when a live call is flagged).
 */
object FraudNotifier {

    private const val CHANNEL_ALERT = "ase_fraud_alert"
    private const val CHANNEL_CALM = "ase_fraud_calm"
    private const val BASE_ID = 7100

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return

        val alert = NotificationChannel(
            CHANNEL_ALERT, "Fraud Warnings", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Immediate warnings when a message, call or link looks fraudulent."
            enableVibration(true)
        }
        // Calm: default importance, no aggressive vibration/sound — for stressed users.
        val calm = NotificationChannel(
            CHANNEL_CALM, "Fraud Warnings (Calm)", NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Gentle fraud warnings shown when you may be under stress."
            enableVibration(false)
            setSound(null, null)
        }
        mgr.createNotificationChannels(listOf(alert, calm))
    }

    /**
     * Warn the user about a classified communication.
     *
     * @param type   CALL | SMS | SOCIAL_MEDIA | EMAIL
     * @param sender phone / handle
     * @param classification FRAUD | SUSPICIOUS
     * @param reason short human reason
     * @param liveCall true if this is a warning during an active call
     */
    fun notify(
        context: Context,
        type: String,
        sender: String?,
        classification: String,
        reason: String?,
        liveCall: Boolean = false
    ) {
        ensureChannels(context)
        val calm = UheContextHolder.isElevated
        val isFraud = classification.equals("FRAUD", ignoreCase = true)
        val channel = if (calm) CHANNEL_CALM else CHANNEL_ALERT

        val what = when (type.uppercase()) {
            "CALL" -> if (liveCall) "this call" else "a recent call"
            "SMS" -> "an SMS"
            "EMAIL" -> "an email"
            else -> "a message"
        }

        val title = when {
            calm && isFraud -> "🛡️ FinGuard: please pause"
            isFraud -> "🚨 Fraud detected"
            else -> "⚠️ Be careful"
        }

        val body = buildString {
            if (calm) {
                append("FinGuard thinks $what may be a scam. Take a breath — you don't have to act now. ")
                if (isFraud) append("Do not share any OTP/PIN or transfer money. ")
            } else {
                append(
                    if (isFraud) "FinGuard flagged $what as fraudulent. "
                    else "FinGuard flagged $what as suspicious. "
                )
                if (isFraud) append("Do NOT share OTP/PIN, click links, or transfer money. ")
            }
            sender?.takeIf { it.isNotBlank() && it != "UNKNOWN" }?.let { append("\nFrom: $it") }
            reason?.takeIf { it.isNotBlank() }?.let { append("\nWhy: ${it.take(140)}") }
            append("\nIf pressured, hang up and call 1930.")
        }

        val tap = PendingIntent.getActivity(
            context, BASE_ID,
            Intent(context, com.example.finguard.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            pendingFlags()
        )

        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_shield)
            .setColor(AccessibilityColors.forVerdict(context, classification)) // colour-blind aware accent
            .setContentTitle(title)
            .setContentText(if (isFraud) "Tap for guidance" else "Tap to review")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (calm) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (type.equals("CALL", true)) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(tap)
            .setAutoCancel(true)

        // A live-call fraud warning should pop over the call UI (heads-up).
        if (liveCall && !calm) {
            builder.setFullScreenIntent(tap, true)
        }

        // Stable id per sender+type so repeated flags update rather than stack.
        val id = BASE_ID + ((sender ?: type).hashCode() and 0xFFFF)
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted — nothing to do.
        }

        // Spoken audio warning for users who find reading difficult (if enabled).
        val spoken = if (calm) {
            "FinGuard suggests you pause. $what may be a scam. Please do not share any O.T.P. or transfer money."
        } else {
            "Warning from FinGuard. $what may be ${if (isFraud) "fraudulent" else "suspicious"}. " +
                "Do not share your O.T.P. or P.I.N., and do not transfer money."
        }
        SpeechAnnouncer.announce(context, spoken)
    }

    private fun pendingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
}
