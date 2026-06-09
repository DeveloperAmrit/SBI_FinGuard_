# POE Architecture Diagrams

## 1. End-to-End Pipeline: ASE → POE → Output

This is the full system view. ASE scans individual messages; POE correlates them into patterns.

```mermaid
flowchart TB
    subgraph CAPTURE["📡 Capture Layer"]
        SMS["SMS Receiver"]
        CALL["Call Monitor"]
        NOTIF["Notification Capture<br/>(WhatsApp, Email, etc.)"]
    end

    subgraph ASE["🔍 ASE — Active Scanning Engine (Per-Message)"]
        L1["L1: Ingestion"]
        L2["L2: Keyword Filter"]
        L3["L3: Identity Check<br/>(contacts + central DB)"]
        L4["L4: URL Scanner<br/>(Safe Browsing)"]
        L5["L5: Policy Engine<br/>(Entity + Intent + Rules)"]
        L6["L6: AI Risk Scorer<br/>(Gemini Nano / MobileBERT)"]
        L1 --> L2 --> L3 --> L4 --> L5 --> L6
    end

    subgraph DB["💾 Room Database"]
        COMM[("captured_communications<br/>━━━━━━━━━━━━━━━━<br/>isSuspicious ✓<br/>isFraud ✓<br/>isHistoricallySuspicious ✓<br/>finalClassification<br/>finalRiskScore")]
        SENDER[("sender_profiles<br/>━━━━━━━━━━━━━━━━<br/>suspiciousCount<br/>fraudCount<br/>escalationVelocity<br/>platforms (JSON)<br/>dominantEntityClaim")]
        PATTERNS[("detected_patterns<br/>━━━━━━━━━━━━━━━━<br/>patternType<br/>confidence<br/>severity<br/>involvedSenderIds<br/>involvedMessageIds<br/>status<br/>cloudAnalysisResult")]
    end

    subgraph POE["🧠 POE — Pattern Observation Engine (Multi-Message Correlation)"]
        direction TB
        TRIGGER{"Trigger"}
        CGB["CorrelationGraphBuilder<br/>━━━━━━━━━━━━━━━━<br/>Queries DB → builds<br/>PatternContext snapshot"]
        PM["PatternMatcher<br/>━━━━━━━━━━━━━━━━<br/>Runs 20 FraudPatterns<br/>against PatternContext"]
        SCORER["PoeScorer<br/>━━━━━━━━━━━━━━━━<br/>Adjusts confidence<br/>(sender history, velocity,<br/>cross-platform, recency)"]
        DEDUP["Deduplication<br/>━━━━━━━━━━━━━━━━<br/>Skip if same pattern +<br/>same messages exist"]
        ROUTE{"Route by<br/>Confidence"}

        TRIGGER --> CGB --> PM --> SCORER --> DEDUP --> ROUTE
    end

    subgraph OUTPUT["📤 Output Layer"]
        ALERT["🔔 PoeNotificationManager<br/>━━━━━━━━━━━━━━━━<br/>CRITICAL → Full-screen alarm<br/>HIGH → Priority notification<br/>MEDIUM → Standard notification"]
        CLOUD["☁️ CloudEscalationManager<br/>━━━━━━━━━━━━━━━━<br/>Gemini Flash-Lite API<br/>(anonymized prompt)<br/>Confirms or dismisses"]
        DASH["📊 Dashboard UI<br/>━━━━━━━━━━━━━━━━<br/>Pattern list + detail<br/>Evidence summary<br/>Dismiss / Report"]
        CENTRAL["🌐 CentralReportingClient<br/>━━━━━━━━━━━━━━━━<br/>(Placeholder)<br/>Reports confirmed fraud<br/>to central server"]
    end

    %% Capture → ASE
    SMS --> L1
    CALL --> L1
    NOTIF --> L1

    %% ASE → DB
    L6 -->|"writes processed<br/>messages"| COMM

    %% ASE → POE trigger
    L6 -->|"chains reactive<br/>PoeWorker"| TRIGGER

    %% Periodic trigger
    WM["⏰ WorkManager<br/>Every 6 hours"] -->|"periodic<br/>full scan"| TRIGGER

    %% POE reads DB
    CGB -->|"reads flagged<br/>messages"| COMM
    CGB -->|"reads/writes<br/>profiles"| SENDER

    %% POE writes DB
    DEDUP -->|"inserts new<br/>patterns"| PATTERNS

    %% Routing
    ROUTE -->|"confidence ≥ 0.6"| ALERT
    ROUTE -->|"confidence < 0.6"| CLOUD
    ROUTE -->|"all detections"| DASH

    %% Cloud → DB
    CLOUD -->|"updates verdict<br/>& confidence"| PATTERNS

    %% Dashboard reads DB
    PATTERNS -->|"Flow observation"| DASH

    %% Confirmed → Central
    DASH -->|"user confirms"| CENTRAL

    style CAPTURE fill:#1a1a2e,stroke:#16213e,color:#e0e0ff
    style ASE fill:#0f3460,stroke:#16213e,color:#e0e0ff
    style DB fill:#1a1a2e,stroke:#533483,color:#e0e0ff
    style POE fill:#533483,stroke:#e94560,color:#fff
    style OUTPUT fill:#1a1a2e,stroke:#e94560,color:#e0e0ff
```

