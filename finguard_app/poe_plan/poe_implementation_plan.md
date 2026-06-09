# POE (Pattern Observation Engine) — Complete Implementation Plan

## What Already Exists

The POE foundation is **solidly built**. After reviewing every file:

| Component | Status | File |
|-----------|--------|------|
| Data models (`PatternType`, `PatternContext`, `FraudPattern` interface) | ✅ Complete | [PoeModels.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/PoeModels.kt) |
| Orchestrator (reactive + periodic pipeline) | ✅ Complete | [PoeOrchestrator.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/PoeOrchestrator.kt) |
| Correlation graph builder | ✅ Complete | [CorrelationGraphBuilder.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/CorrelationGraphBuilder.kt) |
| Pattern matcher + deduplication | ✅ Complete | [PatternMatcher.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/PatternMatcher.kt) |
| Confidence scorer | ✅ Complete | [PoeScorer.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/PoeScorer.kt) |
| Evidence bundler (human + cloud prompts) | ✅ Complete | [EvidenceBundler.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/EvidenceBundler.kt) |
| Temporal window constants | ✅ Complete | [TemporalWindow.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/TemporalWindow.kt) |
| Pattern registry (20 slots) | ✅ Complete | [PatternRegistry.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/PatternRegistry.kt) |
| DB entities + DAO | ✅ Complete | [PatternEntity.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/data/local/entities/PatternEntity.kt), [SenderProfileEntity.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/data/local/entities/SenderProfileEntity.kt), [PatternDao.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/data/local/dao/PatternDao.kt) |
| Pattern #1: Digital Arrest | ✅ Complete | [DigitalArrestPattern.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/patterns/DigitalArrestPattern.kt) |
| Pattern #2: Fake KYC | ✅ Complete | [FakeKycPattern.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/patterns/FakeKycPattern.kt) (also contains #3, #4) |
| Pattern #5: Customs Parcel | ✅ Complete | [CustomsParcelPattern.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/engine/poe/patterns/CustomsParcelPattern.kt) (also contains #6, #7) |
| Patterns #8-#20 | ❌ **Missing** | Referenced by `PatternRegistry` but implementations don't exist |
| POE Worker (WorkManager integration) | ❌ **Missing** | No `PoeWorker.kt` exists |
| Cloud escalation (Gemini Flash-Lite) | ❌ **Missing** | `EvidenceBundler` builds prompts, but no cloud caller exists |
| Notification system (pattern alerts) | ❌ **Missing** | No notification trigger for detected patterns |
| Dashboard UI integration | ❌ **Missing** | No POE results screen |

---

## Architecture Decision: On-Device vs Cloud

> [!IMPORTANT]
> **Core constraint**: Must run on ALL Android devices (minSdk 24), not just Gemini Nano-capable ones.

### What runs 100% on-device (all devices)

| Component | Rationale |
|-----------|-----------|
| **All 20 pattern matchers** | Pure keyword matching + temporal correlation. No ML. Same input → same output. <50ms per pattern. |
| **CorrelationGraphBuilder** | Room DB queries + in-memory aggregation. No network needed. |
| **PoeScorer** | Arithmetic confidence adjustments. Stateless. |
| **PatternMatcher** | Iterates patterns + deduplicates. Stateless. |
| **EvidenceBundler** (human summaries) | String formatting only. |
| **Sender profiles** | Built from local DB data. |

### What goes to cloud (optional, when internet available)

| Component | When | What | Why |
|-----------|------|------|-----|
| **Cloud escalation** | On-device confidence < 0.6 | Anonymized evidence prompt → Gemini Flash-Lite API | Resolves borderline cases where on-device heuristics are uncertain |
| **Central server reporting** | After CONFIRMED status | Pattern type + anonymized senders + verdict | Feeds back to other users' fraud databases |

> [!NOTE]
> Cloud escalation is **optional** and **privacy-preserving**. The `EvidenceBundler.buildCloudPrompt()` already strips all PII: no raw text, no phone numbers, no emails. Only pattern type, anonymized signal labels, temporal gaps, and intent labels are sent.

### On-device / Cloud split by pattern

All 20 patterns run their **primary detection entirely on-device**. Cloud is only used for **confidence refinement** of borderline matches:

```
Pattern Detected On-Device (confidence ≥ 0.6) → Alert immediately, no cloud
Pattern Detected On-Device (confidence < 0.6) → Queue for cloud escalation
No internet → Log locally, retry when connected
```

---

## Proposed Changes

### Phase 1: Remaining Pattern Implementations (13 patterns)

These follow the exact same architecture as the 7 already-implemented patterns. Each is a stateless `object` implementing `FraudPattern`, using keyword matching + temporal correlation against `PatternContext`.

---

#### [NEW] `FakeCustomerCarePattern.kt` — Pattern #8
`engine/poe/patterns/FakeCustomerCarePattern.kt`
- Detects: CALL from non-official number + user speaks card number/CVV/grid patterns
- Lookback: 1 hour
- Signals: `contentUplink` for card number regex, `contentDownlink` for "verify your card" keywords

