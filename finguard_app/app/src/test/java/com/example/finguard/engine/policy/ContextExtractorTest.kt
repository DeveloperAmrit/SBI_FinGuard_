package com.example.finguard.engine.policy

import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.UrlEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Unit tests for [ContextExtractor] — Stage 4 of the Deterministic Policy Violation Engine.
 */
class ContextExtractorTest {

    private fun createBaseMessage(
        platform: String? = "TELECOM",
        type: String = "SMS",
        isContact: Boolean = false,
        isFraud: Boolean = false,
        isHistoricallySuspicious: Boolean = false
    ): CommunicationEntity {
        return CommunicationEntity(
            id = UUID.randomUUID().toString(),
            type = type,
            platform = platform,
            senderId = "1234567890",
            senderName = null,
            content = "Sample message",
            contentUplink = null,
            contentDownlink = null,
            timestamp = System.currentTimeMillis(),
            processingStatus = "COMPLETED",
            isSuspicious = false,
            isHistoricallySuspicious = isHistoricallySuspicious,
            isContact = isContact,
            isFraud = isFraud,
            finalClassification = null,
            finalRiskScore = 0,
            centralSuspiciousId = null,
            createdAt = System.currentTimeMillis()
        )
    }

    private fun createUrlEntity(scanStatus: String): UrlEntity {
        return UrlEntity(
            id = UUID.randomUUID().toString(),
            messageId = UUID.randomUUID().toString(),
            url = "https://example.com",
            domain = "example.com",
            scanStatus = scanStatus,
            centralSuspiciousId = null
        )
    }

    @Test
    fun `extract handles no URL correctly`() {
        val message = createBaseMessage()
        val context = ContextExtractor.extract(message, null)

        assertFalse(context.containsUrl)
        assertFalse(context.urlIsTrusted)
        assertEquals("unknown", context.urlScanResult)
    }

    @Test
    fun `extract handles pending URL correctly`() {
        val message = createBaseMessage()
        val url = createUrlEntity("PENDING")
        val context = ContextExtractor.extract(message, url)

        assertTrue(context.containsUrl)
        assertFalse(context.urlIsTrusted)
        assertEquals("pending", context.urlScanResult)
    }

    @Test
    fun `extract handles whitelisted URL correctly`() {
        val message = createBaseMessage()
        val url = createUrlEntity("WHITELISTED")
        val context = ContextExtractor.extract(message, url)

        assertTrue(context.containsUrl)
        assertTrue(context.urlIsTrusted)
        assertEquals("whitelisted", context.urlScanResult)
    }

    @Test
    fun `extract handles scanned safe URL correctly`() {
        val message = createBaseMessage()
        val url = createUrlEntity("SCANNED_SAFE")
        val context = ContextExtractor.extract(message, url)

        assertTrue(context.containsUrl)
        assertTrue(context.urlIsTrusted)
        assertEquals("scanned_safe", context.urlScanResult)
    }

    @Test
    fun `extract handles malicious URL correctly`() {
        val message = createBaseMessage()
        val url = createUrlEntity("MALICIOUS")
        val context = ContextExtractor.extract(message, url)

        assertTrue(context.containsUrl)
        assertFalse(context.urlIsTrusted)
        assertEquals("malicious", context.urlScanResult)
    }

    @Test
    fun `extract reads sender trust signals correctly - isContact`() {
        val message = createBaseMessage(isContact = true, isFraud = false)
        val context = ContextExtractor.extract(message, null)

        assertTrue(context.senderIsContact)
        assertFalse(context.senderIsKnownFraud)
    }

    @Test
    fun `extract reads sender trust signals correctly - isFraud`() {
        val message = createBaseMessage(isContact = false, isFraud = true)
        val context = ContextExtractor.extract(message, null)

        assertFalse(context.senderIsContact)
        assertTrue(context.senderIsKnownFraud)
    }

    @Test
    fun `extract reads sender trust signals correctly - isHistoricallySuspicious`() {
        val message = createBaseMessage(isContact = false, isHistoricallySuspicious = true)
        val context = ContextExtractor.extract(message, null)

        assertFalse(context.senderIsContact)
        assertTrue(context.senderIsKnownFraud) // Known fraud should be true if historically suspicious
    }

    @Test
    fun `extract normalizes platform string`() {
        val message = createBaseMessage(platform = "WHATSAPP")
        val context = ContextExtractor.extract(message, null)

        assertEquals("whatsapp", context.platform)
    }

    @Test
    fun `extract falls back to type if platform is null`() {
        val message = createBaseMessage(platform = null, type = "SMS")
        val context = ContextExtractor.extract(message, null)

        assertEquals("sms", context.platform)
    }
}
