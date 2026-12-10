# Stroke Recovery Helper

Offline-first aphasia practice for Cantonese and English, used with a speech and language therapist (SLT).
Design: see "Aphasia recovery app: design v2" in the project. Status: **pre-clinical prototype**. Not a medical device, not for clinical use, and the seed content is not reviewed by an SLT.

## Layout
- `core/` Kotlin Multiplatform shared engine (pure Kotlin, no UI): concept model, Jyutping, scored-evidence attempt classifier, cue policy, scheduler rating.
- `db/schema.sql` draft personal-database schema (SQLite + SQLCipher).
- Android (Jetpack Compose) and iOS (SwiftUI) apps are added as separate modules; they cannot be built in the cloud session, so they are built on a machine with Android Studio / Xcode.

## Test
`gradle :core:jvmTest` (JDK 17+). The classifier case table is in `core/src/commonTest/.../ClassifierCasesTest.kt`; it must grow to 500 cases checked by a Cantonese-speaking SLT.

## Android prototype
`android/` is a Compose harness that runs the engine on a phone. It is written but **not yet built**: the cloud session cannot reach the Android SDK host. Open `android/` in Android Studio, let it sync, and run `app`.
