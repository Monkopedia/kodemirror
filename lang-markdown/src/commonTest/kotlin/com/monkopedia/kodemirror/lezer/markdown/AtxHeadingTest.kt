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
 * ATX headings with no content (#625), plus the CommonMark 0.31.2 "ATX headings" section
 * (examples 62-79). Expected trees, with positions, come from `@lezer/markdown` 1.6.3.
 */
class AtxHeadingTest {
    private class Case(val input: String, val tree: String)

    private fun tree(input: String): String {
        val out = StringBuilder()
        markdownParser.parse(input).iterate(
            IterateSpec(
                enter = {
                    out.append("${it.name}(${it.from},${it.to})[")
                    null
                },
                leave = { out.append("]") }
            )
        )
        return out.toString()
    }

    private val cases = listOf(
        Case("#", "Document(0,1)[ATXHeading1(0,1)[HeaderMark(0,1)[]]]"),
        Case("# ", "Document(0,2)[ATXHeading1(0,2)[HeaderMark(0,1)[]]]"),
        Case("#\n", "Document(0,2)[ATXHeading1(0,1)[HeaderMark(0,1)[]]]"),
        Case("###", "Document(0,3)[ATXHeading3(0,3)[HeaderMark(0,3)[]]]"),
        Case("#######", "Document(0,7)[Paragraph(0,7)[]]"),
        Case("# #", "Document(0,3)[ATXHeading1(0,3)[HeaderMark(0,1)[]HeaderMark(2,3)[]]]"),
        Case("a\n#", "Document(0,3)[Paragraph(0,1)[]ATXHeading1(2,3)[HeaderMark(2,3)[]]]"),
        Case("a\n# ", "Document(0,4)[Paragraph(0,1)[]ATXHeading1(2,4)[HeaderMark(2,3)[]]]"),
        Case("  #", "Document(0,3)[ATXHeading1(2,3)[HeaderMark(2,3)[]]]"),
        Case("#\t", "Document(0,2)[Paragraph(0,2)[]]"),
        Case(
            "#\n#",
            "Document(0,3)[ATXHeading1(0,1)[HeaderMark(0,1)[]]ATXHeading1(2,3)[" +
                "HeaderMark(2,3)[]]]"
        ),
        Case(
            "# a\n#",
            "Document(0,5)[ATXHeading1(0,3)[HeaderMark(0,1)[]]ATXHeading1(4,5)[" +
                "HeaderMark(4,5)[]]]"
        ),
        Case(
            "> #",
            "Document(0,3)[Blockquote(0,3)[QuoteMark(0,1)[]ATXHeading1(2,3)[" +
                "HeaderMark(2,3)[]]]]"
        ),
        Case(
            "- #",
            "Document(0,3)[BulletList(0,3)[ListItem(0,3)[ListMark(0,1)[]ATXHeading1(2,3)[" +
                "HeaderMark(2,3)[]]]]]"
        ),
        Case("###   ", "Document(0,6)[ATXHeading3(0,6)[HeaderMark(0,3)[]]]"),
        // CommonMark example 62
        Case(
            "# foo\n## foo\n### foo\n#### foo\n##### foo\n###### foo\n",
            "Document(0,51)[ATXHeading1(0,5)[HeaderMark(0,1)[]]ATXHeading2(6,12)[" +
                "HeaderMark(6,8)[]]ATXHeading3(13,20)[HeaderMark(13,16)[]]ATXHeading4(21,29)[" +
                "HeaderMark(21,25)[]]ATXHeading5(30,39)[HeaderMark(30,35)[]]ATXHeading6(40,50)[" +
                "HeaderMark(40,46)[]]]"
        ),
        // CommonMark example 63
        Case(
            "####### foo\n",
            "Document(0,12)[Paragraph(0,11)[]]"
        ),
        // CommonMark example 64
        Case(
            "#5 bolt\n\n#hashtag\n",
            "Document(0,18)[Paragraph(0,7)[]Paragraph(9,17)[]]"
        ),
        // CommonMark example 65
        Case(
            "\\## foo\n",
            "Document(0,8)[Paragraph(0,7)[Escape(0,2)[]]]"
        ),
        // CommonMark example 66
        Case(
            "# foo *bar* \\*baz\\*\n",
            "Document(0,20)[ATXHeading1(0,19)[HeaderMark(0,1)[]Emphasis(6,11)[" +
                "EmphasisMark(6,7)[]EmphasisMark(10,11)[]]Escape(12,14)[]Escape(17,19)[]]]"
        ),
        // CommonMark example 67
        Case(
            "#                  foo                     \n",
            "Document(0,44)[ATXHeading1(0,43)[HeaderMark(0,1)[]]]"
        ),
        // CommonMark example 68
        Case(
            " ### foo\n  ## foo\n   # foo\n",
            "Document(0,27)[ATXHeading3(1,8)[HeaderMark(1,4)[]]ATXHeading2(11,17)[" +
                "HeaderMark(11,13)[]]ATXHeading1(21,26)[HeaderMark(21,22)[]]]"
        ),
        // CommonMark example 69
        Case(
            "    # foo\n",
            "Document(0,10)[CodeBlock(4,9)[CodeText(4,9)[]]]"
        ),
        // CommonMark example 70
        Case(
            "foo\n    # bar\n",
            "Document(0,14)[Paragraph(0,13)[]]"
        ),
        // CommonMark example 71
        Case(
            "## foo ##\n  ###   bar    ###\n",
            "Document(0,29)[ATXHeading2(0,9)[HeaderMark(0,2)[]HeaderMark(7,9)[]]" +
                "ATXHeading3(12,28)[HeaderMark(12,15)[]HeaderMark(25,28)[]]]"
        ),
        // CommonMark example 72
        Case(
            "# foo ##################################\n##### foo ##\n",
            "Document(0,54)[ATXHeading1(0,40)[HeaderMark(0,1)[]HeaderMark(6,40)[]]" +
                "ATXHeading5(41,53)[HeaderMark(41,46)[]HeaderMark(51,53)[]]]"
        ),
        // CommonMark example 73
        Case(
            "### foo ###     \n",
            "Document(0,17)[ATXHeading3(0,16)[HeaderMark(0,3)[]HeaderMark(8,11)[]]]"
        ),
        // CommonMark example 74
        Case(
            "### foo ### b\n",
            "Document(0,14)[ATXHeading3(0,13)[HeaderMark(0,3)[]]]"
        ),
        // CommonMark example 75
        Case(
            "# foo#\n",
            "Document(0,7)[ATXHeading1(0,6)[HeaderMark(0,1)[]]]"
        ),
        // CommonMark example 76
        Case(
            "### foo \\###\n## foo #\\##\n# foo \\#\n",
            "Document(0,34)[ATXHeading3(0,12)[HeaderMark(0,3)[]Escape(8,10)[]]" +
                "ATXHeading2(13,24)[HeaderMark(13,15)[]Escape(21,23)[]]ATXHeading1(25,33)[" +
                "HeaderMark(25,26)[]Escape(31,33)[]]]"
        ),
        // CommonMark example 77
        Case(
            "****\n## foo\n****\n",
            "Document(0,17)[HorizontalRule(0,4)[]ATXHeading2(5,11)[HeaderMark(5,7)[]]" +
                "HorizontalRule(12,16)[]]"
        ),
        // CommonMark example 78
        Case(
            "Foo bar\n# baz\nBar foo\n",
            "Document(0,22)[Paragraph(0,7)[]ATXHeading1(8,13)[HeaderMark(8,9)[]]" +
                "Paragraph(14,21)[]]"
        ),
        // CommonMark example 79
        Case(
            "## \n#\n### ###\n",
            "Document(0,14)[ATXHeading2(0,3)[HeaderMark(0,2)[]]ATXHeading1(4,5)[" +
                "HeaderMark(4,5)[]]ATXHeading3(6,13)[HeaderMark(6,9)[]HeaderMark(10,13)[]]]"
        )
    )

    @Test
    fun matchesUpstreamTrees() {
        val failures = cases.mapNotNull { case ->
            val actual = runCatching { tree(case.input) }.getOrElse { "threw $it" }
            if (actual == case.tree) {
                null
            } else {
                "${case.input.replace("\n", "\\n")}\n  expected ${case.tree}\n  actual   $actual"
            }
        }
        assertEquals("", failures.joinToString("\n"), "${failures.size} of ${cases.size} differ")
    }
}
