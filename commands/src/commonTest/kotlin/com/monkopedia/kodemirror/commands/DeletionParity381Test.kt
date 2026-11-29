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

import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.RangeSet
import com.monkopedia.kodemirror.state.RangeValue
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.allowMultipleSelections
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.atomicRanges
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Deletion and insertion commands against `@codemirror/commands` 6.10.2 (#381, #594): Backspace by
 * indentation unit and by single combining mark, variation selectors, deletion widened over atomic
 * ranges, Enter dropping the whitespace around the break, `insertBlankLine` indenting, and
 * `deleteTrailingWhitespace` with Unicode spaces. Every expected value is upstream's output for the
 * same document and selection, from `km-health-20261015-npm/issue-381/deletion.mjs` over
 * `deletion-cases.json`.
 */
class DeletionParity381Test {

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
        val atomic: Pair<Int, Int>?,
        val unit: Int?,
        val expected: Outcome
    )

    private class Atomic : RangeValue()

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
                            case.atomic?.let { (from, to) ->
                                atomicRanges.of(
                                    RangeSet.of(Atomic().range(DocPos(from), DocPos(to)))
                                )
                            },
                            case.unit?.let { indentUnit.of(" ".repeat(it)) }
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
            "backspace in leading spaces drops to the indent unit",
            ::deleteCharBackward.get(),
            "    x",
            listOf(
                4 to 4
            ),
            null,
            null,
            Outcome(true, "  x", listOf(2 to 2), 0)
        ),
        Case(
            "backspace in odd leading spaces",
            ::deleteCharBackward.get(),
            "   x",
            listOf(3 to 3),
            null,
            null,
            Outcome(
                true,
                "  x",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "backspace from inside leading spaces",
            ::deleteCharBackward.get(),
            "    foo",
            listOf(
                2 to 2
            ),
            null,
            null,
            Outcome(true, "  foo", listOf(0 to 0), 0)
        ),
        Case(
            "backspace two leading spaces",
            ::deleteCharBackward.get(),
            "  foo",
            listOf(2 to 2),
            null,
            null,
            Outcome(
                true,
                "foo",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "backspace after a tab in leading whitespace",
            ::deleteCharBackward.get(),
            "\t\tx",
            listOf(
                2 to 2
            ),
            null,
            null,
            Outcome(true, "\tx", listOf(1 to 1), 0)
        ),
        Case(
            "backspace in leading spaces with indent unit 4",
            ::deleteCharBackward.get(),
            "        x",
            listOf(
                6 to 6
            ),
            null,
            4,
            Outcome(true, "      x", listOf(4 to 4), 0)
        ),
        Case(
            "backspace after text is one char",
            ::deleteCharBackward.get(),
            "ab  ",
            listOf(4 to 4),
            null,
            null,
            Outcome(
                true,
                "ab ",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "strict backspace in leading spaces",
            ::deleteCharBackwardStrict.get(),
            "    x",
            listOf(
                4 to 4
            ),
            null,
            null,
            Outcome(true, "   x", listOf(3 to 3), 0)
        ),
        Case(
            "backspace one combining mark",
            ::deleteCharBackward.get(),
            "e\u0301",
            listOf(2 to 2),
            null,
            null,
            Outcome(
                true,
                "e",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "backspace one of two combining marks",
            ::deleteCharBackward.get(),
            "e\u0301\u0301x",
            listOf(
                3 to 3
            ),
            null,
            null,
            Outcome(true, "e\u0301x", listOf(2 to 2), 0)
        ),
        Case(
            "strict backspace one combining mark",
            ::deleteCharBackwardStrict.get(),
            "e\u0301\u0301x",
            listOf(
                3 to 3
            ),
            null,
            null,
            Outcome(true, "e\u0301x", listOf(2 to 2), 0)
        ),
        Case(
            "delete forward a whole cluster",
            ::deleteCharForward.get(),
            "e\u0301x",
            listOf(0 to 0),
            null,
            null,
            Outcome(
                true,
                "x",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "backspace an emoji",
            ::deleteCharBackward.get(),
            "a\ud83d\ude00",
            listOf(3 to 3),
            null,
            null,
            Outcome(
                true,
                "a",
                listOf(
                    1 to 1
                ),
                0
            )
        ),
        Case(
            "backspace a heart with VS16",
            ::deleteCharBackward.get(),
            "x\u2764\ufe0f",
            listOf(
                3 to 3
            ),
            null,
            null,
            Outcome(true, "x", listOf(1 to 1), 0)
        ),
        Case(
            "backspace a VS15 text-style digit",
            ::deleteCharBackward.get(),
            "x1\ufe0e",
            listOf(
                3 to 3
            ),
            null,
            null,
            Outcome(true, "x", listOf(1 to 1), 0)
        ),
        Case(
            "backspace at the doc start",
            ::deleteCharBackward.get(),
            "ab",
            listOf(0 to 0),
            null,
            null,
            Outcome(
                false,
                "ab",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "delete at the doc end",
            ::deleteCharForward.get(),
            "ab",
            listOf(2 to 2),
            null,
            null,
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
            "backspace at a line start joins lines",
            ::deleteCharBackward.get(),
            "ab\ncd",
            listOf(
                3 to 3
            ),
            null,
            null,
            Outcome(true, "abcd", listOf(2 to 2), 0)
        ),
        Case(
            "backspace into an atomic range",
            ::deleteCharBackward.get(),
            "abcdef",
            listOf(4 to 4),
            1 to 4,
            null,
            Outcome(true, "aef", listOf(1 to 1), 0)
        ),
        Case(
            "delete into an atomic range",
            ::deleteCharForward.get(),
            "abcdef",
            listOf(1 to 1),
            1 to 4,
            null,
            Outcome(true, "aef", listOf(1 to 1), 0)
        ),
        Case(
            "selection cutting into an atomic range",
            ::deleteCharBackward.get(),
            "abcdef",
            listOf(
                2 to 5
            ),
            1 to 4,
            null,
            Outcome(true, "af", listOf(1 to 1), 0)
        ),
        Case(
            "backspace beside an atomic range",
            ::deleteCharBackward.get(),
            "abcdef",
            listOf(5 to 5),
            1 to 4,
            null,
            Outcome(true, "abcdf", listOf(4 to 4), 0)
        ),
        Case(
            "deleteToLineEnd at a line end",
            ::deleteToLineEnd.get(),
            "ab\ncd",
            listOf(2 to 2),
            null,
            null,
            Outcome(
                true,
                "abcd",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "deleteToLineStart at a line start",
            ::deleteToLineStart.get(),
            "ab\ncd",
            listOf(3 to 3),
            null,
            null,
            Outcome(
                true,
                "abcd",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "deleteLineBoundaryBackward mid line",
            ::deleteLineBoundaryBackward.get(),
            "ab\ncd",
            listOf(
                4 to 4
            ),
            null,
            null,
            Outcome(true, "ab\nd", listOf(3 to 3), 0)
        ),
        Case(
            "deleteLineBoundaryForward at a line end",
            ::deleteLineBoundaryForward.get(),
            "ab\ncd",
            listOf(
                2 to 2
            ),
            null,
            null,
            Outcome(true, "abcd", listOf(2 to 2), 0)
        ),
        Case(
            "deleteGroupBackward into an atomic range",
            ::deleteGroupBackward.get(),
            "ab cdef",
            listOf(
                5 to 5
            ),
            3 to 5,
            null,
            Outcome(true, "ab ef", listOf(3 to 3), 0)
        ),
        Case(
            "newline drops spaces after the cursor",
            ::insertNewlineAndIndent.get(),
            "a  b",
            listOf(
                1 to 1
            ),
            null,
            null,
            Outcome(true, "a\nb", listOf(2 to 2), 0)
        ),
        Case(
            "newline inside leading space",
            ::insertNewlineAndIndent.get(),
            "  foo",
            listOf(1 to 1),
            null,
            null,
            Outcome(
                true,
                "\n  foo",
                listOf(
                    3 to 3
                ),
                0
            )
        ),
        Case(
            "newline keeps the line's indentation",
            ::insertNewlineAndIndent.get(),
            "  ab",
            listOf(
                4 to 4
            ),
            null,
            null,
            Outcome(true, "  ab\n  ", listOf(7 to 7), 0)
        ),
        Case(
            "newline in the middle",
            ::insertNewlineAndIndent.get(),
            "ab",
            listOf(1 to 1),
            null,
            null,
            Outcome(
                true,
                "a\nb",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "newline between brackets explodes",
            ::insertNewlineAndIndent.get(),
            "  {}",
            listOf(
                3 to 3
            ),
            null,
            null,
            Outcome(true, "  {\n  \n  }", listOf(6 to 6), 0)
        ),
        Case(
            "newline over a selection",
            ::insertNewlineAndIndent.get(),
            "a bc d",
            listOf(1 to 4),
            null,
            null,
            Outcome(
                true,
                "a\nd",
                listOf(
                    2 to 2
                ),
                0
            )
        ),
        Case(
            "newline on a second line",
            ::insertNewlineAndIndent.get(),
            "x\n  ab",
            listOf(6 to 6),
            null,
            null,
            Outcome(
                true,
                "x\n  ab\n  ",
                listOf(
                    9 to 9
                ),
                0
            )
        ),
        Case(
            "blank line below an indented line",
            ::insertBlankLine.get(),
            "  ab",
            listOf(1 to 1),
            null,
            null,
            Outcome(
                true,
                "  ab\n  ",
                listOf(
                    7 to 7
                ),
                0
            )
        ),
        Case(
            "blank line from a selection over two lines",
            ::insertBlankLine.get(),
            "a\n  b\nc",
            listOf(
                0 to 3
            ),
            null,
            null,
            Outcome(true, "a\n  b\n  \nc", listOf(8 to 8), 0)
        ),
        Case(
            "trailing NBSP",
            ::deleteTrailingWhitespace.get(),
            "a\u00a0\nb",
            listOf(0 to 0),
            null,
            null,
            Outcome(
                true,
                "a\nb",
                listOf(
                    0 to 0
                ),
                0
            )
        ),
        Case(
            "trailing ideographic space and tab",
            ::deleteTrailingWhitespace.get(),
            "a\u3000\t\nb \n",
            listOf(
                0 to 0
            ),
            null,
            null,
            Outcome(true, "a\nb\n", listOf(0 to 0), 0)
        ),
        Case(
            "no trailing whitespace",
            ::deleteTrailingWhitespace.get(),
            "a\nb",
            listOf(0 to 0),
            null,
            null,
            Outcome(
                false,
                "a\nb",
                listOf(
                    0 to 0
                ),
                0
            )
        )
    )

    @Test
    fun deletionAndInsertionCommandsMatchUpstream() {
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
