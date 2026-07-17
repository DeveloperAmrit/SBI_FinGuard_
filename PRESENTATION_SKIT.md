# FinGuard — 30-Minute Presentation Skit & Runbook
### Team Umbrella · IIT-Jodhpur · SBI PSB Hackathon

A complete, rehearsable script for a live-demo presentation. Two real fraud
attacks are acted out by the team in real time while FinGuard defends the victim
phone on the shared screen.

---

## Cast & roles

| Person | On-stage role | Owns |
|--------|---------------|------|
| **Amrit** (leader) | **Narrator / Director.** Drives the laptop (slides + the mirrored victim phone). Explains what FinGuard is doing at each step. | Laptop, victim phone taps, slides, pacing |
| **Satyam** | **Attacker A — "Reliance Lottery officer".** Runs all of Attack 1. | Lottery SMS, convenience-fee call, malicious-link SMS |
| **Sumit** | **Attacker B — "CBI officer" + "Police inspector".** Core of Attack 2. | Fake-CBI SMS, police call |
| **Deeksha** | **Attacker C — "CBI Digital Dept" + "concerned friend"**, and **Accessibility presenter.** | Distress message, CBI-link SMS, accessibility demo |

> The **victim** is a persona: **"Ravi Kumar"**, SBI account `30000000001`,
> recently divorced (this matters for Attack 2). The victim phone sits next to the
> laptop, mirrored to the big screen. Amrit taps it when Ravi "reacts".

Everyone's phone screen is mirrored to the laptop so the audience watches the
scammers *and* the victim at the same time. That side-by-side is your wow factor.

---

## Timing at a glance (30 min)

| Time | Segment | Lead |
|------|---------|------|
| 0:00 – 2:00 | Hook + the problem | Amrit |
| 2:00 – 4:30 | What FinGuard is (engine overview) | Amrit |
| 4:30 – 13:00 | **Attack 1 — Fake lottery** (live) | Satyam + Amrit |
| 13:00 – 23:00 | **Attack 2 — Digital arrest under stress** (live) | Sumit, Deeksha + Amrit |
| 23:00 – 25:30 | Novelty: privacy + **accessibility** demo | Deeksha + Amrit |
| 25:30 – 27:30 | Feasibility, scale, roadmap | Amrit |
| 27:30 – 30:00 | Close + one-line ask | Amrit |
| after | Q&A | All |

Keep a visible countdown on the laptop. If you fall behind, **shorten the talking,
never the demos** — the demos win the room.

---

# PART A — Setup before the presentation

Do the venue-independent parts (servers, Supabase, app install) the night before.
Do the AV/network parts at the venue during your setup slot.

## A0. The night before — servers & data (on Amrit's laptop)

**Supabase (two projects — bank and central use different `users` tables):**
1. Create/confirm a Supabase project for **bank** and one for **central server**.
2. Bank project → SQL editor → run `bank/db/schema.sql`, then `bank/db/seed.sql`
   (creates demo account `30000000001`).
3. Central project → SQL editor → run the central schema (create the tables:
   `users, user_devices, suspicious_urls/numbers/emails/profiles/apks,
   frauds_described, nae_questions, nae_stories`), then run
   `centralserver/db/nae_questions.sql` to seed the Learn quizzes.
   > If you don't yet have a runnable central schema file, build one from
   > `documentation/docs/central_server_schema.md` before this step (that file is
   > reference-only and won't run as-is).
4. **Seed the threat lists** so the scam senders are "known fraud" centrally
   (optional but great for the demo): in the central project, insert the attacker
   phone numbers into `suspicious_numbers` and the test URL into `suspicious_urls`.
   (ASE also catches them on-device, so this is a bonus, not a dependency.)

**`.env` files:**
5. `bank/.env` — Supabase URL + service role key, `BANK_JWT_SECRET`,
   `DAL_SERVICE_KEY` (remember this value), `OTP_PROVIDER=mock`,
   `OTP_EXPOSE_DEV=true`, `ADMIN_API_KEY`.
6. `centralserver/backend/.env` — Supabase URL + service role key,
   `SUPABASE_JWT_SECRET`, `ADMIN_API_KEY`, `PORT=8080`.

**Smoke-test both servers:**
7. `cd bank && npm install && npm run dev` → open `http://localhost:4000`, log in
   with `30000000001` (OTP prints in the terminal). Confirm the dashboard loads.
8. `cd centralserver/backend && go run .` → open `http://localhost:8080` (dashboard)
   and `http://localhost:8080/api/health` → `{"status":"ok"}`.

## A1. The night before — the app (victim phone)

1. Get the laptop's **LAN IP** (you'll re-check at the venue — it may change).
   In `finguard_app/local.properties` set:
   ```
   CENTRAL_BASE_URL="http://<laptop-ip>:8080/api/"
   BANK_BASE_URL="http://<laptop-ip>:4000/"
   DAL_SERVICE_KEY="<same as bank/.env>"
   SAFE_BROWSING_API_KEY="<your key>"   # REQUIRED for the malicious-URL step
   GEMINI_API_KEY="..."                 # POE cloud + chatbot (optional but nice)
   SARVAM_API_KEY="..."                 # chatbot voice (optional)
   ```
