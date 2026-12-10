plugins { kotlin("multiplatform") }
kotlin {
    jvm()  // Android consumes this module via an androidTarget() added where the Android SDK is available; iOS targets are added on a Mac.
    sourceSets { commonTest.dependencies { implementation(kotlin("test")) } }
}
