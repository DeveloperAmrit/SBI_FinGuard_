package com.example.finguard.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.repository.DataCaptureRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Layer 1 — SMS capture.
 *
 * Listens for incoming SMS via android.provider.Telephony.SMS_RECEIVED.
 * Persists the message and triggers Layer 2 via DataCaptureRepository.captureAndTrigger().
 *
 * Concurrency notes:
 *   - goAsync() prevents the BroadcastReceiver from being killed before the DB write completes.
 *   - CoroutineScope uses SupervisorJob so an exception in one message doesn't cancel others.
 *   - captureAndTrigger() uses PipelineScheduler.enqueueLayer2 with KEEP policy,
 *     so even if two SMS arrive simultaneously, only one Layer 2 worker runs.
 */
class SmsReceiver : BroadcastReceiver() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        val senderNumber = messages.firstOrNull()?.originatingAddress ?: return
        val fullBody = messages.joinToString(separator = "") { it.messageBody }

        Log.d("SmsReceiver", "Received SMS from $senderNumber")

        val pendingResult = goAsync()

        scope.launch {
            try {
                val db = AppDatabase.getDatabase(context)
                val repository = DataCaptureRepository(db.communicationDao(), context)
                repository.captureAndTrigger(
                    type       = "SMS",
                    platform   = "TELECOM",
                    senderId   = senderNumber,
                    senderName = null,
                    content    = fullBody
                )
                Log.d("SmsReceiver", "SMS captured and pipeline triggered.")
            } catch (e: Exception) {
                Log.e("SmsReceiver", "Error capturing SMS", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
