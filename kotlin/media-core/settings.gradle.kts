// The media engine's headless core (specs/plan-media-engine.md, section 2.2), a standalone
// Kotlin/JVM Gradle build: a host adds includeBuild("ks-utility/kotlin/media-core") and depends on
// "com.ks:media-core".
pluginManagement {
    repositories {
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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

rootProject.name = "media-core"
