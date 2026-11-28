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

import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.allowMultipleSelections
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * [snippet] application against @codemirror/autocomplete 6.20.1 on the same
 * inputs (#383).
 */
class SnippetTest {

    private fun apply(
        template: String,
        doc: String = "",
        from: Int = 0,
        to: Int = from
    ): EditorSession {
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = doc.asDoc(),
                    selection = SelectionSpec.CursorSpec(DocPos(to)),
                    extensions = snippets()
                )
            )
        )
        snippet(
            template
        )(CompletionApplyContext(session, Completion("x"), DocPos(from), DocPos(to)))
        return session
    }

    private fun EditorSession.selString() = state.selection.ranges.joinToString(",") {
        if (it.empty) "${it.head.value}" else "${it.anchor.value}-${it.head.value}"
    }

    private fun EditorSession.fields() = state.field(snippetState, require = false)
        ?.fields?.map { listOf(it.from.value, it.to.value) }

    @Test
    fun fieldsAreNotMappedTwiceIntoANonEmptyDocument() {
        val s = apply("f(\${}, \${})", "0123456789")
        assertEquals("f(, )0123456789", s.state.doc.toString())
        assertEquals("2", s.selString())
        assertEquals(listOf(listOf(2, 2), listOf(4, 4)), s.fields())
        nextSnippetField(s)
        assertEquals("4", s.selString())
    }

    @Test
    fun replacingTextAtTheStartDoesNotThrow() {
        // The JS `for` snippet over "fo" threw "Position 9 is out of range".
        val s = apply("for (\${index} = 0; \${index} < \${end}; \${index}++)", "fo", 0, 2)
        assertEquals("for (index = 0; index < end; index++)", s.state.doc.toString())
        val main = s.state.selection.main
        assertEquals(DocPos(5) to DocPos(10), main.anchor to main.head)
    }

    @Test
    fun placeholderTextIsInserted() {
        val s = apply("foo(\${1:a}, \${2:b})")
        assertEquals("foo(a, b)", s.state.doc.toString())
        assertEquals("4-5", s.selString())
        assertEquals(listOf(listOf(4, 5), listOf(7, 8)), s.fields())
    }

    @Test
    fun numberedFieldsAreVisitedInNumberOrder() {
        val s = apply("f(\${2:second}, \${1:first})")
        assertEquals("f(second, first)", s.state.doc.toString())
        assertEquals("10-15", s.selString())
    }

    @Test
    fun newLinesTakeTheLineIndentPlusOneUnitPerTab() {
        val s = apply("if (\${}) {\n\t\${}\n}", "  x", 2, 3)
        assertEquals("  if () {\n    \n  }", s.state.doc.toString())
    }

    @Test
    fun escapedBracesAreLiteral() {
        val s = apply("a\\{b\\}\${x}")
        assertEquals("a{b}x", s.state.doc.toString())
    }

    @Test
    fun movingTheCursorOutOfTheFieldEndsTheSnippet() {
        val s = apply("f(\${a}, \${b})", "0123456789")
        assertNotNull(s.state.field(snippetState, require = false))
        s.dispatch(TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(0))))
        assertNull(s.state.field(snippetState, require = false))
    }

    @Test
    fun typingInsideTheFieldKeepsTheSnippet() {
        val s = apply("f(\${a}, \${b})")
        s.dispatch(s.state.replaceSelection("z").copy(userEvent = "input.type"))
        assertEquals("f(z, b)", s.state.doc.toString())
        assertNotNull(s.state.field(snippetState, require = false))
        nextSnippetField(s)
        assertEquals("5-6", s.selString())
    }

    @Test
    fun templateWithoutFieldsIsInsertedAsIs() {
        // Upstream sets no selection without fields, so the cursor is mapped and stays (#517).
        val s = apply("abc", "x", 1)
        assertEquals("xabc", s.state.doc.toString())
        assertEquals("1", s.selString())
    }

    // ── #517, against 6.20.1 (probe517.mjs in the PR) ──

    @Test
    fun withoutFieldsACursorAtAnEmptyRangeStaysBeforeTheText() {
        assertEquals("plain 0", apply("plain").let { "${it.state.doc} ${it.selString()}" })
        assertEquals(
            "012plain3456789 3",
            apply("plain", "0123456789", 3).let { "${it.state.doc} ${it.selString()}" }
        )
        assertEquals(
            "  abplain 4",
            apply("plain", "  ab", 4).let {
                "${it.state.doc} ${it.selString()}"
            }
        )
    }

    @Test
    fun withoutFieldsAReplacedRangeLeavesTheCursorAfterTheText() {
        assertEquals(
            "xplainz 6",
            apply("plain", "xyz", 1, 2).let {
                "${it.state.doc} ${it.selString()}"
            }
        )
    }

    @Test
    fun withoutFieldsEveryCursorIsMapped() {
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "ab cd".asDoc(),
                    selection = SelectionSpec.EditorSelectionSpec(
                        EditorSelection.create(
                            listOf(
                                EditorSelection.cursor(DocPos(2)),
                                EditorSelection.cursor(DocPos(5))
                            )
                        )
                    ),
                    extensions = ExtensionList(listOf(allowMultipleSelections.of(true), snippets()))
                )
            )
        )
        snippet("Z")(CompletionApplyContext(session, Completion("x"), DocPos(2), DocPos(2)))
        assertEquals("abZ cd 2,6", "${session.state.doc} ${session.selString()}")
    }

    // ── #395, against 6.20.1 (probe rows S1-S4 in the PR) ──

    private fun EditorSession.active() = state.field(snippetState, require = false)?.fieldIndex

    @Test
    fun tabbingOntoTheLastFieldEndsTheSnippet() {
        // S1: upstream ends the snippet as the last field is selected.
        val s = apply("a\${1:x} b\${2:y} c\${3:z}")
        assertEquals(0, s.active())
        assertEquals(true, nextSnippetField(s))
        assertEquals("4-5", s.selString())
        assertEquals(1, s.active())
        assertEquals(true, hasNextSnippetField(s.state))
        assertEquals(true, nextSnippetField(s))
        assertEquals("7-8", s.selString())
        assertNull(s.active())
        assertEquals(false, hasPrevSnippetField(s.state))
        assertEquals(false, nextSnippetField(s))
    }

    @Test
    fun shiftTabFromTheSecondFieldReturnsToTheFirst() {
        // S3
        val s = apply("a\${1:x} b\${2:y} c\${3:z}")
        nextSnippetField(s)
        assertEquals(true, prevSnippetField(s))
        assertEquals("1-2", s.selString())
        assertEquals(0, s.active())
        assertEquals(false, prevSnippetField(s))
    }

    @Test
    fun insertingAndMovingScrollIntoView() {
        // S1: the insertion and each move scroll the selection into view.
        val base = EditorSession(
            EditorState.create(EditorStateConfig(doc = "".asDoc(), extensions = snippets()))
        )
        val scrolls = mutableListOf<Boolean>()
        val s = object : EditorSession by base {
            override fun dispatch(vararg specs: TransactionSpec) {
                val tr = state.update(*specs)
                scrolls += tr.scrollIntoView
                base.dispatchTransaction(tr)
            }
        }
        snippet(
            "a\${1:x} b\${2:y} c\${3:z}"
        )(CompletionApplyContext(s, Completion("x"), DocPos(0), DocPos(0)))
        nextSnippetField(s)
        prevSnippetField(s)
        assertEquals(listOf(true, true, true), scrolls)
    }

    @Test
    fun aHugeFieldNumberIsAccepted() {
        // S4/S4b: upstream reads field numbers as JS numbers.
        var s = apply("x \${99999999999} y \${1:a}")
        assertEquals("x  y a", s.state.doc.toString())
        assertEquals("5-6", s.selString())
        s = apply("\${99999999999:b} \${99999999998:a}")
        assertEquals("b a", s.state.doc.toString())
        assertEquals("2-3", s.selString())
    }
}
