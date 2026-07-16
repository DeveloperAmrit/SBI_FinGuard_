# 09 — Implementation Status & Roadmap

This is the single most important page for a coding agent deciding *what to build
next* vs. *what already exists*. It reconciles the pitch (`documentation/*.pdf`)
with the actual code.

## Status matrix

| Capability (pitch) | Code today | Where |
|--------------------|-----------|-------|
| **ASE** — SMS/call/notification capture + 6-layer analysis | ✅ Built & chained | `receiver/`, `service/`, `worker/`, `engine/`, `engine/policy/`, `engine/ai/` |
| **Virtual Background Browser** (pre-scan link on tap, sandboxed WebView) | ✅ Built as a **separate pipeline** — `LinkGuardActivity` pre-scans (Layer-4 logic) then routes; malicious links can open in the hardened `SafeBrowserActivity` | `engine/browser/`, `ui/browser/` |
| ASE live-download / installing-APK scanning | ✅ Built — `AppGuardService` (foreground) watches Downloads for new `.apk` (scan before install) + `PACKAGE_ADDED` for sideloaded installs (Play Store skipped) | `service/AppGuardService`, `engine/scan/AppRiskAnalyzer.analyzeApk` |
| ASE fake-app logo/name matching vs SBI products | ◑ Partial (name/installer/signature heuristics in `AppRiskAnalyzer`) | `engine/scan/AppRiskAnalyzer.kt` |
| **POE** — 20-pattern correlation, tiers, dedup, notifications | ✅ Built (⚠ reactive only — periodic 6h scan defined but never scheduled) | `engine/poe/**` |
| POE cloud escalation (anonymised Gemini Flash-Lite) | ✅ Built | `engine/poe/cloud/` |
| **Policy engine** (entity/intent/rules) | ✅ Built + unit-tested | `engine/policy/` |
| **On-device AI** (Gemini Nano → MobileBERT → heuristic) | ✅ Built | `engine/ai/` |
| **Chatbot** (text + voice, multilingual STT) | ✅ Voice (Sarvam) + **NLU/response/action layer** (Gemini): translate→understand→slot-fill→confirm→act, replies in user's language | `ui/chat/`, `engine/assistant/` |
| Chatbot actions: file complaint / emergency lock | ◑ Wired end-to-end but **placeholders** — `ComplaintService` returns a mock ref; `DalController` logs only | `data/remote/ComplaintService.kt`, `engine/dal/DalController.kt` |
| **Learn** (stories/quizzes) | ◑ Screen + repo exist; content likely stubbed | `ui/learn/`, `data/repository/learn/` |
| **NAE** — Cyber Hygiene Score + gamification | ✗ Not built (no points ledger) | — |
| **DAL** — Dynamic App Locker (freeze apps on threat) | ✗ Not built | — (Guard tab is the placeholder) |
| **UHE** — User Health Engine (distress detection, Guardian approvals) | ◑ **Distress detection built** — fully on-device, **100% rule/regex** pipeline (critical life-event detector forces HIGH → entity + keyword intent/emotion → policy scoring) producing a `VulnerabilityContext`; live UHE monitor page; tapped from ASE SMS/social capture. Guardian approvals ✗ not built | `engine/uhe/**`, `ui/UheLogsActivity` |
| **FSE** — Fraud Simulation Engine (cloud-sent fake scams) | ✗ Not built (separate cloud service) | — |
| **MLE** — Monitoring & Logging + central sync | ◑ Local `PipelineLogger`→`pipeline_logs`; `CentralReportingClient` is a placeholder | `util/PipelineLogger`, `engine/poe/reporting/` |
| **Central Server / CSM** (Supabase/Mongo/RedShift, JWT) | ✗ External; app has a Retrofit stub + placeholder URL + dormant `AuthEntity` | `data/remote/`, `data/local/AuthEntity.kt` |
| Accessibility (colour-blindness theming, guardian 2-step, audio UI) | ✗ Mostly not built (voice input exists in chatbot) | — |

