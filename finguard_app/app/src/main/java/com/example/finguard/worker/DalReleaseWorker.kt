package com.example.finguard.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.finguard.engine.dal.DalController
import com.example.finguard.engine.dal.DalState
import com.example.finguard.util.PipelineLogger
import java.util.concurrent.TimeUnit

/**
 * Auto-releases a DAL lock after its duration (e.g. the 24h stealth
 * "network-down" lock from a digital-arrest signal or the emergency gesture).
 *
 * Scheduled by [DalController] when a timed lock is engaged; cancelled if the
 * user releases early. [DalState] also expires lazily on read, so this worker is
 * a belt-and-suspenders cleanup that also clears the server-side freeze.
 */
class DalReleaseWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val LAYER = "DAL"
        private const val UNIQUE_WORK = "dal_auto_release"

        /** Schedule auto-release in [durationHours]. Hours <= 0 = no timer (manual). */
        fun schedule(context: Context, durationHours: Int) {
            if (durationHours <= 0) {
                cancel(context)
                return
            }
            val request = OneTimeWorkRequestBuilder<DalReleaseWorker>()
                .setInitialDelay(durationHours.toLong(), TimeUnit.HOURS)
                .addTag("dal_release")
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
        }
    }

    override suspend fun doWork(): Result {
        // Only release if a lock is (still) active — the user may have already
        // turned it off, or re-engaged with a fresh timer.
        if (DalState.isActive(applicationContext)) {
            PipelineLogger.info(applicationContext, LAYER, "⏰ DAL auto-release timer fired")
            DalController.releaseLock(applicationContext, source = "USER")
        }
        return Result.success()
    }
}
