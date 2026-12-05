# BloodConnect – Deployment, Admin & FCM Setup Guide

Organization: **বুড়িচং ব্রাহ্মণপাড়া উপজেলা ব্লাড ফাউন্ডেশন ও সামাজিক সংগঠন**

## 1. Architecture & Target Firebase Environment

- **Firebase Project ID**: `gen-lang-client-0827143271`
- **Named Firestore Database ID**: `ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83`
  - **CRITICAL**: All Android repositories (`BloodRequestRepository`, `DonorAndCommunityRepository`, `UserAndNotificationRepository`), Cloud Functions (`getFirestore(DATABASE_ID)` in `functions/index.js`), and `firebase.json` target this named database. Never switch to `(default)`.
- **Android Client (`app/`)**: Kotlin + Jetpack Compose (Material 3, Bengali-first UI, Bangla/English digit normalization, adaptive compact/tablet navigation, Google Sign-In via Jetpack Credential Manager, UID-scoped multi-device FCM token management without public blood-group topic leaks, urgency-matched notification channels `blood_emergency_channel` / `blood_general_channel`, monochrome status icon `ic_notification`, bounded 60s alert deduplication, cold-start/rotation-safe deep links via `EXTRA_REQUEST_ID`, FCM `"requestId"`, and `bloodconnect://request/{requestId}`).
- **Security Rules (`firestore.rules`) & Indexes (`firestore.indexes.json`)**: Zero-trust RBAC (`SUPER_ADMIN`, `ADMIN`, `MODERATOR`), PII isolation (`/donors/{id}/private/contact`, `/bloodRequests/{id}/private/contact`), owner-only `deviceTokens` read/list/delete isolation (`{uid}_{deviceId}`), non-cancelled public query filtering, post-verification `bloodRequests` field locking (`VERIFIED` owners may only toggle `status` / contact sharing / medical notes; `REJECTED` owners may only cancel), terminal state locking (`FULFILLED`, `CANCELLED`), strict `notifications` client creation (`FCM` limited to `ATTEMPTED` admin queue), and `https://`-only banner URLs.
- **Cloud Functions (`functions/index.js`, `functions/helpers.js`)**: Triggered on direct-verified request creation (`onBloodRequestCreated`), verification transitions (`onBloodRequestVerified`), and admin-queued targeted FCM notifications (`onTargetedNotificationQueued`) against the named database, with transactional idempotency locks (`notifications/{requestId}_{userId}` transitioning `SENDING` -> `SENT`/`FAILED`), urgency-matched channel selection (`selectAndroidNotificationConfig`), per-user multicast telemetry (`targetedDeviceCount`, `successCount`, `failureCount`, `partialFailure`), donor suspension checks, 500-token FCM batching, and selective stale-token pruning.

---

## 2. Automated Verification Suite (Run Locally or in CI)

Run all three verification suites before every production release:

1. **Android Unit & Robolectric Tests (19 tests)**:
   ```bash
   gradle :app:testDebugUnitTest
   ```
   *(In GitHub Actions or Linux with Gradle wrapper: `./gradlew :app:testDebugUnitTest --no-daemon`)*

2. **Cloud Functions Syntax, Trigger & Unit Tests (11 tests)**:
   ```bash
   node --check functions/index.js
   node --check functions/helpers.js
   node --test functions/test/*.test.js
   ```
   *(Note: In CI/local environments with dependencies installed via `npm --prefix functions install`, `functions/test/dispatch.test.js` runs directly against installed `firebase-admin` / `firebase-functions`; in dependency-free offline environments it falls back automatically to an in-memory SDK shim for `firebase-*` imports.)*

3. **Firestore Security Rules Emulator Suite (8 suites)**:
   ```bash
   firebase emulators:exec --only firestore --project demo-no-project \
     'FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js'
   ```

4. **Debug APK Build**:
   ```bash
   gradle :app:assembleDebug
   ```

---

## 3. Exact Production Deployment Commands

> Cloud Functions require the Firebase **Blaze (pay-as-you-go)** billing plan and Google Cloud Messaging API (V1) enabled on project `gen-lang-client-0827143271`.

1. Install Cloud Functions dependencies cleanly:
   ```bash
   npm --prefix functions ci --omit=dev
   ```
   *(Or `npm --prefix functions install --omit=dev` if generating/updating `package-lock.json`)*

2. Review changes, then deploy Firestore Rules, Composite Indexes, and Cloud Functions to the target project:
   ```bash
   firebase deploy --only firestore:rules,firestore:indexes,functions --project gen-lang-client-0827143271
   ```

3. Verify deployed composite indexes status in Firebase Console -> Firestore (`ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83`) -> Indexes until all show **Enabled**.

---

## 4. Admin Account Bootstrap & Role Management

- **Bootstrapped Super Admin**: `jabedjk112@gmail.com` (verified Google email) is trusted in `firestore.rules` (`isBootstrappedAdmin()`) and automatically unlocks the **অ্যাডমিন ড্যাশবোর্ড** inside the Profile tab & tablet Navigation Rail.
- **Promoting Additional Admins / Moderators**:
  1. Sign in as the Super Admin (`jabedjk112@gmail.com`).
  2. Open **Profile -> অ্যাডমিন ড্যাশবোর্ড -> রিপোর্ট ও লগ**.
  3. Select the user from the list (or enter `User UID` and `Email`), pick `ADMIN`, `MODERATOR`, or `VERIFIED_VOLUNTEER`, and save to `adminRoles/{uid}`.

