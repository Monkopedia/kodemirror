// ktlint and spotless (with the Apache-2.0 + NOTICE license header) for every Kotlin project in the
// build: the published libraries through `kodemirror.library`, and the samples, which apply this
// on its own because they are not published (#320).
plugins {
    id("org.jlleitschuh.gradle.ktlint")
    id("com.diffplug.spotless")
}

ktlint {
    android.set(true)
}

// Generated sources (the showcase's Compose resource accessors, package `….generated.resources`
// under build/) are not ours to format; no checked-in source lives under such a path.
tasks.withType<org.jlleitschuh.gradle.ktlint.tasks.BaseKtLintCheckTask>().configureEach {
    exclude("**/generated/resources/**")
}

spotless {
    kotlin {
        target("src/**/*.kt")
        licenseHeaderFile(rootProject.file("spotless/license-header.kt"))
    }
}
