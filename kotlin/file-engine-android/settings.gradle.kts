// The file engine's Android PDF renderer (specs/file-engine.md, "PDF"), a standalone Gradle build:
// a host adds includeBuild("ks-utility/kotlin/file-engine-android") and depends on
// "com.ks:file-engine-android" from its Android code (it brings com.ks:file-engine with it).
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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

rootProject.name = "file-engine-android"

includeBuild("../file-engine")
