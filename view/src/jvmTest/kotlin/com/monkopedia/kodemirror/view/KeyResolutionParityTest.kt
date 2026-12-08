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

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Both key entry points resolve a press to the bindings `@codemirror/view` resolves it to (#234):
 * [handleKeyEvent], for Compose key events, and [handleRawKeyEvent], for the raw keys wasmJs's
 * document-level listener sees.
 *
 * Every expected set below is the real `@codemirror/view` 6.39.16 `runScopeHandlers`, run in
 * jsdom with a Linux and a Mac user agent: each name in [names] was bound alone on its own view,
 * and a row lists the names that fired for that press. The probe is
 * `/home/jmonk/km-health-20261015-npm/review-501/probe/probe.mjs`.
 *
 * Two upstream matches are known to be missing on both paths and are filed as #514: `Ctrl-|`
 * for Ctrl+Shift+| and `Ctrl-K` for Ctrl+Shift+K. Those cells are left out, not asserted
 * either way, so this test neither pins the gap nor fails on it.
 *
 * In `jvmTest` because it builds Compose key events directly, which only the desktop API allows.
 */
@OptIn(InternalComposeUiApi::class)
class KeyResolutionParityTest {

    private class Press(
        val description: String,
        val key: Key,
        val codePoint: Int,
        val raw: String,
        val ctrl: Boolean = false,
        val alt: Boolean = false,
        val meta: Boolean = false,
        val shift: Boolean = false,
        val linux: Set<String>,
        val mac: Set<String>
    )

    private val names = listOf(
        "Shift-a", "Shift-A", "A", "a", "Mod-s", "Ctrl-s", "Meta-s", "Shift-Tab", "Tab",
        "Alt-ArrowLeft", "Ctrl-Shift-\\", "Ctrl-|", "Ctrl-/", "Escape", "Ctrl-Enter",
        "Ctrl-Shift-k", "Mod-Shift-k", "Ctrl-K", "Mod-Alt-x", "Alt-x"
    )

    /** Upstream matches the port does not make yet (#514); not asserted either way. */
    private val knownGaps = setOf("Ctrl-|", "Ctrl-K")

    private val presses = listOf(
        // A browser reports e.key "A" for Shift+a.
        Press(
            "Shift+A",
            Key.A,
            'A'.code,
            "A",
            shift = true,
            linux = setOf("Shift-A", "A"),
            mac = setOf("Shift-A", "A")
        ),
        Press("a", Key.A, 'a'.code, "a", linux = setOf("a"), mac = setOf("a")),
        Press(
            "Ctrl+s",
            Key.S,
            's'.code,
            "s",
            ctrl = true,
            linux = setOf("Mod-s", "Ctrl-s"),
            mac = setOf("Ctrl-s")
        ),
        Press(
            "Meta+s",
            Key.S,
            's'.code,
            "s",
            meta = true,
            linux = setOf("Meta-s"),
            mac = setOf("Mod-s", "Meta-s")
        ),
        Press(
            "Shift+Tab",
            Key.Tab,
            '\t'.code,
            "Tab",
            shift = true,
            linux = setOf("Shift-Tab"),
            mac = setOf("Shift-Tab")
        ),
        Press(
            "Alt+ArrowLeft",
            Key.DirectionLeft,
            0,
            "ArrowLeft",
            alt = true,
            linux = setOf("Alt-ArrowLeft"),
            mac = setOf("Alt-ArrowLeft")
        ),
        Press(
            "Ctrl+Shift+| (the \\ key)",
            Key.Backslash,
            '|'.code,
            "|",
            ctrl = true,
            shift = true,
            linux = setOf("Ctrl-Shift-\\", "Ctrl-|"),
            mac = setOf("Ctrl-Shift-\\", "Ctrl-|")
        ),
        Press(
            "Ctrl+/",
            Key.Slash,
            '/'.code,
            "/",
            ctrl = true,
            linux = setOf("Ctrl-/"),
            mac = setOf("Ctrl-/")
        ),
        Press("Escape", Key.Escape, 27, "Escape", linux = setOf("Escape"), mac = setOf("Escape")),
        Press(
            "Ctrl+Enter",
            Key.Enter,
            '\n'.code,
            "Enter",
            ctrl = true,
            linux = setOf("Ctrl-Enter"),
            mac = setOf("Ctrl-Enter")
        ),
        Press(
            "Ctrl+Shift+K",
            Key.K,
            'K'.code,
            "K",
            ctrl = true,
            shift = true,
            linux = setOf("Ctrl-Shift-k", "Mod-Shift-k", "Ctrl-K"),
            mac = setOf("Ctrl-Shift-k", "Ctrl-K")
        ),
        Press(
            "Ctrl+Alt+x",
            Key.X,
            'x'.code,
            "x",
            ctrl = true,
            alt = true,
            linux = setOf("Mod-Alt-x"),
            mac = emptySet()
        ),
        Press(
            "Meta+Alt+x",
            Key.X,
            'x'.code,
            "x",
            alt = true,
            meta = true,
            linux = emptySet(),
            mac = setOf("Mod-Alt-x")
        )
    )

    /** Whether a press runs a keymap holding only a binding for [name]. */
    private fun fires(name: String, press: (EditorSession) -> Unit): Boolean {
        var ran = false
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "hello".asDoc(),
                    extensions = keymapOf(
                        KeyBinding(key = name, run = {
                            ran = true
                            true
                        })
                    )
                )
            )
        )
        press(session)
        return ran
    }

    private fun viaEvent(p: Press): (EditorSession) -> Unit = { session ->
        handleKeyEvent(
            session,
            KeyEvent(
                key = p.key,
                type = KeyEventType.KeyDown,
                codePoint = p.codePoint,
                isCtrlPressed = p.ctrl,
                isAltPressed = p.alt,
                isMetaPressed = p.meta,
                isShiftPressed = p.shift
            )
        )
    }

    private fun viaRaw(p: Press): (EditorSession) -> Unit = { session ->
        handleRawKeyEvent(session, p.raw, p.ctrl, p.alt, p.meta, p.shift)
    }

    private fun checkOs(os: String, expected: (Press) -> Set<String>) = withOs(os) {
        for (p in presses) {
            val want = expected(p) - knownGaps
            for ((path, press) in listOf("event" to viaEvent(p), "raw" to viaRaw(p))) {
                val got = names.filter { it !in knownGaps && fires(it, press) }.toSet()
                assertEquals(want, got, "$os, ${p.description}, $path path")
            }
        }
    }

    @Test
    fun linuxMatchesUpstream() = checkOs("Linux") { it.linux }

    @Test
    fun macMatchesUpstream() = checkOs("Mac") { it.mac }

    /**
     * With both bound, Shift+A runs `A`, not `Shift-A`, whichever has precedence: upstream tries
     * each name against the whole keymap in turn. `A` returning false falls through to `Shift-A`.
     */
    @Test
    fun shiftedLetterTriesItsUnshiftedNameFirst() {
        val shiftA = presses.first { it.description == "Shift+A" }
        for ((path, press) in listOf("event" to viaEvent(shiftA), "raw" to viaRaw(shiftA))) {
            for (aResult in listOf(true, false)) {
                val ran = mutableListOf<String>()
                val session = EditorSession(
                    EditorState.create(
                        EditorStateConfig(
                            doc = "hello".asDoc(),
                            extensions = keymapOf(
                                KeyBinding(key = "A", run = {
                                    ran += "A"
                                    aResult
                                }),
                                KeyBinding(key = "Shift-A", run = {
                                    ran += "Shift-A"
                                    true
                                })
                            )
                        )
                    )
                )
                press(session)
                val want = if (aResult) listOf("A") else listOf("A", "Shift-A")
                assertEquals(want, ran, "$path path, A returns $aResult")
            }
        }
    }

    /** A keyed `Shift-A` binding's catch-all runs on Shift+A through both entry points. */
    @Test
    fun shiftedLettersBindingAnyRunsOnBothPaths() {
        val shiftA = presses.first { it.description == "Shift+A" }
        for ((path, press) in listOf("event" to viaEvent(shiftA), "raw" to viaRaw(shiftA))) {
            val ran = mutableListOf<String>()
            val session = EditorSession(
                EditorState.create(
                    EditorStateConfig(
                        doc = "hello".asDoc(),
                        extensions = keymapOf(
                            KeyBinding(
                                key = "Shift-A",
                                any = { _, _ ->
                                    ran += "any"
                                    true
                                },
                                anyRaw = { _, _, _, _, _, _ ->
                                    ran += "anyRaw"
                                    true
                                }
                            )
                        )
                    )
                )
            )
            press(session)
            val want = if (path == "event") listOf("any") else listOf("anyRaw")
            assertEquals(want, ran, "$path path")
        }
    }
}
