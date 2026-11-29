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
package com.monkopedia.kodemirror.commands

import com.monkopedia.kodemirror.language.CommentTokens
import com.monkopedia.kodemirror.language.commentTokens
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.allowMultipleSelections
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.state.languageData
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Comment commands against `@codemirror/commands` 6.10.2 (#381): padded block comments, removing
 * rather than nesting them, block comments by line, `toggleComment` in a block-only language, and
 * line comments. Every expected value is upstream's output for the same document and selection,
 * from `km-health-20261015-npm/issue-381/comment.mjs` over `comment-cases.json`.
 */
class CommentParity381Test {

    private enum class Tokens(val tokens: CommentTokens?) {
        BOTH(CommentTokens(line = "//", block = CommentTokens.BlockComment("/*", "*/"))),
        BLOCK(CommentTokens(block = CommentTokens.BlockComment("/*", "*/"))),
        NONE(null)
    }

    private data class Outcome(
        val ret: Boolean,
        val doc: String,
        val sel: List<Pair<Int, Int>>,
        val main: Int
    )

    private class Case(
        val name: String,
        val cmd: (EditorSession) -> Boolean,
        val doc: String,
        val ranges: List<Pair<Int, Int>>,
        val tokens: Tokens,
        val expected: Outcome
    )

    private fun run(case: Case): Outcome {
        val view = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = case.doc.asDoc(),
                    selection = SelectionSpec.EditorSelectionSpec(
                        EditorSelection.create(
                            case.ranges.map { (a, h) ->
                                EditorSelection.range(DocPos(a), DocPos(h))
                            },
                            0
                        )
                    ),
                    extensions = ExtensionList(
                        listOfNotNull(
                            allowMultipleSelections.of(true),
                            case.tokens.tokens?.let {
                                commentTokens.of(it)
                            }
                        )
                    )
                )
            )
        )
        val ret = case.cmd(view)
        return Outcome(
            ret,
            view.state.doc.toString(),
            view.state.selection.ranges.map { it.anchor.value to it.head.value },
            view.state.selection.mainIndex
        )
    }

    private val cases = listOf(
        Case(
            "block comment pads the tokens",
            ::toggleBlockComment.get(),
            "x a y",
            listOf(2 to 3),
            Tokens.BOTH,
            Outcome(
                true,
                "x /* a */ y",
                listOf(
                    5 to 6
                ),
                0
            )
        ),
        Case(
            "block uncomment around a selection",
            ::toggleBlockComment.get(),
            "x /* a */ y",
            listOf(
                5 to 6
            ),
            Tokens.BOTH,
            Outcome(true, "x a y", listOf(2 to 3), 0)
        ),
        Case(
            "block uncomment from inside the tokens",
            ::toggleBlockComment.get(),
            "x /* a */ y",
            listOf(
                2 to 9
            ),
            Tokens.BOTH,
            Outcome(true, "x a y", listOf(2 to 3), 0)
        ),
        Case(
            "block uncomment without padding",
            ::toggleBlockComment.get(),
            "x /*a*/ y",
            listOf(
                4 to 5
            ),
            Tokens.BOTH,
            Outcome(true, "x a y", listOf(2 to 3), 0)
        ),
        Case(
            "block comment two ranges",
            ::toggleBlockComment.get(),
            "ab cd",
            listOf(0 to 2, 3 to 5),
            Tokens.BOTH,
            Outcome(
                true,
                "/* ab */ /* cd */",
                listOf(
                    3 to 5,
                    12 to 14
                ),
                0
            )
        ),
        Case(
            "block comment a cursor",
            ::toggleBlockComment.get(),
            "ab",
            listOf(1 to 1),
            Tokens.BOTH,
            Outcome(
                true,
                "a/*  */b",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "blockComment leaves a comment alone",
            ::blockComment.get(),
            "x /* a */ y",
            listOf(
                5 to 6
            ),
            Tokens.BOTH,
            Outcome(false, "x /* a */ y", listOf(5 to 6), 0)
        ),
        Case(
            "blockUncomment on plain text",
            ::blockUncomment.get(),
            "x a y",
            listOf(2 to 3),
            Tokens.BOTH,
            Outcome(
                false,
                "x a y",
                listOf(
                    2 to 3
                ),
                0
            )
        ),
        Case(
            "block comment by line",
            ::toggleBlockCommentByLine.get(),
            "  ab\n  cd",
            listOf(3 to 8),
            Tokens.BOTH,
            Outcome(
                true,
                "  /* ab\n  cd */",
                listOf(
                    6 to 11
                ),
                0
            )
        ),
        Case(
            "block uncomment by line",
            ::toggleBlockCommentByLine.get(),
            "  /* ab\n  cd */",
            listOf(
                4 to 4
            ),
            Tokens.BOTH,
            Outcome(true, "  /* /* ab */\n  cd */", listOf(7 to 7), 0)
        ),
        Case(
            "toggleComment in a block-only language",
            ::toggleComment.get(),
            "a\nb",
            listOf(0 to 3),
            Tokens.BLOCK,
            Outcome(
                true,
                "/* a\nb */",
                listOf(
                    3 to 6
                ),
                0
            )
        ),
        Case(
            "toggleComment in a block-only language, uncomment",
            ::toggleComment.get(),
            "/* a\nb */",
            listOf(
                3 to 6
            ),
            Tokens.BLOCK,
            Outcome(true, "a\nb", listOf(0 to 3), 0)
        ),
        Case(
            "toggleComment with line comments",
            ::toggleComment.get(),
            "  a\n    b",
            listOf(0 to 9),
            Tokens.BOTH,
            Outcome(
                true,
                "  // a\n  //   b",
                listOf(
                    0 to 15
                ),
                0
            )
        ),
        Case(
            "line comment at the minimum indent",
            ::toggleLineComment.get(),
            "  a\n    b\n",
            listOf(
                0 to 9
            ),
            Tokens.BOTH,
            Outcome(true, "  // a\n  //   b\n", listOf(0 to 15), 0)
        ),
        Case(
            "line comment skips blank lines",
            ::toggleLineComment.get(),
            "a\n\nb",
            listOf(0 to 4),
            Tokens.BOTH,
            Outcome(
                true,
                "// a\n\n// b",
                listOf(
                    3 to 10
                ),
                0
            )
        ),
        Case(
            "line comment excludes a line touched at its start",
            ::toggleLineComment.get(),
            "a\nb\nc",
            listOf(
                0 to 4
            ),
            Tokens.BOTH,
            Outcome(true, "// a\n// b\nc", listOf(3 to 10), 0)
        ),
        Case(
            "line uncomment",
            ::toggleLineComment.get(),
            "// a\n  // b",
            listOf(0 to 11),
            Tokens.BOTH,
            Outcome(
                true,
                "a\n  b",
                listOf(
                    0 to 5
                ),
                0
            )
        ),
        Case(
            "line comment on a blank single line",
            ::toggleLineComment.get(),
            "",
            listOf(0 to 0),
            Tokens.BOTH,
            Outcome(
                true,
                "// ",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "lineComment on a commented line",
            ::lineComment.get(),
            "// a",
            listOf(0 to 0),
            Tokens.BOTH,
            Outcome(
                false,
                "// a",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "lineUncomment on plain text",
            ::lineUncomment.get(),
            "a",
            listOf(0 to 0),
            Tokens.BOTH,
            Outcome(
                false,
                "a",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "no comment tokens",
            ::toggleComment.get(),
            "a",
            listOf(0 to 0),
            Tokens.NONE,
            Outcome(
                false,
                "a",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "toggleComment in a block-only language from mid-line",
            ::toggleComment.get(),
            "  ab\n  cd",
            listOf(
                3 to 8
            ),
            Tokens.BLOCK,
            Outcome(true, "  /* ab\n  cd */", listOf(6 to 11), 0)
        ),
        Case(
            "block toggle with one commented and one plain range",
            ::toggleBlockComment.get(),
            "x /* a */ y z",
            listOf(
                5 to 6,
                12 to 13
            ),
            Tokens.BOTH,
            Outcome(
                true,
                "x /* a */ y /* z */",
                listOf(
                    5 to 6,
                    15 to 16
                ),
                0
            )
        )
    )

    @Test
    fun commentCommandsMatchUpstream() {
        val mismatches = cases.mapNotNull { case ->
            val actual = run(case)
            if (actual ==
                case.expected
            ) {
                null
            } else {
                "${case.name}: expected ${case.expected}, got $actual"
            }
        }
        assertEquals(emptyList(), mismatches)
    }

    /**
     * Comment tokens come from the language data at each range, as upstream's `getConfig` reads
     * them: `//` and `/* */` before position 4, `#` and `<!-- -->` from there on
     * (`issue-381/comment611.mjs`).
     */
    @Test
    fun commentTokensComeFromLanguageDataAtEachRange() {
        val byPosition = languageData.of { _, pos, _ ->
            listOf(
                mapOf(
                    "commentTokens" to if (pos.value < 4) {
                        CommentTokens(line = "//", block = CommentTokens.BlockComment("/*", "*/"))
                    } else {
                        CommentTokens(line = "#", block = CommentTokens.BlockComment("<!--", "-->"))
                    }
                )
            )
        }
        val cases = listOf(
            Triple(
                "toggleComment, two cursors in different regions",
                Pair(
                    "ab\ncd\nef",
                    listOf(
                        0 to 0,
                        7 to 7
                    )
                ),
                ::toggleComment.get()
            ) to
                Outcome(true, "// ab\ncd\n# ef", listOf(3 to 3, 12 to 12), 0),
            Triple(
                "toggleComment uncomments each region's token",
                Pair(
                    "// ab\ncd\n# ef",
                    listOf(
                        0 to 0,
                        11 to 11
                    )
                ),
                ::toggleComment.get()
            ) to
                Outcome(true, "ab\ncd\nef", listOf(0 to 0, 6 to 6), 0),
            Triple(
                "toggleBlockComment, two ranges in different regions",
                Pair(
                    "ab cd ef",
                    listOf(
                        0 to 2,
                        6 to 8
                    )
                ),
                ::toggleBlockComment.get()
            ) to
                Outcome(true, "/* ab */ cd <!-- ef -->", listOf(3 to 5, 17 to 19), 0)
        )
        val mismatches = cases.mapNotNull { (input, expected) ->
            val (name, docAndRanges, cmd) = input
            val (doc, ranges) = docAndRanges
            val view = EditorSession(
                EditorState.create(
                    EditorStateConfig(
                        doc = doc.asDoc(),
                        selection = SelectionSpec.EditorSelectionSpec(
                            EditorSelection.create(
                                ranges.map { (a, h) ->
                                    EditorSelection.range(DocPos(a), DocPos(h))
                                },
                                0
                            )
                        ),
                        extensions = ExtensionList(
                            listOf(allowMultipleSelections.of(true), byPosition)
                        )
                    )
                )
            )
            val actual = Outcome(
                cmd(view),
                view.state.doc.toString(),
                view.state.selection.ranges.map { it.anchor.value to it.head.value },
                view.state.selection.mainIndex
            )
            if (actual == expected) null else "$name: expected $expected, got $actual"
        }
        assertEquals(emptyList(), mismatches)
    }

    /**
     * The language data is read with side 1, as upstream's `getConfig` does: at a line start that
     * is a region boundary, the region after it applies (`issue-381/comment611b.mjs`).
     */
    @Test
    fun commentTokensAreReadWithSideOne() {
        val boundary = 3
        val bySide = languageData.of { _, pos, side ->
            val before = pos.value < boundary || (pos.value == boundary && side < 0)
            listOf(mapOf("commentTokens" to CommentTokens(line = if (before) "//" else "#")))
        }
        val view = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "ab\ncd".asDoc(),
                    selection = SelectionSpec.EditorSelectionSpec(
                        EditorSelection.single(DocPos(3))
                    ),
                    extensions = bySide
                )
            )
        )
        assertEquals(true, toggleComment(view))
        assertEquals("ab\n# cd", view.state.doc.toString())
        assertEquals(
            listOf(5 to 5),
            view.state.selection.ranges.map {
                it.anchor.value to
                    it.head.value
            }
        )
    }
}
