# Focuss — Android Distraction Prevention & Focus Companion

## Architecture Overview

Focuss is built in Kotlin and Jetpack Compose with a strict separation between **deterministic local enforcement** and **cloud persistence / optional AI coaching**:

1. **Typed Native Integration Layer (`com.example.nativebridge`)**
   - `FocusNativeBridge`: Typed contract for permission diagnostics, installed app enumeration, daily `UsageStatsManager` queries, session lifecycle (`startFocusSession`, `endFocusSession`), and live `StateFlow<MonitoringStatus>`.
   - `AndroidFocusNativeBridge`: Genuine Android OS implementation using `AppOpsManager` (`OPSTR_GET_USAGE_STATS`), `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`, `NotificationManagerCompat`, `PackageManager.queryIntentActivities` (via Play-compliant `<queries>` `MAIN`/`LAUNCHER`), and `UsageStatsManager`.
   - `FocusRuleEvaluator` & `LocalEnforcementStore`: Pure, deterministic, zero-network local rule evaluation executed in `<1ms` by `FocusAccessibilityService` (`TYPE_WINDOW_STATE_CHANGED`) and `FocusMonitorService`. Enforcement never depends on Gemini API calls or internet connectivity.
   - `BlockedInterventionActivity`: Full-screen Compose focus shield launched on interception.

2. **Honest Permission & Status Reporting**
   - Focuss never simulates app blocking or usage statistics when Android permissions are missing.
   - `NativeIntegrationState` clearly distinguishes `PERMISSIONS_REQUIRED`, `PARTIAL_READY`, `READY_TO_ENFORCE`, and `ACTIVE_ENFORCING`.

3. **Cloud Persistence (`com.example.data.repository.FocusRepository`)**
   - Uses Cloud Firestore (`R.string.firestore_database_id`) gated behind Google Sign-In (`CredentialManager` + `GetSignInWithGoogleOption`) to sync blocked apps, recurring schedules, focus session history, and preferences under `/users/{userId}/...`.
   - Security rules (`firestore.rules`) are verified with `@firebase/rules-unit-testing` in `firestore.test.js`.

4. **Optional AI Focus Studio (`com.example.data.repository.AiCoachRepository`)**
   - Powered by Firebase AI Logic (`Firebase.ai`) and Firebase App Check:
     - Multi-turn Focus Coach Chat (`gemini-3.8-flash`, `gemini-4-argon`, `gemini-3.5-flash-lite`)
     - Text-to-Speech Focus Briefings (`gemini-3.1-flash-tts-preview` + `AudioTrack`)
     - Calm Backdrop Generator (`gemini-3-pro-image` with `1K`, `2K`, `4K` resolution options)

## Permission Setup on Android Device

1. Open **Setup** tab -> **App Blocker Accessibility Service** -> Enable **Focuss App Blocker** in Android Accessibility Settings.
2. Open **Setup** tab -> **Usage Access** -> Allow **Focuss** in Usage Access Settings to view real daily screen time.
3. Grant **Notifications** permission on Android 13+ for the active foreground timer indicator.

## Verification Commands

- Compile Kotlin & APK: `compile_applet` (or `gradle :app:assembleDebug`)
- Run JVM & Robolectric unit tests: `gradle :app:testDebugUnitTest`
- Run Firestore security rules tests:
  `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js`
