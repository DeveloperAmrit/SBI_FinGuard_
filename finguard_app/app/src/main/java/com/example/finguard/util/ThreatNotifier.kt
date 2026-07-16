package com.example.finguard.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.finguard.R
import com.example.finguard.engine.scan.AppRiskAnalyzer

/**
 * User-facing warnings for the live APK / install scanner
 * ([com.example.finguard.service.AppGuardService]).
 *
 * Two notification kinds:
 *  - **Downloaded APK threat** — an .apk that just landed in Downloads scored
 *    risky; offers a "Delete APK" action so the user can remove it before install.
 *  - **Installed app threat** — a sideloaded (non-Play-Store) app was just
 *    installed and scored risky; offers an "Uninstall" action.
 */
object ThreatNotifier {

    private const val CHANNEL_ID = "apk_threats"
    private const val CHANNEL_NAME = "App & Download Security"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Warnings about risky APK downloads and installed apps." }
            context.getSystemService(NotificationManager::class.java)
                ?.createNotificationChannel(channel)
        }
    }

    /** Warn about a scanned downloaded .apk file. */
    fun notifyApkFileThreat(context: Context, result: AppRiskAnalyzer.AppScanResult) {
        ensureChannel(context)
        val path = result.apkPath ?: return
        val title = if (result.riskLevel == AppRiskAnalyzer.RiskLevel.DANGEROUS)
            "🚨 Dangerous APK downloaded" else "⚠️ Risky APK downloaded"
        val body = buildString {
            append("${result.appName} (${result.packageName})\n")
            append(result.reasons.joinToString("\n") { "• $it" })
            append("\n\nDo NOT install it unless you are sure. You can delete it now.")
        }

        val deleteIntent = PendingIntent.getBroadcast(
            context, path.hashCode(),
            Intent(context, com.example.finguard.receiver.ApkActionReceiver::class.java).apply {
                action = com.example.finguard.receiver.ApkActionReceiver.ACTION_DELETE_APK
                putExtra(com.example.finguard.receiver.ApkActionReceiver.EXTRA_PATH, path)
                putExtra(com.example.finguard.receiver.ApkActionReceiver.EXTRA_NOTIF_ID, path.hashCode())
            },
            pendingFlags()
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText("${result.appName} — tap for details")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setAutoCancel(true)
            .addAction(0, "Delete APK", deleteIntent)

        notify(context, path.hashCode(), builder)
    }

    /** Warn about a freshly-installed, sideloaded, risky app. */
    fun notifyInstalledAppThreat(context: Context, result: AppRiskAnalyzer.AppScanResult) {
        ensureChannel(context)
        val title = if (result.riskLevel == AppRiskAnalyzer.RiskLevel.DANGEROUS)
            "🚨 Dangerous app installed" else "⚠️ Risky app installed"
        val body = buildString {
            append("${result.appName} (${result.packageName})\n")
            append("Installed from: ${result.installSource}\n")
            append(result.reasons.joinToString("\n") { "• $it" })
        }

        val uninstall = PendingIntent.getActivity(
            context, result.packageName.hashCode(),
            Intent(Intent.ACTION_DELETE, Uri.parse("package:${result.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            pendingFlags()
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText("${result.appName} — tap for details")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setAutoCancel(true)
            .addAction(0, "Uninstall", uninstall)

        notify(context, result.packageName.hashCode(), builder)
    }

    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted (API 33+) — nothing we can do here.
        }
    }

    private fun pendingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
}
