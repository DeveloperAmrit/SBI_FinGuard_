package com.example.finguard.engine.poe

import com.example.finguard.engine.poe.patterns.*

/**
 * Registry of all 20 fraud pattern detectors.
 *
 * Patterns are grouped into three tiers by their urgency / lookback window:
 *
 * ## Tier 1: Urgent (reactive — run after every ASE completion)
 * Short lookback (<1 hour). Detect active, in-progress scams where
 * the user may be seconds away from losing money.
 *
 * ## Tier 2: Medium (reactive + periodic)
 * Medium lookback (1-6 hours). Detect scams that build over an afternoon.
 *
 * ## Tier 3: Slow-burn (periodic only — every 6 hours)
 * Long lookback (7-30 days). Detect scams that unfold over weeks.
 *
 * ## Design
 * The registry is a simple list. [PatternMatcher] iterates over it
 * and calls [FraudPattern.evaluate] on each. No dependency injection
 * needed — all patterns are stateless singletons.
 */
object PatternRegistry {

    /**
     * Tier 1: Urgent patterns — evaluated reactively after every ASE L6 completion.
     * These detect active, in-progress attacks.
     */
    val urgentPatterns: List<FraudPattern> = listOf(
        FakeKycPattern,
        ScreenSharingPattern,
        VishingPattern,
        SimSwapPattern,
        QrCodeScamPattern,
        PublicWifiBankingPattern
    )

    /**
     * Tier 2: Medium patterns — evaluated both reactively and periodically.
     * These detect scams building over hours.
     */
    val mediumPatterns: List<FraudPattern> = listOf(
        DigitalArrestPattern,
        ElectricityDisconnectPattern,
        DeepfakeFamilyPattern,
        FakeCustomerCarePattern,
        UpiRefundPullPattern,
        FakeRewardPointsPattern,
        MarketplaceOverpaymentPattern,
        LotteryKbcPattern,
        AtmStrangerPattern
    )

    /**
     * Tier 3: Slow-burn patterns — evaluated only during periodic scans.
     * These detect multi-day/multi-week campaigns.
     */
    val slowBurnPatterns: List<FraudPattern> = listOf(
        CustomsParcelPattern,
        TaskScamPattern,
        CryptoPonziPattern,
        FakeLoanAppPattern,
        RomanceBaitingPattern
    )

    /** All patterns combined — used when running a full periodic scan. */
    val allPatterns: List<FraudPattern> = urgentPatterns + mediumPatterns + slowBurnPatterns

    /** Reactive patterns = urgent + medium (skip slow-burn for speed). */
    val reactivePatterns: List<FraudPattern> = urgentPatterns + mediumPatterns

    /**
     * Get a specific pattern by type.
     */
    fun getPattern(type: PatternType): FraudPattern? =
        allPatterns.find { it.patternType == type }
}
