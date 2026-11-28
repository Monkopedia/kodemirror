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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Regression tests for the "consume only when handled" decision in
 * [handleRawKeyEvent]. On wasmJs the document-level keydown listener only
 * calls `preventDefault()` when this function returns true, so a key with no
 * editor binding must return false to fall through to the browser (#49).
 */
class RawKeyEventHandlingTest {

    private fun sessionWith(vararg bindings: KeyBinding): EditorSession {
        val state = EditorState.create(
            EditorStateConfig(
                doc = "hello".asDoc(),
                extensions = keymapOf(*bindings)
            )
        )
        return EditorSession(state)
    }

    @Test
    fun boundModifiedKeyIsConsumed() {
        var ran = false
        val session = sessionWith(
            KeyBinding(key = "Ctrl-s", run = {
                ran = true
                true
            })
        )
        val handled = handleRawKeyEvent(
            session,
            key = "s",
            ctrl = true,
            alt = false,
            meta = false,
            shift = false
        )
        assertTrue(handled, "Ctrl-s has a binding, so it must be consumed")
        assertTrue(ran, "the bound command should have executed")
    }

    @Test
    fun shiftedLetterReachesItsShiftBinding() {
        // Named as @codemirror/view 6.39.16 `runHandlers` names it: "A" first, then "Shift-A",
        // never "Shift-a" (#234). A browser reports e.key "A" for Shift+a, Playwright reports "a".
        for (key in listOf("A", "a")) {
            for (name in listOf("A", "Shift-A")) {
                var ran = false
                val session = sessionWith(
                    KeyBinding(key = name, run = {
                        ran = true
                        true
                    })
                )
                assertTrue(handleRawKeyEvent(session, key, false, false, false, shift = true))
                assertTrue(ran, "Shift+$key should run the $name binding")
                assertEquals("hello", session.state.doc.toString(), "and insert nothing")
            }
            var lowerRan = false
            val session = sessionWith(
                KeyBinding(key = "Shift-a", run = {
                    lowerRan = true
                    true
                })
            )
            assertTrue(handleRawKeyEvent(session, key, false, false, false, shift = true))
            assertFalse(lowerRan, "Shift+$key must not reach Shift-a, as upstream's never does")
            assertEquals("Ahello", session.state.doc.toString(), "an unbound Shift+$key types A")
        }
    }

    @Test
    fun shiftedLetterTriesItsUnshiftedNameFirst() {
        // Upstream tries "A" against the whole keymap before "Shift-A", whichever binding has
        // precedence; "Shift-A" here is the later, higher-precedence one.
        for (aResult in listOf(true, false)) {
            val ran = mutableListOf<String>()
            val session = sessionWith(
                KeyBinding(key = "A", run = {
                    ran += "A"
                    aResult
                }),
                KeyBinding(key = "Shift-A", run = {
                    ran += "Shift-A"
                    true
                })
            )
            handleRawKeyEvent(session, "A", false, false, false, shift = true)
            assertEquals(if (aResult) listOf("A") else listOf("A", "Shift-A"), ran)
        }
    }

    @Test
    fun shiftedLettersBindingAnyRunsOnTheSecondName() {
        // Upstream runs a binding's `any` for the press (probe: review-501/probe/anyprobe.mjs),
        // so a keyed Shift-A binding's catch-all fires on Shift+A, reached by the second name.
        var ran = false
        val session = sessionWith(
            KeyBinding(key = "Shift-A", anyRaw = { _, _, _, _, _, _ ->
                ran = true
                true
            })
        )
        assertTrue(handleRawKeyEvent(session, "A", false, false, false, shift = true))
        assertTrue(ran, "Shift+A should run the Shift-A binding's anyRaw")
        assertEquals("hello", session.state.doc.toString())
    }

    /** Whether [key] with the given modifiers runs a lone [binding] on [os]. */
    private fun modFires(
        os: String,
        binding: String,
        key: String,
        ctrl: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false
    ): Boolean = withOs(os) {
        var ran = false
        val session = sessionWith(
            KeyBinding(key = binding, run = {
                ran = true
                true
            })
        )
        handleRawKeyEvent(session, key, ctrl, alt, meta, shift = false)
        ran
    }

    @Test
    fun modResolvesToMetaOnMacAndCtrlElsewhere() {
        // Expected values from @codemirror/view 6.39.16 runScopeHandlers, Mac and Linux.
        assertTrue(modFires("Mac", "Mod-s", "s", meta = true), "Meta+s is Mod-s on Mac")
        assertFalse(modFires("Linux", "Mod-s", "s", meta = true), "Meta+s is not Mod-s on Linux")
        assertTrue(modFires("Linux", "Mod-s", "s", ctrl = true), "Ctrl+s is Mod-s on Linux")
        assertFalse(modFires("Mac", "Mod-s", "s", ctrl = true), "Ctrl+s is not Mod-s on Mac")
        assertTrue(modFires("Mac", "Mod-Alt-x", "x", alt = true, meta = true))
        assertFalse(modFires("Linux", "Mod-Alt-x", "x", alt = true, meta = true))
    }

    @Test
    fun unboundCtrlTabFallsThroughToBrowser() {
        // Ctrl+Tab is a browser-reserved shortcut with no editor binding.
        val session = sessionWith(
            KeyBinding(key = "Ctrl-s", run = { true })
        )
        val handled = handleRawKeyEvent(
            session,
            key = "Tab",
            ctrl = true,
            alt = false,
            meta = false,
            shift = false
        )
        assertFalse(handled, "Ctrl+Tab has no binding and must fall through to the browser")
    }

    @Test
    fun unboundCtrlWFallsThroughToBrowser() {
        val session = sessionWith(
            KeyBinding(key = "Ctrl-s", run = { true })
        )
        val handled = handleRawKeyEvent(
            session,
            key = "w",
            ctrl = true,
            alt = false,
            meta = false,
            shift = false
        )
        assertFalse(handled, "Ctrl+W (close tab) has no binding and must fall through")
    }

    @Test
    fun unboundCtrlDigitFallsThroughToBrowser() {
        val session = sessionWith(
            KeyBinding(key = "Ctrl-s", run = { true })
        )
        val handled = handleRawKeyEvent(
            session,
            key = "1",
            ctrl = true,
            alt = false,
            meta = false,
            shift = false
        )
        assertFalse(handled, "Ctrl+1 (switch tab) has no binding and must fall through")
    }

    @Test
    fun unboundSpecialKeyFallsThroughToBrowser() {
        // A special key (PageUp) with a modifier and no binding must not be consumed.
        val session = sessionWith(
            KeyBinding(key = "Ctrl-s", run = { true })
        )
        val handled = handleRawKeyEvent(
            session,
            key = "PageUp",
            ctrl = true,
            alt = false,
            meta = false,
            shift = false
        )
        assertFalse(handled, "Ctrl+PageUp has no binding and must fall through")
    }

    @Test
    fun modifierOnlyKeyIsNotConsumed() {
        val session = sessionWith()
        assertFalse(
            handleRawKeyEvent(
                session,
                key = "Control",
                ctrl = true,
                alt = false,
                meta = false,
                shift = false
            )
        )
    }
}
