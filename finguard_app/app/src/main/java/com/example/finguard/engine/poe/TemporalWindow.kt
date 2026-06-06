package com.example.finguard.engine.poe

/**
 * Predefined time window constants for pattern correlation.
 *
 * Each fraud pattern defines its own [FraudPattern.lookbackWindowMs],
 * but these constants provide standard durations that patterns can reference.
 *
 * ## Design Note
 * The POE's periodic worker uses [MAX_LOOKBACK_MS] as its upper bound
 * when querying [CommunicationDao] to build the [PatternContext].
 * This ensures we fetch enough data for the longest-running patterns
 * (romance/task scams: 30 days) without scanning the entire DB history.
 */
object TemporalWindow {

    // ── Short-term (real-time / urgent) ──────────────────────────────────
    /** 10 minutes — for rapid SMS-to-OTP correlation (Fake KYC, Vishing). */
    const val MINUTES_10: Long = 10L * 60 * 1000

    /** 15 minutes — for SIM swap, QR code scams. */
    const val MINUTES_15: Long = 15L * 60 * 1000

    /** 30 minutes — for screen sharing + OTP, deepfake family, ATM stranger. */
    const val MINUTES_30: Long = 30L * 60 * 1000

    // ── Medium-term ──────────────────────────────────────────────────────
    /** 1 hour — for digital arrest, electricity disconnect, fake customer care. */
    const val HOURS_1: Long = 1L * 60 * 60 * 1000

    /** 2 hours — for UPI refund pull, marketplace overpayment, lottery/KBC. */
    const val HOURS_2: Long = 2L * 60 * 60 * 1000

    /** 6 hours — extended correlation for complex call chains. */
    const val HOURS_6: Long = 6L * 60 * 60 * 1000

    // ── Long-term (slow-burn patterns) ───────────────────────────────────
    /** 1 day — for accumulating sender behavior profiles. */
    const val DAYS_1: Long = 24L * 60 * 60 * 1000

    /** 7 days — for task scams, fake loan app harassment. */
    const val DAYS_7: Long = 7L * 24 * 60 * 60 * 1000

    /** 14 days — for customs parcel, crypto Ponzi. */
    const val DAYS_14: Long = 14L * 24 * 60 * 60 * 1000

    /** 30 days — for romance baiting (longest lookback). */
    const val DAYS_30: Long = 30L * 24 * 60 * 60 * 1000

    /**
     * Maximum lookback across all patterns.
     * Used by [CorrelationGraphBuilder] as the upper bound for DB queries.
     */
    const val MAX_LOOKBACK_MS: Long = DAYS_30
}
