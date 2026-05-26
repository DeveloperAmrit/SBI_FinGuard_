package com.example.finguard.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.example.finguard.data.local.AppDatabase
import com.example.finguard.data.local.entity.SenderReputation
import com.example.finguard.data.local.entity.SuspiciousMessage
import com.example.finguard.data.remote.ApiClient
import com.example.finguard.data.remote.VerifyNumberRequest
import com.example.finguard.engine.MessageAnalyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            
            // Build the full message body if multipart
            val senderNumber = messages.firstOrNull()?.originatingAddress ?: return
            val fullMessageBody = messages.joinToString(separator = "") { it.messageBody }
            
            Log.d("SmsReceiver", "Received SMS from $senderNumber")

            val pendingResult = goAsync()

            scope.launch {
                try {
                    processMessage(context, senderNumber, fullMessageBody)
                } catch (e: Exception) {
                    Log.e("SmsReceiver", "Error processing message", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private suspend fun processMessage(context: Context, senderNumber: String, messageBody: String) {
        val database = AppDatabase.getDatabase(context)
        val msgDao = database.messageDao()
        val repDao = database.senderReputationDao()

        // 1. Analyze message locally via Regex/Keywords
        val analysis = MessageAnalyzer.analyzeMessage(messageBody)
        var isSuspiciousFinal = analysis.isSuspicious

        // 2. Check local DB if sender is known to be malicious
        val cachedReputation = repDao.getReputationByNumber(senderNumber)
        if (cachedReputation != null && cachedReputation.isSuspicious) {
            isSuspiciousFinal = true
        }

        // 3. Fallback: Check central server if sender not known locally but message looks suspicious
        if (isSuspiciousFinal && (cachedReputation == null || isCacheExpired(cachedReputation.lastVerifiedTimestamp))) {
            try {
                val response = ApiClient.centralServerApi.verifySender(
                    VerifyNumberRequest(senderNumber, messageBody)
                )

                if (response.isSuccessful) {
                    val respBody = response.body()
                    val serverSaysSuspicious = respBody?.isSuspicious == true
                    isSuspiciousFinal = isSuspiciousFinal || serverSaysSuspicious
                    
                    // Cache the result
                    repDao.insertReputation(
                        SenderReputation(
                            senderNumber = senderNumber,
                            isSuspicious = serverSaysSuspicious,
                            lastVerifiedTimestamp = System.currentTimeMillis()
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e("SmsReceiver", "Error reaching central server", e)
                // We proceed with local analysis result on failure
            }
        }

        // 4. Save to suspicious messages database if final verdict is malicious
        if (isSuspiciousFinal) {
            val suspiciousMessage = SuspiciousMessage(
                senderNumber = senderNumber,
                messageBody = messageBody,
                matchedKeywords = analysis.matchedKeywords.joinToString(","),
                isUrlPresent = analysis.containsUrl,
                timestamp = System.currentTimeMillis()
            )
            msgDao.insertSuspiciousMessage(suspiciousMessage)
            Log.d("SmsReceiver", "Flagged and saved message from $senderNumber as suspicious.")
        }
    }

    private fun isCacheExpired(timestamp: Long): Boolean {
        // e.g., 7 days cache validity
        val sevenDaysMs = 7L * 24 * 60 * 60 * 1000
        return (System.currentTimeMillis() - timestamp) > sevenDaysMs
    }
}

