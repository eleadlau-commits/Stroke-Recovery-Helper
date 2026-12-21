import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Windows app for one patient's needs (right field loss, right-sided inattention, dyspraxia): docs/desktop.md.
// Reuses core (word bank, hint ladder, classifier, speech judge, desk activities) and online (Azure voices and speech check).
plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":online"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    testImplementation(kotlin("test"))
}

kotlin { jvmToolchain(21) }

// Content pack copied into the app's resources: word bank, written-form Jyutping, character readings, pictures (not the espeak clips:
// the Windows app uses the natural Azure voices, or the Windows voice when there is no key).
val copyPack = tasks.register<Copy>("copyPack") {
    from("../content/pack/bank_ext.tsv") { rename { "bank.tsv" } }
    from("../content/phrases.tsv")
    from("../content/pack/pack.json")
    from("../content/pack/written_jyutping.tsv")
    from("../content/chars_jyutping.tsv")
    from("../content/LICENSES.tsv")
    from("../content/img") { into("img") }
    into(layout.buildDirectory.dir("generated/pack/pack"))
}
sourceSets.main { resources.srcDir(layout.buildDirectory.dir("generated/pack")) }
tasks.named("processResources") { dependsOn(copyPack) }

// Build identity shown in the carer screen: CI run number and commit, or "local".
val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
val buildSha = (System.getenv("BUILD_SHA")?.takeIf { it.isNotBlank() } ?: System.getenv("GITHUB_SHA"))?.take(7)
val writeBuildInfo = tasks.register("writeBuildInfo") {
    val out = layout.buildDirectory.file("generated/pack/build.txt")
    val text = if (buildSha != null) "1.0.${runNumber ?: 0} $buildSha" else "local"
    inputs.property("text", text)
    outputs.file(out)
    doLast { out.get().asFile.apply { parentFile.mkdirs(); writeText(text) } }
}
tasks.named("processResources") { dependsOn(writeBuildInfo) }

compose.desktop {
    application {
        mainClass = "srh.desktop.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8", "-Xmx768m")
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "StrokeRecoveryHelper"
            // MSI needs a numeric MAJOR.MINOR.BUILD version.
            packageVersion = "1.0.${runNumber ?: 0}"
            description = "Speech and thinking practice (Windows)"
            vendor = "Stroke Recovery Helper"
            modules("java.net.http", "java.desktop", "java.prefs")
            windows {
                // Installs for the current user only (no administrator rights), with a Start menu and desktop shortcut.
                perUserInstall = true
                shortcut = true
                menu = true
                menuGroup = "Stroke Recovery Helper"
                // Fixed, so a new version installs over the old one and keeps the data.
                upgradeUuid = "6b0c7f1e-3c55-4a8e-9a43-5d2f0e9b7a21"
            }
        }
    }
}
