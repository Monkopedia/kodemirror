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

import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.allowMultipleSelections
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The deletion commands built on `deleteBy` (#563): their return value, how many transactions
 * they dispatch, the document, the selection and the transaction's `userEvent`. Each expected line
 * is the output of probe563.mjs (in the PR) on `@codemirror/commands` 6.10.2.
 */
class DeleteByTest {
    private val commands = linkedMapOf(
        "deleteCharBackward" to deleteCharBackward,
        "deleteCharForward" to deleteCharForward,
        "deleteCharBackwardStrict" to deleteCharBackwardStrict,
        "deleteGroupBackward" to deleteGroupBackward,
        "deleteGroupForward" to deleteGroupForward
    )

    private val docs = listOf(
        "ab" to listOf(0 to 0),
        "ab" to listOf(2 to 2),
        "ab" to listOf(1 to 1),
        "ab" to listOf(0 to 2),
        "" to listOf(0 to 0),
        "a\nb" to listOf(2 to 2),
        "a\nb" to listOf(1 to 1),
        "ab cd" to listOf(0 to 0, 5 to 5),
        "ab cd" to listOf(0 to 0, 3 to 3)
    )

    private val expected = listOf(
        "deleteCharBackward \"ab\" [[0,0]] -> false 0 \"ab\" 0 ",
        "deleteCharBackward \"ab\" [[2,2]] -> true 1 \"a\" 1 delete.backward",
        "deleteCharBackward \"ab\" [[1,1]] -> true 1 \"b\" 0 delete.backward",
        "deleteCharBackward \"ab\" [[0,2]] -> true 1 \"\" 0 delete.selection",
        "deleteCharBackward \"\" [[0,0]] -> false 0 \"\" 0 ",
        "deleteCharBackward \"a\\nb\" [[2,2]] -> true 1 \"ab\" 1 delete.backward",
        "deleteCharBackward \"a\\nb\" [[1,1]] -> true 1 \"\\nb\" 0 delete.backward",
        "deleteCharBackward \"ab cd\" [[0,0],[5,5]] -> true 1 \"ab c\" 0,4 delete.backward",
        "deleteCharBackward \"ab cd\" [[0,0],[3,3]] -> true 1 \"abcd\" 0,2 delete.backward",
        "deleteCharForward \"ab\" [[0,0]] -> true 1 \"b\" 0 delete.forward",
        "deleteCharForward \"ab\" [[2,2]] -> false 0 \"ab\" 2 ",
        "deleteCharForward \"ab\" [[1,1]] -> true 1 \"a\" 1 delete.forward",
        "deleteCharForward \"ab\" [[0,2]] -> true 1 \"\" 0 delete.selection",
        "deleteCharForward \"\" [[0,0]] -> false 0 \"\" 0 ",
        "deleteCharForward \"a\\nb\" [[2,2]] -> true 1 \"a\\n\" 2 delete.forward",
        "deleteCharForward \"a\\nb\" [[1,1]] -> true 1 \"ab\" 1 delete.forward",
        "deleteCharForward \"ab cd\" [[0,0],[5,5]] -> true 1 \"b cd\" 0,4 delete.forward",
        "deleteCharForward \"ab cd\" [[0,0],[3,3]] -> true 1 \"b d\" 0,2 delete.forward",
        "deleteCharBackwardStrict \"ab\" [[0,0]] -> false 0 \"ab\" 0 ",
        "deleteCharBackwardStrict \"ab\" [[2,2]] -> true 1 \"a\" 1 delete.backward",
        "deleteCharBackwardStrict \"ab\" [[1,1]] -> true 1 \"b\" 0 delete.backward",
        "deleteCharBackwardStrict \"ab\" [[0,2]] -> true 1 \"\" 0 delete.selection",
        "deleteCharBackwardStrict \"\" [[0,0]] -> false 0 \"\" 0 ",
        "deleteCharBackwardStrict \"a\\nb\" [[2,2]] -> true 1 \"ab\" 1 delete.backward",
        "deleteCharBackwardStrict \"a\\nb\" [[1,1]] -> true 1 \"\\nb\" 0 delete.backward",
        "deleteCharBackwardStrict \"ab cd\" [[0,0],[5,5]] -> true 1 \"ab c\" 0,4 delete.backward",
        "deleteCharBackwardStrict \"ab cd\" [[0,0],[3,3]] -> true 1 \"abcd\" 0,2 delete.backward",
        "deleteGroupBackward \"ab\" [[0,0]] -> false 0 \"ab\" 0 ",
        "deleteGroupBackward \"ab\" [[2,2]] -> true 1 \"\" 0 delete.backward",
        "deleteGroupBackward \"ab\" [[1,1]] -> true 1 \"b\" 0 delete.backward",
        "deleteGroupBackward \"ab\" [[0,2]] -> true 1 \"\" 0 delete.selection",
        "deleteGroupBackward \"\" [[0,0]] -> false 0 \"\" 0 ",
        "deleteGroupBackward \"a\\nb\" [[2,2]] -> true 1 \"ab\" 1 delete.backward",
        "deleteGroupBackward \"a\\nb\" [[1,1]] -> true 1 \"\\nb\" 0 delete.backward",
        "deleteGroupBackward \"ab cd\" [[0,0],[5,5]] -> true 1 \"ab \" 0,3 delete.backward",
        "deleteGroupBackward \"ab cd\" [[0,0],[3,3]] -> true 1 \"cd\" 0 delete.backward",
        "deleteGroupForward \"ab\" [[0,0]] -> true 1 \"\" 0 delete.forward",
        "deleteGroupForward \"ab\" [[2,2]] -> false 0 \"ab\" 2 ",
        "deleteGroupForward \"ab\" [[1,1]] -> true 1 \"a\" 1 delete.forward",
        "deleteGroupForward \"ab\" [[0,2]] -> true 1 \"\" 0 delete.selection",
        "deleteGroupForward \"\" [[0,0]] -> false 0 \"\" 0 ",
        "deleteGroupForward \"a\\nb\" [[2,2]] -> true 1 \"a\\n\" 2 delete.forward",
        "deleteGroupForward \"a\\nb\" [[1,1]] -> true 1 \"ab\" 1 delete.forward",
        "deleteGroupForward \"ab cd\" [[0,0],[5,5]] -> true 1 \" cd\" 0,3 delete.forward",
        "deleteGroupForward \"ab cd\" [[0,0],[3,3]] -> true 1 \" \" 0,1 delete.forward"
    )

    private fun json(s: String) = "\"" + s.replace("\n", "\\n") + "\""

    private fun run(name: String, doc: String, ranges: List<Pair<Int, Int>>): String {
        val start = EditorState.create(
            EditorStateConfig(
                doc = doc.asDoc(),
                selection = SelectionSpec.EditorSelectionSpec(
                    EditorSelection.create(
                        ranges.map { (a, h) -> EditorSelection.range(DocPos(a), DocPos(h)) }
                    )
                ),
                extensions = allowMultipleSelections.of(true)
            )
        )
        val events = mutableListOf<String>()
        val base = EditorSession(start)
        val view = object : EditorSession by base {
            override fun dispatch(vararg specs: TransactionSpec) {
                val tr = state.update(*specs)
                events += tr.annotation(Transaction.userEvent).orEmpty()
                base.dispatchTransaction(tr)
            }
        }
        val result = commands.getValue(name)(view)
        val sel = view.state.selection.ranges.joinToString(",") {
            if (it.empty) "${it.head.value}" else "${it.anchor.value}-${it.head.value}"
        }
        val rangesJson = ranges.joinToString(",", "[", "]") { (a, h) -> "[$a,$h]" }
        return "$name ${json(doc)} $rangesJson -> $result ${events.size} " +
            "${json(view.state.doc.toString())} $sel ${events.joinToString(",")}"
    }

    @Test
    fun deleteCommandsMatchUpstream() {
        val actual = commands.keys.flatMap { name ->
            docs.map { (doc, ranges) -> run(name, doc, ranges) }
        }
        assertEquals(expected.joinToString("\n"), actual.joinToString("\n"))
    }
}