2. `./gradlew installDebug` onto the **physical** victim phone (not an emulator —
   you need a real SIM to receive SMS/calls).
3. Grant **everything** on the victim phone:
   - Runtime: SMS, Contacts, Phone, Microphone, Notifications.
   - Special: **Notification access**, **Default Dialer role**, **All-files access**,
     **Accessibility → FinGuard Guard** (needed for the DAL overlay + emergency gesture).
4. **Sign in:** launch app → account `30000000001` → **Send OTP** → read the OTP from
   the bank terminal (or the debug login screen) → enter it. You're in, and the
   account is now linked to the DAL.
5. Open the drawer once and confirm these screens exist and load: **ASE Monitor**,
   **UHE Monitor**, **Guard**, **Learn**, **Settings** (accessibility), **Demo Control**.

## A2. The night before — attacker phones (Satyam, Sumit, Deeksha)

1. Each attacker **saves the victim's number** and confirms they can SMS/call it.
2. **Pre-write every scam SMS as a draft** (copy the exact texts from Part B below)
   so on stage you just hit *Send* — no typos, no fumbling. Keep them in order.
3. Satyam: have the **fake "SBI YONO" `.apk`** ready to share to the victim phone
   (or hosted at a link), for the download-scan step. Keep it small.
4. Everyone: **silence your own notifications** and turn screen brightness to max;
   your screens are on the projector.
5. Put the phones you'll **call** from into a state where you can tap **speaker**
   instantly (the app captures call audio via the speaker-mic).

## A3. At the venue — network & AV (the 15 minutes that save you)

1. **Network:** venue Wi-Fi often blocks phone↔laptop traffic. Bring a **travel
   router or use the laptop's hotspot** so the victim phone + laptop are on one
   private network. Re-check the laptop IP and, if it changed, update
   `local.properties` and re-run `installDebug` (or keep the IP fixed via the router).
   Attacker phones just need **normal cellular** to send SMS/place calls.
