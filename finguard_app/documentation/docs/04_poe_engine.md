# 04 — POE: The Pattern Observation Engine

Where ASE classifies **one message at a time**, POE **correlates many messages,
senders, platforms and time windows** into named, complex fraud *campaigns* — the
scams that unfold across channels and days (Digital Arrest, romance baiting, task
scams, etc.). POE is deterministic/heuristic on-device, with an optional cloud
"second opinion" for borderline matches.

Design notes and mermaid diagrams live in `poe_plan/` (still accurate).

## Execution modes

`worker/PoeWorker` (`CoroutineWorker`) runs in two modes:

| Mode | Trigger | Patterns run | Typical runtime |
|------|---------|--------------|-----------------|
| **Reactive** | Enqueued by `PolicyEngineWorker` after every ASE L6 completion (`PoeWorker.enqueueReactive`, unique work `poe_reactive_scan`, `REPLACE`) | Tier 1 + Tier 2 (urgent + medium) | <200 ms |
| **Periodic** | `PeriodicWorkRequest` every 6h (`schedulePeriodicScan`, unique work `poe_periodic_scan`, `KEEP`, `requiresBatteryNotLow`) | **All 20** patterns incl. slow-burn | <500 ms |

> ⚠️ **Currently the periodic scan is NOT wired up.** `PoeWorker.schedulePeriodicScan()`
> is defined but never called anywhere (there is no custom `Application` class, and
> no activity calls it). So today POE only runs in **reactive** mode after ASE
> completions. To enable the 6-hour full scan, call `schedulePeriodicScan(context)`
> once at startup (add an `Application` subclass registered in the manifest, or call
> it from `MainActivity.onCreate`).

## Pipeline (inside `PoeOrchestrator`)

```
DeviceStateProvider.capture()          → DeviceState (wifi, active call, network, GPS)
        ↓
CorrelationGraphBuilder.build()        → PatternContext (DB snapshot)
        ↓  (skip if 0 flagged messages)
PatternMatcher.matchPatterns()         → runs the FraudPatterns, dedups, persists
        ↓
PoeScorer.adjustConfidence()           → boosts/reduces confidence
        ↓
housekeeping: prune dismissed patterns (>30d) & inactive sender profiles (>60d)
        ↓
if new patterns:  PoeNotificationManager.notifyNewPatterns()
                  CloudEscalationManager.processEscalationQueue()
```

### PatternContext (what a pattern sees)

Built from Room by `CorrelationGraphBuilder`; a **read-only snapshot**:
`senderProfiles`, `suspiciousMessages`, `fraudMessages`, `historicallySuspicious`,
`recentMessages`, `deviceState`, `evaluationTimeMs`, plus helpers
(`messagesFromSender`, `messagesOfType`, `flaggedMessagesSince`).

### Sender profiles

`sender_profiles` is a denormalized behavioural graph node per sender (see
[06](06_data_model.md)): platforms used, first/last seen, total/suspicious/fraud
counts, `dominantEntityClaim`, `dominantIntents`, and **`escalationVelocity`**
(suspicious messages per hour — high velocity = aggressive scammer). Kept up to
date by `CorrelationGraphBuilder` so patterns get O(1) sender lookups.

## The `FraudPattern` contract

Every pattern is a stateless `object` implementing:

```kotlin
interface FraudPattern {
    val patternType: PatternType
    val lookbackWindowMs: Long          // how far back to correlate
    val requiredSources: Set<String>    // e.g. setOf("CALL", "SMS")
    fun evaluate(context: PatternContext): PatternMatch?   // null = no match
}
```

Design rules (enforce these when adding patterns):
1. **Deterministic** — no ML/randomness, same input → same output.
2. **Side-effect-free** — read `PatternContext`, never write DB.
3. **Fast** — target <50 ms per pattern.
4. **Self-contained** — check own preconditions.

A match returns a `PatternMatch { patternType, confidence 0..1, involvedMessageIds,
involvedSenderIds, involvedPlatforms, timeWindowStart/EndMs, evidenceSummary }`.

`PatternMatcher` converts matches to `PatternEntity`, **deduplicates** (same type +
same message-id set), updates confidence if it increased, else inserts new.

## The 20 patterns and their tiers

Registered in `engine/poe/PatternRegistry`, grouped by urgency/lookback. Each maps
to a `PatternType` enum value (with a built-in severity) and a file in
`engine/poe/patterns/`.

**Tier 1 — Urgent (reactive; short lookback, active attacks):**
FakeKyc, ScreenSharing, Vishing, SimSwap, QrCodeScam, PublicWifiBanking.