#### [NEW] `UpiRefundPullPattern.kt` — Pattern #9
`engine/poe/patterns/UpiRefundPullPattern.kt`
- Detects: SMS with "collect request" + recent social media complaint about refund
- Lookback: 2 hours
- Signals: Cross-correlate SMS "collect request" strings with SOCIAL_MEDIA refund mentions

#### [NEW] `SimSwapPattern.kt` — Pattern #10
`engine/poe/patterns/SimSwapPattern.kt`
- Detects: CALL from unknown + SMS draft to telecom shortcode (121/1900) with porting strings
- Lookback: 15 minutes (urgent!)
- Signals: Temporal overlap of active call + SMS to telecom shortcodes

#### [NEW] `PublicWifiBankingPattern.kt` — Pattern #11
`engine/poe/patterns/PublicWifiBankingPattern.kt`
- Detects: `DeviceState.isOnPublicWifi == true` + banking SMS (OTP/transaction)
- Lookback: 15 minutes
- Signals: `DeviceState.networkType` + banking keywords in recent SMS

#### [NEW] `TaskScamPattern.kt` — Pattern #12
`engine/poe/patterns/TaskScamPattern.kt`
- Detects: SOCIAL_MEDIA messages with "task"/"ROI"/"VIP upgrade" over 7+ days + outbound transaction SMS
- Lookback: 7 days (slow-burn)
- Signals: Escalating financial language + increasing transaction amounts

#### [NEW] `FakeRewardPointsPattern.kt` — Pattern #13
`engine/poe/patterns/FakeRewardPointsPattern.kt`
- Detects: SMS/EMAIL with "reward points" + "expire" + non-SBI URL
- Lookback: 2 hours
- Signals: URL domain checking + urgency markers

#### [NEW] `CryptoPonziPattern.kt` — Pattern #14
`engine/poe/patterns/CryptoPonziPattern.kt`
- Detects: SOCIAL_MEDIA messages with crypto jargon from new contacts over 14+ days
- Lookback: 14 days (slow-burn)
- Signals: "guaranteed return", "liquidity pool", investment pressure from unverified contacts

#### [NEW] `MarketplaceOverpaymentPattern.kt` — Pattern #15
`engine/poe/patterns/MarketplaceOverpaymentPattern.kt`
- Detects: SOCIAL_MEDIA with "sent by mistake"/"refund the difference" + **absence** of credit SMS
- Lookback: 2 hours
- Signals: Negative signal — checks that no bank credit SMS exists matching the claim

#### [NEW] `LotteryKbcPattern.kt` — Pattern #16
`engine/poe/patterns/LotteryKbcPattern.kt`
- Detects: SMS/SOCIAL_MEDIA with "KBC"/"lottery winner" + "pay tax"/"processing fee"
- Lookback: 2 hours
- Signals: Advance-fee fraud keywords + non-contact sender

#### [NEW] `VishingPattern.kt` — Pattern #17
`engine/poe/patterns/VishingPattern.kt`
- Detects: CALL with "share OTP"/"SBI calling"/"verify details" + OTP SMS arriving during call
- Lookback: 10 minutes (urgent!)
- Signals: `contentDownlink` keyword match + temporal OTP correlation

#### [NEW] `FakeLoanAppPattern.kt` — Pattern #18
`engine/poe/patterns/FakeLoanAppPattern.kt`
- Detects: SMS/SOCIAL_MEDIA with harassment + "morph"/"defame"/"send to contacts" from loan entities
- Lookback: 7 days (slow-burn)
- Signals: Escalating threat language over multiple days

#### [NEW] `RomanceBaitingPattern.kt` — Pattern #19
`engine/poe/patterns/RomanceBaitingPattern.kt`
- Detects: SOCIAL_MEDIA with romantic language over weeks → sudden high-value money request
- Lookback: 30 days (longest slow-burn)
- Signals: Sentiment shift detection — romantic terms → financial urgency

#### [NEW] `AtmStrangerPattern.kt` — Pattern #20
`engine/poe/patterns/AtmStrangerPattern.kt`
- Detects: ATM withdrawal SMS + user's location is geographically distant from ATM
- Lookback: 30 minutes
- Signals: SMS withdrawal alert + device location mismatch (uses `DeviceState`)

---

### Phase 2: POE Worker + ASE Integration

#### [NEW] `PoeWorker.kt`
`worker/PoeWorker.kt`

WorkManager worker that:
1. Runs **reactively** — chained after `PolicyEngineWorker` (ASE L6) completes
2. Runs **periodically** — every 6 hours via `PeriodicWorkRequest`
3. Reads `DeviceState` from system services (WiFi, call state)
4. Calls `PoeOrchestrator.runReactive()` or `runPeriodicFullScan()`
5. On new detections → triggers notification + cloud escalation queue

#### [MODIFY] `PolicyEngineWorker.kt`
Add POE reactive trigger at the end of ASE L6 completion:
```kotlin
// After ASE completes successfully, chain POE reactive scan
PoeWorker.enqueueReactive(applicationContext)
```

---

### Phase 3: Cloud Escalation (Gemini Flash-Lite)

