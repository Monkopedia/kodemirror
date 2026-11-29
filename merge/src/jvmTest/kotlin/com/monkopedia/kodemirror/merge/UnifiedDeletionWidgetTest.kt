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
package com.monkopedia.kodemirror.merge

import androidx.compose.runtime.remember
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Text
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.KodeMirror
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The unified view's deletion widget against `@codemirror/merge` 6.12.0 in jsdom (#467,
 * km-health-20261015-npm/issue-467/widget.mjs, output npm-widget.txt): it carries Accept/Reject
 * buttons unless `mergeControls` is off, and a chunk shown inline keeps only the buttons.
 */
@OptIn(ExperimentalTestApi::class)
class UnifiedDeletionWidgetTest {

    private fun DesktopComposeUiTest.mount(
        original: String,
        doc: String,
        allowInlineDiffs: Boolean = false,
        mergeControls: Boolean = true
    ): EditorSession {
        lateinit var session: EditorSession
        setContent {
            session = remember {
                EditorSession(
                    EditorState.create(
                        EditorStateConfig(
                            doc = doc.asDoc(),
                            extensions = unifiedMergeView(
                                UnifiedMergeConfig(
                                    original = Text.of(original.split("\n")),
                                    allowInlineDiffs = allowInlineDiffs,
                                    mergeControls = mergeControls
                                )
                            )
                        )
                    )
                )
            }
            KodeMirror(session = session)
        }
        waitForIdle()
        return session
    }

    private fun EditorSession.result() = "doc=${state.doc} orig=${getOriginalDoc(state)}"

    @Test
    fun acceptButtonAcceptsTheChunk() = runDesktopComposeUiTest {
        val session = mount("line one\nabc def\nend", "line one\nabc xyz\nend")
        onNodeWithText("abc def").assertExists()
        onNodeWithText("Accept").performClick()
        waitForIdle()
        assertEquals("doc=line one\nabc xyz\nend orig=line one\nabc xyz\nend", session.result())
    }

    @Test
    fun rejectButtonRevertsTheChunk() = runDesktopComposeUiTest {
        val session = mount("a\nb\nc", "a\nc")
        onNodeWithText("Reject").performClick()
        waitForIdle()
        assertEquals("doc=a\nb\nc orig=a\nb\nc", session.result())
    }

    @Test
    fun insertionOnlyChunkStillHasButtons() = runDesktopComposeUiTest {
        // Upstream: original "a\nc", doc "a\nb\nc"; Accept gives orig "a\nb\nc".
        val session = mount("a\nc", "a\nb\nc")
        onNodeWithText("Accept").performClick()
        waitForIdle()
        assertEquals("doc=a\nb\nc orig=a\nb\nc", session.result())
    }

    @Test
    fun inlineChunkHidesTheDeletedLines() = runDesktopComposeUiTest {
        mount("line one\nabc def\nend", "line one\nabc xyz\nend", allowInlineDiffs = true)
        // The block widget would show the whole old line; inline, only "def" is shown.
        onAllNodesWithText("abc def").assertCountEquals(0)
        onNodeWithText("Accept").assertExists()
        onNodeWithText("Reject").assertExists()
    }

    @Test
    fun mergeControlsOffHasNoButtons() = runDesktopComposeUiTest {
        mount("a\nb\nc", "a\nc", mergeControls = false)
        onAllNodesWithText("Accept").assertCountEquals(0)
        onAllNodesWithText("Reject").assertCountEquals(0)
        onNodeWithText("b").assertExists()
    }
}
