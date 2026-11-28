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

private val deepSet = NodeSet(
    listOf(
        NodeType.define(NodeTypeSpec(name = "Doc", id = 0, top = true)),
        NodeType.define(NodeTypeSpec(name = "N", id = 1)),
        NodeType.define(NodeTypeSpec(name = "x-y", id = 2))
    )
)

/** `N` nested [depth] deep as [Tree]s, around an `x-y` leaf. */
internal fun deepTree(depth: Int): Tree {
    val (doc, n, leaf) = deepSet.types
    var inner = Tree(n, listOf(Tree(leaf, emptyList(), emptyList(), 1)), listOf(0), 1)
    repeat(depth - 1) { inner = Tree(n, listOf(inner), listOf(0), 1) }
    return Tree(doc, listOf(inner), listOf(0), 1)
}

/** `N` nested [depth] deep inside one [TreeBuffer], around an `x-y` leaf. */
internal fun deepBuffer(depth: Int): TreeBuffer {
    val buffer = IntArray(4 * (depth + 1))
    for (k in 0..depth) {
        buffer[4 * k] = if (k == depth) 2 else 1
        buffer[4 * k + 2] = 1
        buffer[4 * k + 3] = buffer.size
    }
    return TreeBuffer(buffer, 1, deepSet)
}

/** The port's `toString` format: names, children in parentheses, non-word names quoted. */
internal fun nested(depth: Int, leaf: String) = "N(".repeat(depth) + leaf + ")".repeat(depth)

/**
 * `Tree.toString` and `TreeBuffer.toString` on nesting far deeper than a call stack holds (#535).
 * Both recursed once per level and threw `StackOverflowError` on the JVM.
 */
class DeepTreeStringTest {
    @Test
    fun deepTreePrints() = assertEquals("Doc(${nested(20000, "x-y")})", deepTree(20000).toString())

    /**
     * Anonymous [NodeType.none] trees, as `Tree.balance` makes, print as their children; an empty
     * one prints nothing, not an empty entry.
     */
    @Test
    fun noneTreesPrintAsTheirChildren() {
        val (doc, n, leaf) = deepSet.types
        val x = Tree(leaf, emptyList(), emptyList(), 1)
        val empty = Tree(NodeType.none, emptyList(), emptyList(), 0)
        val group =
            Tree(
                NodeType.none,
                listOf(x, Tree(NodeType.none, listOf(x), listOf(0), 1)),
                listOf(0, 1),
                2
            )
        val tree =
            Tree(doc, listOf(Tree(n, listOf(group, empty, x), listOf(0, 2, 2), 3)), listOf(0), 3)
        assertEquals("Doc(N(x-y,x-y,x-y))", tree.toString())
    }

    @Test
    fun deepBufferPrints() = assertEquals(nested(20000, "\"x-y\""), deepBuffer(20000).toString())
}
