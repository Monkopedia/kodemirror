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

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.monkopedia.kodemirror.commands.indentWithTab
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Dispatch a Tab keydown at `document.body`, as a browser keydown passes through the document
 * on its way to its target. Returns 1 if it was `preventDefault`ed, plus 2 if it got past the
 * document to the body, where Compose would see it.
 */
@JsFun(
    """() => {
    var reached = false;
    var mark = function() { reached = true; };
    document.body.addEventListener('keydown', mark, true);
    var e = new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true });
    document.body.dispatchEvent(e);
    document.body.removeEventListener('keydown', mark, true);
    return (e.defaultPrevented ? 1 : 0) + (reached ? 2 : 0);
}"""
)
private external fun bodyTabKeyDown(): Int

/**
 * A browser Tab in tab-focus mode is taken by the document-level key handler before Compose sees
 * it, so that, as upstream, the browser's own traversal runs when there is nothing else in the
 * composition to focus (#620). Left to Compose, the editor's hidden text field consumed it, and
 * Compose prevented it, which trapped the keyboard in the editor.
 */
@OptIn(ExperimentalTestApi::class)
class TabFocusModeBrowserTest {

    private fun ComposeUiTest.focusedEditor(after: @Composable () -> Unit): EditorSessionImpl {
        val state = EditorState.create(
            EditorStateConfig(
                doc = "a".asDoc(),
                extensions = ExtensionList(listOf(keymapOf(indentWithTab)))
            )
        )
        val impl = EditorSession(state) as EditorSessionImpl
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Column(Modifier.requiredSize(400.dp, 300.dp)) {
                    Box(Modifier.requiredSize(400.dp, 200.dp)) { KodeMirror(session = impl) }
                    after()
                }
            }
        }
        waitForIdle()
        onNodeWithTag("KodeMirror").performMouseInput { click(Offset(200f, 5f)) }
        waitForIdle()
        assertTrue(impl.hasFocus, "the editor has focus")
        return impl
    }

    @Test
    fun tabWithNowhereToGoIsLeftToTheBrowser() = runComposeUiTest {
        val impl = focusedEditor {}

        // Positive control: with the mode off the keymap takes Tab, which reaches Compose too.
        assertEquals(3, bodyTabKeyDown(), "mode off: prevented, and passed on")
        waitForIdle()
        assertEquals("  a", impl.state.doc.toString())

        impl.setTabFocusMode(true)
        assertEquals(0, bodyTabKeyDown(), "not prevented, and kept from Compose")
        waitForIdle()
        assertEquals("  a", impl.state.doc.toString(), "nothing inserted")
        // Holding on to Compose focus would pull DOM focus back from wherever the browser put it.
        assertFalse(impl.hasFocus, "the editor let go of focus")
    }

    @Test
    fun tabWithANextFocusableMovesFocusThere() = runComposeUiTest {
        var nextFocused = false
        val impl = focusedEditor {
            Box(
                Modifier.requiredSize(10.dp, 10.dp)
                    .onFocusChanged { nextFocused = it.isFocused }.focusable()
            )
        }
        impl.setTabFocusMode(true)
        assertEquals(1, bodyTabKeyDown(), "prevented, and kept from Compose")
        waitForIdle()
        assertEquals("a", impl.state.doc.toString())
        assertFalse(impl.hasFocus, "focus left the editor")
        assertTrue(nextFocused, "for the next focusable")
    }
}
