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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.Direction
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.KodeMirror
import com.monkopedia.kodemirror.view.perLineTextDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The editor's base direction is the composition's layout direction, as upstream's is the
 * content element's CSS `direction`, and lines are laid out in it, whatever their text (#605).
 */
@OptIn(ExperimentalTestApi::class)
class TextDirectionTest {

    // "שלום abc": first strong character Hebrew, as in a document opening with a comment.
    private val hebrewFirst = "שלום abc\nplain"

    private fun direction(
        layoutDirection: LayoutDirection,
        extensions: Extension? = null,
        check: (EditorSession) -> Unit
    ) = runComposeUiTest {
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(doc = hebrewFirst.asDoc(), extensions = extensions)
            )
        )
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, 1f),
                LocalLayoutDirection provides layoutDirection
            ) {
                Box(Modifier.requiredSize(600.dp, 200.dp)) { KodeMirror(session) }
            }
        }
        waitForIdle()
        check(session)
    }

    /** x of the caret at [pos]. */
    private fun EditorSession.x(pos: Int): Float = coordsAtPos(pos)!!.left

    @Test
    fun aDocumentStartingWithHebrewIsStillLeftToRight() = direction(LayoutDirection.Ltr) {
        assertEquals(Direction.LTR, it.textDirection)
        assertEquals(Direction.LTR, it.textDirectionAt(0))
        // Laid out left to right too: "abc" comes after the Hebrew word, to its right.
        assertTrue(it.x(6) > it.x(2), "b is right of the Hebrew: ${it.x(6)} vs ${it.x(2)}")
    }

    @Test
    fun anRtlLayoutMakesTheEditorRightToLeft() = direction(LayoutDirection.Rtl) {
        assertEquals(Direction.RTL, it.textDirection)
        assertEquals(Direction.RTL, it.textDirectionAt(it.state.doc.length))
        assertTrue(it.x(6) < it.x(2), "b is left of the Hebrew: ${it.x(6)} vs ${it.x(2)}")
    }

    @Test
    fun perLineTextDirectionFollowsEachLinesText() = direction(
        LayoutDirection.Ltr,
        perLineTextDirection.of(true)
    ) {
        assertEquals(Direction.LTR, it.textDirection)
        assertEquals(Direction.RTL, it.textDirectionAt(0))
        assertEquals(Direction.LTR, it.textDirectionAt(it.state.doc.length))
        assertTrue(it.x(6) < it.x(2), "the Hebrew line is laid out right to left")
    }
}
