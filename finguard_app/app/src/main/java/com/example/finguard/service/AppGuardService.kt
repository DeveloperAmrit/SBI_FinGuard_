package com.example.finguard.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.finguard.R
import com.example.finguard.engine.scan.AppRiskAnalyzer
import com.example.finguard.util.PipelineLogger
import com.example.finguard.util.ThreatNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Live download / install APK guard (the ASE "scan live-downloading apps" feature).
 *
 * A foreground service that protects the user in two complementary ways:
 *
 *  1. **Download watch** — a [FileObserver] on the public Downloads folder fires
 *     the moment a browser finishes writing an `.apk` there. The file is scanned
 *     with [AppRiskAnalyzer.analyzeApk] BEFORE the user can install it; risky ones
 *     raise a warning with a one-tap "Delete APK". (Play Store apps never land as
 *     .apk files in Downloads, so they're naturally excluded.)
 *
 *  2. **Install watch** — a dynamically-registered `PACKAGE_ADDED` receiver catches
 *     any newly installed app. If it came from the Play Store (or another trusted
 *     store) it is **skipped**; otherwise (sideloaded) it is scanned and, if risky,
 *     the user is warned with an "Uninstall" action.
 *
 * The download watch needs All-files access (`MANAGE_EXTERNAL_STORAGE`); if that
 * isn't granted the service still runs the install watch, which needs no storage.
 */
class AppGuardService : Service() {

    companion object {
        private const val LAYER = "APK_GUARD"
        private const val STATUS_CHANNEL = "guard_status"
        private const val STATUS_NOTIF_ID = 4201
        private const val DEDUPE_WINDOW_MS = 5_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, AppGuardService::class.java)
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val observers = mutableListOf<FileObserver>()
    private var packageReceiver: BroadcastReceiver? = null

    /** path → last-handled time, to ignore duplicate FS events for the same file. */
    private val recentlyHandled = ConcurrentHashMap<String, Long>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundStatus()
        ThreatNotifier.ensureChannel(applicationContext)
        startDownloadWatch()
        startInstallWatch()
        PipelineLogger.info(applicationContext, LAYER, "🛡 App/Download guard started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    // ── 1. Download watch ────────────────────────────────────────────────────

    private fun startDownloadWatch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            PipelineLogger.warn(applicationContext, LAYER,
                "All-files access not granted — download watch disabled (install watch still active)")
            return
        }
        val dirs = listOfNotNull(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        ).filter { it.exists() && it.isDirectory }

        for (dir in dirs) {
            val observer = makeObserver(dir)
            observer.startWatching()
            observers.add(observer)
            PipelineLogger.info(applicationContext, LAYER, "👀 Watching downloads", "dir=${dir.absolutePath}")
        }
    }

    @Suppress("DEPRECATION")
    private fun makeObserver(dir: File): FileObserver {
        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO
        return object : FileObserver(dir.absolutePath, mask) {
            override fun onEvent(event: Int, path: String?) {
                val name = path ?: return
                if (!name.lowercase().endsWith(".apk")) return
                val full = File(dir, name).absolutePath
                if (isDuplicate(full)) return
                scope.launch { scanDownloadedApk(full) }
            }
        }
    }

    private fun isDuplicate(path: String): Boolean {
        val now = System.currentTimeMillis()
        val last = recentlyHandled.put(path, now)
        return last != null && now - last < DEDUPE_WINDOW_MS
    }

    private fun scanDownloadedApk(path: String) {
        // The file may still be settling; give it a beat and confirm it exists.
        val file = File(path)
        if (!file.exists() || file.length() == 0L) return
        PipelineLogger.info(applicationContext, LAYER, "📦 New APK in Downloads — scanning", "path=$path")

        val result = try {
            AppRiskAnalyzer.analyzeApk(applicationContext, path)
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, LAYER, "APK scan failed", e.message); null
        } ?: run {
            PipelineLogger.warn(applicationContext, LAYER, "Not a valid/readable APK", "path=$path"); return
        }

        if (result.riskLevel == AppRiskAnalyzer.RiskLevel.SAFE) {
            PipelineLogger.info(applicationContext, LAYER, "✓ Downloaded APK looks safe",
                "app=${result.appName} | pkg=${result.packageName}")
        } else {
            PipelineLogger.error(applicationContext, LAYER,
                "🚨 Risky APK downloaded: ${result.appName}",
                "risk=${result.riskLevel} | reasons=${result.reasons.joinToString("; ")}")
            ThreatNotifier.notifyApkFileThreat(applicationContext, result)
        }
    }

    // ── 2. Install watch (skip Play Store) ───────────────────────────────────

    private fun startInstallWatch() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addDataScheme("package")
        }
        packageReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val pkg = intent.data?.schemeSpecificPart ?: return
                if (pkg == applicationContext.packageName) return
                scope.launch { scanInstalledPackage(pkg) }
            }
        }
        // Not exported — we only listen to system package broadcasts.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(packageReceiver, filter)
        }
        PipelineLogger.info(applicationContext, LAYER, "👀 Watching new installs (Play Store excluded)")
    }

    private fun scanInstalledPackage(pkg: String) {
        // Skip anything installed from a trusted store (Play Store etc.).
        if (AppRiskAnalyzer.isFromTrustedInstaller(applicationContext, pkg)) {
            PipelineLogger.info(applicationContext, LAYER, "✓ Installed from trusted store — skipped", "pkg=$pkg")
            return
        }
        val result = try {
            AppRiskAnalyzer.scanSingleApp(applicationContext, pkg)
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, LAYER, "Install scan failed", e.message); null
        } ?: return

        if (result.riskLevel == AppRiskAnalyzer.RiskLevel.SAFE) {
            PipelineLogger.info(applicationContext, LAYER, "✓ Sideloaded app scanned — safe", "pkg=$pkg")
        } else {
            PipelineLogger.error(applicationContext, LAYER,
                "🚨 Risky sideloaded app installed: ${result.appName}",
                "risk=${result.riskLevel} | reasons=${result.reasons.joinToString("; ")}")
            ThreatNotifier.notifyInstalledAppThreat(applicationContext, result)
        }
    }

    // ── Foreground status notification ───────────────────────────────────────

    private fun startForegroundStatus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                STATUS_CHANNEL, "FinGuard Protection", NotificationManager.IMPORTANCE_MIN
            ).apply { description = "Ongoing download & install protection." }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val notif: Notification = NotificationCompat.Builder(this, STATUS_CHANNEL)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("FinGuard is protecting you")
            .setContentText("Scanning downloaded APKs and new app installs")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()

        // The "specialUse" FGS type + constant are Android 14 (API 34). On older
        // versions the typed overload isn't needed — use the plain 2-arg form.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(STATUS_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(STATUS_NOTIF_ID, notif)
        }
    }

    override fun onDestroy() {
        observers.forEach { try { it.stopWatching() } catch (_: Exception) {} }
        observers.clear()
        packageReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        packageReceiver = null
        PipelineLogger.info(applicationContext, LAYER, "App/Download guard stopped")
        super.onDestroy()
    }
}
