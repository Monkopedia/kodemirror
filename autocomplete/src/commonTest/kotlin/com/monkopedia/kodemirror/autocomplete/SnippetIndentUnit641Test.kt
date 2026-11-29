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
package com.monkopedia.kodemirror.autocomplete

import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A snippet's leading tabs become one `indentUnit` each (#641), which can now be a tab. Expected
 * values from `@codemirror/autocomplete` 6.20.1 in jsdom
 * (km-health-20261015-npm/issue-641/snippet.mjs).
 */
class SnippetIndentUnit641Test {

    private fun apply(unit: String, doc: String, template: String): String {
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = doc.asDoc(),
                    selection = SelectionSpec.CursorSpec(DocPos(doc.length)),
                    extensions = ExtensionList(listOf(snippets(), indentUnit.of(unit)))
                )
            )
        )
        snippet(template)(
            CompletionApplyContext(session, Completion("x"), DocPos(doc.length), DocPos(doc.length))
        )
        return session.state.doc.toString()
    }

    @Test
    fun tabUnit() {
        assertEquals("  xif (a) {\n  \tb\n  }", apply("\t", "  x", "if (\${a}) {\n\t\${b}\n}"))
        assertEquals("\txa\n\t\tb\n\t\t\tc", apply("\t", "\tx", "a\n\tb\n\t\tc"))
    }

    @Test
    fun spaceUnits() {
        assertEquals("  xf {\n          g\n  }", apply("    ", "  x", "f {\n\t\tg\n}"))
        assertEquals("xa\n  b", apply("  ", "x", "a\n\tb"))
    }
}
