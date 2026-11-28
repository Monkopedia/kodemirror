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
 * [Tree.build] on trees nested far deeper than a call stack holds (#495). Upstream's `takeNode`
 * and `copyToBuffer` recurse once per level, which in the port overflowed a default JVM thread
 * stack (`StackOverflowError`) at a few thousand levels. These run on the test's own thread,
 * whose stack is the platform default.
 *
 * Expected values are `@lezer/common` 1.5.1's `Tree.build` on the same buffers
 * (`km-health-20261015-npm/issue-495/build495.mjs`): [Fingerprint.hash] hashes the tree's full
 * structure, every node's name and extent in iteration order.
 */
class DeepTreeBuildTest {

    private val nodeSet = NodeSet(
        listOf(
            NodeType.define(NodeTypeSpec(name = "Top", id = 0, top = true)),
            NodeType.define(NodeTypeSpec(name = "N", id = 1)),
            NodeType.define(NodeTypeSpec(name = "Leaf", id = 2))
        )
    )

    /** A `Leaf` inside [depth] nested `N`s, each [width] characters wider than the one inside. */
    private fun build(depth: Int, width: Int, maxBufferLength: Int): Tree {
        val buffer = mutableListOf(2, depth * width, depth * width + 1, 4)
        for (k in depth - 1 downTo 0) {
            buffer += listOf(1, k * width, (2 * depth - k) * width + 1, 4 * (depth - k + 1))
        }
        return Tree.build(
            TreeBuildSpec(
                buffer = TreeBuildBuffer.ListBuffer(buffer),
                nodeSet = nodeSet,
                topID = 0,
                maxBufferLength = maxBufferLength,
                length = 2 * depth * width + 1
            )
        )
    }

    /** As [build] with width 1, plus a `Leaf` at the start of every `N`. */
    private fun buildWithLeaves(depth: Int, maxBufferLength: Int): Tree {
        // Post-order: every leaf in document order, then the `N`s from the inside out.
        val buffer = mutableListOf<Int>()
        for (k in 0..depth) buffer += listOf(2, k, k + 1, 4)
        for (k in depth - 1 downTo 0) {
            buffer += listOf(1, k, 2 * depth - k + 1, 4 * (2 * (depth - k) + 1))
        }
        return Tree.build(
            TreeBuildSpec(
                buffer = TreeBuildBuffer.ListBuffer(buffer),
                nodeSet = nodeSet,
                topID = 0,
                maxBufferLength = maxBufferLength,
                length = 2 * depth + 1
            )
        )
    }

    private data class Fingerprint(val hash: Int, val nodes: Int, val maxDepth: Int)

    private fun fingerprint(tree: Tree): Fingerprint {
        // Java's String.hashCode, spelled out so every platform computes the same value.
        var hash = 0
        fun add(s: String) {
            for (c in s) hash = 31 * hash + c.code
        }
        var nodes = 0
        var depth = 0
        var maxDepth = 0
        tree.iterate(
            IterateSpec(
                enter = { node ->
                    add("${node.name}:${node.from}-${node.to}(")
                    nodes++
                    depth++
                    if (depth > maxDepth) maxDepth = depth
                    null
                },
                leave = {
                    add(")")
                    depth--
                }
            )
        )
        return Fingerprint(hash, nodes, maxDepth)
    }

    /** Tree levels from the top down the first-child path, until the first [TreeBuffer]. */
    private fun treeLevels(tree: Tree): Pair<Int, Any?> {
        var levels = 0
        var node: Any? = tree
        while (node is Tree && node.children.isNotEmpty()) {
            levels++
            node = node.children[0]
        }
        return levels to node
    }

    /**
     * Too wide for buffers, so every level is a [Tree] node. Past upstream's `CutOff.Depth` (2500)
     * `takeFlatNode` keeps only the leaves, in one buffer, so the tree stops at 2,504 levels.
     */
    @Test
    fun nodesPastTheCutOffDepthAreTakenFlat() {
        val tree = build(depth = 10000, width = 1, maxBufferLength = 8)
        assertEquals(Fingerprint(-1606201507, 2504, 2504), fingerprint(tree))
        val (levels, first) = treeLevels(tree)
        assertEquals(2503, levels)
        first as TreeBuffer
        assertEquals(listOf(2, 0, 1, 4), first.buffer.toList())
        assertEquals(1, first.length)
    }

    @Test
    fun nodesJustPastTheCutOffDepthAreTakenFlat() {
        val tree = build(depth = 3000, width = 1, maxBufferLength = 8)
        assertEquals(Fingerprint(-143072019, 2504, 2504), fingerprint(tree))
    }

    /**
     * With a leaf at every level, `takeFlatNode` fills one buffer per [TreeBuildSpec.maxBufferLength]
     * characters of leaves, so the `N` past the cut-off holds the remaining 500 leaves as 63 buffers.
     */
    @Test
    fun flatLeavesAreSplitIntoBuffersOfMaxBufferLength() {
        val tree = buildWithLeaves(depth = 3000, maxBufferLength = 8)
        assertEquals(Fingerprint(608881468, 5504, 2504), fingerprint(tree))
        var deepest = tree
        while (true) {
            val last = deepest.children.last()
            if (last !is Tree || last.type.name != "N") break
            deepest = last
        }
        val children = deepest.children.mapIndexed { i, child ->
            child as TreeBuffer
            "B${child.buffer.size / 4}@${deepest.positions[i]}"
        }
        assertEquals(listOf("B4@0") + (0 until 62).map { "B8@${4 + 8 * it}" }, children)
    }

    /** Every node fits one buffer, so `copyToBuffer` copies 10,000 nested nodes into it. */
    @Test
    fun deeplyNestedNodesAreCopiedIntoOneBuffer() {
        val tree = build(depth = 10000, width = 0, maxBufferLength = 1024)
        assertEquals(Fingerprint(-1311468073, 10002, 10002), fingerprint(tree))
        val (levels, first) = treeLevels(tree)
        assertEquals(1, levels)
        first as TreeBuffer
        assertEquals(40004, first.buffer.size)
        assertEquals(listOf(1, 0, 1, 40004, 1, 0, 1, 40004), first.buffer.take(8))
    }
}