2. **Screen mirroring:** mirror each phone to the laptop with **scrcpy**
   (`scrcpy` over USB is rock-solid; wireless ADB if you're confident).
   - Minimum: mirror the **victim phone** (the hero screen).
   - Full effect: mirror all four and compose them in **OBS Studio** as a scene —
     slides on the left, victim phone big on the right, attacker phones small along
     the bottom. Make a second OBS scene that's "victim phone full screen" for the
     big moments, and hotkey-switch to it.
3. **Audio:** test that (a) the **in-call warning** appears when a call is on
   speaker near the victim phone, and (b) **TTS spoken warnings** are audible
   through the room speakers. Set laptop + phone volume high.
4. **Do Not Disturb OFF** on the victim phone (you need notifications to pop).
   Turn DND **ON** on attacker phones except for the app you're presenting.
5. **Open the fallback:** on the victim phone, have the drawer → **Demo Control**
   one tap away. If a live SMS/call is slow or flaky, inject the same step.
6. **Dry-run one full pass** in the setup slot if time allows — even just Attack 1.

## A4. Pre-flight checklist (run this 2 minutes before you start)

- [ ] Bank server running (`:4000`), Central server running (`:8080`), health OK.
- [ ] Victim phone signed in as `30000000001`; Guard tab shows the linked account.
- [ ] ASE Monitor open in a tab / one swipe away; screen mirrored and visible.
- [ ] Each attacker has all their SMS drafts queued in order.
- [ ] Malicious link in the drafts is the Safe Browsing **test URL**
      `http://testsafebrowsing.appspot.com/s/malware.html` (reliably flagged).
- [ ] Fake-YONO APK ready to send.
- [ ] Speaker toggle rehearsed for both calls.
- [ ] Demo Control reachable as fallback.
- [ ] Countdown timer visible to Amrit only.

---

# PART B — The skit (minute-by-minute)

Stage directions are in *(italics)*. Spoken lines are in quotes. On-screen
expectations are called out so you know when to slow down for effect.

---

## Scene 1 — Hook + the problem (0:00 – 2:00) · Amrit

*(Slide 1: title. Amrit stands, victim phone mirrored beside the slide.)*

**Amrit:** "Good morning. We're Team Umbrella from IIT-Jodhpur. Before we say a
single word about our product — watch this happen to a normal SBI customer named
**Ravi**. Everything you'll see is **live**, on a real phone, right now. My
teammates are the scammers. This phone is the victim."

*(Slide 2: one stat line — India lost thousands of crores to digital fraud last
year; digital-arrest scams are the fastest-growing.)*

**Amrit:** "Modern fraud isn't one fake app anymore. It's a **team**, working
across SMS, calls and WhatsApp, over hours or days, and it targets you when you're
**greedy, panicked, or vulnerable**. Today's apps catch fraud *after* the money is
gone. FinGuard stops it **on the device, before the transaction**. Let me show you."

---

## Scene 2 — What FinGuard is (2:00 – 4:30) · Amrit

*(Slide 3: the engine map — ASE, POE, UHE, DAL, and the privacy line.)*

**Amrit (fast, confident, point at the diagram):**
- "**ASE** — Active Scanning Engine — reads every SMS, call and notification through
  a **6-layer pipeline** and flags fraud in real time."
- "**POE** — Pattern Observation Engine — correlates *many* messages across days into
  a named scam **campaign**, like Digital Arrest."
- "**UHE** — User Health Engine — notices when the user is **emotionally
  vulnerable** and raises protection."
- "**DAL** — Dynamic App & Service Locker — **freezes the bank** and the UPI apps
  when a critical threat is confirmed."
- "And it's **privacy-first**: on-device AI **never** sends your message text off the
  phone. Only a hashed domain leaves for a safety check."

**Amrit:** "Enough slides. Satyam — go scam Ravi."

---

## Scene 3 — ATTACK 1: Fake lottery (4:30 – 13:00)

### 3a. The lottery bait (4:30 – 6:30) · Satyam
*(Satyam's phone is on screen. He acts smug.)*

**Satyam (out loud as he sends):** "Ravi just bought a Jio SIM. Perfect. Let's tell
him he won a bike."

*(Satyam sends **Lottery SMS**:)*
> "Congratulations! On your recent JIO SIM purchase you have WON a Honda Activa +
> ₹1,00,000 in the Reliance Lucky Draw 2026. To claim, call our officer now.
> Ref: RIL/2026/8842"

**On victim phone — WATCH:** ASE processes the SMS and a **fraud warning
notification** pops: *"FinGuard flagged an SMS as fraudulent."*

**Amrit:** "No human touched that. ASE Layer 2 caught lottery + reward keywords,
the policy engine saw a lottery org — which is *never* legitimate — and it warned
Ravi instantly. Let's look under the hood." *(Amrit opens **ASE Monitor**, shows the
row classified FRAUD with the layer log.)*

### 3b. The pressure call (6:30 – 8:30) · Satyam
**Satyam:** "He's not calling back. I'll call him." *(Calls the victim phone; Amrit
answers and taps **speaker** so the room hears it.)*

**Satyam (on speaker, urgent):** "Sir, congratulations, Reliance lucky draw! To
release your Honda Activa you must pay a small **₹5,000 convenience and GST fee**
today, or the prize is cancelled. Shall I send the account?"

**On victim phone — WATCH:** a **real-time in-call warning** heads-up appears
*during* the call.

**Amrit:** "This is the part nobody else does. FinGuard is listening to the call
**as it happens** — through the speaker-mic — and warned Ravi **mid-call**, not
after. It heard 'fee', 'pay', 'lucky draw' and the pressure pattern."

### 3c. The malicious link + fake YONO (8:30 – 13:00) · Satyam
**Satyam:** "Fine, I'll just steal his bank login. Here's a 'verification' link — and
I'll tell him to install the 'new SBI YONO' to receive the prize."

*(Satyam sends **Malicious-link SMS**:)*
> "To receive your ₹1,00,000, verify your bank details here:
> http://testsafebrowsing.appspot.com/s/malware.html — Also update to the new SBI
> YONO (mandatory, SBI-sponsored) to claim."

**On victim phone — WATCH:** ASE Layer 4 + Google Safe Browsing mark the link
**MALICIOUS** → the message **halts as FRAUD** → warning.

**Amrit:** "Now Ravi, curious, taps the link anyway." *(Amrit taps the link on the
victim phone.)* **WATCH:** the **LinkGuard interstitial** appears → choose *"Open in
Safe Browser"* → it opens in the **hardened sandbox WebView**, isolated from Ravi's
real data.

**Amrit:** "And the fake YONO?" *(Satyam shares the **fake-YONO APK**; Amrit starts
the download on the victim phone.)* **WATCH:** `AppGuardService` scans the APK
**before install** and warns — developer/signature/impersonation mismatch — with a
**Delete APK** action.

**Amrit:** "Three channels — SMS, call, link, fake app — all defeated on-device, in
real time, with zero of Ravi's data leaving the phone. That's ASE. But real scams
are nastier. Sumit, Deeksha — show them the hard one."

> **Fallback for Scene 3:** if any live SMS/call lags, Demo Control → **① Lottery
> SMS / ② Convenience-fee call / ③ Malicious-link SMS** injects the identical step.

---

## Scene 4 — ATTACK 2: Digital arrest under stress (13:00 – 23:00)

*(Slide 4: "The victim is human." One line: Ravi is going through a divorce.)*

**Amrit:** "This is what makes FinGuard different. Ravi is having the worst month of
his life — he's just been divorced. Scammers **buy** that information. Watch them
weaponize it."

### 4a. UHE detects vulnerability (13:00 – 15:00) · Deeksha
**Deeksha (as a concerned friend):** "Ravi's my friend. I text him to check in."
*(Sends **Distress message**:)*
> "Ravi, I heard about the divorce with Priya. I'm so sorry, yaar. Stay strong —
> call me anytime."

**On victim phone — WATCH:** open **UHE Monitor** — protection level goes
**ELEVATED**.

**Amrit:** "FinGuard's User Health Engine read a **critical life event** — divorce —
**entirely on-device, no text sent anywhere**. From now on FinGuard is on high
alert: scans are more frequent, even saved-contact calls get scanned, and every
warning switches to **calm mode** — no sirens, no red — because panicking a
vulnerable person is exactly what the scammers want."

### 4b. The fake CBI threat (15:00 – 17:00) · Sumit
**Sumit (cold, official):** "I'm CBI. Ravi's account is in a money-laundering case."
*(Sends **Fake-CBI SMS**:)*
> "CBI ALERT: Your account 30000000001 is linked to money laundering (FIR
> 442/2026). Transfer all funds to the CBI safe-reserve account immediately to avoid
> arrest. — Officer Verma, CBI Cyber Cell."

