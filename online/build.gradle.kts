plugins { kotlin("multiplatform") }
kotlin {
    jvm()
    sourceSets {
        commonMain.dependencies { implementation(project(":core")) }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
