import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The archive engine (specs/archive-engine.md): format detection, inspection, extraction, creation,
// security guards, and smart extraction planning. Plain Kotlin/JVM (no Android SDK, no Compose).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.binary.compatibility)
}

// The public API is written down in api/archive-engine.api: `./gradlew apiCheck` fails on a
// change to it, and `./gradlew apiDump` records an intended one.
tasks.matching { it.name == "apiCheck" }.configureEach {
    mustRunAfter(tasks.matching { it.name == "apiDump" })
}

// The coordinates a host app's included build resolves: com.ks:archive-engine.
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
    api(libs.kotlinx.coroutines.core)
    implementation(libs.commons.compress)
    implementation(libs.xz)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnitPlatform()
}
