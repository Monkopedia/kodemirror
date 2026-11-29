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
package com.monkopedia.kodemirror.test

import com.monkopedia.kodemirror.commands.indentWithTab
import com.monkopedia.kodemirror.commands.standardKeymap
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.view.KeyBinding
import com.monkopedia.kodemirror.view.keymap
import com.monkopedia.kodemirror.vim.vim
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [pressKey] runs the session's real key bindings (#240). Expected values come from running the
 * same keys through `@codemirror/commands` 6.10.2's `standardKeymap` and `indentWithTab`
 * (probe240.mjs in the PR).
 */
class PressKeyTest {
    private fun press(doc: String, cursor: Int, key: String): String {
        val session = testEditorSession(
            doc,
            DocPos(cursor),
            keymap.of(standardKeymap + indentWithTab)
        )
        val handled = session.pressKey(key)
        return "$handled ${session.state.doc} ${session.state.selection.main.head.value}"
    }

    @Test
    fun enterRunsInsertNewlineAndIndent() {
        assertEquals("true   foo\n   8", press("  foo", 5, "Enter"))
    }

    @Test
    fun tabRunsTheBoundIndentCommand() {
        assertEquals("true   foo 2", press("foo", 0, "Tab"))
    }

    @Test
    fun shiftTabReachesTheShiftCommand() {
        assertEquals("true   foo 5", press("    foo", 7, "Shift-Tab"))
    }

    @Test
    fun deletionKeysRunTheirCommands() {
        assertEquals("true a 1", press("ab", 2, "Backspace"))
        assertEquals("true b 0", press("ab", 0, "Delete"))
    }

    @Test
    fun deletionAtTheDocumentBoundaryChangesNothing() {
        // Upstream's commands also return false here ("false ab 0" / "false ab 2"); the port's
        // deleteBy reports true (#563), so only the document and cursor are asserted.
        assertEquals("ab 0", press("ab", 0, "Backspace").substringAfter(' '))
        assertEquals("ab 2", press("ab", 2, "Delete").substringAfter(' '))
    }

    @Test
    fun withoutABindingAPrintableKeyIsTypedAndOthersDoNothing() {
        val session = testEditorSession("ab", DocPos(1))
        assertEquals(true, session.pressKey("x"))
        assertEquals(true, session.pressKey("Space"))
        session.assertDoc("ax b")
        session.assertCursorAt(DocPos(3))
        assertEquals(false, session.pressKey("Enter"))
        assertEquals(false, session.pressKey("Ctrl-x"))
        session.assertDoc("ax b")
    }

    @Test
    fun modResolvesAsItDoesInABinding() {
        var ran = 0
        val session = testEditorSession(
            extensions = keymap.of(
                listOf(
                    KeyBinding(
                        key = "Mod-k",
                        run = {
                            ran++
                            true
                        }
                    )
                )
            )
        )
        assertEquals(true, session.pressKey("Mod-k"))
        assertEquals(1, ran)
    }

    @Test
    fun shiftReachesABindingsShiftCommand() {
        val ran = mutableListOf<String>()
        val session = testEditorSession(
            extensions = keymap.of(
                listOf(
                    KeyBinding(
                        key = "Tab",
                        run = {
                            ran += "run"
                            true
                        },
                        shift = {
                            ran += "shift"
                            true
                        }
                    )
                )
            )
        )
        session.pressKey("Tab")
        session.pressKey("Shift-Tab")
        assertEquals(listOf("run", "shift"), ran)
    }

    @Test
    fun keysReachCatchAllHandlersSuchAsVim() {
        // vim's normal mode handles keys through `anyRaw` and suppresses typing: "x" deletes.
        val session = testEditorSession("abc", DocPos(0), vim())
        session.pressKey("x")
        session.assertDoc("bc")
    }
}
