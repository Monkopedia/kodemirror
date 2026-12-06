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
package com.monkopedia.kodemirror.lezer.markdown

import com.monkopedia.kodemirror.lezer.common.IterateSpec
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A closing emphasis run that closes two openers, as in `*a **b***`, resolves both (#549).
 * `resolveMarkers` inserts the first match's element before the leftover closing characters,
 * which must then be visited too; the port's loop stopped at the list's original size. Expected
 * values are `@lezer/markdown` 1.6.3's inline nodes for the same text
 * (`km-health-20261015-npm/nested-trees/emph.mjs`).
 */
class EmphasisResolutionTest {
    private val skipped = setOf("Document", "Paragraph", "Blockquote", "QuoteMark")

    private fun inline(text: String): String {
        val nodes = mutableListOf<String>()
        markdownParser.parse(text).iterate(
            IterateSpec(enter = { node ->
                if (node.name !in skipped) nodes.add("${node.name}:${node.from}-${node.to}")
                null
            })
        )
        return nodes.joinToString(" ")
    }

    @Test
    fun closingRunsThatCloseTwoOpenersResolveBoth() {
        val cases = listOf(
            "*nested **strong***" to
                "Emphasis:0-19 EmphasisMark:0-1 StrongEmphasis:8-18 EmphasisMark:8-10 EmphasisMark:16-18 EmphasisMark:18-19",
            "> Quote with *nested **strong***" to
                "Emphasis:13-32 EmphasisMark:13-14 StrongEmphasis:21-31 EmphasisMark:21-23 EmphasisMark:29-31 EmphasisMark:31-32",
            "***both***" to
                "Emphasis:0-10 EmphasisMark:0-1 StrongEmphasis:1-9 EmphasisMark:1-3 EmphasisMark:7-9 EmphasisMark:9-10",
            "*a **b** c*" to
                "Emphasis:0-11 EmphasisMark:0-1 StrongEmphasis:3-8 EmphasisMark:3-5 EmphasisMark:6-8 EmphasisMark:10-11",
            "**a *b***" to
                "StrongEmphasis:0-9 EmphasisMark:0-2 Emphasis:4-7 EmphasisMark:4-5 EmphasisMark:6-7 EmphasisMark:7-9",
            "*a **b***c" to
                "Emphasis:0-9 EmphasisMark:0-1 StrongEmphasis:3-8 EmphasisMark:3-5 EmphasisMark:6-8 EmphasisMark:8-9"
        )
        assertEquals(cases.map { it.second }, cases.map { inline(it.first) })
    }
}
