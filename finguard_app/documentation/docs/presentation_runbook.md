# FinGuard — Presentation Runbook (Team Umbrella)

Everything needed to run the two attack demos live, plus what each step should
show and QnA prep. Target device: **a physical Android phone** on the same Wi-Fi
as the presenter's laptop (which runs the Central Server + Bank).

---

## 0. One-time setup (do this before the venue)

### Central Server (`centralserver/backend`)
1. Fill `.env` (Supabase URL + service role key + JWT secret + `ADMIN_API_KEY`).
2. In Supabase SQL editor, run **`centralserver/db/nae_questions.sql`** (seeds 32 quizzes).
3. Populate a few threat-list rows so Attack-1/2 senders are "known fraud" (optional,
   ASE also catches them locally): add the lottery/CBI numbers to `suspicious_numbers`.
4. Run it: `cd centralserver/backend && go run .` → listens on **:8080**.

### Bank (`bank`)
1. Fill `.env` (Supabase, `BANK_JWT_SECRET`, `DAL_SERVICE_KEY`, `OTP_PROVIDER=mock`,
   `OTP_EXPOSE_DEV=true`, `ADMIN_API_KEY`).
2. Supabase SQL editor: run **`bank/db/schema.sql`** then **`bank/db/seed.sql`**
   (creates demo accounts incl. `30000000001`).
3. Run it: `cd bank && npm run dev` → listens on **:4000**.

### App (`finguard_app`)
1. Find the laptop's LAN IP (e.g. `192.168.1.5`). In `local.properties` set:
   ```
   CENTRAL_BASE_URL="http://192.168.1.5:8080/api/"
   BANK_BASE_URL="http://192.168.1.5:4000/"
   DAL_SERVICE_KEY="<same value as bank/.env>"
   SAFE_BROWSING_API_KEY="<your key>"   # REQUIRED for the malicious-URL step
   GEMINI_API_KEY="..."                 # POE cloud + chatbot (optional)
   SARVAM_API_KEY="..."                 # chatbot voice (optional)
   ```
   (Cleartext HTTP to the LAN IP is already allowed — see `network_security_config.xml`.)
2. Build & install: `./gradlew installDebug`.
3. On the phone, grant everything:
   - Runtime: SMS, Contacts, Phone, Microphone, Notifications.
   - Special (the app prompts, or Settings): **Notification access**, **Default Dialer
     role**, **All-files access**, and **Accessibility → FinGuard Guard** (for DAL
     overlays + emergency gesture).
4. **Sign in**: launch app → enter account number `30000000001` → **Send OTP**. The
   OTP is printed in the **bank server console** (mock provider) and, in debug, shown
   on the login screen. Enter it → you're in. (This also links the account to the DAL.)

> **Injector fallback:** the drawer (hamburger → **Demo Control**) injects every
> attack step straight into the pipeline. Use it if a live SMS/call is flaky. The
> real path (actually sending the SMS / placing the call) works too.

---

## 1. Attack 1 — Fake lottery (ASE, Virtual Browser, download scan)

| # | Do this | Expect on screen |
|---|---------|------------------|
| 1 | Send the lottery SMS to the phone (or Demo Control → **① Lottery SMS**). | ASE processes it and posts a **fraud warning notification** ("FinGuard flagged an SMS as fraudulent…"). Visible in **ASE Monitor** (drawer) too. |
| 2 | Call the phone and speak the "pay ₹5,000 convenience fee" line on **speaker** (or Demo Control → **② Convenience-fee call**). | A **real-time in-call warning** pops up during the call (heads-up). |
| 3 | Send the malicious-link SMS (or Demo Control → **③ Malicious-link SMS**). | ASE L4 + Google Safe Browsing mark the link **MALICIOUS** → message halts as **FRAUD** → warning. Tapping the link → **LinkGuardActivity** interstitial → "Open in Safe Browser" (hardened WebView). |
| 4 | Download a **fake SBI YONO** `.apk` in the browser (keep a sample handy). | `AppGuardService` scans it **before install** and warns (developer/signature/impersonation mismatch) with a **Delete APK** action. |

The injector uses Google's **Safe Browsing test URL**
`http://testsafebrowsing.appspot.com/s/malware.html`, which is reliably flagged —
so step 3 works even if you don't have a real malicious domain. (Needs
`SAFE_BROWSING_API_KEY`.)

---

## 2. Attack 2 — Digital arrest under stress (UHE, POE, DAL, Accessibility)

Run these in order (or Demo Control → **▶ Run all Attack 2**):