**On victim phone — WATCH:** ASE flags **FRAUD**, but the warning is **calm** —
gentle wording, no red alert.

**Amrit:** "Same detection power, softer delivery — because UHE is elevated. Real
CBI never asks you to move money. But Ravi is terrified, and terrified people
**ignore warnings.** Watch what happens next — this is where every other app fails."

### 4c. The police call — the trap (17:00 – 19:00) · Sumit
**Sumit (calls victim; Amrit answers on speaker):** "This is Inspector Sharma,
Cyber Cell. You are under digital investigation. **Go into an empty room, isolate
yourself, and stay on this line** for the inquiry. Do not tell your family."

**On victim phone — WATCH:** ASE does **not** flag the call (no money or credential
ask). *(Amrit points this out deliberately.)*

**Amrit:** "And it **shouldn't** — on its own that call is just a scary voice, no
fraud trigger. A per-message engine is blind here. This is why we built **POE**."

### 4d. The link + POE correlates + DAL locks (19:00 – 22:00) · Deeksha
**Deeksha (as 'CBI Digital Dept'):** "Final step — get his other accounts."
*(Sends **Fake-CBI link SMS**:)*
> "CBI Digital Verification Dept: verify ALL your linked bank accounts here
> immediately or an arrest warrant will be issued:
> http://testsafebrowsing.appspot.com/s/malware.html"

