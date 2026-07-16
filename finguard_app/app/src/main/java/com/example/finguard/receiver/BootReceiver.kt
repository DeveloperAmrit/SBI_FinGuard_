package com.example.finguard.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.finguard.service.AppGuardService
import com.example.finguard.util.PipelineScheduler

/**
 * Restarts the ASE pipeline after device boot or unlock (direct-boot).
 *
 * Why this is needed:
 *   WorkManager persists pending/running work across reboots using its own
 *   internal JobScheduler/AlarmManager. However, if the pipeline was mid-run
 *   when the device lost power (e.g., DB wrote PENDING items but worker hadn't
 *   started yet), those items sit in `captured_communications` indefinitely.
 *   BootReceiver re-triggers Layer 2 on boot, which picks up any orphaned
 *   PENDING rows and restarts the chain.
 *
 * Registered for two actions:
 *   - ACTION_BOOT_COMPLETED     (normal boot, requires storage decryption)
 *   - ACTION_LOCKED_BOOT_COMPLETED (direct-boot / before user unlock)
 *
 * Note: Room DB is credential-encrypted by default. For direct-boot,
 * only device-encrypted storage is accessible. BootReceiver simply enqueues
 * the WorkManager job here — the worker itself runs after user unlock when
 * credential-encrypted storage (Room) becomes available. WorkManager handles
 * this correctly via its JobScheduler / AlarmManager integration.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.LOCKED_BOOT_COMPLETED" -> {
                Log.i("BootReceiver", "Device boot detected (${intent.action}). Re-triggering ASE pipeline.")
                PipelineScheduler.enqueueLayer2(context)
                // Restart the live APK download / install guard.
                try { AppGuardService.start(context) } catch (_: Exception) { }
            }
        }
    }
}
