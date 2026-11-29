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
package com.monkopedia.kodemirror.lezer.markdown

import com.monkopedia.kodemirror.lezer.common.IterateSpec
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A blockquote covers each continuation line to its end, trailing space included, as
 * `@lezer/markdown` 1.6.3's `skipContextMarkup` for `Blockquote` sets `bl.end` (#585). Expected
 * node ranges from npm (`/home/jmonk/km-040/langcore-npm/probe585.mjs` / `.out`).
 */
class BlockquoteEndTest {
    private val cases = listOf(
        "para\n> \n> " to
            "Document:0-10, Paragraph:0-4, Blockquote:5-10, QuoteMark:5-6, Paragraph:7-7, QuoteMark:8-9",
        "> a\n> b" to
            "Document:0-7, Blockquote:0-7, QuoteMark:0-1, Paragraph:2-7, QuoteMark:4-5",
        "> a\n>  " to
            "Document:0-7, Blockquote:0-7, QuoteMark:0-1, Paragraph:2-3, QuoteMark:4-5",
        "> a\n> \n" to
            "Document:0-7, Blockquote:0-6, QuoteMark:0-1, Paragraph:2-3, QuoteMark:4-5",
        "- > a\n  > " to
            "Document:0-10, BulletList:0-10, ListItem:0-10, ListMark:0-1, Blockquote:2-10, QuoteMark:2-3, Paragraph:4-5, QuoteMark:8-9",
        "> > a\n> >  " to
            "Document:0-11, Blockquote:0-11, QuoteMark:0-1, Blockquote:2-11, QuoteMark:2-3, Paragraph:4-5, QuoteMark:6-7, QuoteMark:8-9",
        "> a\n>" to
            "Document:0-5, Blockquote:0-5, QuoteMark:0-1, Paragraph:2-3, QuoteMark:4-5",
        ">\n> x  " to
            "Document:0-7, Blockquote:0-7, QuoteMark:0-1, Paragraph:1-7, QuoteMark:2-3"
    )

    private fun ranges(doc: String): String {
        val out = mutableListOf<String>()
        markdownParser.parse(doc).iterate(
            IterateSpec(enter = { n ->
                out += "${n.type.name}:${n.from}-${n.to}"
                null
            })
        )
        return out.joinToString(", ")
    }

    @Test
    fun blockquoteRangesMatchUpstream() {
        val wrong = cases.filter { (doc, expected) -> ranges(doc) != expected }
            .map { (doc, expected) -> "$doc\n  expected $expected\n  actual   ${ranges(doc)}" }
        assertEquals(emptyList(), wrong, wrong.joinToString("\n"))
    }
}
