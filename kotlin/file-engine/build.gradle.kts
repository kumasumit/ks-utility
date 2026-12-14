import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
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
    // KU-053: the no-disk test (EncryptedOoxmlNoDiskTest) watches java.io.tmpdir, so the tests get
    // their own empty one instead of the shared system folder.
    val testTmp = layout.buildDirectory.dir("test-tmpdir").get().asFile
    doFirst {
        testTmp.deleteRecursively()
        testTmp.mkdirs()
    }
    systemProperty("java.io.tmpdir", testTmp.absolutePath)
}

// The macOS PDF helper (native/pdf/ks_pdf_mac.c): a small program against the OS's own
// CoreGraphics and ImageIO, built with the Mac's clang on Apple silicon hosts only (suite rule)
// and bundled as natives/macos-arm64/ks_pdf_mac. Other hosts bundle nothing; Windows needs no build.
abstract class CompilePdfHelperTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun compile() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val arch = System.getProperty("os.arch").orEmpty().lowercase()
        if (!os.contains("mac") || (arch != "aarch64" && arch != "arm64")) {
            logger.lifecycle("Skipping the macOS PDF helper on $os/$arch (Apple silicon only).")
            return
        }
        val dir = File(out, "natives/macos-arm64").apply { mkdirs() }
        val binary = File(dir, "ks_pdf_mac")
        exec.exec {
            commandLine(
                "clang", "-O2", "-Wall", "-Werror", "-arch", "arm64", "-mmacosx-version-min=11.0",
                "-framework", "CoreFoundation", "-framework", "CoreGraphics", "-framework", "ImageIO",
                "-o", binary.absolutePath, source.get().asFile.absolutePath,
            )
        }
        exec.exec { commandLine("strip", "-x", binary.absolutePath) }
        // strip drops the linker's ad-hoc signature; Apple silicon runs only signed code.
        exec.exec { commandLine("codesign", "--force", "--sign", "-", binary.absolutePath) }
        val sha = MessageDigest.getInstance("SHA-256").digest(binary.readBytes()).joinToString("") { "%02x".format(it) }
        File(dir, "ks_pdf_mac.sha256").writeText("$sha\n")
    }
}

val compilePdfHelper = tasks.register<CompilePdfHelperTask>("compilePdfHelper") {
    group = "build"
    description = "Builds the macOS CoreGraphics PDF helper on Apple silicon hosts."
    source.set(layout.projectDirectory.file("native/pdf/ks_pdf_mac.c"))
    outputDir.set(layout.buildDirectory.dir("generated/pdf-helper"))
}

sourceSets.named("main") {
    resources.srcDir(compilePdfHelper.flatMap { it.outputDir })
}
