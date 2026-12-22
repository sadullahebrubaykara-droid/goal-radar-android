# Gol Radar Play Store release

## Android build configuration

- Application ID: `com.goalradar.app`
- `compileSdk`: 36
- `targetSdk`: 36
- `minSdk`: 24
- Version: `1.1.2` (`versionCode 4`)
- Output: Android App Bundle (`.aab`)

Google Play requires new apps and app updates to target Android 16 / API 36 from 31 August 2026.

## Upload signing

The workflow always builds the debug APK and release AAB. If no upload keystore is configured, the AAB is deliberately unsigned and is only a build artifact; it cannot be uploaded to Play Console.

To enable signed release AABs, add these repository Actions secrets:

- `ANDROID_UPLOAD_KEYSTORE_BASE64`: base64-encoded upload keystore file (`.jks` or `.keystore`).
- `ANDROID_UPLOAD_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_UPLOAD_KEY_ALIAS`: upload-key alias.
- `ANDROID_UPLOAD_KEY_PASSWORD`: upload-key password.

Do not commit the keystore or passwords to the repository. Use Play App Signing in Play Console and keep a secure offline backup of the upload keystore. If the app already has an upload key registered in Play Console, reuse that key rather than creating a replacement.

When all four secrets are present, the workflow signs the release AAB and uploads the artifact as `Gol-Radar-Play-Store-AAB-Signed`. Otherwise it uploads `Gol-Radar-Play-Store-AAB-Unsigned`.

## Publication blockers that must be completed before submission

- Publish a privacy policy at a public HTTPS URL and add the same URL to the Play Store listing and inside the app.
- Implement account deletion both inside the app and through an external web request page. The current app has sign-out but does not yet provide complete account-and-associated-data deletion; sign-out is not a substitute.
- Complete the Data Safety form from the final production data inventory. Current known user data includes Firebase email/profile name, match-chat display names and messages, support-form name/email/message, and Firebase push-notification device tokens. Confirm actual retention, processors, and deletion behavior before making declarations.
- Confirm the app's Play policy classification for its match goal-probability feature. The app must not link to or facilitate unlicensed real-money wagering; the disclaimer alone does not guarantee approval.

## Play Console checklist

Before the first store submission, the app owner must complete the Play Console declarations and listing:

- Store listing title, short and full descriptions, app icon, phone screenshots, and feature graphic.
- Public privacy-policy URL.
- Data Safety form covering Firebase Authentication, Firestore, Firebase Cloud Messaging, and any data collected by the backend.
- Content rating questionnaire and target-audience declarations.
- App access instructions for reviewers if any feature requires sign-in.
- Ads declaration and any applicable financial / gambling-related policy declarations for the app's match-probability content.
- Upload the signed AAB to an internal testing track, review pre-launch report, then submit for review.

This repository workflow does not publish to Play Console automatically.
