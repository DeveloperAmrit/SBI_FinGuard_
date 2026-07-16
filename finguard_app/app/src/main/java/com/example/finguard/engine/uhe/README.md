# UHE — User Health Engine (`engine/uhe/`)

Privacy-first, **fully on-device, 100% rule-based** pipeline that turns one piece
of user-associated text into a structured *vulnerability context*. It never
warns the user, blocks anything, or persists raw text — it only estimates how
vulnerable the user currently appears so other engines can raise their
protection sensitivity.

**No ML model.** Detection is entirely regex / keyword based, like the ASE
Layer-5 policy engine — deterministic, explainable, and identical on every
device. (An earlier TFLite model was removed because on-device correctness and
reliability matter more here than nuance.)

```
text
 │  Layer 1  input collection      (caller supplies text; wired to ASE SMS + social)
 ▼
Layer 0  CRITICAL life-event detector  → UheLifeEventDetector   (regex)
 │   if a high-distress event is found → force HIGH, done.
 ▼   (otherwise)
Layer 3  situation understanding
 │   entity   → UheEntityExtractor   (regex)
 │   intent   → UheTextRules         (keyword)
 │   emotion  → UheTextRules         (keyword) + negation correction
 │   boost    → entity→intent boosting for multi-intent
 │   → Layer3Result
 ▼
Layer 4  policy engine → UhePolicyEngine  (rule-based 0–100 scoring)
 │   → VulnerabilityContext
 ▼
UheContextHolder   (latest context, in-memory only)
```

## Critical life events (always HIGH)

`UheLifeEventDetector` runs first and forces **HIGH** vulnerability for any of
these, independent of everything else — this is the UHE's core job:

| Category | Example triggers (EN + Hinglish) |
|----------|----------------------------------|
| Loss of life | "father passed away/out", "died", "no more", "guzar gaye", "nahi rahe" |
| Divorce | "divorce", "talaq", "filing for divorce" |
| Breakup | "breakup", "broke up", "she left me", "dumped", "chod diya" |
| Financial loss | "lost all my money", "bankrupt", "huge loss", "loan default", "kangaal" |
| Fired / job loss | "fired", "laid off", "terminated", "naukri chali gayi", "nikal diya" |
| Job rejection | "got rejected", "didn't get the job", "not selected", "placement nahi hua" |
| Loss of property | "house burned", "robbed", "lost my home", "chori ho gayi" |

Any match ⇒ score floored to **75/100 → HIGH**.

## Public API

```kotlin
val ctx = UheEngine.getVulnerabilityContext(context, "my father passed away")
// ctx.distressScore = 0..100, ctx.level = LOW/MEDIUM/HIGH, ctx.detectedFactors = [...]

// Other engines can read the latest state cheaply:
if (UheContextHolder.isElevated) { /* apply higher protection sensitivity */ }
```

## Files

| File | Layer | Role |
|------|-------|------|
| `UheModels.kt` | — | Enums + data contracts (`VulnerabilityContext`, `Layer3Result`, …). |
| `UheLifeEventDetector.kt` | 0 | **Authoritative** regex detector for critical high-distress life events → forces HIGH. |
| `UheEntityExtractor.kt` | 3 | Regex entity extraction (employment/finance/relationship/loss/health). |
| `UheTextRules.kt` | 3 | Keyword intent/emotion + negation + severity. |
| `UhePolicyEngine.kt` | 4 | Rule-based vulnerability scoring (0–100, bands). |
| `UheEngine.kt` | 0–4 | Orchestrator: critical-first, then rule-based Layer 3 → Layer 4. |
| `UheContextHolder.kt` | — | In-memory holder of the latest context. |

## Privacy

* Raw text is used only transiently inside `getVulnerabilityContext` and is
  never stored or attached to `VulnerabilityContext`.
* All analysis is on-device regex — nothing leaves the phone, no model files.
* Downstream engines see structured signals only (intents, emotion, score).
* `UheContextHolder` is in-memory, so emotional state resets on process death.

## Input wiring

`DataCaptureRepository.captureAndTrigger` taps UHE for `type == "SMS"` or
`"SOCIAL_MEDIA"` only (calls and email excluded), fire-and-forget on a
background scope so the ASE fraud pipeline is never delayed. To also analyse the
user's own chatbot messages, call `UheEngine.getVulnerabilityContext(ctx, text)`
from `engine/assistant/`.

## Live monitor

`ui/UheLogsActivity` streams the pipeline stages (CAPTURE → ENTITY → SITUATION →
POLICY) with severity dots. Reachable from the dashboard "UHE Health Monitor"
button and the drawer. "Inject Distress" / "Inject Normal" push sample text
through the pipeline.

## Tests

`app/src/test/.../uhe/UheEngineTest.kt` — JVM tests for the life-event detector
(every critical category → HIGH), the policy engine, the entity extractor, and
the rule layer. All components are pure (no Android `Context`), so they run in
plain unit tests.
