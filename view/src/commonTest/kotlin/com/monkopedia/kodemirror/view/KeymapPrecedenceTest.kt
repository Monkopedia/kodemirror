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
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.Prec
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Which of two Enter bindings runs (#577). Expected values from `@codemirror/view` 6.39.16's
 * `runScopeHandlers` on the same extensions (probe-keymap-order.mjs in the PR): the first in
 * precedence order wins, so an earlier keymap beats a later one unless the later has a higher
 * `Prec`.
 */
class KeymapPrecedenceTest {
    private val log = mutableListOf<String>()

    private fun enter(name: String): Extension = keymap.of(
        listOf(
            KeyBinding(key = "Enter", run = {
                log += name
                true
            })
        )
    )

    private fun firstToRun(vararg extensions: Extension): String {
        log.clear()
        val session = EditorSession(
            EditorState.create(EditorStateConfig(extensions = ExtensionList(extensions.toList())))
        )
        simulateKeyPress(session, "Enter")
        return log.joinToString(",")
    }

    @Test
    fun anEarlierKeymapWins() {
        assertEquals("A", firstToRun(enter("A"), enter("B")))
    }

    @Test
    fun aHigherPrecedenceWinsWhateverTheOrder() {
        assertEquals("B", firstToRun(enter("A"), Prec.highest(enter("B"))))
        assertEquals("A", firstToRun(Prec.highest(enter("A")), enter("B")))
    }

    @Test
    fun anEarlierBindingInOneKeymapWins() {
        log.clear()
        val both = keymap.of(
            listOf("A", "B").map { name ->
                KeyBinding(key = "Enter", run = {
                    log += name
                    true
                })
            }
        )
        val session = EditorSession(EditorState.create(EditorStateConfig(extensions = both)))
        simulateKeyPress(session, "Enter")
        assertEquals("A", log.joinToString(","))
    }

    @Test
    fun theComposeKeyPathUsesTheSameOrder() {
        // handleKeyEvent's resolution (runKeyBindings), which a real Compose key event takes.
        log.clear()
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(extensions = ExtensionList(listOf(enter("A"), enter("B"))))
            )
        )
        runKeyBindings(session, "Enter", null, null, isShift = false, event = null)
        assertEquals("A", log.joinToString(","))
    }
}
