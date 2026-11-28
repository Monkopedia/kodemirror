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

import com.monkopedia.kodemirror.lezer.common.NodeSet
import com.monkopedia.kodemirror.lezer.common.NodeType
import com.monkopedia.kodemirror.lezer.common.NodeTypeSpec
import com.monkopedia.kodemirror.lezer.common.Tree
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A tree nested [depth] levels: each `Array` is `[`, a one-character gap, the next `Array`,
 * another gap, and `]`; the innermost is `[`, a gap, `]`. Both gaps are the `Array`'s own text, so
 * its class resumes after each child. Built directly so no parser limits the depth.
 */
internal fun deepArrayTree(depth: Int): Tree {
    val (doc, array, bracket) = deepSet.types
    val b = Tree(bracket, emptyList(), emptyList(), 1)
    var inner = Tree(array, listOf(b, b), listOf(0, 2), 3)
    repeat(depth - 1) {
        val length = inner.length + 4
        inner = Tree(array, listOf(b, inner, b), listOf(0, 2, length - 1), length)
    }
    return Tree(doc, listOf(inner), listOf(0), inner.length)
}

private val deepSet = NodeSet(
    listOf(
        NodeType.define(NodeTypeSpec(name = "Doc", id = 0, top = true)),
        NodeType.define(NodeTypeSpec(name = "Array", id = 1)),
        NodeType.define(NodeTypeSpec(name = "Bracket", id = 2)),
        NodeType.define(NodeTypeSpec(name = "Inner", id = 3, top = true))
    )
).extend(styleTags(mapOf("Array" to Tags.list, "Bracket" to Tags.squareBracket)))

/**
 * Highlights [deepArrayTree] between [from] and [to], checking the spans are the ones
 * `@lezer/highlight` 1.2.5 produces for the same tree (`km-health-20261015-npm/issue-535/
 * deep535b.mjs`, at depths 3 and 2,800): each `[` and its gap, the innermost `]`, then each gap
 * and `]` on the way out.
 */
internal fun assertDeepTreeHighlightsLikeUpstream(
    depth: Int,
    from: Int = 0,
    to: Int = 4 * depth - 1
) {
    val highlighter = tagHighlighter(
        listOf(TagStyleRule(Tags.squareBracket, "p"), TagStyleRule(Tags.list, "l"))
    )
    val spans = mutableListOf<String>()
    highlightTree(deepArrayTree(depth), highlighter, { a, b, cls ->
        spans.add("$a-$b:$cls")
    }, from, to)
    val opening = (0 until depth).flatMap { k ->
        listOf("${2 * k}-${2 * k + 1}:p", "${2 * k + 1}-${2 * k + 2}:l")
    }
    val closing = listOf("${2 * depth}-${2 * depth + 1}:p") + (depth - 2 downTo 0).flatMap { k ->
        listOf(
            "${4 * depth - 3 - 2 * k}-${4 * depth - 2 - 2 * k}:l",
            "${4 * depth - 2 - 2 * k}-${4 * depth - 1 - 2 * k}:p"
        )
    }
    val expected = (opening + closing).filter { span ->
        val (a, b) = span.substringBefore(':').split('-').map { it.toInt() }
        a >= from && b <= to
    }
    assertEquals(expected, spans)
}

/**
 * `highlightTree` walks a tree far deeper than a call stack holds (#535). Upstream recurses once
 * per level, as the port did, which threw `StackOverflowError` on the JVM.
 */
class DeepTreeHighlightTest {
    @Test
    fun highlightsATreeNestedTwentyThousandDeep() = assertDeepTreeHighlightsLikeUpstream(20000)

    @Test
    fun highlightsARangeInsideADeepTree() =
        assertDeepTreeHighlightsLikeUpstream(20000, 20000, 20020)

    @Test
    fun highlightsARangeAmongTheClosingBrackets() =
        assertDeepTreeHighlightsLikeUpstream(20000, 79974, 79996)

    @Test
    fun highlightsTheSmallTreeLikeUpstream() = assertDeepTreeHighlightsLikeUpstream(3)

    /**
     * A nested top node is highlighted only by the highlighters scoped to it, and so are its
     * children. `@lezer/highlight` 1.2.5 gives `0-1:d;1-2:i;2-3:i;3-4:d`.
     */
    @Test
    fun nestedTopNodeChildrenUseItsHighlighters() {
        val (doc, _, bracket, innerTop) = deepSet.types
        val b = Tree(bracket, emptyList(), emptyList(), 1)
        val tree = Tree(
            doc,
            listOf(b, Tree(innerTop, listOf(b, b), listOf(0, 1), 2), b),
            listOf(0, 1, 3),
            4
        )
        val outer =
            tagHighlighter(listOf(TagStyleRule(Tags.squareBracket, "d")), { it.name == "Doc" })
        val inner = tagHighlighter(listOf(TagStyleRule(Tags.squareBracket, "i")), {
            it.name ==
                "Inner"
        })
        val spans = mutableListOf<String>()
        highlightTree(tree, listOf(outer, inner), { a, z, cls -> spans.add("$a-$z:$cls") })
        assertEquals(listOf("0-1:d", "1-2:i", "2-3:i", "3-4:d"), spans)
    }

    /**
     * After a child with a class of its own, the parent's class resumes for its remaining text.
     * `@lezer/highlight` 1.2.5 gives `0-1:o;1-2:n;2-3:p;3-4:n;4-5:o` (`resume535.mjs`).
     */
    @Test
    fun parentClassResumesAfterAStyledChild() {
        val set = NodeSet(
            listOf(
                NodeType.define(NodeTypeSpec(name = "Doc", id = 0, top = true)),
                NodeType.define(NodeTypeSpec(name = "Outer", id = 1)),
                NodeType.define(NodeTypeSpec(name = "Inner", id = 2)),
                NodeType.define(NodeTypeSpec(name = "Bracket", id = 3))
            )
        ).extend(
            styleTags(
                mapOf(
                    "Outer" to Tags.list,
                    "Inner" to Tags.string,
                    "Bracket" to Tags.squareBracket
                )
            )
        )
        val (doc, outer, inner, bracket) = set.types
        val b = Tree(bracket, emptyList(), emptyList(), 1)
        val tree =
            Tree(
                doc,
                listOf(Tree(outer, listOf(Tree(inner, listOf(b), listOf(1), 3)), listOf(1), 5)),
                listOf(0),
                6
            )
        val highlighter = tagHighlighter(
            listOf(
                TagStyleRule(Tags.squareBracket, "p"),
                TagStyleRule(Tags.list, "o"),
                TagStyleRule(Tags.string, "n")
            )
        )
        val spans = mutableListOf<String>()
        highlightTree(tree, highlighter, { a, z, cls -> spans.add("$a-$z:$cls") })
        assertEquals(listOf("0-1:o", "1-2:n", "2-3:p", "3-4:n", "4-5:o"), spans)
    }
}