#### [NEW] `CloudEscalationManager.kt`
`engine/poe/cloud/CloudEscalationManager.kt`

Handles borderline patterns (confidence < 0.6):
1. Checks internet connectivity
2. Calls `EvidenceBundler.buildCloudPrompt()` to create anonymized prompt
3. Sends to **Gemini Flash-Lite API** (not Nano — this runs in the cloud)
4. Parses JSON response: `{verdict, reasoning, adjusted_confidence}`
5. Updates `PatternEntity.cloudAnalysisResult` and status → ESCALATED → CONFIRMED/DISMISSED

> [!IMPORTANT]
> **API choice**: Gemini 2.0 Flash-Lite via REST API (generativelanguage.googleapis.com). 
> - Cheapest Gemini model: $0.075/1M input tokens
> - Fast: <1s response for small prompts
> - The prompt is ~200 tokens (anonymized signals only)
> - At worst case 100 escalations/day/user = ~$0.002/day
> - API key stored in `local.properties` → `BuildConfig.GEMINI_API_KEY`

#### [NEW] `GeminiCloudClient.kt`
`engine/poe/cloud/GeminiCloudClient.kt`

Retrofit client for Gemini Flash-Lite REST API:
```
POST https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash-lite:generateContent
```
- Uses existing Retrofit/OkHttp dependencies (already in `build.gradle.kts`)
- Request body: `{contents: [{parts: [{text: prompt}]}]}`
- Response parsing: extract `candidates[0].content.parts[0].text` → parse JSON verdict

---

### Phase 4: Notification System

#### [NEW] `PoeNotificationManager.kt`
`engine/poe/notification/PoeNotificationManager.kt`

Creates fraud pattern alert notifications:
- **CRITICAL** severity → Full-screen intent notification with alarm sound
- **HIGH** severity → High-priority notification with vibration
- **MEDIUM** severity → Standard notification
- Groups multiple patterns into summary notification
- Deep-links to pattern detail in dashboard

---

### Phase 5: Dashboard UI

#### [NEW] `PoePatternListActivity.kt`
`ui/PoePatternListActivity.kt`

Activity showing all detected patterns with:
- Active/Escalated/Confirmed/Dismissed tabs
- Pattern card: type icon, severity badge, confidence bar, time span, sender count
- Tap → pattern detail

#### [NEW] `PoePatternDetailActivity.kt`
`ui/PoePatternDetailActivity.kt`

Detail screen showing:
- Full evidence summary from `EvidenceBundler.buildHumanSummary()`
- Involved messages list
- Cloud verdict (if escalated)
- Actions: Dismiss / Report to Central

#### [NEW] Layout XMLs
- `res/layout/activity_poe_pattern_list.xml`
- `res/layout/item_pattern_card.xml`
- `res/layout/activity_poe_pattern_detail.xml`

---

## Open Questions

> [!IMPORTANT]
> **Q1: Gemini Flash-Lite API Key** — Do you already have a Google AI Studio / Vertex AI project set up? Or should I use the `local.properties` approach like Safe Browsing (`GEMINI_API_KEY`)?

> [!IMPORTANT]  
> **Q2: File organization for patterns** — The 3 existing files bundle multiple patterns per file (e.g., `FakeKycPattern.kt` has 3 patterns, `CustomsParcelPattern.kt` has 3 patterns). For the remaining 13, should I:
> - **A)** Continue bundling related patterns into shared files (fewer files, grouped by scam family)
> - **B)** One pattern per file (20 files total — cleaner separation, easier to find)

> [!WARNING]
> **Q3: DeviceState expansion** — Patterns #11 (Public WiFi) and #20 (ATM Stranger) need real `DeviceState` data: WiFi encryption status and GPS location. Currently `DeviceState` has basic fields but the **actual system service queries** (ConnectivityManager, LocationManager) need to be implemented in the worker. Should I implement these system queries now, or stub them for later?

> [!NOTE]
> **Q4: Central Server reporting** — `PatternEntity.reportedToCentral` exists but there's no central server API yet. Should I create a placeholder `CentralReportingClient` interface, or skip reporting entirely for now?

---

## Verification Plan

### Build Verification
```bash
./gradlew assembleDebug
```
All 20 patterns must compile cleanly. PatternRegistry references must resolve.

### Unit Logic Verification
- Each pattern's `evaluate()` returns null when no signals match
- Each pattern returns a valid `PatternMatch` when all required signals are present
- `PoeScorer` adjustments stay within [0.0, 1.0]
- `PatternMatcher` deduplication prevents duplicate entities

### Integration Verification
- `PoeOrchestrator.runReactive()` executes without crash on empty DB
- `PoeOrchestrator.runPeriodicFullScan()` evaluates all 20 patterns
- `PoeWorker` enqueues and runs via WorkManager
- Cloud escalation sends anonymized prompt and parses response

### Manual Verification
- Insert test `CommunicationEntity` records matching a known scam pattern
- Verify POE detects the pattern and creates a `PatternEntity`
- Verify notification fires with correct severity
- Verify dashboard shows the detection