---

## 5. Real-Device Validation Test Matrix

Before rolling out to all members, verify on physical Android hardware (with Play Services & signed APK):

| Test Case | Target Environment | Verification Steps | Expected Result |
| :--- | :--- | :--- | :--- |
| **Android 10 (API 29) Core Flow** | Physical Android 10 | Sign in with Google, create blood request, verify on Admin account, edit allowed note, mark fulfilled | Sign-in succeeds; no notification runtime prompt crash; verified request locks core blood/hospital fields; fulfilled locks editing |
| **Android 12 (API 31) Intents & Backup** | Physical Android 12 | Tap dialer/WhatsApp/share; uninstall & reinstall app | Safe `IntentUtils` launch (no crash even if app missing); `bloodconnect_fcm_prefs` not restored stale from cloud backup |
| **Android 13+ (API 33+) Notification Permission** | Physical Android 13/14/15 | Open Notifications/Profile, deny then grant `POST_NOTIFICATIONS` | App never crashes on `SecurityException`; rationale banner guides enabling permission |
| **Killed-App FCM Tray & Rotation Deep Link** | Android 13+ (Force-stopped / swiped from recents) | Verify a compatible request from another admin device -> tap tray notification while killed -> rotate screen on `RequestDetailScreen` | App cold-starts directly into `RequestDetailScreen` for that `requestId`; rotation does not replay deep link or wipe stack; monochrome `ic_notification` renders cleanly |
| **Multi-Device Token Sync & Account Switch** | Two phones; Phone A signs out & signs into Account B | Enable alerts on Phone A and Phone B under Account A; switch Phone A to Account B | Separate `deviceTokens/{uid}_{deviceId}` docs exist; legacy FCM topics are unsubscribed; signing out Phone A deletes only Phone A's doc and clears local FCM prefs |
| **Offline Token Sync Retry** | Phone in Airplane mode during token update | Change notification preferences or rotate token offline -> reconnect and foreground app | `PendingSyncDirty` triggers automatic resync in `ON_RESUME` without manual toggle |
| **Stale / Unregistered Token Cleanup** | Phone after app uninstall + active second phone on same user | Trigger verified request alert | Cloud Function deletes only invalid token, delivers to active device, sets `partialFailure: true`, and records counts |
| **Low-End / Offline Queue & Expired Skip** | Throttled/Airplane mode device + past-dated request | Submit request offline & reconnect; verify request >72h expired | Pending write syncs cleanly; detail screen shows amber expiry warning; Cloud Function skips stale expired alert |

---

## 6. Push Notification Delivery Limitations

- Recording `deliveryStatus: "SENT"` (with `targetedDeviceCount`, `successCount`, `failureCount`, and `partialFailure`) in `notifications` indicates Firebase Cloud Messaging accepted the request for delivery to those token targets.
- End-device delivery still relies on Android 13+ `POST_NOTIFICATIONS` permission grant, active network connectivity, Google Play Services availability, and OEM battery/Doze policies.

---

## 7. Production Readiness Checklist

- [x] Target project ID (`gen-lang-client-0827143271`) and named database (`ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83`) aligned across Android, `firebase.json`, and `functions/index.js`.
- [x] `app/google-services.json` trimmed exclusively to `com.aistudio.bloodconnect.bbbfqx`.
- [x] Zero-trust `firestore.rules` audited and verified via Emulator (`8/8` suites passing).
- [x] `firestore.indexes.json` updated for per-device `deviceTokens` and `donorResponses` queries.
- [x] Cloud Functions unit-tested (`11/11` passing across `helpers.test.js` and `dispatch.test.js`) with transactional idempotency, channel matching, error-path `FAILED` finalization, and stale token cleanup.
- [x] Android unit & Robolectric suites verified (`19/19` passing) and Debug APK built cleanly.
- [ ] Deploy `firestore.rules`, `firestore.indexes.json`, and `functions` to `gen-lang-client-0827143271` (requires Blaze plan).
- [ ] Register production upload keystore SHA-1 / SHA-256 fingerprints in Firebase Console -> Project Settings before distributing release AAB/APK.
- [ ] Execute physical Real-Device Validation Test Matrix above on live Firebase backend.

---

## 8. GitHub Actions CI/CD (Automated APK & AAB Builds)

Workflow file: `.github/workflows/android-build.yml`

- Automatically restores `debug.keystore` from `debug.keystore.base64`.
- Runs `./gradlew :app:testDebugUnitTest --no-daemon`, builds Debug APK (`app-debug.apk`), installs Cloud Functions dependencies and runs `node --check functions/index.js && node --check functions/helpers.js && node --test functions/test/*.test.js`, and executes `firestore.test.js` in Firebase Emulator.
- For signed release APK & Play Store AAB, configure repository secrets `RELEASE_KEYSTORE_BASE64` (`keyAlias = upload`), `STORE_PASSWORD`, and `KEY_PASSWORD`, and register the upload keystore SHA-1/SHA-256 in Firebase Console.
