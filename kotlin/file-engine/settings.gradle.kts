// The file engine (specs/file-engine.md), a standalone Kotlin/JVM Gradle build: a host adds
// includeBuild("ks-utility/kotlin/file-engine") and depends on "com.ks:file-engine".
pluginManagement {
    repositories {
        mavenCentral()
        // Google's copy of Maven Central, used when Central refuses a CI runner (rate limits).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

rootProject.name = "file-engine"

includeBuild("../archive-engine")
