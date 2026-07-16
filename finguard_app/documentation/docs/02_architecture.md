# 02 — Architecture

## The three-application ecosystem

```
                          ┌─────────────────────┐
                          │     Applications     │
                          └──────────┬──────────┘
              ┌──────────────────────┼──────────────────────┐
              ▼                      ▼                      ▼
   ┌────────────────────┐  ┌──────────────────┐  ┌────────────────────┐
   │  FinGuard App      │  │  Central Server  │  │ Fraud Simulation   │
   │  (THIS REPO)       │◄─┤  (CS/CSM, cloud) ├─►│ Engine (FSE, cloud)│
   │  Android / Kotlin  │  │  Supabase/Mongo  │  │  simulated attacks │
   └────────────────────┘  └──────────────────┘  └────────────────────┘
```

**Only the FinGuard App is in this repository.** The Central Server and FSE are
separate cloud services (not built here). The app talks to them through two thin
client stubs:

- `data/remote/ApiClient.kt` + `CentralServerApi.kt` — Retrofit client for the
  Central Server. Base URL is a **placeholder**
  (`https://api.finguard-central.example.com/`). One endpoint is defined:
  `POST v1/verify_identity` (sender fraud lookup). Used best-effort by ASE Layer 3.
- `engine/poe/reporting/CentralReportingClient.kt` — placeholder for reporting
  confirmed POE patterns back to the community DB.

Everything else runs on-device.

## On-device engine layout

The app itself is organised around **two cooperating engines** plus supporting
infrastructure:

```
   Capture Layer (Layer 1)
   ├─ SmsReceiver              (BroadcastReceiver, SMS_RECEIVED)
   ├─ CallMonitorService      (InCallService, call + STT transcript)
   └─ NotificationCaptureService (WhatsApp / Instagram / Gmail notifications)
                     │  all funnel through
                     ▼
   DataCaptureRepository.captureAndTrigger()  → inserts row + enqueues ASE
                     │
                     ▼
   ═══════════════ ASE — Active Scanning Engine (per-message) ═══════════════
   L2 AseFilterWorker      keyword + URL filter
   L3 IdentityWorker       contacts + central fraud DB lookup
   L4 UrlScannerWorker     trusted lists + Safe Browsing cache/API
   L5 PolicyEngineWorker   deterministic policy engine  ┐ (same worker
   L6 (same worker)        on-device AI risk scorer     ┘  runs L5+L6)
                     │  on completion chains →
                     ▼
   ═══════════════ POE — Pattern Observation Engine (multi-message) ═════════
   PoeWorker → CorrelationGraphBuilder → PatternMatcher (20 patterns)
             → PoeScorer → dedup → PoeNotificationManager / CloudEscalationManager
                     │
                     ▼
   Room DB (captured_communications, extracted_urls, detected_patterns,
            sender_profiles, safe_browsing_cache, pipeline_logs, auth_data)
```

ASE analyses **individual messages**. POE **correlates many messages over time**
into named fraud campaigns. ASE runs reactively per message; POE runs both
reactively (after each ASE completion) and periodically (every 6 hours).

## Source package map

Root: `app/src/main/java/com/example/finguard/`

