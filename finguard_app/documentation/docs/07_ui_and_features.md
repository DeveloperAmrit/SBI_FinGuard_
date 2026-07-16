# 07 — UI & User-Facing Features

The UI is classic Android Views (XML layouts + Activities + RecyclerView adapters),
themed dark. There is **no Jetpack Compose and no Flutter**. Layouts live in
`app/src/main/res/layout/`, drawables/colors/strings/themes under `res/`.

## Navigation shell

`ui/BaseActivity` is the shared superclass for all screens. It wires:

- **Bottom navigation** (`include_bottom_nav.xml`) with 5 tabs:
  `navHome`, `navScan`, `navGuard`, `navLearn`, `navChatbot`.
  - Home → `MainActivity`, Scan → `ScanActivity`, Learn → `LearnActivity`,
    Chatbot → `ChatbotActivity`.
  - **Guard** tab is a placeholder ("Guard tab coming soon" toast) — this is the
    natural home for future DAL/UHE/protection status UI.
- **Header hamburger** → navigation drawer (`drawer_menu.xml`): Home, Profile,
  **ASE Logs**, **POE Logs**, Settings. (Profile/Settings are stubs.)

Any new full-screen feature should extend `BaseActivity` and call
`setupCommonNavigation()` in `onCreate`.

## Screens

| Activity | Layout | Purpose |
|----------|--------|---------|
| `MainActivity` | `activity_main.xml` | Home dashboard: greeting, animated shield/status, quick actions, permission requests. Edge-to-edge with inset handling. |
| `ui/ScanActivity` | `activity_scan.xml` | **Scan Center** — 4 manual scanners (below). |
| `ui/AseLogsActivity` | `activity_ase_logs.xml` | **ASE Monitor** — live `pipeline_logs` stream (color-coded by level), via `PipelineLogAdapter`. |
| `ui/PoePatternListActivity` | `activity_poe_pattern_list.xml` | List of detected POE patterns (`PatternAdapter`, `item_pattern_card.xml`). |
| `ui/PoePatternDetailActivity` | `activity_poe_pattern_detail.xml` | Single pattern detail: evidence, severity, dismiss/report. |
| `ui/learn/LearnActivity` | `activity_learn.xml` | **Learn Center** — tabs for short videos (`ShortsAdapter`) and quizzes (MCQs). |
| `ui/chat/ChatbotActivity` | `activity_chatbot.xml` | **AI Chatbot** with text + voice input. |

Adapters: `PatternAdapter`, `PipelineLogAdapter`, `ScanResultAdapter`,
`learn/ShortsAdapter`, `chat/ChatAdapter`.

## Scan Center (`ScanActivity`)

Four **manual, on-demand** scanners (design note: `documentation/scan_page.txt`):

1. **URL Scanner** — checks a pasted URL. Reuses the L4 logic (hard-coded trusted
   list + `trusted_top_10k.csv` + Google Safe Browsing) via `checkUrl()`.
2. **Device Scan** — audits **all installed apps** using `engine/scan/AppRiskAnalyzer`
   (`RiskLevel: SAFE/SUSPICIOUS/DANGEROUS`). Checks installer source, signing-cert
   fingerprint, and (per the vision) name/logo overlap with SBI products.
3. **App Scanner** — deep-scan a single chosen app (`scanSingleApp`).
4. **Document Scanner** — scan a picked PDF/image/Office doc for embedded threats
   via `engine/scan/DocumentScanner` (extracts text/URLs, risk-rates them).

These run **independently of the ASE pipeline** — they're user-initiated and use
their own engines under `engine/scan/`.

## Learn Center (`LearnActivity`)

Tabbed screen backed by `data/repository/learn/LearnRepository`:
`fetchShorts()` → `ShortVideo` items (educational short videos on fraud), and
`fetchMcqs()` → `Mcq` quiz questions. This is the seed of the pitch's **NAE**
(Nudge Architecture & Education). The **Cyber Hygiene Score / gamification** from
the pitch is **not yet wired** — there's no points ledger or FSE integration yet.

## AI Chatbot (`ChatbotActivity`)

- Text + **voice** assistant to help users in distress describe a scam.
- Voice pipeline: `chat/VoiceRecorder` (16 kHz/16-bit mono PCM, 100 ms chunks)
  streams audio to `chat/SarvamWebSocketClient`, a WebSocket client for **Sarvam AI**
  streaming STT on model `saaras:v3`, `mode=transcribe`, `language-code=unknown`
  (auto-detect). Uses `SARVAM_API_KEY`.
