// A host that includes the engine as an app does (includeBuild), beside ks-utility's helpers.
// CI builds it: what works in this build's own sample hosts can still fail when included.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        // Google's copy of Maven Central, used when Central refuses a CI runner (rate limits).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        // The Gradle Plugin Portal last, and never for JetBrains' plugins: its plugin marker POMs
        // differ in bytes from Maven Central's, which dependency verification refuses (KU-065).
        gradlePluginPortal {
            content { excludeGroupByRegex("org\\.jetbrains(\\..*)?") }
        }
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
