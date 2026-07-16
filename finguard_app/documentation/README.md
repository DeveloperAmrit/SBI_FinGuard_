# FinGuard App — Developer Documentation

> Audience: engineers and coding agents working on the FinGuard Android app.
> This documentation describes **what actually exists in the codebase**, not just
> the product vision. Where the vision and the code diverge, the divergence is
> called out explicitly.

## What this project is

**SBI FinGuard** is a proactive, offline-first mobile security app that protects
users from financial fraud. The mental model is *"Vanguard (the Valorant anti-cheat)
but for financial fraud"* — a guardian that runs continuously in the background,
inspecting the messages, calls, notifications, URLs and apps that reach the user,
and intervening **before** money is lost rather than analysing bank statements
after the fact.

The full product is an **ecosystem of three applications**:

1. **FinGuard Mobile App** — *this repository*. An Android (Kotlin) app that runs
   on-device, mostly offline, and hosts all the client-side detection engines.
2. **Central Server (CS)** — a cloud backend (planned; not in this repo) that
   aggregates threat reports and serves community threat intelligence.
3. **Fraud Simulation Engine (FSE)** — a cloud service (planned; not in this repo)
   that sends simulated scam calls/SMS to train users.

This repo is the **app** and it contains all the on-device engines described below.

## ⚠️ Important: vision vs. implementation

The pitch/idea PDFs (`finguard_features.pdf`, `finguard_development.pdf`,
`PSB_SBI_Idea_Abstract.pdf`, `SBI_PSB_Team_Umbrella_Idea.pdf`) describe a broader
vision than what is currently built. Two things every contributor must know:

- **The pitch says "Flutter". The actual app is native Android / Kotlin** (Gradle,
  Room, WorkManager, XML layouts, TensorFlow Lite). Treat "Flutter" in the pitch
  decks as aspirational/outdated. **Do not** assume a Flutter/Dart codebase.
- **Several engines from the pitch are not yet implemented as code**: DAL
  (Dynamic App Locker), UHE (User Health Engine), NAE (Nudge Architecture &
  Education) beyond the Learn screen, and the FSE/Central Server backends.
  See [`docs/09_status_and_roadmap.md`](docs/09_status_and_roadmap.md).

**What is actually built and working:** the **ASE** (Active Scanning Engine, a
6-layer message-analysis pipeline), the **POE** (Pattern Observation Engine, 20
correlation-based fraud detectors), the on-device **Policy + AI** decision engine,
a **Scan Center**, a **Learn** screen, and an **AI Chatbot** with voice.

## Documentation map

Read in this order for a full understanding:

| Doc | Contents |
|-----|----------|
| [`docs/01_project_overview.md`](docs/01_project_overview.md) | Product goal, the engine acronyms, threat model, design philosophy |
| [`docs/02_architecture.md`](docs/02_architecture.md) | Three-app ecosystem, package/module map, tech stack, threading model |
| [`docs/03_ase_pipeline.md`](docs/03_ase_pipeline.md) | The 6-layer ASE message pipeline (capture → filter → identity → URL → policy → AI) |
| [`docs/04_poe_engine.md`](docs/04_poe_engine.md) | Pattern Observation Engine, the 20 patterns, tiers, cloud escalation |
| [`docs/05_policy_and_ai.md`](docs/05_policy_and_ai.md) | Deterministic policy engine stages + two-tier on-device AI scorer |
| [`docs/06_data_model.md`](docs/06_data_model.md) | Room database: entities, DAOs, processing-status state machine |
| [`docs/07_ui_and_features.md`](docs/07_ui_and_features.md) | Activities, navigation, Scan Center, Learn, Chatbot |
| [`docs/08_build_and_config.md`](docs/08_build_and_config.md) | Gradle, API keys, permissions, assets, running the app |
| [`docs/09_status_and_roadmap.md`](docs/09_status_and_roadmap.md) | Implemented vs. planned; known TODOs; where to extend |
| [`docs/10_glossary.md`](docs/10_glossary.md) | Every acronym and domain term |

## Quick facts

- **Language / stack:** Kotlin, Android SDK, `minSdk 24`, `targetSdk 34`, `compileSdk 34`, JDK 17.
- **App id / namespace:** `com.example.finguard`.
- **Persistence:** Room (SQLite), database name `finguard_database`, schema version 6.
- **Background execution:** AndroidX WorkManager (chained `CoroutineWorker`s).
- **On-device AI:** Gemini Nano (via AICore) with MobileBERT INT8 (TFLite) fallback.
- **Cloud AI (POE escalation only):** Gemini 2.0 Flash-Lite REST API.
- **Voice/STT:** Sarvam AI streaming WebSocket (multilingual, in the chatbot).
- **Source size:** ~95 Kotlin files, ~13.7k LOC under `app/src/main/java`.

## Other in-repo references

- `poe_plan/` — the original design notes and mermaid diagrams for the POE
  (`poe_architecture.md`, `poe_implementation_plan.md`, `task.md`,
  `Designing Pattern Observation Engine.md`). Still largely accurate for POE.
- `documentation/scan_page.txt` — original design note for the Scan Center.
- `documentation/*.pdf` — the hackathon pitch decks (vision, not spec).
