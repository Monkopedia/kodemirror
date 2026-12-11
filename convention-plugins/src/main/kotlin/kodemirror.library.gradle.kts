/*
 * Copyright 2025 Jason Monk
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Originally based on CodeMirror 6 by Marijn Haverbeke, licensed under MIT.
 * See NOTICE file for details.
 */

import com.android.build.api.variant.LibraryAndroidComponentsExtension
import java.util.concurrent.Callable
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.multiplatform")
    id("kodemirror.lint")
    id("org.jetbrains.kotlinx.atomicfu")
    id("org.jetbrains.kotlinx.kover")
    id("org.jetbrains.dokka")
    id("org.jetbrains.kotlinx.binary-compatibility-validator")
    id("com.vanniktech.maven.publish")
    signing
}

group = "com.monkopedia.kodemirror"
// `version` comes from the root gradle.properties, shared with the BOM (#317).

android {
    namespace = "com.monkopedia.kodemirror.${project.name.replace("-", ".")}"
    // 37: Compose 1.12's AARs require it of every module that depends on them (#445).
    compileSdk = 37
    defaultConfig {
        minSdk = 24
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    // What consumers must RUN, declared rather than inherited. Nothing here used to set a Kotlin
    // `jvmTarget` or a `jvmToolchain`, so every JVM and Android compilation silently took the
    // target of whatever JDK Gradle happened to be running on — the CI runners' pinned JDK 21 —
    // contradicting the `compileOptions { VERSION_11 }` written directly above. KMP publishes no
    // `org.gradle.jvm.version` attribute, so Gradle cannot reject the variant for an older JDK
    // consumer with a readable message; they get a raw `UnsupportedClassVersionError`. See #237.
    //
    // `-Xjdk-release=11` covers a gap `jvmTarget` alone leaves **on the jvm target only**:
    // `jvmTarget` controls the bytecode emitted, while the JDK API surface the compiler resolves
    // against comes from the compiling JDK. Without it the jvm compilation emits class-55
    // bytecode that can still call a JDK 21 method — #237's own symptom one level down, an
    // `UnsupportedClassVersionError` traded for a `NoSuchMethodError`. Measured on the `jvm`
    // compilation: `list.removeLast()` in `commonMain` emits `CollectionsKt.removeLast` with the
    // flag and `java/util/List.removeLast` without it.
    //
    // It does NOT guard the android compilation, and #258 was an Android bug. `androidTarget`
    // resolves against the `compileSdk` `android.jar` (36 when measured) rather than the JDK's
    // `ct.sym`, and that `android.jar` exports `removeLast`/`removeFirst`/`reversed`, so the same
    // line still emits `java/util/List.removeLast` for Android with the flag present — measured,
    // and `jvmToolchain(11)` has the identical blind spot. The Android-side guard for that class is
    // `NewApi` in Android Lint, which reads `commonMain` at all only because of the source
    // registration further down this file (#263); `:state:lintDebug` fails that probe with
    // "requires API level 35 (current min is 24)". The flag is still declared on both targets so
    // the two blocks read alike and neither drifts, but it does nothing on the android one.
    //
    // `jvmToolchain(11)` would set the target and restrict the JDK API surface in one line, and
    // was the stated default on #237, but it also pins the JVM that *tests* run on. When this was
    // written `:lsp-client`'s dependency `com.monkopedia.lsp:lsp-jvm:1.2.1` was 1450/1450 class
    // 65, so every test in that module died at class-load time under a JDK 11 test JVM; 1.3.0 is
    // class 55 and passes there (#308). This pair reaches the same published bytecode with build
    // and tests still on JDK 21.
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
            freeCompilerArgs.add("-Xjdk-release=11")
        }
    }
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
            freeCompilerArgs.add("-Xjdk-release=11")
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            testTask {
                useKarma {
                    useChromeHeadless()
                    // #614: sends karma-webpack's bundle to KODEMIRROR_KARMA_WEBPACK_OUTPUT.
                    useConfigDirectory(rootDir.resolve("karma.config.d"))
                }
            }
        }
    }

    // Native targets — compile but largely untested.
    macosArm64()
    iosArm64()
    iosSimulatorArm64()

    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain.dependencies {
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        // Android shares platform code with JVM
        androidMain.get().dependsOn(jvmMain.get())
    }
}

