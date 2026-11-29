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

import com.monkopedia.kodemirror.lang.json.json
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.allowMultipleSelections
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Motion and selection commands against `@codemirror/commands` 6.10.2 (#381): collapsing a
 * selection before moving, motion by grapheme cluster, groups, subwords and syntax, and the
 * selection-shaping commands. Every expected value is upstream's output for the same document
 * and selection, on a headless view (no layout, so vertical motion is a no-op), from
 * `km-health-20261015-npm/issue-381/motion.mjs` over `motion-cases.json`. The rows marked "review
 * of #601" are each a case where `main` differed from upstream in the reviewer's corpus.
 */
class MotionParity381Test {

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
        val json: Boolean,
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
                            if (case.json) json().extension else null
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
            "charLeft collapses a selection",
            ::cursorCharLeft.get(),
            "abcdef",
            listOf(1 to 4),
            false,
            Outcome(
                true,
                "abcdef",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "charRight collapses a backward selection",
            ::cursorCharRight.get(),
            "abcdef",
            listOf(
                4 to 1
            ),
            false,
            Outcome(true, "abcdef", listOf(4 to 4), 0)
        ),
        Case(
            "charForward collapses",
            ::cursorCharForward.get(),
            "abcdef",
            listOf(1 to 4),
            false,
            Outcome(
                true,
                "abcdef",
                listOf(
                    4 to 4
                ),
                0
            )
        ),
        Case(
            "charBackward collapses",
            ::cursorCharBackward.get(),
            "abcdef",
            listOf(4 to 1),
            false,
            Outcome(
                true,
                "abcdef",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "charRight over a surrogate pair",
            ::cursorCharRight.get(),
            "a\ud83d\ude00b",
            listOf(
                1 to 1
            ),
            false,
            Outcome(true, "a\ud83d\ude00b", listOf(3 to 3), 0)
        ),
        Case(
            "charLeft over a surrogate pair",
            ::cursorCharLeft.get(),
            "a\ud83d\ude00b",
            listOf(
                3 to 3
            ),
            false,
            Outcome(true, "a\ud83d\ude00b", listOf(1 to 1), 0)
        ),
        Case(
            "charRight over a combining mark",
            ::cursorCharRight.get(),
            "e\u0301x",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "e\u0301x",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "charRight at a line end",
            ::cursorCharRight.get(),
            "ab\ncd",
            listOf(2 to 2),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "charLeft at a line start",
            ::cursorCharLeft.get(),
            "ab\ncd",
            listOf(3 to 3),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "charRight at the doc end",
            ::cursorCharRight.get(),
            "ab",
            listOf(2 to 2),
            false,
            Outcome(
                false,
                "ab",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "charRight two cursors",
            ::cursorCharRight.get(),
            "abc",
            listOf(0 to 0, 2 to 2),
            false,
            Outcome(
                true,
                "abc",
                listOf(
                    1 to 1,
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "logical forward collapses",
            ::cursorCharForwardLogical.get(),
            "abcdef",
            listOf(1 to 4),
            false,
            Outcome(
                true,
                "abcdef",
                listOf(
                    4 to 4
                ),
                0
            )
        ),
        Case(
            "logical forward over an emoji",
            ::cursorCharForwardLogical.get(),
            "a\ud83d\ude00b",
            listOf(
                1 to 1
            ),
            false,
            Outcome(true, "a\ud83d\ude00b", listOf(3 to 3), 0)
        ),
        Case(
            "logical forward at a line end",
            ::cursorCharForwardLogical.get(),
            "ab\ncd",
            listOf(
                2 to 2
            ),
            false,
            Outcome(true, "ab\ncd", listOf(3 to 3), 0)
        ),
        Case(
            "logical backward at a line start",
            ::cursorCharBackwardLogical.get(),
            "ab\ncd",
            listOf(
                3 to 3
            ),
            false,
            Outcome(true, "ab\ncd", listOf(2 to 2), 0)
        ),
        Case(
            "groupRight collapses",
            ::cursorGroupRight.get(),
            "ab cd",
            listOf(0 to 2),
            false,
            Outcome(
                true,
                "ab cd",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "groupRight from a space",
            ::cursorGroupRight.get(),
            "ab  cd",
            listOf(2 to 2),
            false,
            Outcome(
                true,
                "ab  cd",
                listOf(
                    6 to 6
                ),
                0
            )
        ),
        Case(
            "groupLeft over punctuation",
            ::cursorGroupLeft.get(),
            "a.b,c",
            listOf(5 to 5),
            false,
            Outcome(
                true,
                "a.b,c",
                listOf(
                    4 to 4
                ),
                0
            )
        ),
        Case(
            "groupForwardWin to the next word",
            ::cursorGroupForwardWin.get(),
            "foo bar",
            listOf(
                0 to 0
            ),
            false,
            Outcome(true, "foo bar", listOf(4 to 4), 0)
        ),
        Case(
            "groupForwardWin from a space",
            ::cursorGroupForwardWin.get(),
            "foo  bar",
            listOf(
                3 to 3
            ),
            false,
            Outcome(true, "foo  bar", listOf(5 to 5), 0)
        ),
        Case(
            "groupForwardWin collapses",
            ::cursorGroupForwardWin.get(),
            "foo bar",
            listOf(0 to 2),
            false,
            Outcome(
                true,
                "foo bar",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "subword forward camelCase",
            ::cursorSubwordForward.get(),
            "fooBarBaz",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "fooBarBaz",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "subword forward capitals",
            ::cursorSubwordForward.get(),
            "FOOBar",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "FOOBar",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "subword backward camelCase",
            ::cursorSubwordBackward.get(),
            "fooBarBaz",
            listOf(9 to 9),
            false,
            Outcome(
                true,
                "fooBarBaz",
                listOf(
                    6 to 6
                ),
                0
            )
        ),
        Case(
            "subword forward snake_case",
            ::cursorSubwordForward.get(),
            "foo_bar",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "foo_bar",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "subword forward after spaces",
            ::cursorSubwordForward.get(),
            "  fooBar",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "  fooBar",
                listOf(
                    5 to 5
                ),
                0
            )
        ),
        Case(
            "subword collapses",
            ::cursorSubwordForward.get(),
            "fooBar",
            listOf(0 to 3),
            false,
            Outcome(
                true,
                "fooBar",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "lineUp collapses a selection",
            ::cursorLineUp.get(),
            "ab\ncd",
            listOf(1 to 4),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "lineDown collapses a selection",
            ::cursorLineDown.get(),
            "ab\ncd",
            listOf(1 to 4),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    4 to 4
                ),
                0
            )
        ),
        Case(
            "lineStart",
            ::cursorLineStart.get(),
            "  ab",
            listOf(3 to 3),
            false,
            Outcome(
                true,
                "  ab",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "lineEnd",
            ::cursorLineEnd.get(),
            "ab\ncd",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "lineBoundaryBackward goes to the indentation",
            ::cursorLineBoundaryBackward.get(),
            "  ab",
            listOf(
                4 to 4
            ),
            false,
            Outcome(true, "  ab", listOf(2 to 2), 0)
        ),
        Case(
            "lineBoundaryBackward from the indentation",
            ::cursorLineBoundaryBackward.get(),
            "  ab",
            listOf(
                2 to 2
            ),
            false,
            Outcome(true, "  ab", listOf(0 to 0), 0)
        ),
        Case(
            "lineBoundaryLeft goes to the indentation",
            ::cursorLineBoundaryLeft.get(),
            "  ab",
            listOf(
                4 to 4
            ),
            false,
            Outcome(true, "  ab", listOf(2 to 2), 0)
        ),
        Case(
            "lineBoundaryRight",
            ::cursorLineBoundaryRight.get(),
            "  ab",
            listOf(1 to 1),
            false,
            Outcome(
                true,
                "  ab",
                listOf(
                    4 to 4
                ),
                0
            )
        ),
        Case(
            "docStart unchanged still dispatches",
            ::cursorDocStart.get(),
            "ab",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "ab",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "docEnd from two cursors",
            ::cursorDocEnd.get(),
            "ab\ncd",
            listOf(0 to 0, 3 to 3),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    5 to 5
                ),
                0
            )
        ),
        Case(
            "selectDocStart keeps only the main anchor",
            ::selectDocStart.get(),
            "ab\ncd",
            listOf(
                1 to 1,
                4 to 4
            ),
            false,
            Outcome(true, "ab\ncd", listOf(1 to 0), 0)
        ),
        Case(
            "selectDocEnd",
            ::selectDocEnd.get(),
            "ab\ncd",
            listOf(1 to 1),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    1 to 5
                ),
                0
            )
        ),
        Case(
            "selectCharRight over an emoji",
            ::selectCharRight.get(),
            "a\ud83d\ude00b",
            listOf(
                1 to 1
            ),
            false,
            Outcome(true, "a\ud83d\ude00b", listOf(1 to 3), 0)
        ),
        Case(
            "selectCharLeft keeps the anchor",
            ::selectCharLeft.get(),
            "abcdef",
            listOf(1 to 4),
            false,
            Outcome(
                true,
                "abcdef",
                listOf(
                    1 to 3
                ),
                0
            )
        ),
        Case(
            "selectGroupForward",
            ::selectGroupForward.get(),
            "ab cd",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "ab cd",
                listOf(
                    0 to 2
                ),
                0
            )
        ),
        Case(
            "selectGroupForwardWin",
            ::selectGroupForwardWin.get(),
            "foo bar",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "foo bar",
                listOf(
                    0 to 4
                ),
                0
            )
        ),
        Case(
            "selectSubwordForward",
            ::selectSubwordForward.get(),
            "fooBar",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "fooBar",
                listOf(
                    0 to 3
                ),
                0
            )
        ),
        Case(
            "selectCharForwardLogical",
            ::selectCharForwardLogical.get(),
            "ab\ncd",
            listOf(2 to 2),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    2 to 3
                ),
                0
            )
        ),
        Case(
            "selectLineStart",
            ::selectLineStart.get(),
            "ab\ncd",
            listOf(4 to 4),
            false,
            Outcome(
                true,
                "ab\ncd",
                listOf(
                    4 to 3
                ),
                0
            )
        ),
        Case(
            "selectLineBoundaryBackward",
            ::selectLineBoundaryBackward.get(),
            "  ab",
            listOf(4 to 4),
            false,
            Outcome(
                true,
                "  ab",
                listOf(
                    4 to 2
                ),
                0
            )
        ),
        Case(
            "selectLine",
            ::selectLine.get(),
            "a\nb\nc",
            listOf(0 to 0),
            false,
            Outcome(
                true,
                "a\nb\nc",
                listOf(
                    0 to 2
                ),
                0
            )
        ),
        Case(
            "selectLine on a selection ending at a line start",
            ::selectLine.get(),
            "a\nb\nc",
            listOf(
                0 to 2
            ),
            false,
            Outcome(true, "a\nb\nc", listOf(0 to 2), 0)
        ),
        Case(
            "selectLine two cursors on one line",
            ::selectLine.get(),
            "ab\nc",
            listOf(
                0 to 0,
                1 to 1
            ),
            false,
            Outcome(true, "ab\nc", listOf(0 to 3), 0)
        ),
        Case(
            "selectLine on the last line",
            ::selectLine.get(),
            "a\nb",
            listOf(2 to 2),
            false,
            Outcome(
                true,
                "a\nb",
                listOf(
                    2 to 3
                ),
                0
            )
        ),
        Case(
            "simplifySelection keeps the main range",
            ::simplifySelection.get(),
            "a\nb",
            listOf(
                0 to 0,
                2 to 2
            ),
            false,
            Outcome(true, "a\nb", listOf(0 to 0), 0)
        ),
        Case(
            "simplifySelection collapses to the head",
            ::simplifySelection.get(),
            "abcd",
            listOf(
                1 to 3
            ),
            false,
            Outcome(true, "abcd", listOf(3 to 3), 0)
        ),
        Case(
            "simplifySelection on a cursor",
            ::simplifySelection.get(),
            "abcd",
            listOf(1 to 1),
            false,
            Outcome(
                false,
                "abcd",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "selectParentSyntax without a language",
            ::selectParentSyntax.get(),
            "abc",
            listOf(
                1 to 1
            ),
            false,
            Outcome(false, "abc", listOf(1 to 1), 0)
        ),
        Case(
            "syntaxRight without a language",
            ::cursorSyntaxRight.get(),
            "(a) b",
            listOf(3 to 3),
            false,
            Outcome(
                true,
                "(a) b",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "syntaxLeft without a language",
            ::cursorSyntaxLeft.get(),
            "a (b)",
            listOf(2 to 2),
            false,
            Outcome(
                true,
                "a (b)",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "matchingBracket without a match",
            ::cursorMatchingBracket.get(),
            "abc",
            listOf(1 to 1),
            false,
            Outcome(
                false,
                "abc",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "json syntaxRight over an object",
            ::cursorSyntaxRight.get(),
            "{\"a\": [1, 2]} x",
            listOf(
                0 to 0
            ),
            true,
            Outcome(true, "{\"a\": [1, 2]} x", listOf(13 to 13), 0)
        ),
        Case(
            "json syntaxRight over a property name",
            ::cursorSyntaxRight.get(),
            "{\"ab\": 1}",
            listOf(
                1 to 1
            ),
            true,
            Outcome(true, "{\"ab\": 1}", listOf(5 to 5), 0)
        ),
        Case(
            "json syntaxLeft over an array",
            ::cursorSyntaxLeft.get(),
            "x [1, [2]]",
            listOf(
                10 to 10
            ),
            true,
            Outcome(true, "x [1, [2]]", listOf(2 to 2), 0)
        ),
        Case(
            "json selectSyntaxRight",
            ::selectSyntaxRight.get(),
            "[1, 2] 3",
            listOf(0 to 0),
            true,
            Outcome(
                true,
                "[1, 2] 3",
                listOf(
                    0 to 6
                ),
                0
            )
        ),
        Case(
            "json selectParentSyntax from a cursor",
            ::selectParentSyntax.get(),
            "{\"a\": [1, 2]}",
            listOf(
                8 to 8
            ),
            true,
            Outcome(true, "{\"a\": [1, 2]}", listOf(9 to 8), 0)
        ),
        Case(
            "json selectParentSyntax again",
            ::selectParentSyntax.get(),
            "{\"a\": [1, 2]}",
            listOf(
                7 to 11
            ),
            true,
            Outcome(true, "{\"a\": [1, 2]}", listOf(12 to 6), 0)
        ),
        Case(
            "json selectParentSyntax at the top",
            ::selectParentSyntax.get(),
            "[1]",
            listOf(0 to 3),
            true,
            Outcome(
                false,
                "[1]",
                listOf(
                    0 to 3
                ),
                0
            )
        ),
        Case(
            "json matchingBracket from the open",
            ::cursorMatchingBracket.get(),
            "[1, [2]]",
            listOf(
                0 to 0
            ),
            true,
            Outcome(true, "[1, [2]]", listOf(8 to 8), 0)
        ),
        Case(
            "json matchingBracket from inside the close",
            ::cursorMatchingBracket.get(),
            "[1, [2]]",
            listOf(
                7 to 7
            ),
            true,
            Outcome(true, "[1, [2]]", listOf(4 to 4), 0)
        ),
        Case(
            "json selectMatchingBracket",
            ::selectMatchingBracket.get(),
            "[1, [2]]",
            listOf(4 to 4),
            true,
            Outcome(
                true,
                "[1, [2]]",
                listOf(
                    4 to 7
                ),
                0
            )
        ),
        Case(
            "cursorGroupBackward (review of #601)",
            ::cursorGroupBackward.get(),
            "[}",
            listOf(
                1 to 2
            ),
            false,
            Outcome(true, "[}", listOf(1 to 1), 0)
        ),
        Case(
            "cursorGroupForward (review of #601)",
            ::cursorGroupForward.get(),
            ");\u00e9",
            listOf(
                3 to 1
            ),
            false,
            Outcome(true, ");\u00e9", listOf(3 to 3), 0)
        ),
        Case(
            "cursorLineBoundaryForward (review of #601)",
            ::cursorLineBoundaryForward.get(),
            "\n",
            listOf(
                0 to 0
            ),
            false,
            Outcome(true, "\n", listOf(0 to 0), 0)
        ),
        Case(
            "selectCharBackward (review of #601)",
            ::selectCharBackward.get(),
            "\ud83d\udc4d",
            listOf(
                2 to 2
            ),
            false,
            Outcome(true, "\ud83d\udc4d", listOf(2 to 0), 0)
        ),
        Case(
            "selectCharForward (review of #601)",
            ::selectCharForward.get(),
            "\ud83d\udc4d",
            listOf(
                0 to 0
            ),
            false,
            Outcome(true, "\ud83d\udc4d", listOf(0 to 2), 0)
        ),
        Case(
            "selectGroupBackward (review of #601)",
            ::selectGroupBackward.get(),
            "e\u0301x1[",
            listOf(
                4 to 4
            ),
            false,
            Outcome(true, "e\u0301x1[", listOf(4 to 0), 0)
        ),
        Case(
            "selectGroupLeft (review of #601)",
            ::selectGroupLeft.get(),
            "e\u0301x1[",
            listOf(
                4 to 4
            ),
            false,
            Outcome(true, "e\u0301x1[", listOf(4 to 0), 0)
        ),
        Case(
            "selectGroupRight (review of #601)",
            ::selectGroupRight.get(),
            " {e\u0301",
            listOf(
                4 to 2
            ),
            false,
            Outcome(true, " {e\u0301", listOf(4 to 4), 0)
        ),
        Case(
            "selectLineBoundaryLeft (review of #601)",
            ::selectLineBoundaryLeft.get(),
            "  ",
            listOf(
                1 to 1
            ),
            true,
            Outcome(true, "  ", listOf(1 to 2), 0)
        ),
        Case(
            "selectSubwordBackward (review of #601)",
            ::selectSubwordBackward.get(),
            "#Bar",
            listOf(
                3 to 3
            ),
            false,
            Outcome(true, "#Bar", listOf(3 to 1), 0)
        ),
        Case(
            "selectSyntaxLeft (review of #601)",
            ::selectSyntaxLeft.get(),
            "[}",
            listOf(2 to 2),
            false,
            Outcome(
                true,
                "[}",
                listOf(
                    2 to 0
                ),
                0
            )
        ),
        Case(
            "logical backward on an empty line changes only the assoc",
            ::cursorCharBackwardLogical.get(),
            "\n",
            listOf(
                0 to 0
            ),
            false,
            Outcome(true, "\n", listOf(0 to 0), 0)
        ),
        Case(
            "syntaxLeft on an empty line changes only the assoc",
            ::cursorSyntaxLeft.get(),
            "\n",
            listOf(
                0 to 0
            ),
            false,
            Outcome(true, "\n", listOf(0 to 0), 0)
        )
    )

    @Test
    fun motionAndSelectionCommandsMatchUpstream() {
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
}
