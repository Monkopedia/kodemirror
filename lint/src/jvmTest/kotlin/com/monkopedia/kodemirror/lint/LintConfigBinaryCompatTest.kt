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
package com.monkopedia.kodemirror.lint

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The 0.3.x `LintConfig` members a binary compiled against 0.3.x links to (#401). They are hidden
 * from source, so only reflection can call them.
 */
class LintConfigBinaryCompatTest {
    private val long = Long::class.javaPrimitiveType
    private val boolean = Boolean::class.javaPrimitiveType
    private val filter = Function1::class.java

    @Test
    fun oldConstructorKeepsADelayAndTreats750AsUnset() {
        val constructor = LintConfig::class.java.getConstructor(long, filter, filter, boolean)
        assertEquals(100L, constructor.newInstance(100L, null, null, false).delay)
        assertEquals(null, constructor.newInstance(750L, null, null, false).delay)
    }

    @Test
    fun oldDefaultsBridgeLeavesTheDelayUnset() {
        // What `LintConfig(autoPanel = true)` compiled to in 0.3.x: every bit but autoPanel's set.
        val constructor = LintConfig::class.java.getConstructor(
            long,
            filter,
            filter,
            boolean,
            Int::class.javaPrimitiveType,
            Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
        )
        val config = constructor.newInstance(0L, null, null, true, 0b0111, null)
        assertEquals(LintConfig(autoPanel = true), config)
    }

    @Test
    fun oldGetterReturnsTheDelayInEffect() {
        val getter = LintConfig::class.java.methods.single {
            it.name == "getDelay" && it.returnType == long
        }
        assertEquals(100L, getter.invoke(LintConfig(delay = 100)))
        assertEquals(750L, getter.invoke(LintConfig()))
    }
}
