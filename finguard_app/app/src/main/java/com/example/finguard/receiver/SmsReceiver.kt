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

class SmsReceiver : BroadcastReceiver() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            
            val senderNumber = messages.firstOrNull()?.originatingAddress ?: return
            val fullMessageBody = messages.joinToString(separator = "") { it.messageBody }
            
            Log.d("SmsReceiver", "Received SMS from $senderNumber")

            val pendingResult = goAsync()

            scope.launch {
                try {
                    val db = AppDatabase.getDatabase(context)
                    val repository = DataCaptureRepository(db.communicationDao())
                    
                    // Unified Capturing
                    repository.captureMessage(
                        type = "SMS",
                        platform = "TELECOM",
                        senderId = senderNumber,
                        senderName = null, // Will identify from contacts in Step 3
                        content = fullMessageBody
                    )
                    
                    Log.d("SmsReceiver", "Message captured and saved as PENDING")
                } catch (e: Exception) {
                    Log.e("SmsReceiver", "Error saving captured message", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
