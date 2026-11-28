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
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A reused node stops `findBufferSize`'s scan, but upstream keeps the siblings it had already
 * collected and still packs them into a [TreeBuffer] (`break scan` in `@lezer/common` 1.5.1). The
 * port used to throw that partial result away, giving each sibling its own [Tree], so every
 * incremental parse built a different tree shape from upstream's (#528).
 */
class BuildTreeReuseBufferTest {
    private val types = listOf("T", "q", "a").mapIndexed { id, name ->
        NodeType.define(NodeTypeSpec(name = name, id = id))
    }
    private val nodeSet = NodeSet(types)

    @Test
    fun siblingsAfterANodeContainingAReusedTreeShareABuffer() {
        val reused = Tree(types[2], emptyList(), emptyList(), 10)
        // q(0..10) wrapping a reused node, then two leaves a(10..12) and a(12..14).
        val buffer = listOf(0, 0, 10, -1, 1, 0, 10, 8, 2, 10, 12, 4, 2, 12, 14, 4)
        val tree = Tree.build(
            TreeBuildSpec(
                buffer = TreeBuildBuffer.ListBuffer(buffer),
                nodeSet = nodeSet,
                topID = 0,
                reused = listOf(reused),
                length = 14
            )
        )
        // Expected values from @lezer/common 1.5.1's Tree.build on the same input:
        // children `T(q)@0 B[2,0,2,4,2,2,4,8]@10`, toString `T(q(a),a,a)`.
        assertEquals("T(q(a),a,a)", tree.toString())
        assertEquals(listOf(0, 10), tree.positions)
        assertEquals("q", (tree.children[0] as Tree).type.name)
        val leaves = tree.children[1]
        assertTrue(leaves is TreeBuffer, "expected the two leaves in one TreeBuffer, got $leaves")
        assertContentEquals(intArrayOf(2, 0, 2, 4, 2, 2, 4, 8), leaves.buffer)
        assertEquals(4, leaves.length)
    }
}
