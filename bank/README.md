# FinGuard Bank

A demo banking service for the SBI FinGuard ecosystem. It is the **system of
record for user credentials and money**, and the **enforcement point for the
DAL (Dynamic App & Service Locker)**: when ASE, POE, or the chatbot raises a
fraud signal, the FinGuard app calls this service to *freeze bank services*
(UPI / net-banking / transfers) server-side, while the DAL locks the matching
apps on the device.

- **Stack:** Next.js 14 (App Router, API routes + web UI in one), TypeScript,
  Tailwind. Storage: **Supabase / Postgres** (same style as `centralserver`).
- **Auth:** user registers at the bank (name + mobile) and gets an **account
  number**. The FinGuard app logs in with `account number → OTP` (OTP sent to
  the registered mobile). A signed session JWT is returned as the app credential.
  *Real device binding / refresh is a placeholder — see "Auth status" below.*
- **OTP:** pluggable provider; **mock by default** (prints the code to the
  server log, and echoes it in dev so you can test without an SMS gateway).
  Fast2SMS and Twilio drivers are included behind an env flag.

Location: `SBI_FinGuard/bank` (sibling of `centralserver` and `fse`).

---

## Quick start

```bash
cd bank
cp .env.example .env          # fill in Supabase URL + service role key
npm install
# 1) In the Supabase SQL editor, run db/schema.sql then db/seed.sql
npm run dev                   # http://localhost:4000
```

Open <http://localhost:4000>:

- **Log in** with a seeded account (`30000000001`). With the mock provider the
  OTP is shown on screen (dev mode) and printed to the server console.
- **Open account** to register a new customer and get an account number.
- **/admin** — enter `ADMIN_API_KEY` to list accounts and **lock/unlock**
  services (this simulates what the DAL does).

> The dev server runs on port **4000** so it doesn't clash with `centralserver`
> (8080) or the app's other tooling.

---

## Configuration (`.env`)

| Var | Purpose |
|-----|---------|
| `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY` | Postgres access (server-only). |
| `BANK_JWT_SECRET`, `BANK_JWT_TTL_SECONDS` | Sign/verify the app session token. |
| `OTP_PEPPER` | Mixed into OTP hashes before storage. |
| `OTP_PROVIDER` | `mock` (default), `fast2sms`, or `twilio`. |
| `OTP_LENGTH`, `OTP_TTL_SECONDS` | OTP shape + validity. |
| `OTP_EXPOSE_DEV` | `true` → mock returns the code in the API response. **Dev only.** |
| `FAST2SMS_API_KEY` | For `OTP_PROVIDER=fast2sms`. |
| `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_VERIFY_SERVICE_SID` | For `OTP_PROVIDER=twilio`. |
| `DAL_SERVICE_KEY` | Shared secret the DAL sends in `X-Service-Key` to lock/unlock. |
| `ADMIN_API_KEY` | Guards the `/admin` page and `/api/admin/*`. |

### Choosing an OTP provider

Start on `mock` (zero cost, no signup). To send real SMS, set `OTP_PROVIDER`
and the matching keys — no other code changes:

- **Fast2SMS** — Indian gateway, cheap with a small free tier. `OTP` route.
- **Twilio** — global, free trial credit (trial numbers have restrictions).

The provider interface lives in `lib/otp/provider.ts`; add a driver by
implementing `OtpProvider` and registering it in the factory.

---

## Data model (`db/schema.sql`)

| Table | Role |
|-------|------|
| `users` | Customer + associated `mobile_number` (OTP target). |
| `accounts` | `account_number`, `balance`, `status` (ACTIVE/FROZEN), `locked_services[]`. |
| `transactions` | Ledger; every credit/debit writes one row with `balance_after`. |
| `otp_codes` | Hashed OTPs (never plaintext), with expiry + attempt count. |
| `dal_events` | Audit log of every DAL lock/unlock and its source (ASE/POE/CHATBOT). |

Money movement goes through **atomic Postgres functions** (`bank_credit`,
`bank_debit`, `bank_transfer`) so lock checks, funds checks, and the balance
update happen in one transaction. A **debit is rejected** if the account is
`FROZEN`, the channel is in `locked_services`, or funds are insufficient.

---

## API reference

Base URL (dev): `http://localhost:4000`. All responses are
`{ ok: true, data }` or `{ ok: false, error: { code, message } }`.

### Auth (app-facing)

| Method | Path | Body | Notes |
|--------|------|------|-------|
| POST | `/api/auth/register` | `{ fullName, mobileNumber, email? }` | Creates user + account. Returns `accountNumber`. |
| POST | `/api/auth/request-otp` | `{ accountNumber }` | Sends OTP to the account's mobile. Mock echoes `devCode`. |
| POST | `/api/auth/verify-otp` | `{ accountNumber, otp }` | Returns `{ token, account, user }`. `token` is the app credential. |

### Banking (require `Authorization: Bearer <token>`)

| Method | Path | Body | Notes |
|--------|------|------|-------|
| GET | `/api/accounts/{accountNumber}` | — | Balance, status, locked services. |
| GET | `/api/accounts/{accountNumber}/transactions?limit=` | — | Ledger. |
| POST | `/api/accounts/{accountNumber}/credit` | `{ amount, channel?, description? }` | Incoming money (never blocked). |
| POST | `/api/accounts/{accountNumber}/debit` | `{ amount, channel?, description? }` | `423 SERVICE_LOCKED` if frozen/locked. |
| POST | `/api/transactions/transfer` | `{ from, to, amount, channel? }` | Session must own `from`. Atomic. |