**Tier 2 — Medium (reactive + periodic; hours):**
DigitalArrest, ElectricityDisconnect, DeepfakeFamily, FakeCustomerCare,
UpiRefundPull, FakeRewardPoints, MarketplaceOverpayment, LotteryKbc, AtmStranger.

**Tier 3 — Slow-burn (periodic only; days–weeks):**
CustomsParcel, TaskScam, CryptoPonzi, FakeLoanApp, RomanceBaiting.

`reactivePatterns = urgent + medium`; `allPatterns = urgent + medium + slowBurn`.

| PatternType | Severity | File |
|-------------|----------|------|
| DIGITAL_ARREST | CRITICAL | `DigitalArrestPattern.kt` |
| SCREEN_SHARING | CRITICAL | `ScreenSharingPattern.kt` |
| DEEPFAKE_FAMILY | CRITICAL | `DeepfakeFamilyPattern.kt` |
| SIM_SWAP | CRITICAL | `SimSwapPattern.kt` |
| FAKE_KYC | HIGH | `FakeKycPattern.kt` |
| ELECTRICITY_DISCONNECT | HIGH | `ElectricityDisconnectPattern.kt` |
| CUSTOMS_PARCEL | HIGH | `CustomsParcelPattern.kt` |
| QR_CODE_SCAM | HIGH | `QrCodeScamPattern.kt` |
| FAKE_CUSTOMER_CARE | HIGH | `FakeCustomerCarePattern.kt` |
| TASK_SCAM | HIGH | `TaskScamPattern.kt` |
| CRYPTO_PONZI | HIGH | `CryptoPonziPattern.kt` |
| VISHING | HIGH | `VishingPattern.kt` |
| FAKE_LOAN_APP | HIGH | `FakeLoanAppPattern.kt` |
| ROMANCE_BAITING | HIGH | `RomanceBaitingPattern.kt` |
| UPI_REFUND_PULL | MEDIUM | `UpiRefundPullPattern.kt` |
| PUBLIC_WIFI_BANKING | MEDIUM | `PublicWifiBankingPattern.kt` |
| FAKE_REWARD_POINTS | MEDIUM | `FakeRewardPointsPattern.kt` |
| MARKETPLACE_OVERPAYMENT | MEDIUM | `MarketplaceOverpaymentPattern.kt` |
| LOTTERY_KBC | MEDIUM | `LotteryKbcPattern.kt` |
| ATM_STRANGER | MEDIUM | `AtmStrangerPattern.kt` |

Example (`DigitalArrestPattern`): looks back 1h over flagged non-contact `CALL`s,
scans transcript for authority keywords (cbi/ed/police/…) + pressure keywords
("safe account", "do not disconnect", "digital arrest") + money-transfer intent,
and emits a match with confidence based on how many signal groups fired.

## Pattern lifecycle

`PatternEntity.status`: `ACTIVE → ESCALATED → CONFIRMED | DISMISSED`.

- **ACTIVE** on first detection.
- **ESCALATED** when sent to cloud for a second opinion (confidence 0.60–0.95).
- High on-device confidence (≥0.95) or a positive cloud verdict → **CONFIRMED**.
- User dismisses → **DISMISSED** (pruned after 30 days).
- `reportedToCentral` gates community reporting once CONFIRMED.

## Cloud escalation (the only cloud-AI path)

`engine/poe/cloud/CloudEscalationManager` + `GeminiCloudClient`:

- Only **borderline** patterns (on-device confidence 0.60–0.95, not yet escalated)
  are sent, ≤10 per run.
- **Privacy:** `EvidenceBundler.buildCloudPrompt` sends only anonymised metadata —
  pattern type, signal *labels*, temporal gaps, intent labels, platform types.
  **No raw text, phone numbers, or emails leave the device.**
- Endpoint: `POST …/v1beta/models/gemini-2.0-flash-lite:generateContent?key=…`
  (`GEMINI_API_KEY`). Returns a JSON verdict `{verdict: FRAUD|SAFE|UNCERTAIN,
  reasoning}` stored in `PatternEntity.cloudAnalysisResult`.

## Notifications

`engine/poe/notification/PoeNotificationManager` maps severity to UX:
CRITICAL → full-screen alarm; HIGH → priority + sound; MEDIUM → standard.

## Extending the POE

1. Add a value to `PatternType` (with severity) in `engine/poe/PoeModels.kt`.
2. Create a `FraudPattern` object in `engine/poe/patterns/` (follow the 4 rules).
3. Register it in the correct tier list in `PatternRegistry`.
4. (Optional) add temporal constants to `TemporalWindow`.
5. Add a unit-testable evaluate(); patterns are pure functions — easy to test.
