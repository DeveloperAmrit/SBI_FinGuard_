# 06 — Data Model (Room)

All persistence is local **Room/SQLite**. Database class:
`data/local/database/AppDatabase` — name `finguard_database`, **version 6**,
`fallbackToDestructiveMigration()` (⚠ schema changes wipe local data; there are no
migration scripts), `exportSchema = false`.

Registered entities: `CommunicationEntity`, `UrlEntity`, `SafeBrowsingCacheEntity`,
`PipelineLogEntity`, `PatternEntity`, `SenderProfileEntity`.
DAOs exposed: `communicationDao()`, `urlDao()`, `pipelineLogDao()`, `patternDao()`.

> **Note:** `AuthEntity` + `AuthDao` exist in `data/local/` for future JWT/device
> session storage (userId, access/refresh token, deviceId, sessionExpiry,
> lastSyncTime) but the `auth_data` table is **not** registered in `AppDatabase`'s
> `@Database(entities=…)` list — so it is currently dormant. Wire it in when the
> Central Server auth flow is built.

## `captured_communications` (`CommunicationEntity`)

The central record — one row per captured message/call. Drives the ASE pipeline;
the `processingStatus` column is effectively the inter-layer work queue.

| Field | Type | Notes |
|-------|------|-------|
| `id` | String (PK) | UUID |
| `type` | String | `CALL` \| `SMS` \| `SOCIAL_MEDIA` \| `EMAIL` |
| `platform` | String? | `TELECOM` \| `WHATSAPP` \| `INSTAGRAM` \| `GMAIL` … |
| `senderId` | String | phone / email / profile handle |
| `senderName` | String? | caller ID / notification title |
| `content` | String | main text |
| `contentUplink` | String? | user's voice transcript (calls) |
| `contentDownlink` | String? | remote party's voice transcript (calls) |
| `timestamp` | Long | epoch millis of capture |
| `processingStatus` | String | pipeline state (see below) |
| `isSuspicious` | Bool | set by L2 |
| `isHistoricallySuspicious` | Bool | sender has prior suspicious rows |
| `isContact` | Bool | set by L3 |
| `isFraud` | Bool | known/confirmed fraud → halts pipeline |
| `finalClassification` | String? | `SAFE` \| `SUSPICIOUS` \| `FRAUD` |
| `finalRiskScore` | Int | 0–100 |
| `centralSuspiciousId` | String? | link to remote suspicious DB row |
| `createdAt` | Long | row creation |

### `processingStatus` state machine (authoritative = what workers write)

```
PENDING ──L2 clean──────────► COMPLETED (SAFE)
   └────L2 suspicious──► FILTERED ──L3──► URL_SCANNED ──L4──► URL_SCANNED ──L5/L6──► COMPLETED
                              │ (central fraud)   (malicious URL)   (policy/AI fraud)
                              └──────────► HALTED_FRAUD ◄──────────────┘
```

The entity's doc-comment also lists `IDENTIFIED` and `NLP_ANALYZED` as possible
values, but the current workers **do not** write those — L3 jumps straight to
`URL_SCANNED`, and L5/L6 write `COMPLETED`/`HALTED_FRAUD`. Trust the worker code.

## `extracted_urls` (`UrlEntity`)

One row per URL found in a message. FK `messageId → captured_communications(id)`
(`ON DELETE CASCADE`), indexed on `messageId`.
Fields: `id` (PK UUID), `messageId`, `url`, `domain`, `scanStatus`
(`PENDING` \| `WHITELISTED` \| `MALICIOUS` \| `SCAN_SKIPPED_OFFLINE`;
doc also mentions `SCANNED_SAFE`), `centralSuspiciousId?`.

## `safe_browsing_cache` (`SafeBrowsingCacheEntity`)

URL-keyed cache of Google Safe Browsing verdicts. `url` (PK), `isSafe`, `timestamp`.
TTL 7 days (`604_800_000` ms) enforced in `UrlScannerWorker`.

## `detected_patterns` (`PatternEntity`)

POE output — one row per detected fraud *campaign*.
Key fields: `id` (PK UUID), `patternType` (matches `PatternType` enum name),
`confidence` (0..1), `severity` (`LOW`/`MEDIUM`/`HIGH`/`CRITICAL`),
`involvedSenderIds` / `involvedPlatforms` / `involvedMessageIds` (**JSON arrays**),
`timeWindowStartMs`/`timeWindowEndMs`, `evidenceSummary`,
`cloudAnalysisRequested`, `cloudAnalysisResult?` (JSON verdict),
`status` (`ACTIVE`/`ESCALATED`/`CONFIRMED`/`DISMISSED`), `reportedToCentral`,
`createdAt`/`updatedAt`. Dedup key: `patternType` + `involvedMessageIds`.

## `sender_profiles` (`SenderProfileEntity`)

Denormalized behavioural node per sender (POE graph). `senderId` (PK),
`platforms` (JSON), `firstSeenMs`/`lastSeenMs`, `totalMessages`,
`suspiciousCount`, `fraudCount`, `dominantEntityClaim?`, `dominantIntents?` (JSON),
`escalationVelocity` (suspicious/hour), `isContact`, `updatedAt`.
Pruned when inactive >60 days with no suspicious/fraud history.

## `pipeline_logs` (`PipelineLogEntity`)

Structured live log for the ASE Monitor UI. `id` (autogen PK), `timestamp`,
`layer` (`CAPTURE`/`L2_FILTER`/`L3_IDENTITY`/`L4_URL`/`L5_POLICY`/`L6_AI`/`SYSTEM`),
`level` (`DEBUG`/`INFO`/`WARN`/`ERROR`), `message`, `metadata?`.
Written via `util/PipelineLogger`; capped (prune keeps newest 500).

## DAO cheat-sheet

- **`CommunicationDao`** — batch getters by status (`getPendingBatch`,
  `getFilteredBatch`, `getUrlScannedBatch`), `getCommunicationById`,
  `countSuspiciousRecordsForSender`, plus `Flow` observers for suspicious/
  historically-suspicious/fraud lists (used by dashboards).
- **`UrlDao`** — `getPendingUrlsBatch`, `getFirstUrlForMessage`, `updateUrl`,
  Safe Browsing cache get/insert.
- **`PatternDao`** — active/all pattern `Flow`s, `findExistingPattern` (dedup),
  `getPatternsNeedingCloudAnalysis` (0.60–0.95), `getHighConfidenceActivePatterns`
  (≥0.95), sender-profile upserts/queries, prune helpers.
- **`PipelineLogDao`** — insert, `observeAll`/`observeByLayer`, `getRecent`,
  `clearAll`, `pruneOldEntries`.

## Migration warning

Because of `fallbackToDestructiveMigration()`, **any entity change requires bumping
the `version` and will erase the user's local DB on upgrade.** For production,
replace this with proper `Migration` objects before shipping real user data.