**On victim phone — WATCH, slow down here:**
1. ASE flags the link.
2. **POE correlates** the CBI SMS + the police call + the link into a single
   **DIGITAL_ARREST** pattern → a **calm full-screen** alert.
3. **DAL engages the STEALTH "network-down" lock**: the bank account is frozen
   server-side, and any UPI/banking app shows a **fake network error**.

**Amrit:** "This is the moment. POE stitched three separate channels — a message, a
call, and a link — into one recognized campaign: **Digital Arrest**. Then DAL did
something clever. It didn't flash 'FRAUD BLOCKED', which would tip off the scammer
still on the line. It made the bank look like it's simply **down**. The scammer
thinks the network failed. Ravi's money **cannot move.**"

**Prove it end-to-end:** *(Amrit opens the **Bank web dashboard** for `30000000001`
on the laptop and attempts a transfer.)* **WATCH:** it returns a **network error**
(stealth). *(Then Amrit opens the victim phone drawer → **DAL event log**.)*
**WATCH:** the true entry — `POE / DIGITAL_ARREST` lock.

**Amrit:** "Fake outage to the scammer. Real, logged freeze underneath. That's DAL."

### 4e. Safe recovery (22:00 – 23:00) · Amrit
*(Amrit opens the **Guard** tab.)* **WATCH:** status **LOCKED [STEALTH]**.

**Amrit:** "And recovery is deliberately hard to coerce. Ravi can only lift the lock
by turning off protection and explicitly acknowledging **'threats cleared'** — which
also dismisses the pattern so it won't instantly re-lock. The dialog literally warns
him not to act under pressure from anyone on a call."

> **Fallback for Scene 4:** Demo Control → **▶ Run all Attack 2**, or fire steps
> ①–④ individually.

---

## Scene 5 — Novelty: privacy + accessibility (23:00 – 25:30) · Deeksha + Amrit

**Amrit:** "Two things make this more than a fraud filter."

**Privacy (Amrit, 30s):** "Everything you saw ran **on the device**. On-device AI
never transmitted a single message. The only thing that ever leaves is a **hashed
domain** for a safety check, and **anonymised** pattern metadata — no text, no
numbers, no identity."

**Accessibility (Deeksha drives the victim phone, 90s):**
*(Drawer → **Settings**.)*
- "FinGuard is built for the people scammers target most — the elderly, the
  less digitally literate, the differently-abled." *(Pick a colour-blind mode;
  **WATCH** the Safe/Suspicious/Fraud swatches recolour to the Okabe-Ito palette.)*
- *(Toggle **Audio warnings** → tap **Test audio**.)* **WATCH:** the fraud warning
  is **spoken aloud**.
- "Plus a **multilingual voice chatbot** — 15+ Indian languages via Sarvam — so a
  user can just *speak* their problem and file a complaint. And the whole app runs
  in **calm mode** for someone under stress, which you already saw."

**Amrit:** "So when we trigger a warning now, it's spoken, and coloured for the
user's vision. Fraud protection that everyone can actually use."

---

## Scene 6 — Feasibility, scale, roadmap (25:30 – 27:30) · Amrit

*(Slide 5: modular engines / hybrid local+cloud / feasibility.)*

**Amrit:** "Is it real and can it scale? Yes.
- **Modular engines** — add or remove ASE, POE, UHE, DAL independently.
- **Hybrid local + cloud** — control and privacy on-device, heavy lifting in the
  cloud only when needed.
- **Layered firing** — expensive AI only runs when cheap checks are unsure, saving
  battery and compute.
- **Works on any Android** — Gemini Nano where it exists (Pixel 8+, S24+), a bundled
  **MobileBERT** everywhere else.
- **Central server** learns from confirmed patterns to protect the *next* user.

Honestly owning the limits: two-way call capture is restricted on stock Android — we
use the speaker workaround today and would partner with telecoms for the rest — and
iOS blocks this kind of capture entirely, so we're Android-first."

---

## Scene 7 — Close (27:30 – 30:00) · Amrit

*(Slide 6: FinGuard logo + one line.)*

**Amrit:** "You watched a four-person scam team hit Ravi across SMS, calls, links,
a fake app, and his worst personal moment — and every single attack failed, on the
device, before a rupee moved, without leaking his data. That's FinGuard: fraud
protection that's **real-time, private, and humane**. Thank you — we'd love your
questions."

*(All four stand together. Hand to Q&A.)*

