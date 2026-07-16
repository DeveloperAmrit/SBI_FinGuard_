# 08 — Build, Configuration & Running

## Project structure

Standard single-module Gradle (Kotlin DSL) Android project:

```
finguard_app/
├─ settings.gradle.kts        rootProject "FinGuard App", include(":app")
├─ build.gradle.kts           top-level (plugins only)
├─ gradle.properties
├─ local.properties           SDK path + API KEYS (git-ignored)
├─ gradlew / gradlew.bat
├─ app/
│  ├─ build.gradle.kts        module config + dependencies
│  └─ src/
│     ├─ main/java/…          Kotlin sources (see 02_architecture.md)
│     ├─ main/res/            layouts, drawables, values, menu
│     ├─ main/assets/         AI model + trusted domains (below)
│     ├─ main/AndroidManifest.xml
│     └─ test/java/…          JVM unit tests (policy engine)
├─ poe_plan/                  POE design notes / mermaid diagrams
└─ documentation/             ← this documentation + pitch PDFs
```

## Toolchain / SDK levels

- Kotlin Android, `com.android.application`, `kotlin-kapt`.
- `compileSdk 34`, `targetSdk 34`, `minSdk 24`, JDK/`jvmTarget` 17.
- `applicationId` / `namespace`: `com.example.finguard`. `versionCode 1` / `versionName "1.0"`.
- `buildFeatures { buildConfig = true }`; release build has `isMinifyEnabled = false`.
- `aaptOptions { noCompress += "tflite" }` — do not remove (TFLite mmap requires it).

## Configuration & secrets (`local.properties`)

API keys are read from `local.properties` at build time and injected as
`BuildConfig` fields (so they are not committed). Required keys:

| `local.properties` key | BuildConfig field | Used by | If missing |
|------------------------|-------------------|---------|------------|
| `SAFE_BROWSING_API_KEY` | `SAFE_BROWSING_API_KEY` | ASE L4 `UrlScannerWorker`, Scan Center URL scanner | URL API check **fails open** (treats URLs as safe) |
| `GEMINI_API_KEY` | `GEMINI_API_KEY` | POE `GeminiCloudClient` (Flash-Lite escalation) | Cloud escalation is skipped |
| `SARVAM_API_KEY` | `SARVAM_API_KEY` | Chatbot `SarvamWebSocketClient` (voice STT) | Voice input won't transcribe |

Example `local.properties` (do **not** commit real keys):

```properties
sdk.dir=/path/to/Android/sdk
SAFE_BROWSING_API_KEY="your_key"
GEMINI_API_KEY="your_key"
SARVAM_API_KEY="your_key"
```

> `ApiClient.BASE_URL` for the Central Server is a hard-coded **placeholder**
> (`https://api.finguard-central.example.com/`). Update it (and consider moving it
> to `local.properties`/BuildConfig) when a real backend exists.

## Assets (`app/src/main/assets/`)

| File | Size | Purpose |
|------|------|---------|
| `mobile_bert_int8.tflite` | ~100 MB | Quantized MobileBERT model — ASE L6 fallback AI |
| `mobile_bert_vocab.txt` | ~230 KB | WordPiece vocab for the model |
| `trusted_top_10k.csv` | ~135 KB | Top-10k trusted domains for L4 URL whitelist |

> The `.tflite` model dominates APK size (~100 MB). If APK size matters, consider
> downloading the model on first run instead of bundling it. `AiModelLoader`
> already degrades gracefully to the heuristic path if the model is absent.

## Manifest highlights

**Permissions:** `READ_SMS`, `RECEIVE_SMS`, `READ_PHONE_STATE`, `READ_CALL_LOG`,
`READ_CONTACTS`, `RECORD_AUDIO`, `READ_EXTERNAL_STORAGE` (≤API 32),
`MANAGE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE` (+`_SPECIAL_USE`), `INTERNET`,
`ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`.

**Components:**
- `CallMonitorService` — `InCallService` (`BIND_INCALL_SERVICE`).
- `NotificationCaptureService` — `NotificationListenerService`.
- `SmsReceiver` — `SMS_RECEIVED` (priority 999; intentionally **no**
  `android:permission` — see the manifest comment: setting it would block system
  SMS delivery).
- `BootReceiver` — `BOOT_COMPLETED` + `LOCKED_BOOT_COMPLETED` (re-processes
  orphaned `PENDING` rows after reboot).
- Activities: `MainActivity` (launcher), `AseLogsActivity`, `PoePatternListActivity`,
  `PoePatternDetailActivity`, `ScanActivity`, `LearnActivity`, `ChatbotActivity`.

Note: several capture features require special access granted at runtime (Dialer
role, Notification Listener, All-files) — see [07](07_ui_and_features.md).

## Build & test commands

```bash
./gradlew assembleDebug        # build the debug APK
./gradlew installDebug         # install on a connected device/emulator
./gradlew testDebugUnitTest    # run JVM unit tests (policy engine)
./gradlew lint                 # Android lint
```

Run on a device/emulator with **Android 7.0+ (API 24)**. For the on-device
**Gemini Nano** tier you need Android 14+ with AICore (Pixel 8+/Galaxy S24+);
otherwise the app uses the bundled MobileBERT and works on any supported device.

## Things that block a clean run (checklist)

1. `local.properties` has `sdk.dir` and (ideally) the three API keys.
2. Emulator/device can receive SMS and grant Dialer/Notification/Storage access.
3. The 100 MB model asset is present (or accept heuristic-only AI).
4. Because of `fallbackToDestructiveMigration()`, bumping the Room `version` wipes
   the local DB on the next install (see [06](06_data_model.md)).