| Package | Responsibility |
|---------|----------------|
| `` (root) | `MainActivity`, `CallMonitorService` |
| `receiver/` | `SmsReceiver`, `BootReceiver` (restart pipeline after reboot) |
| `service/` | `NotificationCaptureService` (notification listener) |
| `data/repository/` | `DataCaptureRepository` (single capture entry point), `learn/LearnRepository` |
| `data/local/` | Room: `AppDatabase`, `entities/`, `dao/`, plus `AuthEntity`/`AuthDao` |
| `data/remote/` | `ApiClient`, `CentralServerApi` (Retrofit) |
| `worker/` | ASE + POE `CoroutineWorker`s: `AseFilterWorker`, `IdentityWorker`, `UrlScannerWorker`, `PolicyEngineWorker`, `PoeWorker` |
| `util/` | `PipelineScheduler` (WorkManager chain), `PipelineLogger`, `ConnectivityHelper` |
| `engine/` | `AseFilter` (L2 keyword engine) |
| `engine/policy/` | Deterministic policy engine (L5): normalizer, entity/intent/context extractors, knowledge base, match engine, decision engine, models |
| `engine/ai/` | On-device AI (L6): `AiRiskScorer`, `GeminiNanoAnalyzer`, `MobileBertAnalyzer`, `AiModelLoader`, models |
| `engine/poe/` | POE core: orchestrator, correlation graph, matcher, registry, scorer, models, temporal windows |
| `engine/poe/patterns/` | The 20 `FraudPattern` implementations |
| `engine/poe/cloud/` | `CloudEscalationManager`, `GeminiCloudClient` (Gemini Flash-Lite) |
| `engine/poe/notification/` | `PoeNotificationManager` |
| `engine/poe/reporting/` | `CentralReportingClient` (placeholder) |
| `engine/scan/` | Manual Scan Center engines: `AppRiskAnalyzer`, `DocumentScanner` |
| `engine/assistant/` | Chatbot NLU brain: `AssistantModels`, `AssistantOrchestrator`, `GeminiAssistantClient` (translate/understand/decide/act) |
| `engine/dal/` | `DalController` — Dynamic App Locker **placeholder** entry point |
| `engine/browser/` | `UrlPreScanner` — standalone Layer-4 verdict for the Virtual Background Browser |
| `ui/browser/` | `LinkGuardActivity` (link interstitial) + `SafeBrowserActivity` (hardened sandbox WebView) |
| `ui/` | Activities & adapters: `BaseActivity`, `AseLogsActivity`, `ScanActivity`, POE list/detail, `PatternAdapter`, `PipelineLogAdapter`, `ScanResultAdapter` |
| `ui/learn/` | `LearnActivity`, `ShortsAdapter` |
| `ui/chat/` | `ChatbotActivity`, `ChatAdapter`, `ChatMessage`, `VoiceRecorder`, `SarvamWebSocketClient` |

Tests: `app/src/test/java/.../engine/policy/` — JVM unit tests for the policy
engine components (normalizer, entity/intent/context extractors, knowledge base,
safe-pattern matcher, match engine, deterministic engine).

## Tech stack & key libraries

Declared in `app/build.gradle.kts`:

- **Room** `2.6.1` (with `kotlin-kapt` compiler) — local persistence.
- **WorkManager** `2.9.0` — chained background workers (the pipeline).
- **Retrofit** `2.9.0` + Gson + OkHttp logging — Central Server client + Gemini/Sarvam HTTP/WS.
- **Coroutines** `1.7.3` (+ `play-services` adapter) — all async work.
- **Play Services SafetyNet** `18.0.1` — Google Safe Browsing (URL scanning, L4).
- **TensorFlow Lite** `2.14.0` (+ support `0.4.4` + metadata) — MobileBERT INT8 on-device inference.
- **Material Components / ConstraintLayout / RecyclerView / Lifecycle / Activity KTX** — UI.

> `buildConfig = true` and `aaptOptions { noCompress += "tflite" }` are set because
> TFLite requires uncompressed, mmap-able model assets.

## Threading & concurrency model

- **Capture** happens on `Dispatchers.IO` coroutines launched from receivers/services,
  each with a `SupervisorJob` so one failure doesn't cancel siblings.
  `SmsReceiver` uses `goAsync()` to survive past `onReceive`.
- **Pipeline** stages are `CoroutineWorker`s. Each layer is a **unique** work item
  (`ExistingWorkPolicy.KEEP`) — only one instance per layer runs at a time. A running
  worker drains **all** pending DB rows in a `while` loop, so concurrent captures never
  spawn duplicate workers and no message is lost. See `PipelineScheduler`.
- **Retries:** every worker uses `BackoffPolicy.EXPONENTIAL` (30s base, WM-capped ~5 min);
  transient failures (`Result.retry()`) auto-recover.
- **Chaining:** each layer, on success, enqueues the next
  (`enqueueLayer2 → 3 → 4 → 5And6`), and Layer 5/6 enqueues the reactive `PoeWorker`.
- **POE periodic** work is a `PeriodicWorkRequest` (6h, `requiresBatteryNotLow`).
- **Resilience:** `BootReceiver` re-triggers processing of orphaned `PENDING` rows
  after a reboot (`BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED`).

## Data-flow invariants worth preserving

1. **DB-first capture.** Every captured message is written to Room *before* the
   pipeline is triggered. Workers are stateless and idempotent over DB rows.
2. **Status is the queue.** Workers select rows by `processingStatus`
   (`PENDING → FILTERED → URL_SCANNED → COMPLETED/HALTED_FRAUD`). The status column
   is effectively the work queue between layers. See [06](06_data_model.md).
3. **Fail open on network.** Offline or API-error paths advance the pipeline (or
   whitelist) rather than blocking, so protection degrades gracefully rather than stalling.
