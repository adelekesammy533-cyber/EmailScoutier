# EmailScoutier — Production Setup & Deployment Guide

**EmailScoutier** is a native **Android (Kotlin + Jetpack Compose)** email prospecting, contact management, CSV import, analytics, and multi-account Gmail outreach platform.

## Architecture Overview

- **Client App**: Native Android application (`com.aistudio.emailscoutier.kqmxzp`, Kotlin, Jetpack Compose, Material 3, WorkManager).
- **Authentication**: Firebase Authentication using Google Sign-In via Jetpack `CredentialManager`.
- **Database & Security**: Cloud Firestore (database ID `ai-studio-android-emailsco-4a797ede-fe5b-41a7-ad58-77303bc629ee`) protected by zero-trust, per-user isolation rules in `firestore.rules`.
- **Gmail Integration**: Google Play Services `Identity.getAuthorizationClient()` + Gmail REST API (`gmail.send`, `gmail.readonly`, `openid`, `email`, `profile`).
- **Multi-Account Support**: Supports **50+ independently connected Gmail accounts** per user with searchable dashboards, duplicate prevention by Google account ID and email, Android Keystore AES-256-GCM token encryption (`TokenCipher`), and **strict single-sender campaign assignment** (no cross-account rotation or silent substitution).
- **Hosting / Backend Note**: Because this is a **native Android app** communicating directly with Firebase and the Gmail REST API using user-delegated OAuth tokens, there is **no separate web frontend (`package.json`) or custom backend server** required to host it on Cloudflare Pages or Firebase Hosting. Public deployment consists of:
  1. Deploying `firestore.rules` to Firebase.
  2. Configuring and publishing Google OAuth production credentials.
  3. Building, signing, and publishing the Android **AAB/APK** (for example, via Google Play Store or direct release distribution).

---

## Prerequisites

- Android Studio (latest stable supporting AGP & Compose)
- JDK 17 or 21
- Firebase CLI (`npm install -g firebase-tools`) for deploying Firestore rules and running emulator tests
- Google Cloud / Firebase project: `gen-lang-client-0100685439` (or your own Firebase project)

---

## 1. Firebase Production Configuration

1. Open the [Firebase Console](https://console.firebase.google.com/project/gen-lang-client-0100685439).
2. Confirm **Authentication → Sign-in method → Google** is enabled.
3. Add your **release signing certificate SHA-1 and SHA-256 fingerprints** under **Project Settings → Your apps → Android app (`com.aistudio.emailscoutier.kqmxzp`)**.
4. Download the updated `google-services.json` and place it at `app/google-services.json` (do not commit private service account keys).
5. Deploy and verify the zero-trust Firestore security rules:
   ```bash
   firebase login
   firebase use gen-lang-client-0100685439
   firebase deploy --only firestore:rules
   ```
6. Run the local Firestore rules security test suite before shipping changes:
   ```bash
   firebase emulators:exec --only firestore --project demo-no-project "node --test firestore.test.js"
   ```

---

## 2. Google OAuth Production Setup (Gmail API)

1. Open [Google Cloud APIs & Services](https://console.cloud.google.com/apis/dashboard?project=gen-lang-client-0100685439).
2. Enable the **Gmail API** (`gmail.googleapis.com`).
3. Configure the **OAuth consent screen**:
   - Set **User Type** to **External** for public access.
   - Complete app name, support email, developer contact email, Privacy Policy URL, and Terms of Service URL.
   - Add the required scopes:
     - `openid`
     - `email`
     - `profile`
     - `https://www.googleapis.com/auth/gmail.send`
     - `https://www.googleapis.com/auth/gmail.readonly`
   - Because `gmail.send` and `gmail.readonly` are restricted scopes, submit the app for **Google OAuth verification** before switching to unrestricted public access. While in **Testing** mode, only listed test users can authorize Gmail accounts.
4. Under **Credentials → OAuth 2.0 Client IDs**, create/verify an **Android** client ID matching:
   - Package name: `com.aistudio.emailscoutier.kqmxzp`
   - SHA-1 fingerprint: your **release keystore** SHA-1 (and Play App Signing SHA-1 if publishing via Google Play).

---

## 3. Build a Signed Production Release (APK / AAB)

Never commit `.jks` keystores or passwords. Supply them via environment variables:

```bash
export KEYSTORE_PATH="/secure/path/to/my-upload-key.jks"
export STORE_PASSWORD="your-keystore-password"
export KEY_PASSWORD="your-key-password"

# Build signed Android App Bundle (recommended for Google Play)
./gradlew :app:bundleRelease

# Or build signed APK for direct distribution
./gradlew :app:assembleRelease
```

Optional: enable R8 minification (`isMinifyEnabled = true`) in `app/build.gradle.kts` after testing `app/proguard-rules.pro` against a release build.

### Run Verification Checks

```bash
# Run unit & Robolectric tests (includes 60-account scale & A/B/C isolation tests)
./gradlew :app:testDebugUnitTest

# Verify Firestore rules isolation
firebase emulators:exec --only firestore --project demo-no-project "node --test firestore.test.js"
```

---

## 4. Environment Variables

Copy `.env.example` to `.env` only if you add optional build-time keys. Keep **all** private server secrets (`GOOGLE_OAUTH_CLIENT_SECRET`, service account private keys, refresh tokens, keystore passwords) out of `.env` and out of the Android APK.

---

## 5. Production Security Checklist

- [x] Zero hardcoded OAuth client secrets, Firebase service account private keys, or plaintext refresh tokens in source code.
- [x] OAuth tokens encrypted with AES-256-GCM via Android Keystore (`TokenCipher`) before local/Firestore persistence.
- [x] Zero-trust `firestore.rules` enforce strict `request.auth.uid == userId` ownership across all subcollections (`gmail_accounts`, `contact_lists`, `contacts`, `campaigns`, `logs`, `notifications`).
- [x] `HttpLoggingInterceptor` disabled (`Level.NONE`) in release builds (`GmailApiService.kt`).
- [x] Release Firestore error logs omit user email and identity metadata (`FirestoreErrorHandler.kt`).
- [x] Local preferences and DataStore caches excluded from Android Auto Backup and device transfer (`backup_rules.xml`, `data_extraction_rules.xml`).
- [x] `.gitignore` excludes `.env`, keystores (`*.jks`, `*.keystore`), service account JSON files, build caches, and `.zip` archives.

---

## 6. Exporting the Project Safely (ZIP / GitHub)

Use **Google AI Studio → Settings → Export as ZIP** or the **GitHub** button to download or push your complete project. Do **not** include:

- `build/`, `app/build/`, `.gradle/`, `.kotlin/`, `.build-outputs/`
- `local.properties`, `.env`
- `debug.keystore`, `*.jks`, `my-upload-key.jks`
- `service-account*.json`, `*-adminsdk-*.json`
- `*-debug.log`
