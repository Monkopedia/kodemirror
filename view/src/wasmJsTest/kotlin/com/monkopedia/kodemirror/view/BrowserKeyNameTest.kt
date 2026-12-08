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

import androidx.compose.ui.test.ExperimentalTestApi
import com.monkopedia.kodemirror.view.input.runEditorTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dispatch a browser keydown on `document`; returns whether it was `preventDefault`ed. */
@JsFun(
    """(key, ctrl, alt, meta, shift) => {
    var e = new KeyboardEvent('keydown', {
        key: key, ctrlKey: ctrl, altKey: alt, metaKey: meta, shiftKey: shift,
        bubbles: true, cancelable: true
    });
    document.dispatchEvent(e);
    return e.defaultPrevented;
}"""
)
private external fun documentKeyDown(
    key: String,
    ctrl: Boolean,
    alt: Boolean,
    meta: Boolean,
    shift: Boolean
): Boolean

/**
 * Real browser keydowns reach the default bindings that hold Shift with another modifier, or
 * name the space bar (#657). The browser upper-cases a shifted letter and reports the space bar
 * as `" "`; the bindings say `Ctrl-Shift-k` and `Ctrl-Space`.
 */
@OptIn(ExperimentalTestApi::class)
class BrowserKeyNameTest {

    @Test
    fun shiftedLetterAndSpaceKeydownsRunTheirBindings() = run {
        // Expression-bodied: on wasmJs the test result is a promise the runner must receive.
        val ran = mutableListOf<String>()
        val bindings = listOf(
            "Ctrl-Shift-k",
            "Mod-Shift-z",
            "Alt-Shift-a",
            "Shift-Alt-m",
            "Ctrl-Shift-m",
            "Ctrl-Space",
            "Mod-Shift-Space",
            "Shift-Alt-ArrowUp",
            "Mod-Shift-\\"
        ).map { name ->
            KeyBinding(key = name, run = {
                ran += name
                true
            })
        }
        runEditorTest(extensions = keymapOf(*bindings.toTypedArray())) { holder ->
            assertTrue((holder.session as EditorSessionImpl).hasFocus, "the editor had focus")
            withOs("Linux") {
                assertTrue(
                    documentKeyDown("K", ctrl = true, alt = false, meta = false, shift = true)
                )
                assertTrue(
                    documentKeyDown("Z", ctrl = true, alt = false, meta = false, shift = true)
                )
                assertTrue(
                    documentKeyDown("A", ctrl = false, alt = true, meta = false, shift = true)
                )
                assertTrue(
                    documentKeyDown("M", ctrl = false, alt = true, meta = false, shift = true)
                )
                assertTrue(
                    documentKeyDown("M", ctrl = true, alt = false, meta = false, shift = true)
                )
                assertTrue(
                    documentKeyDown(" ", ctrl = true, alt = false, meta = false, shift = false)
                )
                assertTrue(
                    documentKeyDown(" ", ctrl = true, alt = false, meta = false, shift = true)
                )
                assertTrue(
                    documentKeyDown("ArrowUp", ctrl = false, alt = true, meta = false, shift = true)
                )
                assertTrue(
                    documentKeyDown("|", ctrl = true, alt = false, meta = false, shift = true)
                )
            }
            waitForIdle()
            assertEquals(
                listOf(
                    "Ctrl-Shift-k",
                    "Mod-Shift-z",
                    "Alt-Shift-a",
                    "Shift-Alt-m",
                    "Ctrl-Shift-m",
                    "Ctrl-Space",
                    "Mod-Shift-Space",
                    "Shift-Alt-ArrowUp",
                    "Mod-Shift-\\"
                ),
                ran
            )
            assertEquals("", holder.session.state.doc.toString(), "no key was typed")
        }
    }

    @Test
    fun shiftedLetterWithoutAModifierIsTyped() = runEditorTest(
        extensions = keymapOf(KeyBinding(key = "Ctrl-Shift-k", run = { true }))
    ) { holder ->
        withOs("Linux") {
            assertTrue(documentKeyDown("K", ctrl = false, alt = false, meta = false, shift = true))
            assertTrue(documentKeyDown(" ", ctrl = false, alt = false, meta = false, shift = false))
        }
        waitForIdle()
        assertEquals("K ", holder.session.state.doc.toString())
    }
}
