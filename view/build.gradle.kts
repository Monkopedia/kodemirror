import java.util.Base64
import org.jetbrains.compose.ExperimentalComposeLibrary

plugins {
    id("kodemirror.library")
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.serialization)
    alias(libs.plugins.roborazzi)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":state"))
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(compose.ui)
            implementation(compose.foundation)
            implementation(compose.runtime)
        }
        commonTest.dependencies {
            // Needed by the Compose UI interaction tests in `commonTest/.../input`.
            implementation(project(":language"))
            implementation(project(":lezer-common"))
            implementation(project(":lezer-highlight"))
            implementation(project(":lang-javascript"))
            implementation(project(":commands"))
            implementation(project(":basic-setup"))
            @OptIn(ExperimentalComposeLibrary::class)
            implementation(compose.uiTest)
        }
        jvmTest.dependencies {
            implementation(project(":autocomplete"))
            implementation(project(":search"))
            implementation(project(":lezer-lr"))
            implementation(project(":kodemirror-test"))
            implementation(libs.roborazzi.compose.desktop)
            implementation(compose.desktop.uiTestJUnit4)
            implementation(compose.desktop.currentOs)
        }
        // Instrumented (on-device/emulator) tests. `androidInstrumentedTest` is NOT wired to
        // `commonTest` by the default hierarchy template — only `androidUnitTest` is — so the
        // edge is added by hand. That makes every `commonTest` class compile into the test APK;
        // which of them actually run is decided by the runner's `package` argument below.
        androidInstrumentedTest {
            dependsOn(commonTest.get())
            dependencies {
                implementation(libs.androidx.test.core)
                implementation(libs.androidx.test.runner)
                implementation(libs.androidx.test.ext.junit)
                // ComponentActivity — `runComposeUiTest` on Android hosts the composition in one
                // via ActivityScenario, and `src/androidInstrumentedTest/AndroidManifest.xml`
                // declares it.
                implementation(libs.androidx.activity.compose)
            }
        }
    }
}

// The Compose UI interaction tests in `commonTest/.../input` compile for Android but do not
// run as Android local unit tests. `runComposeUiTest` on Android launches a real
// ComponentActivity through ActivityScenario, so it needs an Android framework underneath:
// a plain unit-test JVM has none (it dies on a null `android.os.Build.FINGERPRINT`), and
// Robolectric — the usual answer — turns out not to give a trustworthy result here. Under
// `graphicsMode=LEGACY` all text measures to zero width, so every coordinate-based
// assertion is meaningless (a click 30px into a line resolves to the line's last character);
// under `graphicsMode=NATIVE` the metrics were right but a pointer press cleared Compose focus,
// which broke the focus and keyboard suites. That last divergence was read here as an
// environment artifact rather than a finding about the editor; the instrumented suite it asked
// for REFUTED that — the same 5 focus + 8 keyboard failures reproduced on an emulator — and the
// cause has since been traced and fixed (#259): Compose clears focus on a mouse or touchpad
// press that lands outside the focused node, which had nothing to do with the graphics mode and
// everything to do with the editor's focused node being a 1-dp hidden input. Robolectric is
// still not a trustworthy substitute here, because the LEGACY metrics problem stands, but it was
// not wrong about this one. Android coverage for these needs instrumented tests on a
// device/emulator; see #215. Everything else in `commonTest` still runs here.
// `testDebugUnitTest` / `testReleaseUnitTest` are the Android local-unit-test tasks; the JVM
// target's task is `jvmTest` and is deliberately left alone.
tasks.withType<Test>().matching { it.name.endsWith("UnitTest") }.configureEach {
    filter {
        excludeTestsMatching("com.monkopedia.kodemirror.view.input.*")
        isFailOnNoMatchingTests = false
    }
}

// The two tests that drive scrolling with the mouse wheel do not run on macOS native, because
// the test framework cannot deliver a wheel event there. Compose resolves a wheel delta through
// a per-platform `ScrollConfig`, and the macOS one
// (`foundation/src/macosMain/.../MacosScrollable.macos.kt`) reads the delta entirely off the
// underlying AppKit event — `event.appkitEventOrNull ?: return Offset.Zero`, then
// `hasPreciseScrollingDeltas` / `scrollingDeltaX` / `scrollingDeltaY` — and a
// `performMouseInput { scroll(...) }` event synthesized by the test harness carries no NSEvent,
// so every wheel injection resolves to zero for any Compose scrollable, not just this editor.
// Measured on a macOS runner: after a positive horizontal wheel, a negative one, and a vertical
// one, `horizontalScrollPx` and the first-visible line index were all still 0.
//
// This is a limitation of the harness, not of the editor and not of Compose on macOS: a real
// wheel or trackpad gesture carries an NSEvent, so macOS users scroll normally. iOS is
// unaffected — `UiKitScrollConfig` folds the delta out of the Compose `PointerInputChange`s
// themselves and needs no native event — which is exactly why the gap is macOS-only rather than
// native-wide, and why these same two tests pass on `iosSimulatorArm64`.
//
// Scoped to the two test methods rather than the target or the classes: everything else in
// those classes, and every other scroll test in the module, drives scrolling through semantics
// or a `scrollIntoView` transaction and runs on macOS unchanged.
tasks.withType<AbstractTestTask>().matching { it.name == "macosArm64Test" }.configureEach {
    filter.excludeTestsMatching(
        "com.monkopedia.kodemirror.view.input.HorizontalScrollTest.wheelScrollAdvancesClickOffset"
    )
    filter.excludeTestsMatching(
        "com.monkopedia.kodemirror.view.input.MixedContentScrollTest.longLineScrollsAmongShortLines"
    )
    filter.isFailOnNoMatchingTests = false
}

// wasmJs tests verified green on the headless-browser runner (#202).
kodemirrorLibrary {
    wasmJsTests.set(true)
}

// ── Android instrumented tests (#215) ────────────────────────────────────────────────────
// The interaction tests excluded from the local unit-test tasks above DO run here, on a real
// Android surface, where `runComposeUiTest` gets the ComponentActivity + ActivityScenario it
// needs. `package` narrows the on-device run to exactly that package: everything else in
// `commonTest` already runs on Android as a local unit test (`testDebugUnitTest`), and paying
// emulator time to run it a second time buys no information about the input layer.
android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["package"] = "com.monkopedia.kodemirror.view.input"
    }
}

// REVIEW CONTROL (#640): dump Roborazzi's actual/compare images for the bidi golden into the log.
val reviewDumpBidi = tasks.register("reviewDumpBidi") {
    doLast {
        val dir = layout.buildDirectory.dir("outputs/roborazzi").get().asFile
        dir.listFiles()?.filter {
            it.name.startsWith("bidi") && it.name.endsWith(".png")
        }?.forEach { f ->
            val b64 = Base64.getEncoder().encodeToString(f.readBytes())
            println("REVIEWDUMP-BEGIN ${f.name} ${b64.length}")
            b64.chunked(4000).forEach { println("REVIEWDUMP ${f.name} $it") }
            println("REVIEWDUMP-END ${f.name}")
        }
    }
}
tasks.matching { it.name == "jvmTest" }.configureEach { finalizedBy(reviewDumpBidi) }