---

## 2. On-Device Pattern Evaluation (Internals)

How each pattern evaluates against the `PatternContext` snapshot — all on-device, no network.

```mermaid
flowchart LR
    subgraph INPUT["PatternContext (Snapshot)"]
        direction TB
        SUSP["suspiciousMessages<br/>ASE: isSuspicious=true"]
        FRAUD["fraudMessages<br/>ASE: isFraud=true"]
        HIST["historicallySuspicious<br/>sender has prior history"]
        RECENT["recentMessages<br/>ALL msgs in lookback window"]
        PROFILES["senderProfiles<br/>aggregated per-sender stats"]
        DSTATE["deviceState<br/>WiFi / Call / Location"]
    end

    subgraph REGISTRY["PatternRegistry (20 Patterns)"]
        direction TB

        subgraph T1["Tier 1: Urgent (Reactive)"]
            P2["FakeKycPattern<br/>⏱ 10min"]
            P6["ScreenSharingPattern<br/>⏱ 30min"]
            P17["VishingPattern<br/>⏱ 10min"]
            P10["SimSwapPattern<br/>⏱ 15min"]
            P7["QrCodeScamPattern<br/>⏱ 15min"]
            P11["PublicWifiBankingPattern<br/>⏱ 15min"]
        end

        subgraph T2["Tier 2: Medium (Reactive + Periodic)"]
            P1["DigitalArrestPattern<br/>⏱ 1h"]
            P3["ElectricityDisconnectPattern<br/>⏱ 1h"]
            P4["DeepfakeFamilyPattern<br/>⏱ 30min"]
            P8["FakeCustomerCarePattern<br/>⏱ 1h"]
            P9["UpiRefundPullPattern<br/>⏱ 2h"]
            P13["FakeRewardPointsPattern<br/>⏱ 2h"]
            P15["MarketplaceOverpaymentPattern<br/>⏱ 2h"]
            P16["LotteryKbcPattern<br/>⏱ 2h"]
            P20["AtmStrangerPattern<br/>⏱ 30min"]
        end

        subgraph T3["Tier 3: Slow-Burn (Periodic Only)"]
            P5["CustomsParcelPattern<br/>⏱ 14d"]
            P12["TaskScamPattern<br/>⏱ 7d"]
            P14["CryptoPonziPattern<br/>⏱ 14d"]
            P18["FakeLoanAppPattern<br/>⏱ 7d"]
            P19["RomanceBaitingPattern<br/>⏱ 30d"]
        end
    end

    subgraph EVAL["Each Pattern's evaluate()"]
        direction TB
        FILTER["1. Filter relevant msgs<br/>by type, time window,<br/>sender, keywords"]
        CORRELATE["2. Correlate signals<br/>cross-message,<br/>cross-platform"]
        SCORE["3. Compute raw<br/>confidence 0.0-1.0"]
        MATCH["4. Return PatternMatch<br/>or null"]
        FILTER --> CORRELATE --> SCORE --> MATCH
    end

    subgraph ADJUST["PoeScorer Adjustments"]
        direction TB
        B1["+0.15 sender has prior fraud"]
        B2["+0.10 cross-platform pattern"]
        B3["+0.07 high escalation velocity"]
        B4["-0.20 sender is in contacts"]
        B5["+0.05 detected within 1 hour"]
    end

    INPUT --> REGISTRY
    REGISTRY --> EVAL
    EVAL -->|"raw PatternMatch"| ADJUST
    ADJUST -->|"adjusted PatternMatch"| RESULT["Final PatternMatch<br/>confidence: 0.0-1.0"]

    style INPUT fill:#1a1a2e,stroke:#533483,color:#e0e0ff
    style REGISTRY fill:#0f3460,stroke:#16213e,color:#e0e0ff
    style T1 fill:#e94560,stroke:#e94560,color:#fff
    style T2 fill:#c06c00,stroke:#c06c00,color:#fff
    style T3 fill:#16213e,stroke:#16213e,color:#e0e0ff
    style EVAL fill:#533483,stroke:#e94560,color:#fff
    style ADJUST fill:#1a1a2e,stroke:#533483,color:#e0e0ff
```

