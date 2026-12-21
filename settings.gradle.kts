pluginManagement { repositories { gradlePluginPortal(); mavenCentral(); google() } }
dependencyResolutionManagement { repositories { mavenCentral(); google() } }
rootProject.name = "stroke-recovery-helper"
include(":core")
include(":online")
include(":desktop")
