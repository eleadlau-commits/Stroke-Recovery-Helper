# Build a test APK and put it on a phone

1. Get the code: `git clone https://github.com/eleadlau-commits/Stroke-Recovery-Helper.git`, then `git checkout claude/bilingual-classifier` (or download that branch as a zip from GitHub and unzip it).
2. Open Android Studio, choose **Open**, and pick the `android` folder inside the project (not the top folder).
3. Wait for "Gradle sync" to finish (first time it downloads a lot; needs internet). If it asks to install an Android SDK platform (35) or update the Gradle plugin, say yes to installing the SDK, and **do not** accept an upgrade of Gradle or Kotlin versions. If there is a red error, copy it to Claude.
4. Menu **Build > Build Bundle(s) / APK(s) > Build APK(s)**. When it finishes, click **locate** in the pop-up. The file is `android/app/build/outputs/apk/debug/app-debug.apk`.
5. Put it on the phone. Easiest: plug the phone in with a USB cable, on the phone turn on **Developer options > USB debugging**, and press the green Run button in Android Studio. Or copy `app-debug.apk` to the phone (USB, Drive, email to yourself), open it there, and allow "install unknown apps" when asked.
6. First run: the app asks who is using it (Patient, Together or Carer). From the patient home, long-press the small lock to reach the carer area. Voice recording asks for the microphone once.
   To check which build is on the phone: carer area, **Settings**, the first row **About this app** shows the version, build number and build id (the same as the CI run); it is also at the top of **Credits**.
7. Speech recognition is off until the optional sherpa-onnx file is added (see docs/speech.md); everything else works without it.
   Natural voices and Azure speech checking: carer **Settings**, **Natural voices** (or **Azure speech checking**): paste the Azure region and KEY 1, **Save key**, **Test**, then **Download voices now**.

8. If Gradle fails with a Java version error (for example on JDK 25), use JDK 21: in Android Studio the bundled JDK (jbr-21) works; set JAVA_HOME to it, or choose it under Settings > Build > Gradle > Gradle JDK.
