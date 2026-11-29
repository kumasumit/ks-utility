// The smallest desktop host of the playback engine, built and run by CI: it bundles libVLC with
// the engine's script and plays the file named by -Pmedia.
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin { jvmToolchain(17) }

dependencies { implementation(project(":")) }

application { mainClass.set("MainKt") }

apply(from = rootProject.file("bundled-vlc.gradle.kts"))

tasks.named<JavaExec>("run") {
    // libVLC is bundled for macOS and Windows only.
    if (tasks.findByName("bundleVlc") != null) dependsOn("bundleVlc")
    systemProperty("sample.vlc", layout.buildDirectory.dir("vlc-resources").get().asFile.path)
    providers.gradleProperty("media").orNull?.let { args(it) }
}
