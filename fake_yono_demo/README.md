# Fake "SBI YONO" — FinGuard Demo Decoy

A deliberately hollow **counterfeit SBI YONO** app built for one purpose: to give
FinGuard's **Fake SBI YONO Detector** something real to catch during the demo.

> ⚠️ This is **not** a banking app. No banking logic, no network calls, no data
> collection. It just shows a blank blue screen with the words **"SBI YONO"**.
> For demo / testing only — never publish or distribute it.

## Why FinGuard flags it

| Signal | Genuine YONO | This decoy |
|---|---|---|
| Package name | `com.sbi.lotusintouch` | `com.demo.fakeyono` |
| Install source | Google Play Store | Sideloaded (APK / adb) |
| App label | "SBI YONO" | "SBI YONO" (impersonation) |
| Permissions | minimal | SMS + overlay + accessibility + install + call log |

FinGuard's `AppRiskAnalyzer.scanForFakeYono()` matches on: label says YONO but the
package isn't the official one, sideloaded install source, the `fakeyono` package
fragment, and the dangerous permission cocktail — verdict: **FAKE_DETECTED**.

## Build & install

```bash
cd fake_yono_demo
# point to your Android SDK (once):
echo "sdk.dir=/path/to/Android/sdk" > local.properties

./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open FinGuard → **Scan** → **Fake SBI YONO Detector → Check for Fake YONO**.
It should report the fake and list the reasons.
