# 03 — ASE: The Active Scanning Engine Pipeline

The ASE is the heart of the app: a **6-layer, per-message pipeline** that ingests
every SMS, call transcript, and monitored-app notification, and classifies it as
`SAFE`, `SUSPICIOUS`, or `FRAUD`. Each layer is a WorkManager `CoroutineWorker`
that reads pending rows from Room, does its job, updates the row's
`processingStatus`, and chains the next layer.

The layers map 1:1 to the "Development" whimsical diagram (`finguard_development.pdf`).

## Layer 1 — Data Capture (ingestion)

Three capture sources, all funnelling into a single entry point:

| Source | Class | Trigger | Produces |
|--------|-------|---------|----------|
| SMS | `receiver/SmsReceiver` | `SMS_RECEIVED` broadcast (priority 999) | type=`SMS`, platform=`TELECOM` |
| Calls | `CallMonitorService` (`InCallService`) | Call added/state changes | type=`CALL`, platform=`TELECOM`, with `contentUplink` (user voice) / `contentDownlink` (remote voice) transcripts via `SpeechRecognizer` |
| Social/Email | `service/NotificationCaptureService` (`NotificationListenerService`) | Notification posted by WhatsApp / Instagram / Gmail | type=`SOCIAL_MEDIA` or `EMAIL`, platform=`WHATSAPP`/`INSTAGRAM`/`GMAIL` |

All three call:

```kotlin
DataCaptureRepository.captureAndTrigger(type, platform, senderId, senderName, content,
                                        contentUplink?, contentDownlink?)
```

This inserts a `CommunicationEntity` with `processingStatus = "PENDING"` and all
flags false, logs a `CAPTURE` event, and enqueues **Layer 2** via
`PipelineScheduler.enqueueLayer2()`. Concurrency is safe: the row is persisted
first, and `ExistingWorkPolicy.KEEP` prevents duplicate workers.

> **Monitored notification packages** are hard-coded in `NotificationCaptureService.monitoredPackages`:
> `com.whatsapp`, `com.instagram.android`, `com.google.android.gm`. Add packages here
> to expand coverage.

## Layer 2 — ASE Filter (keyword + URL triage)

Worker: `worker/AseFilterWorker` (work name `ase_layer2_filter`).
Engine: `engine/AseFilter` (pure, stateless `object`).

For each `PENDING` message it builds the full text (`content` + uplink + downlink)
and runs `AseFilter.analyze()`, which:

1. **Keyword match** against six curated lowercase keyword groups:
   financial/identity, Indian legal/enforcement authorities, tech-support/device-takeover,
   regional/lottery/task scams, money synonyms, transaction synonyms.
2. **URL extraction** via `android.util.Patterns.WEB_URL`.
3. **`isSuspicious = (anyUrl || anyKeyword)`**.

Outcomes:

- **Suspicious** → create a `UrlEntity` (status `PENDING`) per extracted URL,
  set `isSuspicious=true`, `processingStatus="FILTERED"`.
- **Clean** → **short-circuit**: `processingStatus="COMPLETED"`,
  `finalClassification="SAFE"`, `finalRiskScore=0`. Pipeline ends early (cheap).
- **Historical suspicion:** `isHistoricallySuspicious=true` if the sender has any
  prior suspicious/fraud rows (`countSuspiciousRecordsForSender`).

If ≥1 message was suspicious, chains **Layer 3**. Otherwise the pipeline ends.

## Layer 3 — Identity Identifier

Worker: `worker/IdentityWorker` (`ase_layer3_identity`). Processes `FILTERED` rows.

1. **Local contact lookup** (`ContactsContract.PhoneLookup`). If the sender is a
   saved contact → mark `isContact=true`, advance to `URL_SCANNED` (trusted, skip
   central check).
2. **Central fraud lookup** (only if suspicious **and** online): calls
   `CentralServerApi.verifySender()`. If the server confirms fraud →
   `isFraud=true`, `finalClassification="FRAUD"`, `processingStatus="HALTED_FRAUD"`,
   store `centralSuspiciousId` + `riskScore`. Pipeline halts for that message.
3. **Fail open:** offline or API error → log and continue (advance to `URL_SCANNED`).

Chains **Layer 4** if anything was processed.

> **Contract note:** `IdentityWorker` sets status to `URL_SCANNED` even though its
> name implies `IDENTIFIED`. The enum in `CommunicationEntity` lists an
> `IDENTIFIED` value but the code advances straight to `URL_SCANNED`. Keep this in
> mind — the *authoritative* state transitions are what the workers actually write.

## Layer 4 — URL Scanner

Worker: `worker/UrlScannerWorker` (`ase_layer4_url_scanner`). Processes `PENDING`
`UrlEntity` rows.

**The full URL is scanned, not just the domain.** Each URL is first canonicalized
by `util/UrlSanitizer.sanitizeForScan()` into a PII-free `scheme://host/path`
(query + fragment + user-info dropped; emails / long digit runs / tokens in the
path redacted). That sanitized URL is what's sent to Safe Browsing, cached, and
logged — so private data never leaves the device or lands in the cache/logs.

