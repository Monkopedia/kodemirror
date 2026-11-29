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
package com.monkopedia.kodemirror.autocomplete

import com.monkopedia.kodemirror.commands.insertNewlineAndIndent
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.test.pressKey
import com.monkopedia.kodemirror.test.testEditorSession
import com.monkopedia.kodemirror.view.KeyBinding
import com.monkopedia.kodemirror.view.keymap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/**
 * Enter accepts an open completion whatever order the extensions come in, because upstream
 * installs the completion keymap at `Prec.highest` (#577). Expected values from
 * `@codemirror/autocomplete` 6.20.1 with `@codemirror/view` 6.39.16 (probe577.mjs in the PR):
 * doc "he", completions "hello"/"help", Enter gives "hello" with the cursor at 5 in both orders.
 */
class CompletionKeymapPrecedenceTest {
    private val source: CompletionSource = { _ ->
        CompletionResult(
            from = DocPos.ZERO,
            options = listOf(Completion(label = "hello"), Completion(label = "help"))
        )
    }

    private val enter = keymap.of(listOf(KeyBinding(key = "Enter", run = insertNewlineAndIndent)))

    private fun pressEnterWith(vararg extensions: Extension) = runTest {
        val session = testEditorSession(
            "he",
            DocPos(2),
            ExtensionList(extensions.toList()),
            backgroundScope
        )
        startCompletion(session)
        session.pressKey("Enter")
        assertEquals("hello 5", "${session.state.doc} ${session.state.selection.main.head.value}")
    }

    private val completion get() = autocompletion(CompletionConfig(override = listOf(source)))

    @Test
    fun enterAcceptsWhenADefaultEnterBindingComesFirst() = pressEnterWith(enter, completion)

    @Test
    fun enterAcceptsWhenADefaultEnterBindingComesLast() = pressEnterWith(completion, enter)
}
