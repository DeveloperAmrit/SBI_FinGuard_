package com.example.finguard.engine.policy

import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.UrlEntity

/**
 * Stage 4 — Context Extraction (Deterministic Policy Violation Engine)
 *
 * Extracts structural and environmental context signals about the message,
 * such as URL presence, sender trust status, and the platform the message
 * was received on.
 *
 * These signals are gathered from the database entities populated during
 * earlier stages of the pipeline (e.g., UrlScannerWorker, IdentityWorker)
 * and are used by the final rules engine (Stage 5) to make deterministic
 * fraud decisions.
 */
object ContextExtractor {

    /**
     * Extracts context signals from the provided entities.
     *
     * @param message The root communication entity
     * @param urlEntity An optional URL entity if the message contains a URL
     * @return The extracted context signals
     */
    fun extract(
        message: CommunicationEntity,
        urlEntity: UrlEntity?
    ): ExtractedContext {
        // If a URL entity exists, we have a URL.
        val containsUrl = urlEntity != null
        
        // Determine URL scan result. Default to 'unknown' if no URL.
        // We normalize the scan status to lowercase to match the requested JSON format.
        val scanResult = urlEntity?.scanStatus?.lowercase() ?: "unknown"
        
        // A URL is considered trusted if it was explicitly whitelisted or scanned safe.
        // If the URL is malicious, pending, or unknown, it is not trusted.
        val urlIsTrusted = scanResult == "whitelisted" || scanResult == "scanned_safe"

        // Platform is mapped to lowercase (e.g., 'SMS', 'WHATSAPP' -> 'sms', 'whatsapp')
        // Default to the message type ('sms', 'call') if platform is null.
        val platformStr = (message.platform ?: message.type).lowercase()

        return ExtractedContext(
            containsUrl = containsUrl,
            urlIsTrusted = urlIsTrusted,
            urlScanResult = scanResult,
            senderIsContact = message.isContact,
            senderIsKnownFraud = message.isFraud,
            senderIsHistoricallySuspicious = message.isHistoricallySuspicious,
            platform = platformStr
        )
    }
}