- **No word-by-word partials (important):** Sarvam's streaming WS emits only a
  *final* transcript per speech segment (confirmed via the Pipecat reference client)
  — there are no interim/partial messages. So the live-typing effect is achieved by
  making segments **finalize at natural pauses**, not by streaming words.
- **Phrase-level live transcription + pause tolerance:** the client passes `saaras:v3`
  server-side VAD tuning (`negative_frames_count`/`window` set to ~1.2 s of silence,
  `negative_speech_threshold`, `min_speech_frames`, `pre_speech_pad_frames`,
  `high_vad_sensitivity=false`, `vad_signals=true`). A ~1.2 s pause finalizes a phrase
  so text appears incrementally, but this does **not** end the turn — finalizing only
  commits that phrase; the connection stays open (or reconnects with audio replay) and
  the user keeps speaking. The user ends the whole turn by tapping the mic (→ `flush`).
  All VAD values are tunable constants at the top of `SarvamWebSocketClient`
  (one frame = 32 ms at 16 kHz; lower `negative_frames_count` = snappier but more
  fragmented, higher = fewer/longer phrases appearing later).
- **Loss-resilient reconnect:** reconnection lives inside `SarvamWebSocketClient`,
  which keeps a ring buffer of recent audio (~2.5 s) and **replays it on reconnect**
  (capped exponential backoff) so speech isn't dropped across a server close or
  network blip. Each finalized utterance arrives as a separate segment; the activity
  appends segments (`appendTranscriptSegment`, with a duplicate-tail guard) and shows
  a "Reconnecting… keep speaking" hint via the `onListeningChanged` callback.
- Messages rendered via `ChatAdapter` (`item_chat_message_user.xml` /
  `item_chat_message_bot.xml`); model in `chat/ChatMessage`.
- This realises the pitch's "multilingual chatbot that understands rough speech".

### Chatbot NLU + action layer (`engine/assistant/`)

Everything the user types or speaks is routed through `AssistantOrchestrator`
(one instance per `ChatbotActivity`). The pipeline per turn:

```
user text/voice (any Indian language)
  → GeminiAssistantClient.generate()   ONE Gemini call: translate + understand +
       extract slots + decide + reply IN THE USER'S LANGUAGE  → AssistantResponse
  → AssistantOrchestrator               merges slots, applies safety net, routes
       → List<AssistantReply>            Text / Question(MCQ|fill) / Confirm(yes/no)
  → ChatbotActivity.renderReplies()      chat bubbles; answers feed back in
```

Key behaviors:

- **Reply language = user language.** The LLM detects the language and answers in
  it; an English canonical `english_understanding` is kept only for complaint
  filing/logs. Prompt lives in `GeminiAssistantClient.SYSTEM_PROMPT`.
- **Safety triage first.** A CRITICAL situation (active digital-arrest call,
  screen-share app installed, coercion to transfer now) makes the orchestrator
  engage the DAL emergency lock **exactly once** (safety net in
  `AssistantOrchestrator.runTurn`) regardless of what the model asked.
- **Slot-filling.** For `FILE_COMPLAINT` the LLM collects required slots
  (`incident_type, amount_inr, scammer_identifier, channel, incident_datetime`),
  asking one MCQ/fill-in-blank question at a time, and never asks for OTP/CVV/PIN/
  full card.
- **Human-in-the-loop.** Irreversible actions go through a deterministic
  `AssistantReply.Confirm` → `AssistantOrchestrator.confirmPendingAction(accepted)`;
  results are localized via a follow-up LLM turn.
- **Actions are placeholders** (see [09](09_status_and_roadmap.md)): `DalController`
  (`engine/dal/`, DAL lock) and `ComplaintService` (`data/remote/`, files to the
  Central Server `POST v1/complaints` endpoint; currently returns a mock
  `FG-XXXXXX` reference and points the user to helpline 1930 / cybercrime.gov.in).