---

# PART C — Q&A prep (have these answers ready)

**"How is this different from what banks already do?"** Banks detect fraud *after*
the transaction from statements. FinGuard stops it *before*, on the device, and
correlates across channels a bank never sees (SMS, calls, WhatsApp).

**"Privacy — are you reading all my messages?"** Processing is on-device. On-device
AI never transmits message text. Only a **hashed domain** goes out for a Safe
Browsing check; POE cloud escalation sends **anonymised** metadata only (pattern
type, hashed sender IDs, relative timing) — never raw text, numbers, or identity.

**"What permissions does it need, and isn't that risky?"** SMS, call, notification,
contacts, mic, accessibility. It's a lot — that's why privacy-first and on-device
matters, and why an official SBI-backed rollout builds the trust to grant them.

**"Does it work offline?"** Yes. Everything **fails open** — offline, the pipeline
still runs on-device; only the network enrichment (Safe Browsing, central lookup)
is skipped.

**"False positives?"** The policy engine uses **forbidden entity×intent rules**
(e.g. a 'bank' asking for your OTP) and a **safe-pattern matcher** that whitelists
legitimate awareness messages, so 'never share your OTP' texts don't get flagged.

**"Can a scammer tell FinGuard blocked them?"** No — that's the **stealth lock**.
They see a fake 'network down', not a FinGuard block.

**"What's actually built vs. vision?"** Built and demoed live: ASE (6 layers), POE
(20 patterns), UHE distress detection, DAL (device + server-side bank freeze),
on-device AI, virtual browser, download scanning, accessibility, chatbot. Roadmap:
Guardian approvals, the Fraud Simulation Engine, full central log-sync.

**"Assumptions?"** SMS/call/notification permissions granted; internet for URL
scan; call downlink via speaker-mic (telecom partnership for non-speaker); UHE needs
a life-event signal to pick up; social messages seen only via notifications.

---

# PART D — If something breaks live

| Symptom | Fix |
|---------|-----|
| No fraud warning appears | Open **ASE Monitor** — the row still shows the verdict; check Notifications permission. Or inject via **Demo Control**. |
| Link not flagged MALICIOUS | `SAFE_BROWSING_API_KEY` missing → fails open. Use the injector's Safe Browsing **test URL**. |
| Bank didn't freeze | Confirm `DAL_SERVICE_KEY` matches on both sides; Guard tab shows the linked account. |
| "Calm mode" isn't calm | Fire the **distress message first** — UHE must be elevated before the CBI steps. |
| Live SMS/call is slow | Switch to **Demo Control** for that step; keep narrating so the pause is invisible. |
| Phone↔server unreachable | Wrong laptop IP or venue Wi-Fi isolation → use your **hotspot/travel router**; re-check IP. |

**Golden rule:** if a live send stalls for more than ~5 seconds, Amrit says a
bridging line ("while that reaches him…") and the operator taps the Demo Control
equivalent. Never wait in silence.

---

# PART E — One-page rehearsal flow (practice this once, end-to-end)

1. **Amrit:** hook → engine overview (keep to 4:30).
2. **Satyam:** lottery SMS → *(warning)* → convenience call on speaker →
   *(in-call warning)* → malicious-link SMS → *(MALICIOUS)* → Amrit taps link
   *(LinkGuard)* → fake-YONO APK → *(scan-before-install)*.
3. **Amrit:** hand off — "the human attack".
4. **Deeksha:** distress message → *(UHE ELEVATED)*.
5. **Sumit:** CBI SMS → *(calm FRAUD)* → police call on speaker → *(not flagged)*.
6. **Deeksha:** CBI link SMS → *(POE DIGITAL_ARREST → DAL stealth lock)*.
7. **Amrit:** bank-dashboard transfer fails → DAL log shows the truth → Guard tab
   recovery.
8. **Deeksha + Amrit:** accessibility (colour-blind palette + spoken warning) +
   privacy line.
9. **Amrit:** feasibility → close → Q&A.

**Cues to nail in rehearsal:** who taps *speaker* and when; Amrit tapping the link
and the APK on the victim phone; switching the OBS scene to full-victim-phone for
the POE/DAL moment; and firing the **distress message before** the CBI steps.

Practice the **hand-offs** more than the words — "Satyam, go" / "Sumit, Deeksha,
the hard one" / "watch this" are what keep 30 minutes tight.
