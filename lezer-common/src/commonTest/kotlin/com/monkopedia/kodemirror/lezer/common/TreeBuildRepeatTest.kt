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
 * Two conditions of `buildTree`'s repeat handling (#495, review of #536), each pinned by a small
 * buffer. Expected values are `@lezer/common` 1.5.1's `Tree.build` on the same buffers
 * (`km-health-20261015-npm/issue-495/repeat536.mjs`), listing every node including anonymous ones.
 */
class TreeBuildRepeatTest {

    private val types = listOf("Top", "A", "R").mapIndexed { id, name ->
        NodeType.define(NodeTypeSpec(id = id, name = name, top = id == 0))
    }

    private fun build(buffer: List<Int>, reused: List<Tree> = emptyList()) = Tree.build(
        TreeBuildSpec(
            buffer = TreeBuildBuffer.ListBuffer(buffer),
            nodeSet = NodeSet(types),
            topID = 0,
            maxBufferLength = 2,
            minRepeatType = 2,
            reused = reused
        )
    )

    private fun dump(tree: Tree) = buildList {
        tree.iterate(
            IterateSpec(
                mode = IterMode.INCLUDE_ANONYMOUS,
                enter = { node ->
                    add("${node.name}:${node.from}-${node.to}")
                    null
                }
            )
        )
    }.joinToString(" ")

    /** A repeat group that ends at the node's first child leaves no empty group node behind. */
    @Test
    fun repeatGroupEndingAtTheFirstChildAddsNoEmptyLeaf() = assertEquals(
        "Top:0-10 Top:0-10 R:0-10 R:2-10 A:5-9",
        dump(build(listOf(2, 0, 2, 4, 1, 5, 9, 4, 2, 0, 10, 12, 0, 0, 10, 16)))
    )

    /** A reuse record whose index equals the repeat type's id is still a reuse, not a repeat. */
    @Test
    fun reuseRecordWithTheRepeatIdIsReused() {
        val a = Tree(types[1], emptyList(), emptyList(), 3)
        assertEquals(
            "Top:0-10 Top:0-10 R:0-10 A:0-3 A:6-7",
            dump(
                build(listOf(2, 0, 3, -1, 1, 6, 7, 4, 2, 0, 10, 12, 0, 0, 10, 16), listOf(a, a, a))
            )
        )
    }
}
