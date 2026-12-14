import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The file engine (specs/file-engine.md): format detection, safe read-only document parsing
// (TXT, MD, CSV, DOCX, XLSX), legacy DOC/XLS rejection, seekable chunked AES-256-GCM encrypted
// store, atomic writes, symlink-loop-safe traversal, and archive delegation.
// Plain Kotlin/JVM (no Android SDK, no Compose, zero heavy third-party deps).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.binary.compatibility)
}

// The public API is written down in api/file-engine.api: `./gradlew apiCheck` fails on a
// change to it, and `./gradlew apiDump` records an intended one.
tasks.matching { it.name == "apiCheck" }.configureEach {
    mustRunAfter(tasks.matching { it.name == "apiDump" })
}

// The coordinates a host app's included build resolves: com.ks:file-engine.
group = "com.ks"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    api("com.ks:archive-engine")
    api(libs.kotlinx.coroutines.core)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
}
