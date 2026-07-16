# 05 — Policy Engine (L5) + On-Device AI (L6)

Both live behind a single ASE worker (`PolicyEngineWorker`) and a single entry
point: `DeterministicPolicyEngine.evaluateWithAi(context, message, urlEntity)`.
Part 1 (deterministic policy) tries to reach a confident verdict cheaply; only if
it returns **inconclusive** does Part 2 (AI) run.

## Part 1 — Deterministic Policy Engine (Layer 5)

Package: `engine/policy/`. It is a staged pipeline (all deterministic, unit-tested):

```
Raw text
  ↓ Stage 1  TextNormalizer.normalize()      strip invisibles, fold homoglyphs, lowercase
  ↓ Stage 2  EntityExtractor.extract()        → ClaimedIdentity? (who the msg claims to be)
  ↓ Stage 3  IntentExtractor.extract()        → List<DetectedIntent> (what it wants you to do)
  ↓ Stage 4  ContextExtractor                 → ExtractedContext (url trust, contact, platform…)
  ↓ Stage 5  PolicyKnowledgeBase              forbidden (entity × intent) rules
  ↓ Stage 6  SafePatternMatcher               bypass awareness/education messages (anti-FP)
  ↓ Stage 7  PolicyMatchEngine / DecisionEngine → PolicyEngineResult
```

Result enum `PolicyEngineResult`: `HIGH_CONFIDENCE_FRAUD`, `AI_SUSPICIOUS`,
`AI_SAFE`, `UNKNOWN`.

### Stage 2 — Entities (`EntityCategory`)

The institutions/authorities a scammer impersonates. Categories:
`BANK, POLICE, CBI, RBI, GOVERNMENT` (Income Tax, UIDAI/Aadhaar, EPFO, Customs,
TRAI, IRCTC, Passport), `LEGAL` (ED, NIA, Supreme/High Court, NCDRC), `DELIVERY,
TELECOM` (Jio/Airtel/Vi/BSNL), `UPI_PAYMENT` (Paytm/PhonePe/GPay/CRED),
`ECOMMERCE` (Amazon/Flipkart), `INSURANCE` (LIC/Star Health), `TECH_SUPPORT,
MUTUAL_FUND` (Groww/Zerodha/Upstox/…), `NBFC` (Bajaj/Muthoot/IIFL),
`CRYPTO_EXCHANGE` (WazirX/CoinDCX/ZebPay), `JOB_PORTAL` (Naukri/LinkedIn/…),
`LOTTERY_ORG` (always illegitimate), `UNKNOWN`.
A hit yields `ClaimedIdentity(category, name)`.

### Stage 3 — Intents (`ScamIntent`)

What the message is trying to make the user do:
`SHARE_OTP, SHARE_CVV, SHARE_UPI_PIN, SHARE_CARD_NUMBER, SHARE_PIN,
SHARE_PASSWORD, SHARE_BANK_DETAILS, SHARE_PERSONAL_INFO, SEND_MONEY,
INSTALL_REMOTE_APP, INSTALL_APK, CRYPTO_PAYMENT, CLICK_LINK, CALL_NUMBER, SCAN_QR,
KYC_UPDATE, GIFT_CARD, LOTTERY_CLAIM, INVESTMENT_FRAUD, JOB_SCAM, LOAN_FRAUD`.
Each hit yields `DetectedIntent(intent, matchedKeyword)`.

### Stages 5–7 — Rules & decision

`PolicyKnowledgeBase` encodes **forbidden (entity × intent) combinations** — e.g. a
message claiming to be a *bank* that asks you to *share your OTP/CVV* is a policy
violation, because legitimate banks never do that. `SafePatternMatcher` prevents
false positives on legitimate awareness/education texts ("never share your OTP…").
The decision engine combines violations + context (untrusted URL boosts, unknown
sender, known fraud) into the final `PolicyEngineResult`. A firm violation →
`HIGH_CONFIDENCE_FRAUD` (no AI needed). Ambiguous → `UNKNOWN`, forwarded to AI.

