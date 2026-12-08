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
package com.monkopedia.kodemirror.view

import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The browser keydown path ([handleRawKeyEvent]) names a key the way the bindings do (#657).
 *
 * Each row is a binding as a default keymap spells it, and the keydown a browser sends for it:
 * the DOM `key` (Shift upper-cases a letter, the space bar is `" "`) and the modifiers. The
 * expected column is what `@codemirror/view` 6.39.16's `runScopeHandlers` does for the same
 * keydown on that platform, probed against the npm package.
 */
class RawKeyNameTest {

    private class Row(
        val binding: String,
        val key: String,
        val os: String = "Linux",
        val ctrl: Boolean = false,
        val alt: Boolean = false,
        val meta: Boolean = false,
        val shift: Boolean = false,
        val fires: Boolean = true,
        // The binding also has a `shift` handler; [ran] says which of the two ran.
        val withShiftHandler: Boolean = false,
        val ran: String = if (fires) "run" else "none"
    ) {
        override fun toString(): String {
            val mods = listOfNotNull(
                "ctrl".takeIf { ctrl },
                "alt".takeIf { alt },
                "meta".takeIf { meta },
                "shift".takeIf { shift }
            ).joinToString("+")
            return "$binding <- \"$key\" $mods on $os"
        }
    }

    private fun session(row: Row, ran: Array<String>): EditorSession = EditorSession(
        EditorState.create(
            EditorStateConfig(
                doc = "".asDoc(),
                extensions = keymapOf(
                    KeyBinding(
                        key = row.binding,
                        run = {
                            ran[0] = "run"
                            true
                        },
                        shift = if (row.withShiftHandler) {
                            {
                                ran[0] = "shift"
                                true
                            }
                        } else {
                            null
                        }
                    )
                )
            )
        )
    )

    private fun ran(row: Row): String = withOs(row.os) {
        val ran = arrayOf("none")
        handleRawKeyEvent(
            session(row, ran),
            row.key,
            row.ctrl,
            row.alt,
            row.meta,
            row.shift
        )
        ran[0]
    }

    private fun assertRows(rows: List<Row>) {
        val wrong = rows.mapNotNull { row -> ran(row).takeIf { it != row.ran }?.let { row to it } }
        assertTrue(
            wrong.isEmpty(),
            "the handler that ran differs from upstream for:\n" +
                wrong.joinToString("\n") { (row, got) ->
                    "  $row (expected ${row.ran}, got $got)"
                }
        )
    }

    @Test
    fun defaultBindingsWithShiftAndAModifierFire() = assertRows(
        listOf(
            // commands: deleteLine, redo, toggleBlockComment, toggleTabFocusMode (mac spelling)
            Row("Ctrl-Shift-k", "K", ctrl = true, shift = true),
            Row("Ctrl-Shift-z", "Z", ctrl = true, shift = true),
            Row("Alt-Shift-a", "A", alt = true, shift = true),
            Row("Shift-Alt-m", "M", alt = true, shift = true),
            Row("Alt-Shift-m", "M", alt = true, shift = true),
            Row("Shift-Mod-k", "K", ctrl = true, shift = true),
            // search: findPrevious, selectMatches
            Row("Mod-Shift-g", "G", ctrl = true, shift = true),
            Row("Mod-Shift-l", "L", ctrl = true, shift = true),
            // lint: panel toggle; lsp-client: formatDocument
            Row("Ctrl-Shift-m", "M", ctrl = true, shift = true),
            Row("Shift-Alt-f", "F", alt = true, shift = true),
            // On a mac, Cmd+Shift is reported either way; Ctrl+Shift too.
            Row("Meta-Shift-z", "Z", os = "Mac", meta = true, shift = true),
            Row("Meta-Shift-z", "z", os = "Mac", meta = true, shift = true),
            Row("Mod-Shift-g", "G", os = "Mac", meta = true, shift = true),
            Row("Ctrl-Shift-m", "M", os = "Mac", ctrl = true, shift = true),
            Row("Ctrl-Shift-z", "Z", os = "Windows", ctrl = true, shift = true),
            Row("Alt-Shift-a", "A", os = "Windows", alt = true, shift = true)
        )
    )

    @Test
    fun spaceBindingsFire() = assertRows(
        listOf(
            // autocomplete: startCompletion; lsp-client: showSignatureHelp
            Row("Ctrl-Space", " ", ctrl = true),
            Row("Mod-Shift-Space", " ", ctrl = true, shift = true),
            Row("Mod-Shift-Space", " ", os = "Mac", meta = true, shift = true),
            Row("Ctrl-Space", " ", os = "Mac", ctrl = true)
        )
    )

    @Test
    fun upstreamSkipsTheBaseNameForMacAltAndWindowsAltGr() = assertRows(
        listOf(
            // Alt alone on a mac types characters; Ctrl+Alt on Windows is AltGr.
            Row("Alt-Shift-a", "A", os = "Mac", alt = true, shift = true, fires = false),
            Row("Shift-Alt-m", "M", os = "Mac", alt = true, shift = true, fires = false),
            Row(
                "Ctrl-Alt-Shift-k",
                "K",
                os = "Windows",
                ctrl = true,
                alt = true,
                shift = true,
                fires = false
            ),
            // ... but Ctrl+Alt is not AltGr elsewhere.
            Row("Ctrl-Alt-Shift-k", "K", ctrl = true, alt = true, shift = true),
            Row("Ctrl-Alt-Shift-k", "K", os = "Mac", ctrl = true, alt = true, shift = true),
            // "Darwin" is a mac, not Windows, even though it contains "win".
            Row("Ctrl-Alt-Shift-k", "K", os = "Darwin", ctrl = true, alt = true, shift = true),
            // Alt with Meta on a mac is not the typing-Alt case.
            Row("Alt-Meta-Shift-k", "K", os = "Mac", alt = true, meta = true, shift = true)
        )
    )

    @Test
    fun shiftHandlerRunsForModifierShiftLetter() = assertRows(
        listOf(
            // emacsStyleKeymap: {key: "Ctrl-b", shift: selectCharLeft}, and the like.
            Row("Ctrl-b", "B", ctrl = true, shift = true, withShiftHandler = true, ran = "shift"),
            Row(
                "Ctrl-b",
                "B",
                os = "Mac",
                ctrl = true,
                shift = true,
                withShiftHandler = true,
                ran = "shift"
            ),
            Row(
                "Ctrl-b",
                "B",
                os = "Windows",
                ctrl = true,
                shift = true,
                withShiftHandler = true,
                ran = "shift"
            ),
            Row("Mod-g", "G", ctrl = true, shift = true, withShiftHandler = true, ran = "shift"),
            Row(
                "Mod-g",
                "G",
                os = "Mac",
                meta = true,
                shift = true,
                withShiftHandler = true,
                ran = "shift"
            ),
            // Space keeps its binding name in the shift variant.
            Row(
                "Ctrl-Space",
                " ",
                ctrl = true,
                shift = true,
                withShiftHandler = true,
                ran = "shift"
            ),
            // Without Shift the same keydown still runs `run`.
            Row("Ctrl-b", "b", ctrl = true, withShiftHandler = true, ran = "run")
        )
    )

    @Test
    fun namedKeysAndSymbolsStillFire() = assertRows(
        listOf(
            Row("Shift-Alt-ArrowUp", "ArrowUp", alt = true, shift = true),
            Row("Mod-Shift-\\", "|", ctrl = true, shift = true),
            Row("Mod-[", "[", ctrl = true),
            Row("Mod-]", "]", ctrl = true),
            Row("Ctrl-m", "m", ctrl = true),
            // Shift alone has no base-name fallback, upstream included.
            Row("Shift-a", "A", shift = true, fires = false)
        )
    )

    @Test
    fun plainLettersAndSpaceTypeTextInsteadOfRunningABinding() {
        val ran = booleanArrayOf(false)
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "".asDoc(),
                    extensions = keymapOf(
                        *listOf("Ctrl-Shift-k", "Alt-Shift-a", "Ctrl-Space", "Shift-a").map {
                            KeyBinding(key = it, run = {
                                ran[0] = true
                                true
                            })
                        }.toTypedArray()
                    )
                )
            )
        )
        withOs("Linux") {
            for ((key, shift) in listOf("k" to false, "K" to true, "A" to true, " " to false)) {
                assertTrue(
                    handleRawKeyEvent(session, key, false, false, false, shift),
                    "\"$key\" is typed"
                )
            }
        }
        assertEquals("kKA ", session.state.doc.toString())
        assertTrue(!ran[0], "no binding ran for a plain key")
    }
}
