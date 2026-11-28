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
package com.monkopedia.kodemirror.lezer.lr

import kotlin.test.Test

/**
 * The stack-depth cut on JSON nested 10,000 deep (#327). Without the cut this overflows `buildTree`
 * on a stack of up to ~3 MB and, with more, parses without the error nodes upstream produces; so
 * main fails either way.
 *
 * The parse runs on a 16 MB stack because the cut alone does not make this input safe on the JVM:
 * a default 1 MB thread stack still overflows in `buildTree`'s `takeNode` at the ~2,802 levels the
 * cut allows (#495). Drop the thread once #495 makes tree building survive that depth.
 */
class DeeplyNestedJsonJvmTest {
    @Test
    fun deeplyNestedJsonParsesLikeUpstream() {
        var failure: Throwable? = null
        val thread = Thread(
            null,
            {
                try {
                    assertDeeplyNestedJsonParsesLikeUpstream()
                } catch (t: Throwable) {
                    failure = t
                }
            },
            "deep-json",
            16L * 1024 * 1024
        )
        thread.start()
        thread.join()
        failure?.let { throw it }
    }
}
