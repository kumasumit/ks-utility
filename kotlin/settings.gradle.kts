pluginManagement {
    repositories {
        mavenCentral()
        // Google's copy of Maven Central, used when Central refuses a CI runner (rate limits).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        // The Gradle Plugin Portal last, and never for JetBrains' plugins: its plugin marker POMs
        // differ in bytes from Maven Central's, which dependency verification refuses (KU-068).
        gradlePluginPortal {
            content { excludeGroupByRegex("org\\.jetbrains(\\..*)?") }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        // The same mirror, for the build's own dependencies.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

// Apps include this build with includeBuild("ks-utility/kotlin") and depend on "com.ks:utility"
// (every standard-library helper) or on the modules they use ("com.ks:utility-app-update",
// "com.ks:utility-lang", "com.ks:utility-theme"). One module per helper (specs/plan-modules.md). The root name differs
// from the :utility module's, whose coordinates apps use.
rootProject.name = "ks-utility-kotlin"

include(":utility-json", ":utility-app-update", ":utility-lang", ":utility-theme", ":utility")
