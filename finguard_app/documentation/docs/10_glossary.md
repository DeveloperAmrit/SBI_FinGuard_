# 10 — Glossary

## Engines & product acronyms

- **ASE — Active Scanning Engine.** The per-message 6-layer analysis pipeline
  (capture → filter → identity → URL → policy → AI). Built. See [03](03_ase_pipeline.md).
- **POE — Pattern Observation Engine.** Correlates many messages into named fraud
  campaigns (20 patterns). Built. See [04](04_poe_engine.md).
- **DAL — Dynamic App Locker.** Freezes financial apps on high-risk threats.
  Not built (vision).
- **UHE — User Health Engine.** Detects user emotional/life distress to raise
  protection. Not built (vision).
- **NAE — Nudge Architecture & Education.** Gamified cyber-hygiene (score, stories,
  quizzes). Partial (Learn screen only).
- **FSE — Fraud Simulation Engine.** Cloud service that sends simulated scam
  calls/SMS to train users. Not built; external.
- **MLE — Monitoring & Logging Engine.** Local logging + threat-cache + central
  sync. Partial (local logging only).
- **CS — Central Server / CSM — Central Server Manager.** Cloud backend + DB +
  auth. Not built; app has a Retrofit stub.
- **Cyber Hygiene Score.** A 0–100 gamified security score for the user (NAE).
  Not implemented.
- **Guardian Protocol / 2-step approval.** Elderly/child large-transaction approval
  by a linked guardian (UHE/accessibility). Not implemented.

## Technical terms

- **Layer 1–6 (L1–L6).** The ASE stages: L1 capture, L2 keyword filter, L3 identity,
  L4 URL scan, L5 policy engine, L6 on-device AI. L5+L6 run in one worker.
- **`processingStatus`.** The `captured_communications` column that acts as the
  inter-layer work queue: `PENDING → FILTERED → URL_SCANNED → COMPLETED`, or
  `HALTED_FRAUD`.
- **Fail open.** When a network/API step can't run (offline/error), the pipeline
  continues (or whitelists) rather than blocking — chosen for offline resilience.
- **Short-circuit.** Ending the pipeline early: a clean L2 result → `COMPLETED/SAFE`;
  a malicious URL or confirmed fraud → `HALTED_FRAUD`.
- **`FraudPattern`.** The POE interface every pattern implements
  (`evaluate(PatternContext): PatternMatch?`). Deterministic, side-effect-free.
- **`PatternContext`.** Read-only DB snapshot passed to patterns.
- **`SenderProfile` / escalation velocity.** Per-sender behavioural node; velocity =
  suspicious messages per hour (higher = more aggressive scammer).
- **`ClaimedIdentity` / `EntityCategory`.** Who a message claims to be (bank, CBI,
  customs…), from the policy engine's entity extractor.
- **`ScamIntent` / `DetectedIntent`.** What a message wants the user to do
  (share OTP, send money, install remote app…).
- **`AiInputSignals` / `AiRiskResult`.** Structured input to and output from the L6
  AI scorer (score 0–1, riskLevel LOW/MEDIUM/HIGH, model used).
- **Cloud escalation.** POE sending *anonymised* borderline patterns (confidence
  0.60–0.95) to Gemini Flash-Lite for a second opinion.

## External services / models

- **Google Safe Browsing** (via Play Services SafetyNet) — URL threat lookup (L4).
- **Gemini Nano** — on-device LLM via Android AICore (L6 primary tier).
- **MobileBERT INT8** — quantized on-device TFLite model (L6 fallback tier).
- **Gemini 2.0 Flash-Lite** — cloud LLM REST API (POE escalation only).
- **Sarvam AI** — multilingual streaming speech-to-text (chatbot voice input).

## Data typology (Indian fraud) — quick reference

Digital Arrest, Fake/Re-KYC, Vishing, SIM swap, Screen-sharing (AnyDesk/
TeamViewer) remote-access, QR receive-money, UPI refund-pull, Customs parcel,
Electricity disconnection, Deepfake family emergency, Fake customer care,
Task/WFH scam, Lottery/KBC, Crypto/Ponzi, Marketplace overpayment, Fake loan app,
Romance/matrimonial baiting, Fake reward points, ATM stranger card swap.
These map to `PatternType` (POE) and the entity/intent enums (policy engine).
