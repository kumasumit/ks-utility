// A host that includes the engine as an app does (includeBuild), beside ks-utility's helpers.
// CI builds it: what works in this build's own sample hosts can still fail when included.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs { create("libs") { from(files("../../gradle/libs.versions.toml")) } }
}

rootProject.name = "included-host"

includeBuild("../../..") // ks-utility/kotlin
includeBuild("../..") // ks-utility/kotlin/playback-engine
