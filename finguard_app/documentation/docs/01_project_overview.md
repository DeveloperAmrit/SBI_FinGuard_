# 01 — Project Overview

## The goal

FinGuard aims to stop **financial fraud at the device/environment level, before a
transaction completes**, rather than detecting fraud after the fact from bank
statements. It targets the modern Indian fraud landscape where scams are
**multi-channel** (a scammer combines WhatsApp messages, fake SMS "bank credit"
alerts, and VoIP calls over several days) and **psychologically driven** (they
exploit panic, authority, greed, loneliness and urgency).

Design values from the pitch that shape the code:

- **Offline-first / edge processing.** The device should protect the user even
  with no network. Most detection runs on-device; the network is used only for
  best-effort enrichment (Google Safe Browsing, central fraud lookups, cloud AI
  second opinions). Every network step *fails open* — if offline, the pipeline
  continues rather than blocking.
- **Decentralised threat processing.** Instead of streaming all user data to the
  cloud, specialised on-device engines handle their own domain: ASE for
  networking/messaging, POE for behavioural correlation.
- **Privacy.** On-device AI inference (Gemini Nano / MobileBERT) never transmits
  message text. The one cloud-AI path (POE escalation) sends only **anonymised**
  pattern metadata — no raw text, phone numbers, or emails.
- **Accessibility & the vulnerable.** The vision prioritises elderly, disabled and
  less digitally-literate users (voice UI, multilingual chatbot, colour-blindness
  theming, guardian approvals). Only part of this is built today (chatbot + voice).

## The engines (product vocabulary)

The pitch defines a family of engines. Here is each one and its **implementation
status in this repo**:

| Acronym | Name | Purpose | Status in code |
|---------|------|---------|----------------|
| **ASE** | Active Scanning Engine | Real-time scan of SMS, calls, notifications, URLs, apps, documents | ✅ Implemented (6-layer pipeline) — see [03](03_ase_pipeline.md) |
| **POE** | Pattern Observation Engine | AI/heuristic correlation across messages/time to catch ~20 complex scams (e.g. Digital Arrest) | ✅ Implemented — see [04](04_poe_engine.md) |
| **Policy Engine** | Deterministic Policy Engine | Entity+intent rule engine that decides fraud vs. escalate-to-AI | ✅ Implemented (ASE Layer 5) — see [05](05_policy_and_ai.md) |
| **AI Risk Scorer** | ASE Part 2 | On-device LLM/BERT scoring for ambiguous messages | ✅ Implemented (ASE Layer 6) — see [05](05_policy_and_ai.md) |
| **MLE** | Monitoring & Logging Engine | Data pipeline + local cache + reporting to Central Server | ◑ Partial: local structured logging (`PipelineLogger` → `pipeline_logs`) and a placeholder central reporting client exist; full sync layer not built |
| **DAL** | Dynamic App Locker | Freeze financial apps on high-risk threats (overlays, malicious APK) | ✗ Not implemented (vision only) |
| **UHE** | User Health Engine | Detect user emotional/life distress and raise protection level | ✗ Not implemented (vision only) |
| **NAE** | Nudge Architecture & Education | Cyber Hygiene Score, gamified stories/quizzes | ◑ Partial: **Learn** screen with quizzes/short videos exists; scoring/gamification not wired |
| **FSE** | Fraud Simulation Engine | Cloud-sent fake scam calls/SMS to train users | ✗ Not implemented (separate cloud service, not in this repo) |
| **CS / CSM** | Central Server / Manager | Cloud backend + DB (Supabase/MongoDB/RedShift) and JWT auth | ✗ Not implemented (external; app has a Retrofit client stub pointing at a placeholder URL) |

> When adding features, prefer to slot them into the existing ASE/POE structure.
> The unbuilt engines (DAL/UHE/NAE/FSE) are greenfield — see
> [09_status_and_roadmap.md](09_status_and_roadmap.md).

## Threat model (what the app looks for)

The keyword lists, entity categories, intents and the 20 POE patterns are all
built around **Indian financial-fraud typologies**, including:

- **Digital Arrest** — fake CBI/ED/police video calls demanding transfer to a
  "safe account".
- **Fake KYC / re-KYC** — "your account will be blocked, update KYC now".
- **Impersonation of authorities** — CBI, ED, NIA, Income Tax, TRAI/DoT, Customs,
  courts.
- **Impersonation of institutions** — SBI/YONO, RBI, NPCI, banks, UPI apps
  (Paytm/PhonePe/GPay), NBFCs, mutual funds, crypto exchanges, job portals.
- **Task/work-from-home scams, lottery/KBC, crypto/Ponzi, romance baiting,
  SIM swap, QR-code receive-money scams, screen-sharing (AnyDesk/TeamViewer)
  remote-access scams, fake loan apps, electricity-disconnection, deepfake
  family emergencies, marketplace overpayment, ATM stranger card swap, UPI
  refund-pull, fake reward points, customs parcel extortion.**

These map directly to `AseFilter` keyword groups, `EntityCategory`/`ScamIntent`
enums (Layer 5), and the `PatternType` enum (POE). See the respective docs.

## Representative end-to-end scenarios (from the pitch)

- **Digital Arrest:** POE correlates authority-impersonation keywords across a
  call + WhatsApp → (vision) alerts DAL to freeze financial apps. *Today:* POE
  raises a CRITICAL notification; DAL freeze is not yet implemented.
- **Elderly large transfer:** UHE triggers a Guardian approval flow. *Today:* not
  implemented.
- **Gamified learning:** FSE sends a fake "lottery won" SMS; dodging it awards
  Cyber Hygiene points. *Today:* Learn screen exists; FSE + scoring not wired.
