package com.example.finguard.engine.uhe

import java.util.concurrent.atomic.AtomicReference

/**
 * In-memory, process-wide holder for the **latest** [VulnerabilityContext].
 *
 * The UHE deliberately keeps no database and no raw text. Other engines
 * (POE / ASE) can read [current] to raise their protection sensitivity when
 * the user appears vulnerable — e.g. treat a borderline scam as HIGH when the
 * user is currently in a HIGH-vulnerability state.
 *
 * Thread-safe and cheap. Because it is in-memory only, it naturally resets on
 * process death, which is the desired privacy behaviour (no persistence of
 * emotional state across sessions).
 */
object UheContextHolder {

    private val ref = AtomicReference<VulnerabilityContext?>(null)

    /** Latest computed context, or null if UHE hasn't run this session. */
    val current: VulnerabilityContext? get() = ref.get()

    /** Convenience: current vulnerability level, defaulting to LOW. */
    val currentLevel: VulnerabilityLevel
        get() = ref.get()?.level ?: VulnerabilityLevel.LOW

    /** True when the user currently appears elevated (MEDIUM or HIGH). */
    val isElevated: Boolean
        get() = currentLevel != VulnerabilityLevel.LOW

    fun update(ctx: VulnerabilityContext) = ref.set(ctx)

    fun clear() = ref.set(null)
}
