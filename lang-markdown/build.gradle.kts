plugins {
    id("kodemirror.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":lezer-common"))
            implementation(project(":lezer-highlight"))
            implementation(project(":lezer-lr"))
            implementation(project(":language"))
            implementation(project(":state"))
            implementation(project(":view"))
            implementation(project(":autocomplete"))
            implementation(project(":lang-html"))
        }
        // Fenced code in the tests is parsed as JavaScript and CSS.
        commonTest.dependencies {
            implementation(project(":lang-javascript"))
            implementation(project(":lang-css"))
        }
    }
}

// wasmJs tests verified green on the headless-browser runner (#202).
kodemirrorLibrary {
    wasmJsTests.set(true)
}
