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

spotless {
    kotlin {
        target("src/**/*.kt")
        licenseHeaderFile(rootProject.file("spotless/license-header.kt"))
    }
}