// #263 — Android Lint's source providers come from the AGP variant's `sources`, and under the
// legacy `com.android.library` + `androidTarget()` combination those cover only
// `src/main/java`, `src/debug/java`, `src/androidMain/kotlin`, `src/main/kotlin` and
// `src/debug/kotlin`. Every KMP source set that `androidMain` merely `dependsOn` — `commonMain`
// above all, where essentially this whole library lives, and `jvmMain`, which `androidMain`
// depends on here — is invisible to lint, so `lintDebug` reported "No issues found" while
// reading almost nothing. #258 (34 `removeLast()`/`removeFirst()` calls that throw
// NoSuchMethodError below API 35) sat in `commonMain` and `NewApi` never saw it.
//
// Register the dependsOn closure with the variant's Kotlin sources so lint analyses it. The
// KMP plugin drives the Android Kotlin compilation from its own source-set model, so this
// addition reaches lint without duplicating sources into any compile task.
extensions.getByType<LibraryAndroidComponentsExtension>().onVariants { variant ->
    val kotlinSources = variant.sources.kotlin ?: return@onVariants
    val androidMain =
        extensions.getByType<KotlinMultiplatformExtension>().sourceSets.findByName("androidMain")
            ?: return@onVariants
    val closure = linkedSetOf<KotlinSourceSet>()
    val queue = ArrayDeque(androidMain.dependsOn)
    while (queue.isNotEmpty()) {
        val sourceSet = queue.removeFirst()
        if (closure.add(sourceSet)) queue.addAll(sourceSet.dependsOn)
    }
    closure.asSequence()
        .flatMap { it.kotlin.srcDirs }
        .filter { it.isDirectory }
        .map { it.relativeTo(projectDir).path }
        .distinct()
        .forEach(kotlinSources::addStaticSourceDirectory)
}

apiValidation {
    // Six platform coordinates are published (jvm, android, wasmJs, macosArm64, iosArm64,
    // iosSimulatorArm64) but the plain `.api` dumps only cover the two JVM-family ones. With klib
    // validation off, `klibApiCheck` still sat in the task graph, was still invoked by `apiCheck`,
    // and still reported green — while every one of its tasks was SKIPPED, so four of the six
    // published ABIs were unvalidated and "apiCheck passes" did not mean what it read as. See #222.
    // Enabling it adds one `<module>.klib.api` per module alongside the jvm/android dumps, and the
    // Apple coverage in them is real rather than approximated. Kotlin/Native cross-compiles the
    // Apple klibs from Linux, so all four `<target>ApiBuild` families run for all 57 modules on the
    // Linux runner and each dump is compared against genuinely built iosArm64 / iosSimulatorArm64 /
    // macosArm64 / wasmJs ABI. `klibApiMergeInferred` does not execute at all — measured 57
    // `klibApiMerge`, 0 inferred, 0 inference warnings. So the Linux `check` job is the whole ABI
    // gate. `ci-apple.yml` runs only `macosArm64Test` and `iosSimulatorArm64Test` and no
    // `apiCheck`; adding one there would duplicate what Linux already covers.
    @OptIn(kotlinx.validation.ExperimentalBCVApi::class)
    klib {
        enabled = true
    }
    // Filter Compose compiler-generated ComposableSingletons from public API.
    // These have hash-based method names that change with any code modification.
    ignoredClasses.addAll(
        listOf(
            "com.monkopedia.kodemirror.search.ComposableSingletons\$SearchKt",
            "com.monkopedia.kodemirror.lint.ComposableSingletons\$LintKt"
        )
    )
}

