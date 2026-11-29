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
package com.monkopedia.kodemirror.lezer.common

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * lezer-lr can store a node whose size runs past the parent it sits in (#539): Big(0..9) claims
 * the two leaves before it, but P(8..10) claims only Big. When the leaves fall outside the buffer
 * being built, copying Big overran it and threw.
 */
class BuildTreeOverrunTest {
    private val types = listOf("T", "A", "Big", "P", "Q").mapIndexed { id, name ->
        NodeType.define(NodeTypeSpec(name = name, id = id, top = id == 0))
    }
    private val nodeSet = NodeSet(types)

    // A(0..1), A(1..2), Big(0..9) sized over both leaves, P(8..10) sized over Big, Q(0..10).
    private val buffer = listOf(1, 0, 1, 4, 1, 1, 2, 4, 2, 0, 9, 12, 3, 8, 10, 8, 4, 0, 10, 20)

    private fun build(maxBufferLength: Int) = Tree.build(
        TreeBuildSpec(
            buffer = TreeBuildBuffer.ListBuffer(buffer),
            nodeSet = nodeSet,
            topID = 0,
            maxBufferLength = maxBufferLength
        )
    )

    @Test
    fun nodeRunningPastTheBufferEndIsBuiltAsATree() {
        // Q is too long for a buffer, and the scan of its children stops at the first leaf
        // (it starts before Q's end minus 5), so P's buffer would end before Big's children.
        // @lezer/common 1.5.1 builds `T(Q(A,A))` here, with both A at 65536 and beyond: its
        // Uint16Array drops the overrunning writes and wraps their negative offsets.
        val tree = build(5)
        assertEquals("T(Q(P(Big(A,A))))", tree.toString())
        val cursor = tree.cursor(IterMode.INCLUDE_ANONYMOUS)
        do {
            assertTrue(cursor.to <= 10, "${cursor.name} ${cursor.from}-${cursor.to}")
        } while (cursor.next())
    }

    @Test
    fun nodeRunningPastItsParentInsideTheBufferStaysBuffered() {
        // Big's children are inside Q's buffer, so nothing overruns. Expected from
        // @lezer/common 1.5.1's Tree.build on the same input.
        val tree = build(1024)
        assertEquals("T(Q(P(Big(A,A))))", tree.toString())
        val only = tree.children.single()
        assertTrue(only is TreeBuffer, "expected one TreeBuffer, got $only")
        assertContentEquals(
            intArrayOf(4, 0, 10, 20, 3, 8, 10, 20, 2, 0, 9, 20, 1, 0, 1, 16, 1, 1, 2, 20),
            only.buffer
        )
    }

    @Test
    fun bufferEndingAtANestedRepeatIsKept() {
        // R(0..8) is too long for a buffer. Scanning its children stops at the first A, so
        // findBufferSize falls back to the state it saved at the nested R(0..4): a buffer of the
        // last two leaves. Expected from @lezer/common 1.5.1's Tree.build on the same input.
        val repeatTypes = listOf("T", "A", "R").mapIndexed { id, name ->
            NodeType.define(NodeTypeSpec(name = name, id = id, top = id == 0))
        }
        val tree = Tree.build(
            TreeBuildSpec(
                buffer = TreeBuildBuffer.ListBuffer(
                    listOf(1, 0, 2, 4, 1, 2, 4, 4, 2, 0, 4, 12, 1, 4, 6, 4, 1, 6, 8, 4, 2, 0, 8, 24)
                ),
                nodeSet = NodeSet(repeatTypes),
                topID = 0,
                maxBufferLength = 7,
                minRepeatType = 2
            )
        )
        assertEquals("T(R(A,A,A,A))", tree.toString())
        val repeat = tree.children.single() as Tree
        assertEquals(listOf(0, 4), repeat.positions)
        for (child in repeat.children) {
            assertTrue(child is TreeBuffer, "expected a TreeBuffer, got $child")
            assertContentEquals(intArrayOf(1, 0, 2, 4, 1, 2, 4, 8), child.buffer)
        }
    }
}
