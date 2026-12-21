plugins {
    kotlin("multiplatform") version "2.2.0" apply false
    // Windows app (desktop/): Compose Multiplatform. Its dependencies come partly from Google's Maven repository, so it builds on
    // GitHub Actions and on the owner's PC; core and online still build and test anywhere.
    kotlin("jvm") version "2.2.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.0" apply false
    id("org.jetbrains.compose") version "1.8.2" apply false
}
