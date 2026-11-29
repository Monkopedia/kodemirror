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
package com.monkopedia.kodemirror.lezer.highlight

import com.monkopedia.kodemirror.lezer.common.Input
import com.monkopedia.kodemirror.lezer.common.MountedTree
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.NodeSet
import com.monkopedia.kodemirror.lezer.common.NodeType
import com.monkopedia.kodemirror.lezer.common.NodeTypeSpec
import com.monkopedia.kodemirror.lezer.common.Parser
import com.monkopedia.kodemirror.lezer.common.PartialParse
import com.monkopedia.kodemirror.lezer.common.TextRange
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.lezer.common.TreeFragment
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `highlightTree` on mounted trees (#541). With an overlay mount, upstream highlights the host
 * node's own children between the overlay ranges and the mounted tree inside them, with the
 * highlighters scoped to the mounted tree; a mounted tree never inherits its host's class. The
 * port walked the host's children only. Expected spans are `@lezer/highlight` 1.2.3 on the same
 * trees (`km-health-20261015-npm/issue-541/unit541.mjs`).
 */
class MountedTreeHighlightTest {

    private val set = NodeSet(
        listOf(
            NodeType.define(NodeTypeSpec(name = "Doc", id = 0, top = true)),
            NodeType.define(NodeTypeSpec(name = "Host", id = 1)),
            NodeType.define(NodeTypeSpec(name = "Word", id = 2)),
            NodeType.define(NodeTypeSpec(name = "Inner", id = 3, top = true)),
            NodeType.define(NodeTypeSpec(name = "Num", id = 4))
        )
    ).extend(
        styleTags(mapOf("Host/..." to Tags.string, "Word" to Tags.keyword, "Num" to Tags.number))
    )
    private val doc = set.types[0]
    private val host = set.types[1]
    private val word = set.types[2]
    private val innerTop = set.types[3]
    private val num = set.types[4]

    // Mounted trees here are never reparsed, so the parser is never asked for anything.
    private val unusedParser = object : Parser() {
        override fun createParse(
            input: Input,
            fragments: List<TreeFragment>,
            ranges: List<TextRange>
        ): PartialParse = error("not parsed")
    }

    private fun leaf(type: NodeType, length: Int) = Tree(type, emptyList(), emptyList(), length)

    private val inner =
        Tree(innerTop, listOf(leaf(num, 1), leaf(num, 1), leaf(num, 1)), listOf(1, 3, 8), 10)

    private fun mounted(overlay: List<TextRange>?) =
        mapOf(NodeProp.mounted.id to MountedTree(inner, overlay, unusedParser))

    /**
     * `Host` covers 0-13, with its own `Word`s at 0-2, 7-9 and 12-13. The overlay ranges 2-7 and
     * 9-12 hold `Inner`, whose `Num`s land at 3, 5 and 10.
     */
    private val overlayDoc = Tree(
        doc,
        listOf(
            Tree(
                host,
                listOf(leaf(word, 2), leaf(word, 2), leaf(word, 1)),
                listOf(0, 7, 12),
                13,
                mounted(listOf(TextRange(2, 7), TextRange(9, 12)))
            )
        ),
        listOf(0),
        13
    )

    private val highlighter = tagHighlighter(
        listOf(
            TagStyleRule(Tags.string, "s"),
            TagStyleRule(Tags.keyword, "k"),
            TagStyleRule(Tags.number, "n")
        )
    )

    private fun spans(
        tree: Tree,
        highlighters: List<Highlighter>,
        from: Int = 0,
        to: Int = tree.length
    ) = buildList {
        highlightTree(tree, highlighters, { a, z, cls -> add("$a-$z:$cls") }, from, to)
    }.joinToString(";")

    @Test
    fun overlayRangesAreHighlightedFromTheMountedTree() = assertEquals(
        "0-2:s k;3-4:n;5-6:n;7-9:s k;10-11:n;12-13:s k",
        spans(overlayDoc, listOf(highlighter))
    )

    @Test
    fun overlayIsHighlightedWithinARange() = assertEquals(
        "3-4:n;5-6:n;7-9:s k;10-11:n",
        spans(overlayDoc, listOf(highlighter), 3, 11)
    )

    @Test
    fun overlayUsesTheHighlightersScopedToTheMountedTree() {
        val outer = tagHighlighter(
            listOf(
                TagStyleRule(Tags.string, "s"),
                TagStyleRule(Tags.keyword, "k"),
                TagStyleRule(Tags.number, "n")
            ),
            { it.name == "Doc" }
        )
        val innerOnly =
            tagHighlighter(listOf(TagStyleRule(Tags.number, "i")), { it.name == "Inner" })
        assertEquals(
            "0-2:s k;3-4:i;5-6:i;7-9:s k;10-11:i;12-13:s k",
            spans(overlayDoc, listOf(outer, innerOnly))
        )
    }

    /** The children of a node with a plain mount do not inherit its `Host/...` class. */
    @Test
    fun plainMountDoesNotPassItsClassDown() {
        val plainRoot =
            Tree(host, listOf(leaf(word, 2), leaf(word, 2)), listOf(0, 3), 5, mounted(null))
        assertEquals("0-2:k;2-3:s;3-5:k", spans(plainRoot, listOf(highlighter)))
    }

    /** Without a mount the class is inherited, as before. */
    @Test
    fun unmountedNodePassesItsClassDown() {
        val plain = Tree(host, listOf(leaf(word, 2), leaf(word, 2)), listOf(0, 3), 5)
        assertEquals("0-2:s k;2-3:s;3-5:s k", spans(plain, listOf(highlighter)))
    }
}
