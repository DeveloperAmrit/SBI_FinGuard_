package com.example.finguard.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.finguard.util.PipelineLogger
import java.io.File

/**
 * Handles the "Delete APK" action from a [com.example.finguard.util.ThreatNotifier]
 * warning about a risky downloaded .apk. Deletes the file and dismisses the notice.
 */
class ApkActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DELETE_APK = "com.example.finguard.action.DELETE_APK"
        const val EXTRA_PATH = "extra_path"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DELETE_APK) return
        val path = intent.getStringExtra(EXTRA_PATH) ?: return
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, path.hashCode())

        val deleted = try { File(path).let { it.exists() && it.delete() } } catch (_: Exception) { false }
        PipelineLogger.info(context, "APK_GUARD",
            if (deleted) "🗑 Deleted risky APK" else "Could not delete APK", "path=$path")

        NotificationManagerCompat.from(context).cancel(notifId)
    }
}
