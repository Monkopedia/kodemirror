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
package com.monkopedia.kodemirror.view.input

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.monkopedia.kodemirror.commands.defaultKeymap
import com.monkopedia.kodemirror.commands.indentWithTab
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.EditorSessionImpl
import com.monkopedia.kodemirror.view.GutterConfig
import com.monkopedia.kodemirror.view.GutterType
import com.monkopedia.kodemirror.view.KodeMirror
import com.monkopedia.kodemirror.view.gutter
import com.monkopedia.kodemirror.view.keymapOf
import com.monkopedia.kodemirror.view.withOs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * In tab-focus mode Tab moves focus out of the editor, where upstream leaves it to the browser's
 * default action (#620). With the mode off, the editor's Tab binding takes it.
 */
@OptIn(ExperimentalTestApi::class)
class TabFocusModeUiTest {
    /** Off the mac family the toggle is Ctrl-m. */
    @Test
    fun tabMovesFocusOnlyInTabFocusMode_offMacFamily() =
        assertTabMovesFocusAfterToggle(os = "Linux", listOf(Key.CtrlLeft))

    /** On the mac family (macOS, iOS) the toggle resolves to its `mac` key, Shift-Alt-m. */
    @Test
    fun tabMovesFocusOnlyInTabFocusMode_onMacFamily() =
        assertTabMovesFocusAfterToggle(os = "iOS", listOf(Key.ShiftLeft, Key.AltLeft))

    private fun assertTabMovesFocusAfterToggle(os: String, toggleModifiers: List<Key>) =
        runComposeUiTest {
            withOs(os) { tabMovesFocusAfterToggle(toggleModifiers) }
        }

    private fun ComposeUiTest.tabMovesFocusAfterToggle(toggleModifiers: List<Key>) {
        var session: EditorSession? = null
        var nextFocused = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Column(Modifier.requiredSize(400.dp, 300.dp)) {
                    Box(Modifier.requiredSize(400.dp, 200.dp)) {
                        val state = remember {
                            EditorState.create(
                                EditorStateConfig(
                                    doc = "a".asDoc(),
                                    extensions = ExtensionList(
                                        listOf(keymapOf(indentWithTab), keymapOf(defaultKeymap))
                                    )
                                )
                            )
                        }
                        val s = remember(state) { EditorSession(state) }
                        session = s
                        KodeMirror(session = s)
                    }
                    Box(
                        Modifier.testTag("next").requiredSize(10.dp, 10.dp)
                            .onFocusChanged { nextFocused = it.isFocused }.focusable()
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithTag("KodeMirror").performMouseInput { click(Offset(5f, 5f)) }
        waitForIdle()
        val impl = session as EditorSessionImpl
        assertTrue(impl.hasFocus)

        onNodeWithTag("KodeMirror_input").performKeyInput {
            keyDown(Key.Tab)
            keyUp(Key.Tab)
        }
        waitForIdle()
        assertEquals("  a", impl.state.doc.toString(), "with the mode off Tab indents")
        assertTrue(impl.hasFocus)

        onNodeWithTag("KodeMirror_input").performKeyInput {
            toggleModifiers.forEach { keyDown(it) }
            keyDown(Key.M)
            keyUp(Key.M)
            toggleModifiers.reversed().forEach { keyUp(it) }
        }
        waitForIdle()
        onNodeWithTag("KodeMirror_input").performKeyInput {
            keyDown(Key.Tab)
            keyUp(Key.Tab)
        }
        waitForIdle()
        assertEquals("  a", impl.state.doc.toString(), "in tab-focus mode Tab does not indent")
        assertFalse(impl.hasFocus, "focus left the editor")
        assertTrue(nextFocused, "and moved to the next focusable")
    }

    @Test
    fun tabSkipsClickableGutterCells() = runComposeUiTest {
        // A gutter with a click handler, as foldGutter() has: its cells must not be focus stops,
        // or tab-focus mode moves focus onto an invisible cell inside the editor.
        val clickableGutter = gutter(
            GutterConfig(
                type = GutterType.Custom("clickable"),
                lineMarker = { _, _ -> null },
                lineMarkerClick = { _, _ -> true }
            )
        )
        val state = EditorState.create(
            EditorStateConfig(
                doc = "a".asDoc(),
                extensions = ExtensionList(listOf(clickableGutter, keymapOf(indentWithTab)))
            )
        )
        val impl = EditorSession(state) as EditorSessionImpl
        var nextFocused = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Column(Modifier.requiredSize(400.dp, 300.dp)) {
                    Box(Modifier.requiredSize(400.dp, 200.dp)) { KodeMirror(session = impl) }
                    Box(
                        Modifier.requiredSize(10.dp, 10.dp)
                            .onFocusChanged { nextFocused = it.isFocused }.focusable()
                    )
                }
            }
        }
        waitForIdle()
        onNodeWithTag("KodeMirror").performMouseInput { click(Offset(200f, 5f)) }
        waitForIdle()
        assertTrue(impl.hasFocus)
        impl.setTabFocusMode(true)

        onNodeWithTag("KodeMirror_input").performKeyInput {
            keyDown(Key.Tab)
            keyUp(Key.Tab)
        }
        waitForIdle()
        assertEquals("a", impl.state.doc.toString())
        assertFalse(impl.hasFocus, "focus left the editor")
        assertTrue(nextFocused, "and moved to the next focusable, not a gutter cell")
    }
}