Per URL, in order (cheapest first, fail-open):

1. **Trusted-domain fast path — BARE DOMAINS ONLY.** If the URL has no meaningful
   path/query (`UrlSanitizer.isBareDomain`) *and* the host is in the hard-coded
   trusted list or `trusted_top_10k.csv` → `WHITELISTED`. A URL *with* a path
   (e.g. `https://x.appspot.com/s/malware.html`) is **never** whitelisted by
   domain — it is always fully scanned. (This fixes the bug where a malicious path
   on a shared-hosting "trusted" domain slipped through.)
2. **Local Safe Browsing cache** (`safe_browsing_cache`, 7-day TTL, keyed by the
   sanitized URL). Hit-safe → `WHITELISTED`; hit-unsafe → `MALICIOUS`.
3. **Google Safe Browsing API** (SafetyNet, online only) on the sanitized full URL:
   checks `SOCIAL_ENGINEERING` + `POTENTIALLY_HARMFUL_APPLICATION`. Result cached.
   Threats found → `MALICIOUS`; else `WHITELISTED`.
4. **Offline** → `SCAN_SKIPPED_OFFLINE`, advance (fail open).

> The same `UrlSanitizer` + bare-domain rule is used by the Virtual Background
> Browser's `UrlPreScanner` (see [07](07_ui_and_features.md)).

A `MALICIOUS` URL **short-circuits its parent message** to `isFraud=true`,
`finalClassification="FRAUD"`, `processingStatus="HALTED_FRAUD"`. Non-halted
parents advance to `URL_SCANNED`. Chains **Layers 5+6**.

> If `SAFE_BROWSING_API_KEY` is missing/placeholder, the API check **fails open**
> (treats as safe) so dev builds run without a key.

## Layers 5 + 6 — Policy Engine + AI (single worker)

Worker: `worker/PolicyEngineWorker` (`ase_layer5_6_policy`). Processes
`URL_SCANNED` rows. This one worker runs **both** the deterministic policy engine
(L5) and the on-device AI scorer (L6), because L6 only runs when L5 is inconclusive.

For each message it calls:

```kotlin
DeterministicPolicyEngine.evaluateWithAi(androidContext, message, urlEntity)
```

which returns a `FinalPolicyOutput { decision, violations, claimedIdentity,
detectedIntents, reason, aiResult? }`. The worker maps the decision to the final
DB state:

| `decision` | Final DB write |
|-----------|----------------|
| `HIGH_CONFIDENCE_FRAUD` | `isFraud=true`, `FRAUD`, score `100`, `HALTED_FRAUD` |
| `AI_SUSPICIOUS` | `isSuspicious=true`, `SUSPICIOUS`, score `~aiResult*100`, `COMPLETED` |
| `AI_SAFE` | `SAFE`, score `~aiResult*100`, `COMPLETED` |
| `UNKNOWN`/other | `SAFE`, score `0`, `COMPLETED` |

The full L5 stage breakdown (normalization → entity → intent → context → knowledge
base → safe-pattern → decision) and the L6 AI routing (Gemini Nano → MobileBERT →
heuristic) are documented in [05_policy_and_ai.md](05_policy_and_ai.md).

On completion, the worker enqueues the **reactive POE scan**
(`PoeWorker.enqueueReactive`). See [04_poe_engine.md](04_poe_engine.md).

## The pipeline as a whole

```
PENDING ──L2──► FILTERED ──L3──► URL_SCANNED ──L4──► URL_SCANNED ──L5/L6──► COMPLETED
   │(clean)         │(malicious URL / central fraud / policy fraud)              │
   └──► COMPLETED   └──────────────────► HALTED_FRAUD ◄───────────────────────────┘
   (SAFE)                                                        then → PoeWorker (reactive)
```

- **Orchestration constants** (work names, backoff) live only in `PipelineScheduler`.
- **Logging:** every layer emits structured `PipelineLogger` events (layers
  `CAPTURE`, `L2_FILTER`, `L3_IDENTITY`, `L4_URL`, `L5_POLICY`, `L6_AI`, `SYSTEM`)
  into the `pipeline_logs` table, viewable live in `AseLogsActivity` ("ASE Monitor").

## Extending the ASE

- **New keywords:** edit the grouped lists in `engine/AseFilter`.
- **New capture source:** add a receiver/service that calls
  `DataCaptureRepository.captureAndTrigger(...)`; do **not** enqueue workers directly.
- **New trusted domains:** update the hard-coded list or `assets/trusted_top_10k.csv`.
- **New layer:** add a `WORK_*` name + `enqueueLayerN` in `PipelineScheduler`,
  create the `CoroutineWorker`, and chain it from the previous layer on success.
  Respect the DB-first + KEEP-policy + drain-all-pending + fail-open conventions.
