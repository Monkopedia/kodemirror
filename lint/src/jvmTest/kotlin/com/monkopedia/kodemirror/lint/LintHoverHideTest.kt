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
package com.monkopedia.kodemirror.lint

import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.KodeMirror
import com.monkopedia.kodemirror.view.hasHoverTooltips
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The diagnostic hover tooltip is installed with lint's `hideTooltip` (#576): an edit on its line
 * hides it unless [LintConfig.hideOn] keeps it, as `LintTooltipHideTest`'s npm values say.
 */
@OptIn(ExperimentalTestApi::class)
class LintHoverHideTest {
    private fun DesktopComposeUiTest.hoverTheDiagnostic(config: LintConfig): EditorSession {
        lateinit var session: EditorSession
        setContent {
            session = remember {
                EditorSession(
                    EditorState.create(
                        EditorStateConfig(
                            doc = "hello world".asDoc(),
                            extensions = lintDisplay(config)
                        )
                    )
                )
            }
            KodeMirror(session = session)
        }
        waitForIdle()
        runOnIdle {
            setDiagnostics(
                session,
                listOf(Diagnostic(DocPos(0), DocPos(11), Severity.ERROR, "bad"))
            )
        }
        waitForIdle()
        onRoot().performMouseInput { moveTo(Offset(40f, 8f)) }
        waitForIdle()
        return session
    }

    private fun EditorSession.typeAtStart() = dispatch(
        TransactionSpec(
            changes = ChangeSpec.Single(DocPos(0), insert = InsertContent.StringContent("x"))
        )
    )

    @Test
    fun anEditOnTheTooltipsLineHidesIt() = runDesktopComposeUiTest {
        val session = hoverTheDiagnostic(LintConfig())
        assertTrue(hasHoverTooltips(session), "diagnostic tooltip not shown")
        runOnIdle { session.typeAtStart() }
        waitForIdle()
        assertFalse(hasHoverTooltips(session), "tooltip survived an edit on its line")
    }

    @Test
    fun hideOnCanKeepIt() = runDesktopComposeUiTest {
        val session = hoverTheDiagnostic(LintConfig(hideOn = { _, _, _ -> false }))
        runOnIdle { session.typeAtStart() }
        waitForIdle()
        assertTrue(hasHoverTooltips(session), "hideOn = false did not keep the tooltip")
    }
}