---

## 3. Cloud Escalation Flow (Borderline Matches)

Only triggered when on-device confidence is < 0.6 AND internet is available.

```mermaid
sequenceDiagram
    participant POE as PoeOrchestrator<br/>(on-device)
    participant EB as EvidenceBundler<br/>(on-device)
    participant CEM as CloudEscalationManager<br/>(on-device)
    participant API as Gemini Flash-Lite<br/>(cloud API)
    participant DB as Room DB<br/>(on-device)

    Note over POE: Pattern detected<br/>confidence = 0.48

    POE->>DB: Insert PatternEntity<br/>status = "ACTIVE"
    POE->>CEM: escalate(patternEntity)

    CEM->>CEM: Check internet connectivity
    alt No Internet
        CEM-->>DB: Queue for retry<br/>(cloudAnalysisRequested = false)
        Note over CEM: Will retry on next<br/>periodic scan
    else Internet Available
        CEM->>EB: buildCloudPrompt(match)
        Note over EB: ━━ Privacy Stripping ━━<br/>• Hash sender IDs (SHA-256)<br/>• Strip raw message text<br/>• Replace timestamps with<br/>  relative offsets (T+0, T+5m)<br/>• Remove phone/email/handles<br/>━━━━━━━━━━━━━━━━━<br/>Sends ONLY:<br/>Pattern type, signal labels,<br/>temporal gaps, intent labels,<br/>platform types
        EB-->>CEM: anonymized prompt (~200 tokens)

        CEM->>DB: Update status → "ESCALATED"<br/>cloudAnalysisRequested = true

        CEM->>API: POST /v1beta/models/<br/>gemini-2.0-flash-lite<br/>:generateContent
        Note over API: Input: anonymized<br/>evidence prompt<br/><br/>Output: JSON verdict

        API-->>CEM: {"verdict":"FRAUD",<br/>"reasoning":"...",<br/>"adjusted_confidence": 0.82}

        alt verdict = "FRAUD"
            CEM->>DB: Update status → "CONFIRMED"<br/>confidence = 0.82<br/>cloudAnalysisResult = JSON
            CEM->>POE: Trigger CRITICAL notification
        else verdict = "SAFE"
            CEM->>DB: Update status → "DISMISSED"<br/>cloudAnalysisResult = JSON
        else verdict = "UNCERTAIN"
            CEM->>DB: Keep status "ESCALATED"<br/>cloudAnalysisResult = JSON
            Note over CEM: Will re-evaluate on<br/>next periodic scan<br/>with more data
        end
    end
```

