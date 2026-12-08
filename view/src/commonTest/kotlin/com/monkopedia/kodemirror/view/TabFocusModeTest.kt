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

import com.monkopedia.kodemirror.commands.defaultKeymap
import com.monkopedia.kodemirror.commands.temporarilySetTabFocusMode
import com.monkopedia.kodemirror.commands.toggleTabFocusMode
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tab-focus mode as `@codemirror/view` 6.39.16 implements it (#620): `EditorView.setTabFocusMode`,
 * `InputState.keydown` (Tab skipped before any key binding while the mode is on, and a temporary
 * mode ended by any key but Escape and the modifiers), and the built-in keydown handler (an Escape
 * no binding took turns the mode on for two seconds). The commands are `@codemirror/commands`
 * 6.10.2's, bound to Ctrl-m (Shift-Alt-m on macOS) in `defaultKeymap`.
 */
class TabFocusModeTest {
    private var tabs = 0
    private var escapeHandled = false
    private var clock = 1000L

    private fun session(vararg extra: KeyBinding): EditorSessionImpl {
        val bindings = listOf(
            KeyBinding(key = "Tab", run = {
                tabs++
                true
            }),
            KeyBinding(key = "Escape", run = { escapeHandled })
        ) + extra
        val state = EditorState.create(
            EditorStateConfig(
                doc = "x".asDoc(),
                extensions = ExtensionList(listOf(keymapOf(bindings), keymapOf(defaultKeymap)))
            )
        )
        return (EditorSession(state) as EditorSessionImpl).also { it.now = { clock } }
    }

    private fun EditorSessionImpl.press(
        key: String,
        ctrl: Boolean = false,
        shift: Boolean = false
    ) = handleRawKeyEvent(this, key, ctrl = ctrl, alt = false, meta = false, shift = shift)

    @Test
    fun toggleAndBooleanForms() {
        val s = session()
        s.setTabFocusMode()
        assertEquals(0L, s.tabFocusMode)
        s.setTabFocusMode()
        assertEquals(-1L, s.tabFocusMode)
        s.setTabFocusMode(true)
        assertEquals(0L, s.tabFocusMode)
        // A duration does not shorten a mode that is on for good.
        s.setTabFocusMode(500L)
        assertEquals(0L, s.tabFocusMode)
        s.setTabFocusMode(false)
        assertEquals(-1L, s.tabFocusMode)
        s.setTabFocusMode(500L)
        assertEquals(1500L, s.tabFocusMode)
    }

    @Test
    fun tabBypassesKeyBindingsWhileOn() {
        val s = session()
        s.press("Tab")
        assertEquals(1, tabs)
        s.setTabFocusMode(true)
        assertEquals(false, s.press("Tab"))
        assertEquals(false, s.press("Tab", shift = true))
        assertEquals(1, tabs, "no Tab binding may run in tab-focus mode")
        // Other keys still reach the bindings and do not end a mode that is on for good.
        s.press("a")
        assertEquals(0L, s.tabFocusMode)
        s.setTabFocusMode(false)
        s.press("Tab")
        assertEquals(2, tabs)
    }

    @Test
    fun temporaryModeExpiresAndEndsOnOtherKeys() {
        val s = session()
        assertTrue(temporarilySetTabFocusMode(s))
        assertEquals(3000L, s.tabFocusMode)
        clock = 3000L
        s.press("Tab")
        assertEquals(0, tabs, "still within the two seconds")
        clock = 3001L
        s.press("Tab")
        assertEquals(1, tabs, "expired")

        clock = 1000L
        s.setTabFocusMode(2000L)
        // Each key is checked on its own: an unhandled Escape re-arms the mode, so pressing
        // Escape after the modifiers would hide a modifier that had ended it.
        s.press("Shift")
        assertTrue(s.tabFocusMode > 0, "Shift keeps a temporary mode")
        s.press("Control")
        assertTrue(s.tabFocusMode > 0, "Control keeps a temporary mode")
        // A handled Escape never reaches the built-in handler that re-arms the mode, so this
        // checks that Escape itself does not end it (upstream exempts keyCode 27).
        escapeHandled = true
        assertTrue(s.press("Escape"))
        assertTrue(s.tabFocusMode > 0, "a handled Escape keeps a temporary mode")
        escapeHandled = false
        s.press("a")
        assertEquals(-1L, s.tabFocusMode, "any other key ends it")
        s.press("Tab")
        assertEquals(2, tabs)
    }

    @Test
    fun unhandledEscapeTurnsTheModeOnForTwoSeconds() {
        val s = session()
        s.press("Escape")
        assertEquals(3000L, s.tabFocusMode)
        s.press("Tab")
        assertEquals(0, tabs)

        // An Escape a binding takes does not.
        val t = session()
        escapeHandled = true
        t.press("Escape")
        assertEquals(-1L, t.tabFocusMode)

        // Nor does it shorten a mode that is on for good.
        escapeHandled = false
        t.setTabFocusMode(true)
        t.press("Escape")
        assertEquals(0L, t.tabFocusMode)
    }

    @Test
    fun defaultKeymapBindsToggle() {
        val binding = defaultKeymap.single { it.run === toggleTabFocusMode }
        assertEquals("Ctrl-m", binding.key)
        assertEquals("Shift-Alt-m", binding.mac)
    }

    /**
     * Off the mac family the toggle is Ctrl-m. The chords go through [pressResolved], the
     * normalising keymap dispatch every Compose key event takes (and the only one Apple targets
     * use); see [shiftAltMTogglesOnMacFamily].
     */
    @Test
    fun ctrlMTogglesOffMacFamily() = withOs("Linux") {
        val s = session()
        s.pressResolved("Shift-Alt-m")
        assertEquals(-1L, s.tabFocusMode, "Shift-Alt-m is the mac chord only")
        s.pressResolved("Ctrl-m")
        assertEquals(0L, s.tabFocusMode)
        s.press("Tab")
        assertEquals(0, tabs)
        // The browser's raw keydown path binds Ctrl-m too.
        assertTrue(s.press("m", ctrl = true))
        assertEquals(-1L, s.tabFocusMode)
    }

    /**
     * On the mac family (macOS and iOS, as `platformOsName()` reports them) the binding resolves
     * to its `mac` key, as upstream's `keymap` does, so Shift-Alt-m toggles and Ctrl-m is unbound.
     */
    @Test
    fun shiftAltMTogglesOnMacFamily() = withOs("iOS") {
        val s = session()
        s.pressResolved("Ctrl-m")
        assertEquals(-1L, s.tabFocusMode, "Ctrl-m is unbound on the mac family")
        assertFalse(s.press("m", ctrl = true), "on the raw keydown path too")
        assertEquals(-1L, s.tabFocusMode)
        s.pressResolved("Shift-Alt-m")
        assertEquals(0L, s.tabFocusMode)
        s.press("Tab")
        assertEquals(0, tabs)
        s.pressResolved("Shift-Alt-m")
        assertEquals(-1L, s.tabFocusMode)
    }
}
