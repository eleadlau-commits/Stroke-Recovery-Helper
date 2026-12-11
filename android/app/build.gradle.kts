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
    from("../../content/img") { into("img") }
    // audio/t/ holds sentence clips that no screen plays (about 11 MB), so they stay out of the APK
    from("../../content/audio") { into("audio"); exclude("t/**") }
    into(layout.buildDirectory.dir("generated/packAssets"))
}
android {
    namespace = "com.srh.helper"
    compileSdk = 35
    defaultConfig { applicationId = "com.srh.helper"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "0.1.0"
        // Which commit this APK was built from (set by the GitHub Actions build; "local" in Android Studio), shown in carer Settings.
        buildConfigField("String", "BUILD_ID", "\"" + (System.getenv("GITHUB_SHA")?.take(7) ?: "local") + "\"") }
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
