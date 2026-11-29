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

import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.allowMultipleSelections
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * History grouping and undo transactions against `@codemirror/commands` 6.10.2 (#381): Enter, Tab
 * and line-splitting commands use the non-joinable `input` event, `transposeChars` uses
 * `move.character`, undo and redo scroll into view, and `undoSelection` steps over a run of moves
 * of the same shape. Each scenario's expected values (document, selection, and the last
 * transaction's `scrollIntoView` and user event) are upstream's, from
 * `km-health-20261015-npm/issue-381/history.mjs` over `history-cases.json`.
 */
class HistoryParity381Test {

    private sealed interface Step {
        class Type(val at: Int, val text: String) : Step
        class Cmd(val cmd: (EditorSession) -> Boolean) : Step
        class Sel(val ranges: List<Pair<Int, Int>>) : Step
    }

    private data class Outcome(
        val ret: Boolean?,
        val doc: String,
        val sel: List<Pair<Int, Int>>,
        val scrollIntoView: Boolean,
        val userEvent: String
    )

    private class Case(
        val name: String,
        val doc: String,
        val cursor: Int,
        val steps: List<Step>,
        val expected: Outcome
    )

    private fun run(case: Case): Outcome {
        var last: Transaction? = null
        val state = EditorState.create(
            EditorStateConfig(
                doc = case.doc.asDoc(),
                selection = SelectionSpec.EditorSelectionSpec(
                    EditorSelection.single(DocPos(case.cursor))
                ),
                extensions = ExtensionList(listOf(history(), allowMultipleSelections.of(true)))
            )
        )
        val view = EditorSession(state) { last = it }
        var ret: Boolean? = null
        for (step in case.steps) {
            when (step) {
                is Step.Type -> view.dispatch(
                    TransactionSpec(
                        changes = ChangeSpec.Single(
                            DocPos(step.at),
                            DocPos(step.at),
                            InsertContent.StringContent(step.text)
                        ),
                        selection = SelectionSpec.EditorSelectionSpec(
                            EditorSelection.single(DocPos(step.at + step.text.length))
                        ),
                        userEvent = "input.type"
                    )
                )
                is Step.Sel -> view.dispatch(
                    TransactionSpec(
                        selection = SelectionSpec.EditorSelectionSpec(
                            EditorSelection.create(
                                step.ranges.map { (a, h) ->
                                    EditorSelection.range(DocPos(a), DocPos(h))
                                }
                            )
                        ),
                        userEvent = "select"
                    )
                )
                is Step.Cmd -> ret = step.cmd(view)
            }
        }
        val tr = last!!
        return Outcome(
            ret,
            view.state.doc.toString(),
            view.state.selection.ranges.map { it.anchor.value to it.head.value },
            tr.scrollIntoView,
            tr.annotation(Transaction.userEvent).orEmpty()
        )
    }

    private val cases = listOf(
        Case(
            "typing then splitLine then undo",
            "",
            0,
            listOf(Step.Type(0, "ab"), Step.Cmd(::splitLine.get()), Step.Cmd(::undo.get())),
            Outcome(
                true,
                "ab",
                listOf(
                    2 to 2
                ),
                true,
                "undo"
            )
        ),
        Case(
            "typing then insertTab then undo",
            "",
            0,
            listOf(Step.Type(0, "ab"), Step.Cmd(::insertTab.get()), Step.Cmd(::undo.get())),
            Outcome(
                true,
                "ab",
                listOf(
                    2 to 2
                ),
                true,
                "undo"
            )
        ),
        Case(
            "typing then insertNewline then undo",
            "",
            0,
            listOf(Step.Type(0, "ab"), Step.Cmd(::insertNewline.get()), Step.Cmd(::undo.get())),
            Outcome(
                true,
                "ab",
                listOf(
                    2 to 2
                ),
                true,
                "undo"
            )
        ),
        Case(
            "typing then insertNewlineKeepIndent then undo",
            "",
            0,
            listOf(
                Step.Type(0, "ab"),
                Step.Cmd(::insertNewlineKeepIndent.get()),
                Step.Cmd(::undo.get())
            ),
            Outcome(
                true,
                "ab",
                listOf(
                    2 to 2
                ),
                true,
                "undo"
            )
        ),
        Case(
            "typing then transposeChars then undo",
            "",
            0,
            listOf(Step.Type(0, "ab"), Step.Cmd(::transposeChars.get()), Step.Cmd(::undo.get())),
            Outcome(
                true,
                "",
                listOf(
                    0 to 0
                ),
                true,
                "undo"
            )
        ),
        Case(
            "typing then a real transposeChars then undo",
            "ab",
            0,
            listOf(Step.Type(0, "x"), Step.Cmd(::transposeChars.get()), Step.Cmd(::undo.get())),
            Outcome(
                true,
                "xab",
                listOf(
                    1 to 1
                ),
                true,
                "undo"
            )
        ),
        Case(
            "typing then insertNewlineAndIndent then undo",
            "",
            0,
            listOf(
                Step.Type(0, "ab"),
                Step.Cmd(::insertNewlineAndIndent.get()),
                Step.Cmd(::undo.get())
            ),
            Outcome(
                true,
                "ab",
                listOf(
                    2 to 2
                ),
                true,
                "undo"
            )
        ),
        Case(
            "typing twice then undo",
            "",
            0,
            listOf(Step.Type(0, "a"), Step.Type(1, "b"), Step.Cmd(::undo.get())),
            Outcome(
                true,
                "",
                listOf(
                    0 to 0
                ),
                true,
                "undo"
            )
        ),
        Case(
            "undo scrolls into view",
            "ab",
            0,
            listOf(Step.Type(0, "x"), Step.Cmd(::undo.get())),
            Outcome(
                true,
                "ab",
                listOf(
                    0 to 0
                ),
                true,
                "undo"
            )
        ),
        Case(
            "redo scrolls into view",
            "ab",
            0,
            listOf(Step.Type(0, "x"), Step.Cmd(::undo.get()), Step.Cmd(::redo.get())),
            Outcome(
                true,
                "xab",
                listOf(
                    1 to 1
                ),
                true,
                "redo"
            )
        ),
        Case(
            "undoSelection after three cursor moves",
            "abcd",
            0,
            listOf(
                Step.Cmd(::cursorCharRight.get()),
                Step.Cmd(::cursorCharRight.get()),
                Step.Cmd(::cursorCharRight.get()),
                Step.Cmd(::undoSelection.get())
            ),
            Outcome(
                true,
                "abcd",
                listOf(
                    0 to 0
                ),
                true,
                "select.undo"
            )
        ),
        Case(
            "undoSelection after a shape change",
            "abcd",
            0,
            listOf(
                Step.Cmd(::selectAll.get()),
                Step.Cmd(::cursorCharRight.get()),
                Step.Cmd(::undoSelection.get())
            ),
            Outcome(
                true,
                "abcd",
                listOf(
                    0 to 4
                ),
                true,
                "select.undo"
            )
        ),
        Case(
            "undoSelection after cursor then range moves",
            "abcd",
            0,
            listOf(
                Step.Cmd(::cursorCharRight.get()),
                Step.Cmd(::selectCharRight.get()),
                Step.Cmd(::selectCharRight.get()),
                Step.Cmd(::undoSelection.get())
            ),
            Outcome(
                true,
                "abcd",
                listOf(
                    1 to 2
                ),
                true,
                "select.undo"
            )
        ),
        Case(
            "redoSelection after undoSelection",
            "abcd",
            0,
            listOf(
                Step.Cmd(::cursorCharRight.get()),
                Step.Cmd(::cursorCharRight.get()),
                Step.Cmd(::undoSelection.get()),
                Step.Cmd(::redoSelection.get())
            ),
            Outcome(
                true,
                "abcd",
                listOf(
                    2 to 2
                ),
                true,
                "select.redo"
            )
        ),
        Case(
            "undoSelection after the range count changes",
            "abcdef",
            0,
            listOf(
                Step.Sel(
                    listOf(
                        1 to 1
                    )
                ),
                Step.Sel(listOf(2 to 2, 4 to 4)),
                Step.Sel(listOf(3 to 3, 5 to 5)),
                Step.Cmd(::undoSelection.get())
            ),
            Outcome(
                true,
                "abcdef",
                listOf(
                    2 to 2,
                    4 to 4
                ),
                true,
                "select.undo"
            )
        )
    )

    @Test
    fun historyMatchesUpstream() {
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