Legend: ✅ built · ◑ partial · ✗ not built.

## Known explicit TODOs (from `finguard_development.pdf`)

The development whimsical board lists these as "Needs work (TODO)":
- **Implement Scan Device** (real-time, beyond manual Scan Center).
- **Implement virtual browser on clicking URL** (sandboxed background render).
- **Implement scan of live/currently-downloading apps.**

## Where to extend (guidance)

- **New scam keyword / entity / intent:** edit `engine/AseFilter` (L2 keywords) or
  `engine/policy/` extractors + `PolicyKnowledgeBase`, and update the unit tests.
- **New complex/correlated scam:** add a `FraudPattern` (see [04](04_poe_engine.md)
  "Extending the POE"). Purely additive and unit-testable.
- **New capture channel:** add a receiver/service that calls
  `DataCaptureRepository.captureAndTrigger(...)`. Never enqueue workers directly.
- **DAL (app locker):** greenfield, but a placeholder entry point now exists at
  `engine/dal/DalController` (`emergencyLock`/`releaseLock`) already called by the
  chatbot assistant on CRITICAL threats. Implement the real lockdown there
  (foreground service + overlay/accessibility detection + UsageStats/DeviceAdmin to
  gate financial apps) and nothing upstream changes. Natural UI home is the **Guard**
  bottom-nav tab. Also hook triggers off ASE `HALTED_FRAUD` and POE `CRITICAL` patterns.
- **Complaint filing:** `data/remote/ComplaintService` + `CentralServerApi.fileComplaint`
  (`POST v1/complaints`) define the shape; flip `ComplaintService.USE_REAL_BACKEND`
  and set a real `ApiClient.BASE_URL` to go live.
- **Chatbot assistant:** the NLU brain is `engine/assistant/` (models, orchestrator,
  `GeminiAssistantClient` with the system prompt). Extend by adding new `ActionType`s +
  handlers and teaching the system prompt when to use them.
- **UHE (user health):** distress detection is **built** in `engine/uhe/` — a
  privacy-first, fully on-device, **100% rule/regex** pipeline (like ASE Layer-5):
  a critical life-event detector (`UheLifeEventDetector`) forces HIGH for loss of
  life / divorce / breakup / financial loss / fired / job rejection / property
  loss, otherwise entity + keyword intent/emotion → policy scoring — exposed via
  `UheEngine.getVulnerabilityContext(text)`. It
  publishes the latest `VulnerabilityContext` to `UheContextHolder` (in-memory,
  no raw text) so other engines read the "protection level" via
  `UheContextHolder.currentLevel` / `.isElevated`. Input is tapped from ASE
  SMS/social capture in `DataCaptureRepository`; a live monitor lives at
  `ui/UheLogsActivity`. **To extend:** add Guardian approvals (2-step guardian
  confirmation on HIGH vulnerability), wire `UheContextHolder` into POE/ASE
  sensitivity thresholds, or feed chatbot messages (`engine/assistant/`) as an
  additional, higher-signal input source.
- **NAE (Cyber Hygiene Score):** add a points ledger table + events; the Learn and
  (future) FSE flows award/deduct points. Surface the score on the Home dashboard.
- **Central Server integration:** implement the real backend, replace
  `ApiClient.BASE_URL`, register `AuthEntity` in `AppDatabase`, and flesh out
  `CentralReportingClient` + POE `reportedToCentral` flow.

## Architectural conventions to preserve when extending

1. **DB-first, status-driven pipeline** — capture writes a row, workers select by
   `processingStatus`, one unique worker per layer (`KEEP`), drains all pending rows.
2. **Fail open on network** — offline/API errors advance the pipeline; they never
   block protection.
3. **On-device by default; anonymise anything that leaves the device.**
4. **Patterns are pure functions** — deterministic, side-effect-free, <50 ms.
5. **Single capture entry point** (`DataCaptureRepository`) and **single scheduler**
   (`PipelineScheduler`) — keep orchestration centralised.
