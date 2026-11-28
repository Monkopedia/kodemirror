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
package com.monkopedia.kodemirror.state

import kotlin.test.Test
import kotlin.test.assertEquals

class FindClusterBreakTest {
    // Expected values from @codemirror/state 6.5.4 (#384): stepping back over a cluster longer
    // than 32 code units lands on the cluster start, not mid-cluster.
    @Test
    fun backwardBreakSkipsWholeLongCluster() {
        val long = "a" + "́".repeat(40) + "b"
        assertEquals(0, findClusterBreak(long, 41, forward = false))
        assertEquals(41, findClusterBreak(long, 42, forward = false))
        val short = "a" + "́".repeat(20) + "b"
        assertEquals(0, findClusterBreak(short, 21, forward = false))
    }

    /** Every forward break from 0 and every backward break from the end of [s]. */
    private fun breaks(s: String): String {
        val forward = generateSequence(0) { p ->
            if (p <
                s.length
            ) {
                findClusterBreak(s, p)
            } else {
                null
            }
        }
        val backward = generateSequence(s.length) { p ->
            if (p > 0) findClusterBreak(s, p, forward = false) else null
        }
        return "fwd ${forward.drop(1).joinToString(",")} bwd ${backward.drop(1).joinToString(",")}"
    }

    // Expected values from @codemirror/state 6.5.4 with @marijn/find-cluster-break 1.0.4, whose
    // Unicode 17 table adds the Indic spacing vowel signs (#405).
    @Test
    fun indicSpacingVowelSignsExtendTheCluster() {
        assertEquals("fwd 2 bwd 0", breaks("\u0915\u093e"))
        assertEquals("fwd 1,2,4,6 bwd 4,2,1,0", breaks("\u0928\u092e\u0938\u094d\u0924\u0947"))
        assertEquals("fwd 2 bwd 0", breaks("\u0b95\u0bbf"))
        assertEquals("fwd 2,3 bwd 2,0", breaks("a\u0897b"))
    }

    // Deliberate deviation from 1.0.4 (#405): its table drops the plane-14 Extend ranges, so
    // upstream gives "fwd 2,4,6,8,10,12,14,15" for this flag and "fwd 1,3,4" for the selector.
    @Test
    fun planeFourteenTagsAndVariationSelectorsStillExtend() {
        val england = "\uD83C\uDFF4" + listOf(0xE0067, 0xE0062, 0xE0065, 0xE006E, 0xE0067, 0xE007F)
            .joinToString("") { fromCodePoint(it) } + "x"
        assertEquals("fwd 14,15 bwd 14,0", breaks(england))
        assertEquals("fwd 3,4 bwd 3,0", breaks("a" + fromCodePoint(0xE0100) + "b"))
        val planeFourteen = (0xE0000..0xEFFFF).filter { isExtendingChar(it) }
        assertEquals((0xE0020..0xE007F) + (0xE0100..0xE01EF), planeFourteen)
    }

    @Test
    fun extendingCharacterCountIsUpstreamsPlusPlaneFourteen() {
        // 1.0.4's isExtendingChar holds for 2282 code points; plane 14 adds 96 tags and 240
        // variation selectors.
        assertEquals(2282 + 96 + 240, (0..0x10FFFF).count { isExtendingChar(it) })
    }
}
