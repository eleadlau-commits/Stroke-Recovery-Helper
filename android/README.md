# Android prototype

Open this folder (`android/`) in Android Studio (Ladybug or newer), let Gradle sync, pick a phone or emulator (Android 8+), and press Run.
The engine source is shared from `../core/src/commonMain/kotlin`, so edits to the core show up here.

Prototype for informal testing with a carer. Not a medical device. Cantonese text is a draft awaiting native-speaker review (`TextBank.kt`).
The attempt log is written to the app's private storage (`attempts.jsonl`) and leaves the device only if you tap "Share log".
If the build fails, copy the first error into the project thread.

## Photos
Placeholder emoji are shown until real photos exist. On the start screen, tap "Add photo" next to each word and pick a photo from the phone (use the patient's own kettle, cup, fork and so on). Photos are shrunk and kept in the app's private folder. No computer needed.
