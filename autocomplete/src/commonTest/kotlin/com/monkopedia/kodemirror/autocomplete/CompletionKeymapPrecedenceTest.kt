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

import com.monkopedia.kodemirror.commands.cursorLineDown
import com.monkopedia.kodemirror.commands.cursorLineUp
import com.monkopedia.kodemirror.commands.insertNewlineAndIndent
import com.monkopedia.kodemirror.commands.insertTab
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.test.pressKey
import com.monkopedia.kodemirror.test.testEditorSession
import com.monkopedia.kodemirror.view.KeyBinding
import com.monkopedia.kodemirror.view.keymap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/**
 * Enter accepts an open completion whatever order the extensions come in, because upstream
 * installs the completion keymap at `Prec.highest` (#577). Expected values from
 * `@codemirror/autocomplete` 6.20.1 with `@codemirror/view` 6.39.16 (probe577.mjs in the PR):
 * doc "he", completions "hello"/"help", Enter gives "hello" with the cursor at 5 in both orders.
 * The arrow, closed-popup, `defaultKeymap` and snippet cases are from probe598.mjs.
 */
class CompletionKeymapPrecedenceTest {
    private val source: CompletionSource = { _ ->
        CompletionResult(
            from = DocPos.ZERO,
            options = listOf(Completion(label = "hello"), Completion(label = "help"))
        )
    }

    private val enter = keymap.of(listOf(KeyBinding(key = "Enter", run = insertNewlineAndIndent)))

    private val arrows = keymap.of(
        listOf(
            KeyBinding(key = "ArrowDown", run = cursorLineDown),
            KeyBinding(key = "ArrowUp", run = cursorLineUp)
        )
    )

    private val completion get() = autocompletion(CompletionConfig(override = listOf(source)))

    private fun completion(defaultKeymap: Boolean) =
        autocompletion(CompletionConfig(override = listOf(source), defaultKeymap = defaultKeymap))

    /** Open the completion on "he", press [keys], and report the document and selection. */
    private fun TestScope.pressing(
        vararg keys: String,
        open: Boolean = true,
        extensions: List<Extension>
    ): String {
        val session = testEditorSession("he", DocPos(2), ExtensionList(extensions), backgroundScope)
        if (open) startCompletion(session)
        for (key in keys) session.pressKey(key)
        val sel = session.state.selection.main
        return "${session.state.doc.toString().replace("\n", "\\n")} " +
            "${sel.anchor.value}-${sel.head.value}"
    }

    @Test
    fun enterAcceptsWhenADefaultEnterBindingComesFirst() = runTest {
        assertEquals("hello 5-5", pressing("Enter", extensions = listOf(enter, completion)))
    }

    @Test
    fun enterAcceptsWhenADefaultEnterBindingComesLast() = runTest {
        assertEquals("hello 5-5", pressing("Enter", extensions = listOf(completion, enter)))
    }

    @Test
    fun arrowsMoveTheCompletionSelectionWhateverTheOrder() = runTest {
        // Upstream: "help" 4-4 after ArrowDown, "hello" 5-5 after ArrowDown and ArrowUp.
        for (order in listOf(
            listOf(arrows, enter, completion),
            listOf(completion, arrows, enter)
        )) {
            assertEquals("help 4-4", pressing("ArrowDown", "Enter", extensions = order))
            assertEquals("hello 5-5", pressing("ArrowDown", "ArrowUp", "Enter", extensions = order))
        }
    }

    @Test
    fun enterFallsThroughWhileNoCompletionIsOpen() = runTest {
        assertEquals(
            "he\\n 3-3",
            pressing("Enter", open = false, extensions = listOf(enter, completion))
        )
    }

    @Test
    fun withoutTheDefaultKeymapEnterInsertsANewline() = runTest {
        assertEquals(
            "he\\n 3-3",
            pressing("Enter", extensions = listOf(enter, completion(defaultKeymap = false)))
        )
    }

    @Test
    fun anyConfigCanTurnTheDefaultKeymapOff() = runTest {
        // Upstream combines defaultKeymap with `&&`, whichever config comes first.
        val off = completion(defaultKeymap = false)
        assertEquals("he\\n 3-3", pressing("Enter", extensions = listOf(enter, off, completion)))
        assertEquals("he\\n 3-3", pressing("Enter", extensions = listOf(enter, completion, off)))
    }

    @Test
    fun snippetTabWinsOverAnEarlierTabBinding() = runTest {
        // Upstream: "a b" 0-1, then Tab selects the second field, 2-3.
        val session = testEditorSession(
            "",
            DocPos(0),
            ExtensionList(
                listOf(keymap.of(listOf(KeyBinding(key = "Tab", run = insertTab))), snippets())
            ),
            backgroundScope
        )
        snippet(
            "\${a} \${b}"
        )(CompletionApplyContext(session, Completion("x"), DocPos(0), DocPos(0)))
        session.pressKey("Tab")
        val sel = session.state.selection.main
        assertEquals("a b 2-3", "${session.state.doc} ${sel.anchor.value}-${sel.head.value}")
    }
}