---

## 4. Data Flow: Room DB Tables

How the three core tables relate and feed each other.

```mermaid
erDiagram
    captured_communications {
        String id PK "UUID"
        String type "CALL / SMS / SOCIAL_MEDIA / EMAIL"
        String platform "TELECOM / WHATSAPP / INSTAGRAM..."
        String senderId "phone / email / handle"
        String content "message body"
        String contentUplink "user's voice (calls)"
        String contentDownlink "remote voice (calls)"
        Long timestamp "epoch ms"
        String processingStatus "PENDING → COMPLETED"
        Boolean isSuspicious "ASE L2 flag"
        Boolean isHistoricallySuspicious "sender prior history"
        Boolean isFraud "confirmed fraud"
        Boolean isContact "in user contacts"
        String finalClassification "SAFE / SUSPICIOUS / FRAUD"
        Int finalRiskScore "0-100"
    }

    sender_profiles {
        String senderId PK "phone / email / handle"
        String platforms "JSON array"
        Long firstSeenMs "first message epoch"
        Long lastSeenMs "last message epoch"
        Int totalMessages "all classifications"
        Int suspiciousCount "isSuspicious count"
        Int fraudCount "isFraud count"
        String dominantEntityClaim "SBI / CBI / CUSTOMS..."
        Float escalationVelocity "suspicious/hour"
        Boolean isContact "in contacts"
    }

    detected_patterns {
        String id PK "UUID"
        String patternType "DIGITAL_ARREST / FAKE_KYC..."
        Float confidence "0.0 - 1.0"
        String severity "LOW / MEDIUM / HIGH / CRITICAL"
        String involvedSenderIds "JSON array"
        String involvedPlatforms "JSON array"
        String involvedMessageIds "JSON array"
        Long timeWindowStartMs "earliest message"
        Long timeWindowEndMs "latest message"
        String evidenceSummary "human-readable"
        Boolean cloudAnalysisRequested "sent to cloud"
        String cloudAnalysisResult "cloud JSON verdict"
        String status "ACTIVE → CONFIRMED / DISMISSED"
        Boolean reportedToCentral "sent to central server"
    }

    captured_communications ||--o{ sender_profiles : "grouped by senderId"
    captured_communications ||--o{ detected_patterns : "referenced via involvedMessageIds"
    sender_profiles ||--o{ detected_patterns : "referenced via involvedSenderIds"
```

---

## 5. File / Package Structure

Complete map of all files after implementation.

