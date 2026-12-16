---
type: Specification
title: Self-test helpers for Kotlin apps
description: The dev-only module com.ks:utility-selftest (result line, sandbox, layout audit, environment), its public API, the Android API level it keeps to, and how a Compose Desktop app and an androidTest suite use it.
tags: [self-test, kotlin, testing, layout, android]
---

# Self-test helpers for Kotlin apps

Part of the built-in self-test of D61 (the contract, the runner and the other stacks are in `self-test.md`). This file covers only `kotlin/utility-selftest`, `com.ks:utility-selftest`, package `com.ks.utility.selftest`. Plain Kotlin/JVM, the standard library only, no Compose and no Android SDK.

## Where it may go

- **Never in a production build.** It is not part of the `com.ks:utility` wrapper: the wrapper's `check` fails when its resolved `base` graph holds anything outside its list ([One module per helper](plan-modules.md)), and the capability check refuses any other ks-utility module that needs it.
- An app takes it only in a development configuration: `androidTestImplementation` (Android and Google TV), or on desktop a dependency and source folder that exist only in the DEV build. `ks-suite-check` refuses it in any other configuration (`implementation`, `api`, `debugImplementation`; allowed are `test*`, `androidTest*`, `*devImplementation`, and a block whose header names `dev`, such as `if (dev) { ... }` or `val devMain by getting { ... }`).
- App code never reads `KS_SELFTEST` itself; it asks [`SelfTestEnvironment`](#environment). A production desktop build does not contain the module and ignores the variable.

## The pieces

| Class | What it does |
|---|---|
| `SelfTestEnvironment.read(env)` | `KS_SELFTEST` (`1` or `true`), `KS_SELFTEST_OUT`, `KS_SELFTEST_SHOTS`, `KS_SELFTEST_TIMEOUT` (1 to 86400 s, default 180; a bad value throws `IllegalArgumentException`, which the app turns into exit code 2). The map is a parameter: `System.getenv()` by default, instrumentation arguments on Android. |
| `SelfTestResult(appId, platform, version, progress, stdout)` | `step(id)` records a passed step and sends `KS_SELFTEST_PROGRESS <id>` to `progress` (standard error by default; Android passes `Log.i`). `pass(out)` and `fail(failedStep, reason, out, shot)` write the one-line result, a temporary file renamed over `out` (created with its folders), and `stdout`, then return the line. `pass` with no step throws. |
| `SelfTestSandbox` | `create(prefix, parent)` makes a random folder; `resolve(name)` returns a path inside it and throws `IllegalArgumentException` for `..`, an absolute name, or a link that leaves it (a dangling link too); `close()` deletes everything without following links and throws `IOException` when something stayed. |
| `LayoutAudit` | `audit(window, root, tolerance, minSize)` and `englishInHindi(texts, allowed)`, below. |

The line is `KS_SELFTEST <app_id> <PASS|FAIL> platform=<os> version=<ver> dur=<ms>ms steps=[a,b] [failed=<id> reason=<msg>] [shot=<path>]`. Step ids and the app id are letters, digits, dot, dash and underscore (anything else throws, so a line is never ambiguous). Platform and version are made one word (anything else becomes `_`). The reason becomes one line of at most 300 characters (control characters and line breaks become spaces; `shot=` inside it becomes `shot:` so the real `shot=` stays the last field). Steps listed are the ones that passed; the failed step is named in `failed=` only.

### Layout audit

Plain rectangles, so it works for Compose Desktop (`onGloballyPositioned`), `ComposeTestRule` (`SemanticsNode.boundsInRoot`) and a `uiautomator dump` (`bounds="[l,t][r,b]"`). The app builds a tree of `Box(id, left, top, right, bottom, children)` and passes the window box and the root box. It reports, as `LayoutIssue(problem, id, detail)`:

- `OUTSIDE_WINDOW`, `OUTSIDE_PARENT`: a box beyond the window or its parent by more than the tolerance (1 px default). The children of a `scrollable` box are not checked against it (they are still checked against the window, so pass only what should be on screen).
- `EMPTY` (no width or height) and `SQUEEZED` (narrower or lower than `minSize`, 4 px default; the "one letter per line" case shows as a narrow text box).
- `OVERLAP`: two siblings overlapping by more than the tolerance in both directions, unless the parent is `layered`.

`englishInHindi(texts, allowed)` returns the texts that have a Latin letter and no Devanagari letter. Words in `allowed` (brand names, file types: `KS Vault`, `PDF`) are taken out first, whole words only, ignoring case. Run it on the visible texts with Hindi on (U1).

## Compose Desktop

The DEV build adds a source folder and the dependency; the production build adds a folder with the same entry point that does nothing and `KS_SELFTEST_ENABLED = false`, so `main()` is the same in both. In `desktop/mac/build.gradle.kts` (the existing `dev` flag):

```kotlin
val dev = providers.gradleProperty("ksVariant").orNull == "dev"
sourceSets.main { kotlin.srcDir(if (dev) "src/dev/kotlin" else "src/prod/kotlin") }
dependencies { if (dev) implementation("com.ks:utility-selftest") }
```

`src/prod/kotlin/SelfTestEntry.kt`:

```kotlin
const val KS_SELFTEST_ENABLED = false
fun selfTestRequested(): Boolean = false
```

`src/dev/kotlin/SelfTestEntry.kt` (the flows are the app's own; keep them out of the production code):

```kotlin
const val KS_SELFTEST_ENABLED = true
fun selfTestRequested(): Boolean = SelfTestEnvironment.read().enabled

fun runSelfTest(version: String): Int {
    val env = try { SelfTestEnvironment.read() } catch (e: IllegalArgumentException) { System.err.println(e.message); return 2 }
    val result = SelfTestResult("ks-zipextractor", System.getProperty("os.name"), version)
    val out = env.out?.let(::File)
    return try {
        SelfTestSandbox.create().use { box ->
            openSyntheticZip(box); result.step("open.zip")
            // ... the app's flows, each ending in result.step("<id>")
            val issues = LayoutAudit.audit(windowBox(), rootBox())
            check(issues.isEmpty()) { issues.joinToString("; ") }; result.step("layout")
        }
        result.pass(out); 0
    } catch (e: Exception) {
        result.fail("unknown", e.message ?: e.toString(), out); 1   // name the real step in an app
    }
}
```

`main()`: `if (KS_SELFTEST_ENABLED && selfTestRequested()) exitProcess(runSelfTest(version))`. `close()` of the sandbox throws when the cleanup fails, which becomes a FAIL (exit code 1: a clean teardown is part of PASS). On macOS the window is shown behind other windows and never activated (D55); that part is the app's. The runner enforces `KS_SELFTEST_TIMEOUT` from outside; the app may use `env.timeoutSeconds` for its own watchdog.

## androidTest (phone and Google TV)

```kotlin
dependencies { androidTestImplementation("com.ks:utility-selftest") }
```

The suite lives in the `*-androidTest.apk`, drives the real DEV app, and writes into the app under test's cache, from where the runner pulls the file (D61 section 1):

```kotlin
val ctx = InstrumentationRegistry.getInstrumentation().targetContext
val env = SelfTestEnvironment.read(InstrumentationRegistry.getArguments().keySet().associateWith { InstrumentationRegistry.getArguments().getString(it).orEmpty() })
val log = { line: String -> Log.i("KsSelfTest", line) }
val result = SelfTestResult("ks-vault", "android", BuildConfig.VERSION_NAME, progress = log, stdout = log)
val out = File(ctx.cacheDir, "selftest/result.txt")
SelfTestSandbox.create(parent = ctx.cacheDir.toPath()).use { box -> /* flows */ }
// Compose bounds: node.boundsInRoot -> Box(id, l, t, r, b); uiautomator: AccessibilityNodeInfo.getBoundsInScreen
```

## Android API level

Every app of the suite that sets one has `minSdk` 26 (`androidMinSdk = "26"` in the version catalogues of `ks-beam`, `ks-jaiplayer`, `ks-streamflix` and `ks-vault`; `minSdk = 26` in `ks-tv-launcher` and `ks-expense-manager`). `java.nio.file` (`Files`, `Path`, `ATOMIC_MOVE`, `walkFileTree`, `toRealPath`, `NOFOLLOW_LINKS`) exists from API 26, and `Character.UnicodeScript` from API 24, so both are safe. The module avoids what comes later: no `Path.of`, `Files.readString` or `Files.writeString` (API 33), and no `kotlin.io.path`. It is compiled for Java 17 bytecode like the other modules (the Android Gradle plugin desugars it). Checked by reading the calls, not by Android lint or a device run here. An app with a lower `minSdk` must not take it.

## Tests

`kotlin/utility-selftest/src/test`: the exact line, atomic write and failed write, the `PASS` rule, id and reason hygiene, the environment, the sandbox (names that leave, links that leave, dangling links, cleanup that never follows a link, a failed cleanup), and the layout audit. Public API in `kotlin/utility-selftest/api/` (`updateKotlinAbi`).
