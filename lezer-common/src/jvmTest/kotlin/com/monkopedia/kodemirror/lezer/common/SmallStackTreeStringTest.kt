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
package com.monkopedia.kodemirror.lezer.common

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Printing trees at the depth `@lezer/lr`'s stack-depth cut allows (~2,800 levels) on a 512 KB
 * thread stack, the default for secondary threads on Apple platforms (#535).
 */
class SmallStackTreeStringTest {
    @Test
    fun treeAtTheCutDepthPrintsOnA512KStack() = onSmallStack {
        assertEquals("Doc(${nested(2800, "x-y")})", deepTree(2800).toString())
    }

    @Test
    fun bufferAtTheCutDepthPrintsOnA512KStack() = onSmallStack {
        assertEquals(nested(2800, "\"x-y\""), deepBuffer(2800).toString())
    }

    private fun onSmallStack(block: () -> Unit) {
        var failure: Throwable? = null
        val thread = Thread(
            null,
            {
                try {
                    block()
                } catch (t: Throwable) {
                    failure = t
                }
            },
            "small-stack",
            512L * 1024
        )
        thread.start()
        thread.join()
        failure?.let { throw it }
    }
}