The worker logs which rule fired (`RULE_1_KNOWN_FRAUD_SENDER`,
`RULE_2_MALICIOUS_URL`, `RULE_3_SAFE_PATTERN`, `RULE_4_ENTITY_FORBIDDEN_INTENT`,
`RULE_5_CONTEXT_BOOST`, `RULE_6_FALLTHROUGH → L6_AI`).

> **Key design point:** the AI is **not** a bare text classifier. The deterministic
> stages produce structured signals (entity, intents, url/contact context) that are
> handed to the AI as `AiInputSignals`, so the model reasons over *structured
> evidence*, not just raw text.

## Part 2 — On-Device AI Risk Scorer (Layer 6)

Package: `engine/ai/`. Entry point `AiRiskScorer.analyze(context, normalizedText,
claimedIdentity, detectedIntents, extractedContext)` — only invoked when Part 1
returns `UNKNOWN`. Two-tier with graceful fallback:

```
AiRiskScorer.analyze()
   │
   ├─ GeminiNanoAnalyzer.isAvailable()?  (Android 14+ AICore: Pixel 8+/Galaxy S24+)
   │      YES → GeminiNanoAnalyzer.analyze()   "gemini-nano"
   │             (on timeout/error ↓)
   └─ NO  → MobileBertAnalyzer.analyze()        "mobilebert-int8"
              (model asset missing ↓)
           → pure heuristic fallback            "heuristic-fallback"
```

- **`GeminiNanoAnalyzer`** — wraps Android AICore; runs Gemini Nano fully on-device.
  Zero APK-size cost (OS ships the model). Structured prompt = normalized text +
  claimed entity + detected intents + context. Times out to Tier 2 on error.
- **`MobileBertAnalyzer`** — quantized MobileBERT INT8 via TFLite. Model +
  vocab are app assets: `assets/mobile_bert_int8.tflite` (~100 MB) and
  `assets/mobile_bert_vocab.txt`. Loaded lazily and memory-mapped by
  `AiModelLoader` (thread-safe, graceful null if missing → heuristic path).
- **Heuristic fallback** — scores from intent/URL/contact signals alone
  (`AiInputSignals.contextConfidenceBoost`), so the app always produces a result.

### Output (`AiRiskResult`)

`{ score 0..1, riskLevel, modelUsed, confidence, reasoning, signals }`.
Thresholds (`AiRiskLevel.fromScore`): `≥0.70 HIGH`, `≥0.40 MEDIUM`, `<0.40 LOW`.
`AiInputSignals` also defines `HIGH_RISK_INTENTS` (OTP/CVV/UPI-PIN/PIN/password
sharing, remote-app install, crypto payment, lottery claim, investment fraud) that
add weight.

### Privacy guarantee

All L6 inference is **on-device**; the normalized text and signals never leave the
phone. (The only cloud-AI call in the whole app is POE's *anonymised* escalation —
see [04](04_poe_engine.md).)

## How L5/L6 combine into the final classification

`DeterministicPolicyEngine.evaluateWithAi` returns a `FinalPolicyOutput` whose
`decision` the worker persists (see [03](03_ase_pipeline.md) table):
`HIGH_CONFIDENCE_FRAUD → FRAUD/HALTED_FRAUD`, `AI_SUSPICIOUS → SUSPICIOUS`,
`AI_SAFE → SAFE`, else `SAFE`.

## Testing

JVM unit tests exist for the deterministic side (no Android/AI needed):
`app/src/test/java/com/example/finguard/engine/policy/` — `TextNormalizerTest`,
`EntityExtractorTest`, `IntentExtractorTest`, `ContextExtractorTest`,
`PolicyKnowledgeBaseTest`, `SafePatternMatcherTest`, `PolicyMatchEngineTest`,
`DeterministicPolicyEngineTest`. Run with `./gradlew testDebugUnitTest`.
When changing entity/intent keyword lists or rules, update these tests.