```mermaid
flowchart TB
    subgraph ROOT["com.example.finguard"]
        direction TB

        subgraph DATA["data/local/"]
            direction TB
            subgraph ENTITIES["entities/"]
                CE["CommunicationEntity.kt ✅"]
                PE["PatternEntity.kt ✅"]
                SPE["SenderProfileEntity.kt ✅"]
            end
            subgraph DAOS["dao/"]
                CD["CommunicationDao.kt ✅"]
                PD["PatternDao.kt ✅"]
            end
            subgraph DATABASE["database/"]
                ADB["AppDatabase.kt ✅"]
            end
        end

        subgraph ENGINE["engine/"]
            direction TB
            ASE_F["AseFilter.kt ✅"]

            subgraph AI["ai/"]
                GNA["GeminiNanoAnalyzer.kt ✅"]
                MBA["MobileBertAnalyzer.kt ✅"]
                ARS["AiRiskScorer.kt ✅"]
            end

            subgraph POE_PKG["poe/"]
                direction TB
                PM_F["PoeModels.kt ✅"]
                PO_F["PoeOrchestrator.kt ✅"]
                CGB_F["CorrelationGraphBuilder.kt ✅"]
                PMT_F["PatternMatcher.kt ✅"]
                PS_F["PoeScorer.kt ✅"]
                EB_F["EvidenceBundler.kt ✅"]
                TW_F["TemporalWindow.kt ✅"]
                PR_F["PatternRegistry.kt ✅"]
                DSP["DeviceStateProvider.kt 🆕"]

                subgraph PATTERNS["patterns/ (1 file per pattern)"]
                    direction TB
                    P01["DigitalArrestPattern.kt ✅"]
                    P02["FakeKycPattern.kt 🔧 split"]
                    P03["ElectricityDisconnectPattern.kt 🆕"]
                    P04["DeepfakeFamilyPattern.kt 🆕"]
                    P05["CustomsParcelPattern.kt 🔧 split"]
                    P06["ScreenSharingPattern.kt 🆕"]
                    P07["QrCodeScamPattern.kt 🆕"]
                    P08["FakeCustomerCarePattern.kt 🆕"]
                    P09["UpiRefundPullPattern.kt 🆕"]
                    P10["SimSwapPattern.kt 🆕"]
                    P11["PublicWifiBankingPattern.kt 🆕"]
                    P12["TaskScamPattern.kt 🆕"]
                    P13["FakeRewardPointsPattern.kt 🆕"]
                    P14["CryptoPonziPattern.kt 🆕"]
                    P15["MarketplaceOverpaymentPattern.kt 🆕"]
                    P16["LotteryKbcPattern.kt 🆕"]
                    P17["VishingPattern.kt 🆕"]
                    P18["FakeLoanAppPattern.kt 🆕"]
                    P19["RomanceBaitingPattern.kt 🆕"]
                    P20["AtmStrangerPattern.kt 🆕"]
                end

                subgraph CLOUD["cloud/"]
                    CEM_F["CloudEscalationManager.kt 🆕"]
                    GCC_F["GeminiCloudClient.kt 🆕"]
                end

                subgraph NOTIF_PKG["notification/"]
                    PNM_F["PoeNotificationManager.kt 🆕"]
                end
            end
        end

        subgraph WORKER["worker/"]
            AW["AseFilterWorker.kt ✅"]
            PEW["PolicyEngineWorker.kt ✅ 🔧"]
            PW["PoeWorker.kt 🆕"]
        end

        subgraph UI_PKG["ui/"]
            PPLA["PoePatternListActivity.kt 🆕"]
            PPDA["PoePatternDetailActivity.kt 🆕"]
        end

        subgraph REPORTING["reporting/"]
            CRC["CentralReportingClient.kt 🆕<br/>(placeholder interface)"]
        end
    end

    style ROOT fill:#1a1a2e,stroke:#533483,color:#e0e0ff
    style DATA fill:#0f3460,stroke:#16213e,color:#e0e0ff
    style ENGINE fill:#0f3460,stroke:#16213e,color:#e0e0ff
    style POE_PKG fill:#533483,stroke:#e94560,color:#fff
    style PATTERNS fill:#e94560,stroke:#e94560,color:#fff
    style CLOUD fill:#c06c00,stroke:#c06c00,color:#fff
    style NOTIF_PKG fill:#c06c00,stroke:#c06c00,color:#fff
    style WORKER fill:#16213e,stroke:#16213e,color:#e0e0ff
    style UI_PKG fill:#16213e,stroke:#16213e,color:#e0e0ff
    style REPORTING fill:#16213e,stroke:#16213e,color:#e0e0ff
```

### Legend

| Symbol | Meaning |
|--------|---------|
| ✅ | Already exists and complete |
| 🆕 | New file to create |
| 🔧 | Existing file to modify (split patterns out) |

---

## Summary Stats

| Metric | Count |
|--------|-------|
| New pattern files | 17 (13 brand new + 4 split out from existing bundles) |
| New infrastructure files | 6 (DeviceStateProvider, CloudEscalationManager, GeminiCloudClient, PoeNotificationManager, PoeWorker, CentralReportingClient) |
| Modified files | 2 (PolicyEngineWorker, PatternRegistry imports) |
| Total new/modified files | **~25** |
