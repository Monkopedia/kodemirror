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
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import com.monkopedia.kodemirror.view.input.assertDoc
import com.monkopedia.kodemirror.view.input.runEditorTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@JsFun(
    """(key, shift, ctrl) => {
    document.dispatchEvent(new KeyboardEvent('keydown', {
        key: key, shiftKey: shift, ctrlKey: ctrl, bubbles: true, cancelable: true
    }));
}"""
)
private external fun dispatchKeyDown(key: String, shift: Boolean, ctrl: Boolean)

/** A browser keydown, which the editor's document-level handler sees as it happens. */
private fun browserKeyDown(key: String, shift: Boolean = false, ctrl: Boolean = false) =
    dispatchKeyDown(key, shift, ctrl)

/**
 * Compose's late delivery of the browser keydown [domKey], built as Compose for Web builds it
 * from the browser event: a one-character key carries that character as its code point, any
 * other key its key code. Returns whether the editor consumed it.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
private fun ComposeUiTest.composeKeyDown(
    key: Key,
    domKey: String,
    shift: Boolean = false,
    ctrl: Boolean = false
): Boolean {
    val codePoint = if (domKey.length == 1) domKey[0].code else key.keyCode.toInt()
    val consumed = onNodeWithTag("KodeMirror_input").performKeyPress(
        KeyEvent(key, KeyEventType.KeyDown, codePoint, isCtrlPressed = ctrl, isShiftPressed = shift)
    )
    waitForIdle()
    return consumed
}

/**
 * In a browser, every keydown reaches the editor's document-level handler as it happens, but
 * Compose delivers the keys aimed at its hidden `<textarea>` a frame later, and never delivers a
 * typed character as a key event at all. These tests replay that order: the browser keydowns
 * first, then Compose's late key events (#515).
 */
@OptIn(ExperimentalTestApi::class)
class LateKeyDeliveryTest {

    @Test
    fun lateShiftsAreNotEnteredAsTheCharacterTypedAfterThem() = runEditorTest { holder ->
        // Shift+/ then Shift+C: the document handler enters "?" and "C".
        browserKeyDown("Shift", shift = true)
        browserKeyDown("?", shift = true)
        browserKeyDown("Shift", shift = true)
        browserKeyDown("C", shift = true)
        holder.assertDoc("?C")
        // Compose then delivers both Shifts, after the "C".
        composeKeyDown(Key.ShiftLeft, "Shift", shift = true)
        composeKeyDown(Key.ShiftLeft, "Shift", shift = true)
        holder.assertDoc("?C")
    }

    @Test
    fun lateShiftAfterANamedKeyIsNotEntered() = runEditorTest(extensions = enterInserts) { holder ->
        // Enter, then Shift+A: the document handler runs Enter and enters "A".
        browserKeyDown("Enter")
        browserKeyDown("Shift", shift = true)
        browserKeyDown("A", shift = true)
        holder.assertDoc("\nA")
        // Compose then delivers Enter and Shift, both late.
        assertTrue(composeKeyDown(Key.Enter, "Enter"), "Enter was handled")
        composeKeyDown(Key.ShiftLeft, "Shift", shift = true)
        holder.assertDoc("\nA")
    }

    @Test
    fun lateNamedKeyRunsOnce() = runEditorTest(extensions = enterInserts) { holder ->
        // Enter and a Shift reach the document handler, which runs Enter.
        browserKeyDown("Enter")
        browserKeyDown("Shift", shift = true)
        holder.assertDoc("\n")
        // Compose delivers them a frame later, before the A typed with that Shift.
        composeKeyDown(Key.Enter, "Enter")
        composeKeyDown(Key.ShiftLeft, "Shift", shift = true)
        browserKeyDown("A", shift = true)
        holder.assertDoc("\nA")
    }

    @Test
    fun keyTheDocumentHandlerDidNotSeeDoesNotReadTheLastCharacter() = runEditorTest { holder ->
        browserKeyDown("C", shift = true)
        // A key event with no browser keydown of its own: the last key the document handler
        // saw is "C", which is not this event's.
        composeKeyDown(Key.ShiftLeft, "Shift", shift = true)
        holder.assertDoc("C")
    }

    @Test
    fun spaceDeliveredByBothPathsIsEnteredOnce() = runEditorTest { holder ->
        browserKeyDown(" ")
        assertTrue(composeKeyDown(Key.Spacebar, " "), "the space was entered")
        holder.assertDoc(" ")
    }

    @Test
    fun shortcutTheEditorLeavesAloneStillReachesTheApp() = runEditorTest { holder ->
        // "s" is typed, then Ctrl+S, which the editor has no binding for.
        browserKeyDown("s")
        browserKeyDown("s", ctrl = true)
        holder.assertDoc("s")
        // Compose delivers only Ctrl+S, the typed "s" being no key event for it.
        assertFalse(composeKeyDown(Key.S, "s", ctrl = true), "Ctrl+S is the app's to handle")
        holder.assertDoc("s")
    }

    /**
     * Keystrokes Compose skipped are dropped when a later one is claimed, so a stale entry can
     * never answer for a later press of the same key: here the first F2's entry must be gone
     * once Escape, pressed after it, is claimed.
     */
    @Test
    fun claimingAKeyDropsTheEntriesBeforeIt() = runEditorTest(extensions = f2OnceAndEscape) {
        browserKeyDown("F2")
        assertEquals(1, f2Runs, "the document handler ran the first F2")
        browserKeyDown("Escape")
        assertTrue(composeKeyDown(Key.Escape, "Escape"), "Escape was handled")
        // The second F2 is not handled, so its late Compose event is not consumed.
        browserKeyDown("F2")
        assertFalse(composeKeyDown(Key.F2, "F2"), "answered by the second F2's own run")
        assertEquals(2, f2Runs, "F2 ran once per press")
    }

    private var f2Runs = 0

    /** F2 is handled the first time only; Escape always. */
    private val f2OnceAndEscape = keymapOf(
        KeyBinding(key = "F2", run = {
            f2Runs++
            f2Runs == 1
        }),
        KeyBinding(key = "Escape", run = { true })
    )

    private val enterInserts = keymapOf(
        KeyBinding(key = "Enter", run = { session ->
            session.dispatch(session.state.replaceSelection("\n"))
            true
        })
    )
}
