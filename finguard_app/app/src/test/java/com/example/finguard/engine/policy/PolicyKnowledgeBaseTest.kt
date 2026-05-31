package com.example.finguard.engine.policy

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for [PolicyKnowledgeBase] — Stage 5 knowledge base.
 */
class PolicyKnowledgeBaseTest {

    // ── Coverage: every entity category has rules ───────────────────────

    @Test
    fun `every non-UNKNOWN entity category has forbidden intents`() {
        EntityCategory.entries
            .filter { it != EntityCategory.UNKNOWN }
            .forEach { category ->
                val forbidden = PolicyKnowledgeBase.forbiddenIntents[category]
                assertNotNull("Missing rules for $category", forbidden)
                assertTrue("Empty rules for $category", forbidden!!.isNotEmpty())
            }
    }

    // ── BANK rules ──────────────────────────────────────────────────────

    @Test
    fun `BANK forbids SHARE_OTP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.BANK, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `BANK forbids SHARE_CVV`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.BANK, ScamIntent.SHARE_CVV))
    }

    @Test
    fun `BANK forbids SHARE_UPI_PIN`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.BANK, ScamIntent.SHARE_UPI_PIN))
    }

    @Test
    fun `BANK forbids INSTALL_REMOTE_APP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.BANK, ScamIntent.INSTALL_REMOTE_APP))
    }

    @Test
    fun `BANK forbids INSTALL_APK`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.BANK, ScamIntent.INSTALL_APK))
    }

    @Test
    fun `BANK allows KYC_UPDATE (not forbidden)`() {
        // KYC reminders are legitimate bank communications
        assertFalse(PolicyKnowledgeBase.isForbidden(EntityCategory.BANK, ScamIntent.KYC_UPDATE))
    }

    @Test
    fun `BANK allows CLICK_LINK (not forbidden)`() {
        // Banks do send legitimate links (e.g. net banking, statement downloads)
        assertFalse(PolicyKnowledgeBase.isForbidden(EntityCategory.BANK, ScamIntent.CLICK_LINK))
    }

    // ── POLICE rules ────────────────────────────────────────────────────

    @Test
    fun `POLICE forbids SEND_MONEY`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.POLICE, ScamIntent.SEND_MONEY))
    }

    @Test
    fun `POLICE forbids INSTALL_REMOTE_APP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.POLICE, ScamIntent.INSTALL_REMOTE_APP))
    }

    @Test
    fun `POLICE forbids CRYPTO_PAYMENT`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.POLICE, ScamIntent.CRYPTO_PAYMENT))
    }

    @Test
    fun `POLICE forbids GIFT_CARD`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.POLICE, ScamIntent.GIFT_CARD))
    }

    // ── CBI rules ───────────────────────────────────────────────────────

    @Test
    fun `CBI forbids SEND_MONEY`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.CBI, ScamIntent.SEND_MONEY))
    }

    @Test
    fun `CBI forbids CRYPTO_PAYMENT`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.CBI, ScamIntent.CRYPTO_PAYMENT))
    }

    // ── RBI rules ───────────────────────────────────────────────────────

    @Test
    fun `RBI forbids SHARE_OTP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.RBI, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `RBI forbids SEND_MONEY`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.RBI, ScamIntent.SEND_MONEY))
    }

    // ── GOVERNMENT rules ────────────────────────────────────────────────

    @Test
    fun `GOVERNMENT forbids SHARE_OTP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.GOVERNMENT, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `GOVERNMENT forbids SEND_MONEY`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.GOVERNMENT, ScamIntent.SEND_MONEY))
    }

    @Test
    fun `GOVERNMENT forbids INSTALL_REMOTE_APP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.GOVERNMENT, ScamIntent.INSTALL_REMOTE_APP))
    }

    // ── LEGAL rules ─────────────────────────────────────────────────────

    @Test
    fun `LEGAL forbids SEND_MONEY`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.LEGAL, ScamIntent.SEND_MONEY))
    }

    @Test
    fun `LEGAL forbids GIFT_CARD`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.LEGAL, ScamIntent.GIFT_CARD))
    }

    // ── DELIVERY rules ──────────────────────────────────────────────────

    @Test
    fun `DELIVERY forbids SHARE_OTP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.DELIVERY, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `DELIVERY forbids CRYPTO_PAYMENT`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.DELIVERY, ScamIntent.CRYPTO_PAYMENT))
    }

    // ── TELECOM rules ───────────────────────────────────────────────────

    @Test
    fun `TELECOM forbids SHARE_OTP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.TELECOM, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `TELECOM forbids SEND_MONEY`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.TELECOM, ScamIntent.SEND_MONEY))
    }

    // ── UPI_PAYMENT rules ───────────────────────────────────────────────

    @Test
    fun `UPI_PAYMENT forbids SHARE_UPI_PIN`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.UPI_PAYMENT, ScamIntent.SHARE_UPI_PIN))
    }

    @Test
    fun `UPI_PAYMENT forbids INSTALL_REMOTE_APP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.UPI_PAYMENT, ScamIntent.INSTALL_REMOTE_APP))
    }

    // ── ECOMMERCE rules ─────────────────────────────────────────────────

    @Test
    fun `ECOMMERCE forbids SHARE_CVV`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.ECOMMERCE, ScamIntent.SHARE_CVV))
    }

    @Test
    fun `ECOMMERCE forbids INSTALL_REMOTE_APP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.ECOMMERCE, ScamIntent.INSTALL_REMOTE_APP))
    }

    // ── INSURANCE rules ─────────────────────────────────────────────────

    @Test
    fun `INSURANCE forbids SHARE_OTP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.INSURANCE, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `INSURANCE forbids CRYPTO_PAYMENT`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.INSURANCE, ScamIntent.CRYPTO_PAYMENT))
    }

    // ── TECH_SUPPORT rules ──────────────────────────────────────────────

    @Test
    fun `TECH_SUPPORT forbids INSTALL_REMOTE_APP`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.TECH_SUPPORT, ScamIntent.INSTALL_REMOTE_APP))
    }

    @Test
    fun `TECH_SUPPORT forbids CRYPTO_PAYMENT`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.TECH_SUPPORT, ScamIntent.CRYPTO_PAYMENT))
    }

    @Test
    fun `TECH_SUPPORT forbids GIFT_CARD`() {
        assertTrue(PolicyKnowledgeBase.isForbidden(EntityCategory.TECH_SUPPORT, ScamIntent.GIFT_CARD))
    }

    // ── UNKNOWN entity has no rules ─────────────────────────────────────

    @Test
    fun `UNKNOWN entity has no forbidden intents`() {
        assertFalse(PolicyKnowledgeBase.isForbidden(EntityCategory.UNKNOWN, ScamIntent.SHARE_OTP))
        assertFalse(PolicyKnowledgeBase.isForbidden(EntityCategory.UNKNOWN, ScamIntent.SEND_MONEY))
    }
}
