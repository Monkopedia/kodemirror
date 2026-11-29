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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.input.runEditorTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Dispatch a keydown on `document`; returns whether it was `preventDefault`ed. */
@JsFun(
    """(key) => {
    var e = new KeyboardEvent('keydown', { key: key, bubbles: true, cancelable: true });
    document.dispatchEvent(e);
    return e.defaultPrevented;
}"""
)
private external fun documentKeyDown(key: String): Boolean

/**
 * Type [key] into a page `<input>` outside the editor: focus it and dispatch the keydown at it,
 * as the browser does. Returns whether the keydown was `preventDefault`ed.
 */
@JsFun(
    """(key) => {
    var input = document.createElement('input');
    document.documentElement.appendChild(input);
    input.focus();
    var e = new KeyboardEvent('keydown', { key: key, bubbles: true, cancelable: true });
    input.dispatchEvent(e);
    input.remove();
    return e.defaultPrevented;
}"""
)
private external fun pageInputKeyDown(key: String): Boolean

/**
 * Type [key] into a `<textarea>` inside a shadow root, as the browser does for Compose's own
 * backing textarea, which lives in the shadow root holding its canvas. [withCanvas] false makes
 * the shadow root someone else's (a web component's). Returns whether the keydown was
 * `preventDefault`ed.
 */
@JsFun(
    """(key, withCanvas) => {
    var host = document.createElement('div');
    document.documentElement.appendChild(host);
    var root = host.attachShadow({ mode: 'open' });
    if (withCanvas) root.appendChild(document.createElement('canvas'));
    var area = document.createElement('textarea');
    root.appendChild(area);
    area.focus();
    var e = new KeyboardEvent('keydown', {
        key: key, bubbles: true, composed: true, cancelable: true
    });
    area.dispatchEvent(e);
    host.remove();
    return e.defaultPrevented;
}"""
)
private external fun shadowTextareaKeyDown(key: String, withCanvas: Boolean): Boolean

/**
 * The document-level key handler acts only for the editor that has focus, as CodeMirror listens
 * for keys on each editor's own content element (#557).
 */
@OptIn(ExperimentalTestApi::class)
class DocumentKeyFocusTest {

    private fun session(doc: String) =
        EditorSession(EditorState.create(EditorStateConfig(doc = doc.asDoc())))

    @Test
    fun keysGoToTheFocusedEditorOnly() = runComposeUiTest {
        val a = session("")
        val b = session("")
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                Column {
                    Box(Modifier.requiredSize(400.dp, 150.dp)) { KodeMirror(a) }
                    Box(Modifier.requiredSize(400.dp, 150.dp)) { KodeMirror(b) }
                }
            }
        }
        waitForIdle()
        onAllNodesWithTag("KodeMirror")[1].performMouseInput { click(Offset(20f, 10f)) }
        waitForIdle()
        assertTrue((b as EditorSessionImpl).hasFocus, "the second editor has focus")
        assertTrue(documentKeyDown("x"), "the focused editor took the key")
        waitForIdle()
        assertEquals("", a.state.doc.toString(), "the unfocused editor is unchanged")
        assertEquals("x", b.state.doc.toString(), "the focused editor got the key")

        onAllNodesWithTag("KodeMirror")[0].performMouseInput { click(Offset(20f, 10f)) }
        waitForIdle()
        documentKeyDown("y")
        waitForIdle()
        assertEquals("y", a.state.doc.toString())
        assertEquals("x", b.state.doc.toString())
    }

    @Test
    fun unfocusedEditorLeavesTheKeyToTheBrowser() = runEditorTest { holder ->
        (holder.session as EditorSessionImpl).hasFocus = false
        assertFalse(documentKeyDown("x"), "the key is not prevented")
        waitForIdle()
        assertEquals("", holder.session.state.doc.toString())
    }

    @Test
    fun keyTypedIntoAPageInputDoesNotReachTheEditor() = runEditorTest { holder ->
        assertTrue((holder.session as EditorSessionImpl).hasFocus, "the editor had focus")
        assertFalse(pageInputKeyDown("x"), "the page's input keeps its key")
        waitForIdle()
        assertEquals("", holder.session.state.doc.toString())
    }

    @Test
    fun keyTypedIntoComposesOwnTextareaReachesTheEditor() = runEditorTest { holder ->
        assertTrue((holder.session as EditorSessionImpl).hasFocus, "the editor had focus")
        assertTrue(shadowTextareaKeyDown("x", withCanvas = true), "the editor took the key")
        waitForIdle()
        assertEquals("x", holder.session.state.doc.toString())
    }

    @Test
    fun keyTypedIntoAnotherShadowRootsTextareaDoesNotReachTheEditor() = runEditorTest { holder ->
        assertTrue((holder.session as EditorSessionImpl).hasFocus, "the editor had focus")
        assertFalse(shadowTextareaKeyDown("x", withCanvas = false), "the component keeps its key")
        waitForIdle()
        assertEquals("", holder.session.state.doc.toString())
    }
}