// wasmJs tests are opt-in per module: a module only gets a wasm test run once someone has
// confirmed it actually passes there. The flag is read in `afterEvaluate` so the module's own
// build script has already run by the time the decision is made. See #197 (the flag) and #202
// (moving the runner from Node to a headless browser). The runner is Karma/Chrome-headless
// rather than Node because skiko ships a browser-only emscripten build of `skiko.mjs`: under
// Node it aborts with "both async and sync fetching of the wasm failed", so every
// Compose-reaching module needs a real browser environment.
val kodemirrorLibrary = extensions.create<KodemirrorLibraryExtension>("kodemirrorLibrary")
kodemirrorLibrary.wasmJsTests.convention(false)

afterEvaluate {
    val wasmJsTestsEnabled = kodemirrorLibrary.wasmJsTests.get()
    tasks.configureEach {
        if (name.startsWith("wasmJsTest") || name == "wasmJsBrowserTest") {
            enabled = wasmJsTestsEnabled
        }
    }

    // A Compose-reaching wasm test bundle imports `./skiko.mjs` from its own package
    // directory. The Compose Gradle plugin puts that file there (`processSkikoRuntimeForKWasm`)
    // only for the modules that apply it directly, so modules that reach Compose transitively
    // — every `:lang-*`, `:legacy-modes` — have to unpack the same artifact themselves or
    // webpack fails with "Can't resolve './skiko.mjs'". The skiko version is taken from the
    // module's own resolved wasm test classpath, so Compose-free modules add nothing.
    if (wasmJsTestsEnabled && !pluginManager.hasPlugin("org.jetbrains.compose")) {
        val unpackSkiko = tasks.register<Copy>("unpackSkikoWasmRuntimeForWasmJsTest") {
            description = "Unpacks the skiko web runtime into the wasmJs test resources."
            from(
                Callable {
                    val skikoVersion = configurations.getByName("wasmJsTestRuntimeClasspath")
                        .incoming.resolutionResult.allComponents
                        .firstNotNullOfOrNull { component ->
                            component.moduleVersion
                                ?.takeIf { it.group == "org.jetbrains.skiko" }
                                ?.version
                        }
                    skikoVersion?.let { version ->
                        zipTree(
                            configurations.detachedConfiguration(
                                dependencies.create(
                                    "org.jetbrains.skiko:skiko-js-wasm-runtime:$version"
                                )
                            ).singleFile
                        )
                    } ?: emptyList<Any>()
                }
            )
            into(layout.buildDirectory.dir("kodemirror/skiko-wasm-test-runtime"))
        }
        tasks.named<ProcessResources>("wasmJsTestProcessResources") {
            from(unpackSkiko)
        }
    }
}

// #307 — the class-file version of what ships, read from the jvm jar and the Android release
// AAR. Java 11 (class 55) is the floor the `jvmTarget` blocks above declare; #237 shipped class 65
// while the build script said 11, so this reads the bytes rather than the configuration.
tasks.register<VerifyClassFileVersion>("verifyClassFileVersion") {
    group = "verification"
    description = "Fails if the published jvm jar or Android AAR holds bytecode above class 55."
    artifacts.from(tasks.named("jvmJar"), tasks.named("bundleReleaseAar"))
    control.from(
        configurations.named("jvmRuntimeClasspath").map { classpath ->
            classpath.filter { it.name.matches(Regex("kotlin-stdlib-[0-9.]+\\.jar")) }
        }
    )
    maxMajorVersion.set(55)
}

// #614 — keep Karma's webpack bundle out of /tmp. karma-webpack writes every browser test run's
// bundle (~46 MB) to `os.tmpdir()/_karma_webpack_<random>` and never removes it; where /tmp is
// RAM-backed tmpfs, hundreds of local runs used up 20 GB of memory. `karma.config.d/` points the
// bundle at a per-task directory under build/, which `clean` removes and each run clears first,
// so at most one run's bundle is kept per task. (Setting TMPDIR instead would also move
// Chrome's singleton socket, whose path then exceeds the 108-byte Unix socket limit.)
tasks.withType<KotlinJsTest>().configureEach {
    val bundleDir = layout.buildDirectory.dir("tmp/karma-webpack/$name").get().asFile
    environment("KODEMIRROR_KARMA_WEBPACK_OUTPUT", bundleDir.absolutePath)
    doFirst {
        bundleDir.deleteRecursively()
        bundleDir.mkdirs()
    }
}

