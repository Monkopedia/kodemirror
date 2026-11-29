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
package com.monkopedia.kodemirror.legacy.modes

import com.monkopedia.kodemirror.language.StreamLanguage
import com.monkopedia.kodemirror.language.getIndentation
import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A stream language's indent sees the line split at a simulated break, through
 * `IndentContext.lineAt` (#566). npm `@codemirror/legacy-modes` 6.5.2 python under
 * `@codemirror/language` 6.12.2 (`/home/jmonk/km-040/langcore-npm/probe566.mjs` / `.out`).
 */
class PythonSimulatedBreakIndentTest {
    private data class Case(val doc: String, val br: Int, val double: Boolean, val expected: Int?)

    private val cases = listOf(
        Case("def f(a):\n", 9, true, 2),
        Case("def f(a):\n", 9, false, 2),
        Case("    def f(a):\n    ", 13, true, 4),
        Case("    def f(a):\n    ", 13, false, 4),
        Case("def f(a,\n", 8, true, 6),
        Case("def f():\n    x = 1", 18, true, 4),
        Case("def f():\n    x = 1", 18, false, 4),
        Case("if a:\n    b\n", 11, true, 4),
        Case("def f():\n    return 1", 17, false, 4),
        Case("def f():\n    return 1", 17, true, 4)
    )

    @Test
    fun indentWithSimulatedBreaksMatchesUpstream() {
        val lang = StreamLanguage.define(pythonLegacy)
        val wrong = cases.filter { c ->
            val state = EditorState.create(
                EditorStateConfig(
                    doc = c.doc.asDoc(),
                    extensions = ExtensionList(listOf(lang.extension, indentUnit.of("  ")))
                )
            )
            getIndentation(state, DocPos(c.br), DocPos(c.br), c.double) != c.expected
        }
        assertEquals(emptyList(), wrong)
    }
}
