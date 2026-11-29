/*
 * Copyright 2026 Jason Monk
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
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Asserts the class-file version of what a module publishes, read from the artifacts themselves:
 * the jvm jar and the `classes.jar` inside the Android release AAR (#307). #237 shipped class-65
 * bytecode for three releases while the build script declared Java 11, so the check reads the
 * bytes, not the configuration.
 *
 * Before it trusts the artifacts it proves the reader discriminates: [control] (kotlin-stdlib,
 * class 52 throughout) must read as non-empty and at or below the floor, and synthetic class
 * headers one version above and at the floor must fail and pass.
 */
abstract class VerifyClassFileVersion : DefaultTask() {
    /** The published jars and AARs to read. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val artifacts: ConfigurableFileCollection

    /** A jar known to be compiled for class 52, for the positive control. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val control: ConfigurableFileCollection

    /** The highest class-file major version allowed (55 for Java 11). */
    @get:Input
    abstract val maxMajorVersion: Property<Int>

    @TaskAction
    fun verify() {
        val floor = maxMajorVersion.get()
        selfTest(floor)

        val counts = sortedMapOf<Int, Int>()
        val offenders = mutableListOf<String>()
        for (file in artifacts.files.filter { it.exists() }) {
            file.inputStream().use { input ->
                readClasses(input, file.name) { entry, major ->
                    counts.merge(major, 1, Int::plus)
                    if (major > floor && offenders.size < 10) offenders += "$entry: class $major"
                }
            }
        }
        if (counts.isEmpty()) {
            throw GradleException("No class files found in ${artifacts.files}; nothing was verified.")
        }
        logger.lifecycle("Class-file versions in ${artifacts.files.map { it.name }}: $counts")
        if (counts.lastKey() > floor) {
            throw GradleException(
                "Published bytecode above class $floor: $counts\n" + offenders.joinToString("\n")
            )
        }
    }

    private fun selfTest(floor: Int) {
        val controlCounts = sortedMapOf<Int, Int>()
        for (file in control.files) {
            file.inputStream().use { input ->
                readClasses(input, file.name) { _, major -> controlCounts.merge(major, 1, Int::plus) }
            }
        }
        check(controlCounts.isNotEmpty() && controlCounts.lastKey() <= floor) {
            "Positive control failed: ${control.files.map { it.name }} read as $controlCounts"
        }
        check(majorOf(classHeader(floor + 1)) > floor && majorOf(classHeader(floor)) <= floor) {
            "Self-test failed: the reader does not tell class ${floor + 1} from class $floor"
        }
    }

    private fun classHeader(major: Int) = byteArrayOf(
        0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte(),
        0, 0, (major shr 8).toByte(), major.toByte()
    )

    companion object {
        /** The major version in a class file's header (bytes 6-7), or -1 if it is not one. */
        fun majorOf(header: ByteArray): Int {
            if (header.size < 8 || header[0] != 0xCA.toByte() || header[1] != 0xFE.toByte() ||
                header[2] != 0xBA.toByte() || header[3] != 0xBE.toByte()
            ) {
                return -1
            }
            return ((header[6].toInt() and 0xFF) shl 8) or (header[7].toInt() and 0xFF)
        }

        /**
         * Calls [onClass] for every `.class` entry in the zip [input], recursing into nested jars
         * (an AAR's `classes.jar` and the jars under `libs`). `module-info` and multi-release
         * entries under `META-INF/versions` are skipped: they target newer JDKs by design.
         */
        fun readClasses(input: InputStream, name: String, onClass: (String, Int) -> Unit) {
            val zip = ZipInputStream(input)
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.name.endsWith(".jar") -> readClasses(zip, "$name!${entry.name}", onClass)
                    entry.name.endsWith(".class") &&
                        !entry.name.startsWith("META-INF/versions/") &&
                        !entry.name.endsWith("module-info.class") ->
                        onClass("$name!${entry.name}", majorOf(zip.readNBytes(8)))
                }
            }
        }
    }
}