- **Graceful fallback.** No `GEMINI_API_KEY` / offline / parse failure → a safe
  static message (don't share OTP/PIN, hang up, call 1930). Uses `GEMINI_API_KEY`.

## Live APK download / install guard (`service/AppGuardService`)

A foreground service (started from `MainActivity` and `BootReceiver`) that scans
APKs **before they can harm the user**, in two ways:

- **Download watch** — a `FileObserver` on the public Downloads folder fires when a
  browser finishes writing an `.apk`. The file is scanned with
  `AppRiskAnalyzer.analyzeApk()` (via `getPackageArchiveInfo`) *before* install; a
  risky one raises a `ThreatNotifier` warning with a one-tap **Delete APK** action
  (`ApkActionReceiver`). Play Store apps never land as `.apk` files here, so they're
  naturally excluded. Needs **All-files access** (`MANAGE_EXTERNAL_STORAGE`) —
  `MainActivity` now prompts for it; without it, only the install watch runs.
- **Install watch** — a dynamically-registered `PACKAGE_ADDED` receiver catches new
  installs. Apps from a trusted store (`AppRiskAnalyzer.isFromTrustedInstaller` →
  Play Store etc.) are **skipped**; sideloaded ones are scanned and, if risky, the
  user is warned with an **Uninstall** action.

`AppRiskAnalyzer` heuristics (shared with the Scan Center): sideload/install-source,
fake-banking package, **name/logo impersonation** (label says "SBI/YONO/…" but the
package isn't official), malicious package fragments, and dangerous permission
combos (overlay+SMS, accessibility, install-packages). Notifications use the
`apk_threats` channel; the ongoing service notice uses `guard_status`
(`IMPORTANCE_MIN`). New permissions: `POST_NOTIFICATIONS`, `QUERY_ALL_PACKAGES`.

## Virtual Background Browser (`ui/browser/`, `engine/browser/`)

A **separate pipeline from ASE**, triggered the instant a link is tapped — it
pre-scans the URL *before* any page loads, then routes:

```
link tapped → LinkGuardActivity → UrlPreScanner.scan()  (Layer-4 logic:
                                     trusted list → top10k → SB cache → SB API)
    TRUSTED / SAFE / SKIPPED_OFFLINE → open in the user's normal browser
    MALICIOUS → warning dialog: Cancel · Open in Safe Browser · Open Anyway (normal, risky)
```

- **`engine/browser/UrlPreScanner`** — standalone reuse of ASE Layer-4; returns
  `TRUSTED | SAFE | MALICIOUS | SKIPPED_OFFLINE` (+ threat description). Caches via
  `safe_browsing_cache`.
- **`ui/browser/LinkGuardActivity`** — translucent interstitial. Entry points: an
  in-app `LinkGuardActivity.start(context, url)`, or an external `VIEW http(s)`
  intent (FinGuard appears in the "Open with" chooser; not autoVerify, so it never
  hijacks silently). "Open Anyway" launches a chooser that **excludes FinGuard**
  (via `EXTRA_EXCLUDE_COMPONENTS`) to avoid loops.
- **`ui/browser/SafeBrowserActivity`** — a hardened, sandboxed WebView used only
  when the user opens a **malicious** link "in Safe Browser". Hardening: JavaScript
  off (no remote scripts), all downloads blocked, no file/content access, no
  cookies/DOM-storage/cache, http/https-only navigation (blocks `intent://`, `tel:`,
  `javascript:`, `data:` … so pages can't launch apps or run script URLs), no
  popups/new windows, uploads + geolocation + camera/mic denied, SSL errors never
  bypassed, mixed content blocked, WebView Safe Browsing on, autofill off, and
  cache/history/cookies wiped on exit. A read-only URL bar shows the real destination.

Only malicious links ever reach the sandbox; trusted/safe/offline links open in the
user's normal browser.

## Permissions UX (`MainActivity`)

On launch, `requestRuntimePermissions()` asks for: `READ_SMS`, `RECEIVE_SMS`,
`READ_CONTACTS`, `READ_PHONE_STATE`, `READ_CALL_LOG`, `RECORD_AUDIO`, and
(API 33+) `POST_NOTIFICATIONS`. Then `checkSpecialPermissions()` guides the user to
grant the special-access items that runtime dialogs can't cover — currently **two**:

- **Notification Listener access** — for `NotificationCaptureService` (prompted first
  via `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`).
- **Default Dialer role** (`RoleManager.ROLE_DIALER`) — required for
  `CallMonitorService` (`InCallService`) to observe calls.

> `MANAGE_EXTERNAL_STORAGE` (All-files) is **declared** in the manifest for deep
> document/download scanning but is **not** currently prompted by
> `checkSpecialPermissions()` — add an `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`
> flow if the Document Scanner needs broad file access. Overlay-detection permission
> (for the unbuilt DAL) is likewise not requested.

Without these grants, the corresponding capture sources silently no-op (the engines
are built to fail safe).
