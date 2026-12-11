import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.Duration

plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// sherpa-onnx is a native library that is not on Maven Central. Drop its AAR in android/app/libs (docs/speech.md) and it is picked up here;
// without it the app still builds and Speech check says what is missing.
val sherpaAar: File? = file("libs").listFiles { f -> f.name.startsWith("sherpa-onnx") && f.extension == "aar" }?.maxByOrNull { it.name }
// Only the character-to-Jyutping table is bundled as an asset (the model is far too big and goes on the phone separately).
val copySpeechAssets = tasks.register<Copy>("copySpeechAssets") {
    from("../../content/chars_jyutping.tsv"); into(layout.buildDirectory.dir("generated/speechAssets"))
}
// The 325-item content pack ships inside the app: words, pictures and recorded voices, all offline.
val copyPack = tasks.register<Copy>("copyPack") {
    from("../../content/pack/bank_ext.tsv") { rename { "bank.tsv" } }
    from("../../content/phrases.tsv")
    from("../../content/pack/pack.json")
    from("../../content/pack/network.tsv")
    // Jyutping of the Standard Written Chinese (書面語) forms (tools/written_forms.py)
    from("../../content/pack/written_jyutping.tsv")
    from("../../content/img") { into("img") }
    // audio/t/ holds sentence clips that no screen plays (about 11 MB), so they stay out of the APK
    from("../../content/audio") { into("audio"); exclude("t/**") }
    into(layout.buildDirectory.dir("generated/packAssets"))
}
// Build identity, so the owner can tell which build is on the phone (shown in carer Settings and Credits).
// CI: versionCode = run number, versionName 0.1.<run>, BUILD_ID = short sha of the PR head (or the pushed commit) + UTC build date.
// Android Studio: versionName 0.1.0-local, BUILD_ID "local <date>". (java.time is imported at the top: in this script `java` means the java extension.)
val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
val buildSha = (System.getenv("BUILD_SHA")?.takeIf { it.isNotBlank() } ?: System.getenv("GITHUB_SHA"))?.take(7)
val buildDate = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'"))
val buildId = if (buildSha != null) "$buildSha $buildDate" else "local ${buildDate.substring(0, 10)}"
android {
    namespace = "com.srh.helper"
    compileSdk = 35
    defaultConfig { applicationId = "com.srh.helper"; minSdk = 26; targetSdk = 35
        versionCode = runNumber ?: 1
        versionName = if (runNumber != null) "0.1.$runNumber" else "0.1.0-local"
        buildConfigField("String", "BUILD_ID", "\"" + buildId + "\"") }
    // One fixed debug key (committed; it is a debug key, not a secret), so each new test APK installs over the old one and keeps the data.
    // CI signs with a fixed key kept as GitHub secrets (DEBUG_KEYSTORE_B64, DEBUG_KEYSTORE_PASSWORD), so a new test APK installs over the old one and keeps the data.
    // The key is never in the repository. Without those variables (Android Studio) the normal local debug key is used.
    System.getenv("SRH_KEYSTORE")?.takeIf { file(it).exists() }?.let { ks ->
        signingConfigs { getByName("debug") { storeFile = file(ks); storePassword = System.getenv("SRH_KEYSTORE_PASSWORD"); keyAlias = "androiddebugkey"; keyPassword = System.getenv("SRH_KEYSTORE_PASSWORD") } }
    }
    // Screenshot tests (Roborazzi + Robolectric, src/test): they read the merged assets, so the content pack is on the test asset path.
    testOptions { unitTests { isIncludeAndroidResources = true
        // No Roborazzi Gradle plugin (a plugin the APK build would have to resolve): the tests always record, so testDebugUnitTest writes the images.
        all { it.maxHeapSize = "3g"; it.systemProperty("robolectric.pixelCopyRenderMode", "hardware"); it.systemProperty("roborazzi.test.record", "true")
            // Show each test as it starts, so a test that hangs is visible in the CI log; and never let the run hang the build for hours.
            it.testLogging { events("started", "passed", "skipped", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.SHORT }
            it.timeout.set(Duration.ofMinutes(40)) } } }
    buildFeatures { compose = true; buildConfig = true }
    // Share the engine source with the KMP core module until the core is consumed as a library.
    sourceSets["main"].java.srcDir("../../core/src/commonMain/kotlin")
    // Optional online layer: a separate module that depends on core, never the other way round.
    sourceSets["main"].java.srcDir("../../online/src/commonMain/kotlin")
    sourceSets["main"].java.srcDir("../../online/src/jvmMain/kotlin")   // SyncCrypto (javax.crypto only)
    sourceSets["main"].java.srcDir(if (sherpaAar != null) "src/sherpa/kotlin" else "src/nosherpa/kotlin")
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/speechAssets"))
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/packAssets"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("org.apache.commons:commons-compress:1.27.1")   // unpacks the speech model archive on the phone
    if (sherpaAar != null) implementation(files(sherpaAar))

    // Screenshot tests on the JVM: ./gradlew :app:testDebugUnitTest (docs/screenshots.md)
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.40.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.40.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:1.40.1")
}

tasks.configureEach { if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(copySpeechAssets, copyPack) }

// Best effort: ./gradlew :app:fetchSherpaAar -PsherpaVersion=1.12.15 downloads the sherpa-onnx AAR into app/libs. The URL pattern is the project's usual release
// naming but is unverified; if it 404s, download the .aar by hand from the sherpa-onnx releases page and drop it in app/libs (docs/speech.md).
tasks.register("fetchSherpaAar") {
    doLast {
        val v = (project.findProperty("sherpaVersion") as String?) ?: error("Pass -PsherpaVersion=<version>, e.g. -PsherpaVersion=1.12.15")
        val out = file("libs/sherpa-onnx-$v.aar"); out.parentFile.mkdirs()
        uri("https://github.com/k2-fsa/sherpa-onnx/releases/download/v$v/sherpa-onnx-$v.aar").toURL().openStream().use { i -> out.outputStream().use { i.copyTo(it) } }
        println("Saved ${out.path}. Sync Gradle.")
    }
}