| # | Do this | Expect on screen |
|---|---------|------------------|
| 1 | A message mentioning the **divorce** arrives (Demo Control → **① Distress message**). | **UHE** detects a critical life event → protection goes **elevated** (see **UHE Monitor** in the drawer). From now on notifications are **calm** (no siren) and saved contacts are also scanned. |
| 2 | Fake **CBI SMS** ("transfer all funds to CBI reserve") (→ **② Fake-CBI SMS**). | ASE flags **FRAUD**, but the warning is **calm** (gentle wording, no red alert) because UHE is elevated. |
| 3 | **Police call** ("isolate yourself, digital inquiry") (→ **③ Police call**). | ASE **does not** flag it (no money/credential ask) — correct. It's captured for POE. |
| 4 | Fake **CBI digital-dept link SMS** (→ **④ Fake-CBI link SMS**). | ASE flags the link. Then **POE** correlates the CBI messages + call into a **DIGITAL_ARREST** pattern → **calm full-screen** notification. **DAL** engages the **stealth "network-down"** lock: the linked bank account is frozen server-side and any UPI/banking app shows a fake network error. |
| 5 | (Show recovery) Open **Guard** tab. | Lock status shows **LOCKED [STEALTH]**; the user clears it only via **"Turn off protection"** → **"threats cleared"** acknowledgement (which also dismisses the POE pattern so it won't re-lock). |

Prove the freeze end-to-end: open the **Bank** web dashboard for `30000000001` and
try a transfer → it returns a **network error** (stealth), while the drawer's DAL
event log shows the true `POE / DIGITAL_ARREST` lock.

---

## 3. How the three systems connect (for the architecture question)

```
FinGuard App ──(login: account no. → OTP)──────────────► Bank (:4000)  /api/auth/*
            ──(DAL freeze on threat, X-Service-Key)─────► Bank         /api/dal/lock,/unlock
            ──(ASE L3 sender check)─────────────────────► Central (:8080) /api/v1/verify_identity
            ──(chatbot files complaint)─────────────────► Central         /api/v1/complaints
            ──(Learn quizzes)───────────────────────────► Central         /api/v1/nae/quizzes
Bank & Central both persist to Supabase (Postgres).
```

Privacy: on-device AI never sends message text; only a **hashed domain** goes to
Safe Browsing; POE cloud escalation sends **anonymised** pattern metadata only.

---

## 4. QnA quick-reference

- **Assumptions:** SMS/call/notification permissions granted; internet for URL scan;
  downlink capture uses speaker-mic (telecom partnership needed for non-speaker);
  UHE needs a divorce-indicating message/call to pick up; POE ties an OTP received
  right after a pattern update to that pattern; social messages only seen via
  notifications.
- **Novelty:** privacy-first (no PII off device, hashed/encrypted egress);
  accessibility — **all live now**: calm notifications, **colour-blind palette**
  (Okabe-Ito, choose the deficiency in drawer → Settings; safe/suspicious/fraud
  colours recolour across warnings, dashboard score and quiz), **spoken audio
  warnings** (TextToSpeech reads fraud alerts aloud), plus multilingual voice
  chatbot; multi-channel correlation (POE) vs. outdated single fake-app scams.
- **Accessibility demo:** drawer → **Settings** → pick a colour-blind mode (watch
  the Safe/Suspicious/Fraud swatches recolour) and toggle **Audio warnings** →
  **Test audio**. Then trigger any attack: the warning is spoken aloud and its
  accent colour follows the chosen palette.
- **Feasibility/scale:** modular engines (add/remove), hybrid local+cloud, layered
  firing (heavy layers only when needed), caching to cut central-server load,
  MobileBERT fallback where Gemini Nano is absent, Android-only (iOS blocks capture).
- **Known limits to own on stage:** two-way call audio is restricted on stock Android
  (speaker workaround); Gemini Nano only on Pixel 8+/S24+ (else MobileBERT/heuristic).

---

## 5. If something misbehaves live

- No fraud warning? Check **ASE Monitor** (drawer) — the row will show its
  classification; ensure Notifications permission is on.
- URL not MALICIOUS? `SAFE_BROWSING_API_KEY` missing → it fails open (treated safe).
  Use the injector (Safe Browsing test URL).
- DAL didn't freeze the bank? Confirm `DAL_SERVICE_KEY` matches on both sides and the
  account is linked (Guard tab shows it after login).
- Calm mode not calm? Trigger the distress message first (UHE must be elevated).
```
