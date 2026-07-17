# 09 — Implementation Status & Roadmap

This is the single most important page for a coding agent deciding *what to build
next* vs. *what already exists*. It reconciles the pitch (`documentation/*.pdf`)
with the actual code.

## Status matrix

| Capability (pitch) | Code today | Where |
|--------------------|-----------|-------|
| **ASE** — SMS/call/notification capture + 6-layer analysis | ✅ Built & chained. Now also **warns the user**: `util/FraudNotifier` fires a calm-aware notification on FRAUD/SUSPICIOUS from L3/L4/L5-6, and `engine/InCallGuard` posts a **real-time in-call warning** during a live call (not just after). | `receiver/`, `service/`, `worker/`, `engine/`, `util/FraudNotifier`, `engine/InCallGuard` |
| **Demo Control** — presenter injector for the two PPT attacks | ✅ Built. `ui/demo/DemoControlActivity` (drawer) injects each attack step into the pipeline for a reproducible live demo; see `documentation/docs/presentation_runbook.md`. | `ui/demo/DemoControlActivity` |
| **Virtual Background Browser** (pre-scan link on tap, sandboxed WebView) | ✅ Built as a **separate pipeline** — `LinkGuardActivity` pre-scans (Layer-4 logic) then routes; malicious links can open in the hardened `SafeBrowserActivity` | `engine/browser/`, `ui/browser/` |
| ASE live-download / installing-APK scanning | ✅ Built — `AppGuardService` (foreground) watches Downloads for new `.apk` (scan before install) + `PACKAGE_ADDED` for sideloaded installs (Play Store skipped) | `service/AppGuardService`, `engine/scan/AppRiskAnalyzer.analyzeApk` |
| ASE fake-app logo/name matching vs SBI products | ◑ Partial (name/installer/signature heuristics in `AppRiskAnalyzer`) | `engine/scan/AppRiskAnalyzer.kt` |
| **POE** — 20-pattern correlation, tiers, dedup, notifications | ✅ Built (⚠ reactive only — periodic 6h scan defined but never scheduled) | `engine/poe/**` |
| POE cloud escalation (anonymised Gemini Flash-Lite) | ✅ Built | `engine/poe/cloud/` |
| **Policy engine** (entity/intent/rules) | ✅ Built + unit-tested | `engine/policy/` |
| **On-device AI** (Gemini Nano → MobileBERT → heuristic) | ✅ Built | `engine/ai/` |
| **Chatbot** (text + voice, multilingual STT) | ✅ Voice (Sarvam) + **NLU/response/action layer** (Gemini): translate→understand→slot-fill→confirm→act, replies in user's language | `ui/chat/`, `engine/assistant/` |
| Chatbot actions: file complaint / report scammer / emergency lock | ✅ **Live.** `ComplaintService.fileComplaint` → `POST /api/v1/complaints` (→ `frauds_described`); `ComplaintService.reportEntity` → `POST /api/v1/report_entity` (upserts the reported number/link/profile into the `suspicious_*` lists that ASE L3 checks); DAL emergency lock is built end-to-end (see DAL row). All fail open. | `data/remote/ComplaintService.kt`, `centralserver/backend/handlers/{complaints,report_entity}.go`, `engine/dal/DalController.kt` |
| **Learn** (stories/quizzes) | ◑→✅ Quizzes now **fetched from the Central Server** (`GET /api/v1/nae/quizzes` ← `nae_questions`), with a bundled offline fallback; shorts still bundled. | `ui/learn/`, `data/repository/learn/`, `centralserver/.../nae_public.go` |
| **NAE** — Cyber Hygiene Score + gamification | ◑ Server-backed quizzes + **no-repeat** (answered ids stored locally) + **Cyber Hygiene Score** (+4 correct / −1 wrong) surfaced on the Home header. Stories-based gamification / streaks still minimal. | `ui/learn/LearnActivity`, `MainActivity` (`tvHygieneScore`) |
| **DAL** — Dynamic App & Service Locker (freeze apps + bank services on threat) | ✅ **Built end-to-end.** Device side: `DalAccessibilityService` covers UPI/banking apps with a full-screen overlay + detects the user's **emergency gesture** (volume-key combo). Server side: best-effort **Bank freeze** (`bank/`) so money can't move even if the overlay is bypassed (fails open). Two modes: visible **Protection Mode** and a **STEALTH "network-down" fake** (24h auto-release) for digital arrest / the emergency button. Triggers wired from **POE** (DIGITAL_ARREST→stealth, other CRITICAL→protection) and the **chatbot** safety-net. User controls live in the **Guard** tab (`DalSettingsActivity`). | `engine/dal/**`, `service/DalAccessibilityService`, `worker/DalReleaseWorker`, `ui/dal/DalSettingsActivity`, `data/remote/BankApi(Client)`, `bank/` |
| **App authentication** — bank user signs in with account number + OTP | ✅ Built. `LoginActivity` (launcher) → `BankApi.requestOtp`/`verifyOtp` → session in `AuthManager`; `MainActivity` gate + drawer **Sign out**. Feeds the account to DAL and identity to the chatbot. ASE/POE stay device-local but now run under the signed-in user. | `ui/auth/LoginActivity`, `data/auth/AuthManager`, `data/remote/BankApi` |
| **Bank service** — accounts, OTP login, credit/debit/transfer, service-lock enforcement | ✅ Built (separate **Next.js + Supabase** app in `bank/`): atomic ledger (`bank_credit`/`bank_debit`/`bank_transfer`), **app auth** (account number → OTP to registered mobile → session JWT, pluggable OTP with mock default), **DAL freeze API** + `dal_events` audit log, and an admin/DAL-simulation console. | `bank/` |
| **UHE** — User Health Engine (distress detection, Guardian approvals) | ◑→✅ **Distress detection + high-alert behaviour built.** On-device, **100% rule/regex** pipeline (critical life-event detector forces HIGH → entity + keyword intent/emotion → policy scoring) producing a `VulnerabilityContext`, published to `UheContextHolder`; live UHE monitor page; tapped from ASE SMS/social capture. When elevated, notifications go **calm** (ASE `FraudNotifier` + POE calm channel, no siren) and saved **contact calls are still scanned** (`IdentityWorker`). Guardian approvals ✗ not built. | `engine/uhe/**`, `ui/UheLogsActivity`, `util/FraudNotifier` |
| **FSE** — Fraud Simulation Engine (cloud-sent fake scams) | ✗ Not built (separate cloud service) | — |
| **MLE** — Monitoring & Logging + central sync | ◑→✅ Local `PipelineLogger`→`pipeline_logs`; **POE pattern sync is now live** — `HttpCentralReportingClient` reports CONFIRMED patterns as **anonymised** metadata (SHA-256 sender hashes + relative time window) to `POST /api/v1/report_pattern` (→ `frauds_described`), auto-run each POE scan for unreported confirmed patterns and via the Guard/pattern-detail **Report** button. Full log-sync layer still local-only. | `util/PipelineLogger`, `engine/poe/reporting/`, `worker/PoeWorker.kt`, `centralserver/backend/handlers/report_pattern.go` |
| **Central Server / CSM** (Supabase/Mongo/RedShift, JWT) | ✗ External; app has a Retrofit stub + placeholder URL + dormant `AuthEntity` | `data/remote/`, `data/local/AuthEntity.kt` |
| Accessibility (colour-blindness theming, guardian 2-step, audio UI) | ◑ **Colour-blind palette** (Okabe-Ito, per-deficiency) + **spoken audio warnings** (TextToSpeech) now built, with an Accessibility settings screen (drawer → Settings); calm notifications + chatbot voice also live. Guardian 2-step approval still ✗. | `accessibility/**`, `ui/accessibility/AccessibilitySettingsActivity`, `util/FraudNotifier` |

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
- **DAL (app & service locker) — built; how it fits together:**
  `engine/dal/DalController` is the single entry point (`engageForSignal`,
  `triggerStealthNetworkDown`, `emergencyLock`, `releaseLock`). Each lock does two
  things: (a) sets `DalState` and tells `service/DalAccessibilityService` to draw a
  full-screen overlay over any app in `DalConfig.lockedPackages` (UPI/banking), and
  (b) best-effort calls the bank `POST /api/dal/lock` (`X-Service-Key`) to freeze
  services server-side — **fail open** if the bank is unreachable. Two modes:
  `PROTECTION` (visible) and `STEALTH` (fake "network-down", 24h auto-release via
  `worker/DalReleaseWorker`) used for digital arrest + the emergency gesture. The
  accessibility service also detects the user's configured **emergency gesture**
  (`onKeyEvent` volume combos; power via screen on/off). Triggers: `PoeWorker`
  (DIGITAL_ARREST→stealth, other CRITICAL→protection) and the chatbot safety-net.
  **Removal:** the user clears a lock from the **Guard** tab via an explicit
  "threats cleared" acknowledgement — `DalController.acknowledgeThreatsAndRelease`
  dismisses the active high-confidence POE patterns (status→`DISMISSED`) **before**
  releasing, so the next reactive scan doesn't immediately re-lock. The dialog lists
  the active threats and warns against acting under coercion.
  **To extend:** add packages to `LockedApps`/`DalConfig`; add DAL triggers off ASE
  `HALTED_FRAUD`; add re-auth on top of the acknowledgement; wire `UheContextHolder`
  to raise sensitivity. The user turns everything on/off in the **Guard** tab.
- **Bank auth (app login) — built.** `ui/auth/LoginActivity` is the launcher and
  gates the app: a registered bank user signs in with **account number → OTP**
  (`BankApi.requestOtp`/`verifyOtp` against `bank/`), and the session (token +
  account + identity) is persisted in `data/auth/AuthManager` (SharedPreferences).
  `MainActivity` redirects to login when there's no session; the drawer has
  **Sign out**. On login the account is handed to the DAL (`DalConfig`), so a lock
  freezes the signed-in user's bank; the chatbot pre-fills complaints from the
  session. The dormant Room `AuthEntity`/`AuthDao` remain reserved for a future
  Central-Server device session. **TODO:** device binding, token refresh, and
  handling a 401 (clear session → re-login).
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
