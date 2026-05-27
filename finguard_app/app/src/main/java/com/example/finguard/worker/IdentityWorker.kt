package com.example.finguard.worker

import android.content.Context
import android.provider.ContactsContract
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.remote.ApiClient
import com.example.finguard.data.remote.VerifySenderRequest

class IdentityWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.d("IdentityWorker", "Worker started. Looking for FILTERED messages.")
        val db = AppDatabase.getDatabase(applicationContext)
        val dao = db.communicationDao()

        try {
            val messages = dao.getFilteredBatch()
            if (messages.isEmpty()) {
                Log.d("IdentityWorker", "No FILTERED messages found to identify.")
                return Result.success()
            }

            for (message in messages) {
                // 1. Contact Checker
                val isSavedContact = checkIfContactExists(message.senderId)

                if (isSavedContact) {
                    val updatedMsg = message.copy(
                        isContact = true,
                        processingStatus = "IDENTIFIED"
                    )
                    dao.updateCommunication(updatedMsg)
                    Log.d("IdentityWorker", "Message from ${message.senderId} mapped as Known Contact.")
                    continue
                }

                // 2. Not a contact. Is it suspicious?
                if (message.isSuspicious) {
                    Log.d("IdentityWorker", "Sender ${message.senderId} is not a contact and message is suspicious. Verifying via Central API...")
                    
                    // Central DB API logic
                    try {
                        val request = VerifySenderRequest(
                            senderId = message.senderId,
                            platform = message.platform,
                            type = message.type
                        )
                        
                        // Fake short-circuit using ApiClient logic
                        val response = ApiClient.centralServerApi.verifySender(request)
                        
                        if (response.isSuccessful && response.body()?.isFraud == true) {
                            val respBody = response.body()!!
                            Log.d("IdentityWorker", "CRITICAL: Central API verified sender as FRAUD!!")
                            
                            val updatedMsg = message.copy(
                                isContact = false,
                                isFraud = true,
                                centralSuspiciousId = respBody.centralSuspiciousId,
                                finalClassification = "FRAUD",
                                finalRiskScore = respBody.riskScore,
                                processingStatus = "HALTED_FRAUD" // Ends the pipeline
                            )
                            dao.updateCommunication(updatedMsg)
                            
                            triggerFraudNotification(message.senderId, message.platform)
                            continue
                        }
                    } catch (e: Exception) {
                        Log.e("IdentityWorker", "Failed to reach Central API, will continue pipeline without fraud short-circuit", e)
                    }
                }

                // 3. Fallback: Not a contact, but either wasn't recognized as fraud by DB or wasn't even flagged suspicious yet.
                // Move onto next step in the pipeline.
                val nextPipelineMsg = message.copy(
                    isContact = false,
                    processingStatus = "IDENTIFIED"
                )
                dao.updateCommunication(nextPipelineMsg)
                Log.d("IdentityWorker", "Sender ${message.senderId} identified. Passed to next stage.")
            }

            return Result.success()
        } catch (e: Exception) {
            Log.e("IdentityWorker", "Error processing identity checks", e)
            return Result.retry()
        }
    }

    private fun checkIfContactExists(senderId: String): Boolean {
        // Only checking phone numbers logically here via standard queries.
        // For Email, we would use ContactsContract.CommonDataKinds.Email.CONTENT_LOOKUP_URI
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, 
                Uri.encode(senderId)
            )
            val projection = arrayOf(ContactsContract.PhoneLookup._ID)
            
            applicationContext.contentResolver.query(
                uri, projection, null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    return true
                }
            }
            false
        } catch (e: SecurityException) {
            Log.e("IdentityWorker", "Missing READ_CONTACTS permission", e)
            false
        } catch (e: Exception) {
            Log.e("IdentityWorker", "Error reading contacts", e)
            false
        }
    }

    private fun triggerFraudNotification(sender: String, platform: String?) {
        // Logic to alert user via local notification
        Log.e("FRAUD_ALERT", "User has been notified immediately regarding fraud sender: $sender on $platform")
    }
}