// Compose 1.12 fails a wasm Compose UI test run up front unless the wasmJs target declares
// `binaries.executable()` (CMP-4906), on the theory that otherwise nothing bundles the skiko
// runtime. This build already provides it: Compose-plugin modules get `skiko.mjs` from the plugin's
// own `processSkikoRuntimeForKWasm`, and the rest unpack it above (#202), and the wasm Compose UI
// suites run and pass that way. Declaring an executable in every library instead would add a
// production link to each module's `assemble`, so the check is switched off (#445).
tasks.matching { it.name.startsWith("checkComposeUiTestConfigurationFor") }.configureEach {
    enabled = false
}

// #423 — at most two Kotlin/Wasm links at a time, build-wide. Every link runs in the one shared
// Kotlin daemon, and linking a wasm test binary is the heaviest thing that daemon does. CI's
// `check` links one per wasm-tested module; unbounded, they overlap and exhaust the daemon's 4 GB
// heap. Locally that fails with `OutOfMemoryError: GC overhead limit exceeded`; on a hosted
// runner it can show up as a silent GC stall until the job hits its timeout. Raising the heap
// only moves the cliff, since the overlap grows with the worker count; capping it does not.
val wasmLinkLimiter = gradle.sharedServices.registerIfAbsent(
    "wasmLinkLimiter",
    WasmLinkLimiter::class
) {
    maxParallelUsages.set(2)
}
tasks.withType<KotlinJsIrLink>().configureEach {
    usesService(wasmLinkLimiter)
}

// Print the exception — message included — for every failed test. Gradle's default listener
// prints only `<exception class> at <file>:<line>`, which on Kotlin/Native reads
// `kotlin.AssertionError at null:-1` and throws away the assertion message the test author
// wrote. That makes a CI-only failure on a host you cannot reproduce locally (the Apple
// targets, from a Linux box) essentially undiagnosable without re-running the job.
tasks.withType<AbstractTestTask>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
        showStackTraces = true
    }
}

mavenPublishing {
    pom {
        name.set(project.name)
        description.set("Kotlin Multiplatform port of CodeMirror 6 for Compose Multiplatform")
        url.set("https://github.com/Monkopedia/kodemirror")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }
        developers {
            developer {
                id.set("monkopedia")
                name.set("Jason Monk")
                email.set("monkopedia@gmail.com")
            }
        }
        scm {
            connection.set("scm:git:git://github.com/Monkopedia/kodemirror.git")
            developerConnection.set("scm:git:ssh://github.com/Monkopedia/kodemirror.git")
            url.set("https://github.com/Monkopedia/kodemirror/")
        }
    }
    // automaticRelease = true publishes straight to the Central Portal on a successful
    // deploy, skipping the manual "Publish" click in the Sonatype Central Portal UI.
    publishToMavenCentral(automaticRelease = true)
    // Sign released artifacts only. SNAPSHOT builds (e.g. local `publishToMavenLocal`
    // iteration) skip signing: the Central Portal does not require signatures for
    // snapshots, and skipping avoids needing a GPG key for fast local loops.
    if (!version.toString().endsWith("SNAPSHOT")) {
        signAllPublications()
    }
}

// Sign released artifacts only. SNAPSHOT builds (local `publishToMavenLocal`
// iteration) skip signing entirely — no GPG key needed for the fast local loop.
if (!version.toString().endsWith("SNAPSHOT")) {
    signing {
        useGpgCmd()
        sign(extensions.getByType<PublishingExtension>().publications)
    }

    afterEvaluate {
        tasks.withType<Sign> {
            val signingTask = this
            tasks.withType<AbstractPublishToMaven> {
                dependsOn(signingTask)
            }
        }
    }
}