Channels: `UPI`, `NETBANKING`, `CARD`, `IMPS`, `ATM`, `INTERNAL`.

### DAL (require `X-Service-Key: <DAL_SERVICE_KEY>`)

| Method | Path | Body | Notes |
|--------|------|------|-------|
| POST | `/api/dal/lock` | `{ accountNumber, services?, source, signalType?, reason?, mode?, durationHours? }` | Freeze services. `services` defaults to `["ALL"]`. `source` ∈ ASE/POE/CHATBOT/ADMIN/USER. |
| POST | `/api/dal/unlock` | `{ accountNumber, source, reason? }` | Release all locks → ACTIVE. |
| GET | `/api/dal/status?accountNumber=` | — | **True** lock state (reveals stealth) + recent events. Accepts DAL key **or** owner session. |

**Lock modes (`mode`):**

- `HARD` *(default)* — the visible "Protection Mode". A blocked debit returns
  `423 SERVICE_LOCKED` and the account GET shows the freeze.
- `STEALTH` — the **fake "network-down"** used for digital arrest. A blocked debit
  returns a generic `503 SERVICE_UNAVAILABLE` (no FinGuard fingerprint), and the
  account GET is **masked** to look completely normal — so a scammer coercing the
  victim just sees "the bank is down", not that FinGuard intervened. The true state
  is only visible via `/api/dal/status`. If `signalType` is `DIGITAL_ARREST`, mode
  defaults to `STEALTH`.

**Auto-expiry (`durationHours`):** stealth locks default to **24h** and clear
automatically (enforced in the DB on the next debit and via a device-side timer);
hard locks stay until released unless a duration is given.

`/api/dal/lock` returns `{ mode, expiresAt, recommendedAppLocks }` —
`recommendedAppLocks` (e.g. `["UPI_APPS","BANKING_APPS"]`) tells the device-side
DAL which app categories to lock to match the server freeze.

### Admin (require `X-Admin-Key: <ADMIN_API_KEY>`)

| Method | Path | Notes |
|--------|------|-------|
| GET | `/api/admin/accounts` | List all accounts. |
| POST | `/api/admin/lock` | `{ accountNumber, action: LOCK\|UNLOCK, services? }` — DAL simulation from the browser without exposing the service key. |

---

## How FinGuard integrates

### 1. App login (replaces the placeholder auth)

```
User opens FinGuard → enters bank account number
  → POST /api/auth/request-otp { accountNumber }         (OTP → registered mobile)
  → user enters OTP
  → POST /api/auth/verify-otp   { accountNumber, otp }    → { token }
  → app stores `token`; sends it as Authorization: Bearer on bank calls
```

This maps onto the app's dormant `AuthEntity`/`AuthDao` (doc 06): store
`userId`, the `token`, and `accountNumber`; wire a Retrofit client at the bank
base URL (mirroring `data/remote/ApiClient.kt`).

### 2. DAL lock trigger (the point of this service)

When the app decides to lock down (per doc 09, "DAL"):

- **ASE** writes `HALTED_FRAUD` on a message, **or**
- **POE** confirms a `CRITICAL` pattern (e.g. `DIGITAL_ARREST`), **or**
- the **chatbot** `AssistantOrchestrator` hits its CRITICAL safety net,

the app's `DalController.emergencyLock()` should:

1. Lock the financial/UPI **apps on the device** (its existing job), and
2. Call **`POST /api/dal/lock`** with `X-Service-Key`, e.g.

```json
{ "accountNumber": "30000000001", "services": ["ALL"],
  "source": "POE", "signalType": "DIGITAL_ARREST",
  "reason": "Authority-impersonation call correlated with transfer request" }
```

so money can't move even if the scammer bypasses the device lock. Release with
`POST /api/dal/unlock` once the user/guardian confirms safety.

> Keep `DAL_SERVICE_KEY` on the device secured (BuildConfig/secure storage) and
> off the client-side web bundle. The `/admin` page uses the **admin** key, not
> the DAL key, precisely so the browser never holds the service secret.

---

## Auth status / placeholders (per the request)

- **Session token** is a signed JWT but there is **no device binding, refresh
  rotation, or Supabase Auth** yet — it's the placeholder credential the app
  stores. Harden before real use.
- **Registration** is open (no KYC). Fine for the demo bank.
- **RLS** is not configured; the server uses the service role key and enforces
  ownership in the route guards (`lib/guard.ts`). Add RLS for production.

## Verification

`npx tsc --noEmit` and `npx next lint` are clean; `next build` compiles all 3
pages + 13 API routes. Runtime behaviour needs a configured Supabase project
(`SUPABASE_URL` + service role key) with `db/schema.sql` applied.

## Project layout

```
bank/
├─ app/
│  ├─ page.tsx            login / register UI
│  ├─ dashboard/page.tsx  balance, move money, transactions
│  ├─ admin/page.tsx      DAL simulation console
│  └─ api/…               auth, accounts, transactions, dal, admin routes
├─ lib/
│  ├─ supabase.ts db.ts   storage layer
│  ├─ auth.ts guard.ts    OTP hashing, session JWT, route guards
│  ├─ otp/                 pluggable providers (mock, fast2sms, twilio)
│  └─ http.ts util.ts types.ts
└─ db/  schema.sql seed.sql
```
