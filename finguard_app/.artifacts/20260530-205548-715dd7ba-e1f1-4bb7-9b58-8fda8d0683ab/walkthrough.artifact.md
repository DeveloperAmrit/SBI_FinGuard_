# Walkthrough - Fixing Build and Permissions

This task involved two main parts: fixing a critical build failure in Android Studio and implementing the missing runtime permission request flow for core features.

## 1. Fixing Kapt Build Failure

The build was failing with `java.lang.IllegalAccessError` during the `kaptDebugKotlin` task due to JDK 16+ restricting access to internal compiler APIs.

### Changes
- Updated [gradle.properties](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/gradle.properties) to include `--add-opens` flags for the `jdk.compiler` module.

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8 \
  --add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED \
  ... (and other required opens)
```

## 2. Implementing Permission Requests

Core features like SMS capture, contact scanning, and call monitoring were failing because the app never requested the necessary runtime permissions.

### Changes
- Updated [MainActivity.kt](file:///Users/amrit/Developer/work_/big_projects_/SBI_FinGuard_/finguard_app/app/src/main/java/com/example/finguard/MainActivity.kt) to implement a comprehensive permission flow.

#### Runtime Permissions
The app now requests the following on startup:
- **SMS**: `READ_SMS`, `RECEIVE_SMS`
- **Contacts**: `READ_CONTACTS`
- **Phone**: `READ_PHONE_STATE`, `READ_CALL_LOG`
- **Audio**: `RECORD_AUDIO` (for transcription)

#### Special Permissions
The app now guides the user through dialogs for:
- **Notification Access**: Required for capturing WhatsApp/Gmail/Instagram scams.
- **Default Dialer**: Required for the `InCallService` to monitor calls effectively on modern Android.

## Verification Results

### Automated Tests
- Ran `./gradlew :app:assembleDebug`.
- **Result:** Build finished successfully.

### Manual Verification Steps (Recommended for User)
1.  **Launch the App**: You should see a system dialog asking for multiple permissions. Allow all.
2.  **Notification Access**: A dialog will appear asking you to enable Notification Access. Click "Go to Settings" and enable FinGuard.
3.  **Default Dialer**: On Android 10+, you will be prompted to set FinGuard as your default phone app. This is necessary for call monitoring.
4.  **Test Capture**: Open the **ASE Pipeline Logs** from the main screen and use the **Inject Test SMS** buttons. You should see the pipeline processing the messages and (if contacts permission is granted) identifying known contacts.
