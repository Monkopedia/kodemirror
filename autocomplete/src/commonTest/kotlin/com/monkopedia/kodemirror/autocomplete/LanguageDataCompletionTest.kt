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

import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.state.languageData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * Completion sources come from the `autocomplete` language data at the cursor unless `override`
 * is set (#578). Expected values from `@codemirror/autocomplete` 6.20.1 under jsdom
 * (probe578.mjs in the PR), on "aa      " with source A registered before position 4 and B
 * from 4 on.
 */
class LanguageDataCompletionTest {
    private fun source(label: String): CompletionSource = { ctx ->
        CompletionResult(from = ctx.pos, options = listOf(Completion(label = label)))
    }

    private val a = source("fromA")
    private val b = source("fromB")

    private val split: Extension = languageData.of { _, pos, _ ->
        listOf(mapOf("autocomplete" to if (pos.value < 4) a else b))
    }

    private val list = listOf("listed", Completion(label = "obj"))
    private val listed: Extension = languageData.of { _, _, _ ->
        listOf(mapOf("autocomplete" to list))
    }

    private fun open(cursor: Int, vararg extensions: Extension): String =
        open(cursor, cursor, *extensions)

    private fun open(anchor: Int, head: Int, vararg extensions: Extension): String {
        // The completion plugin runs the queries (#422), so the session hosts it.
        val session = PluginSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "aa      ".asDoc(),
                    selection = SelectionSpec.CursorSpec(DocPos(anchor), DocPos(head)),
                    extensions = ExtensionList(listOf(completionStateField) + extensions)
                )
            )
        )
        startCompletion(session)
        val labels = currentCompletions(session.state).map { it.label }.sorted()
        return "status=${completionStatus(session.state)} [${labels.joinToString(",")}]"
    }

    @Test
    fun theLanguageDataAtTheCursorProvidesTheSources() {
        assertEquals(
            "status=active [fromA]",
            open(2, split, completionConfig.of(CompletionConfig()))
        )
        assertEquals(
            "status=active [fromB]",
            open(6, split, completionConfig.of(CompletionConfig()))
        )
    }

    @Test
    fun overrideReplacesTheLanguageData() {
        val config = CompletionConfig(override = listOf(source("fromOverride")))
        assertEquals("status=active [fromOverride]", open(2, split, completionConfig.of(config)))
    }

    @Test
    fun aListOfCompletionsOrStringsIsASource() {
        assertEquals(
            "status=active [listed,obj]",
            open(6, listed, completionConfig.of(CompletionConfig()))
        )
    }

    // Review asks on #608, against 6.20.1 (review-608/probe608.mjs).

    @Test
    fun theDataIsReadAtTheMainSelectionsStart() {
        // Upstream's `cur(state)` is `selection.main.from`: anchor 2, head 6 still gives A.
        val default = completionConfig.of(CompletionConfig())
        assertEquals("status=active [fromA]", open(2, 6, split, default))
        assertEquals("status=active [fromA]", open(6, 2, split, default))
    }

    @Test
    fun anEmptyOverrideStillReplacesTheLanguageData() {
        // An empty array is truthy upstream, so no source runs: status null.
        val config = completionConfig.of(CompletionConfig(override = emptyList()))
        assertEquals("status=null []", open(6, split, config))
    }

    @Test
    fun asyncOverrideAloneReplacesTheLanguageData() = runTest {
        // The async path needs the session's scope; the async source answers nothing.
        val session = PluginSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "aa      ".asDoc(),
                    selection = SelectionSpec.CursorSpec(DocPos(6)),
                    extensions = ExtensionList(
                        listOf(
                            completionStateField,
                            split,
                            completionConfig.of(
                                CompletionConfig(
                                    asyncOverride = listOf { _ ->
                                        null
                                    }
                                )
                            )
                        )
                    )
                )
            ),
            backgroundScope
        )
        startCompletion(session)
        runCurrent()
        assertEquals(
            "status=null []",
            "status=${completionStatus(session.state)} " +
                "[${currentCompletions(session.state).joinToString(",") { it.label }}]"
        )
    }

    @Test
    fun aListSourceIsIdentifiedByItsListInstance() {
        // Upstream caches list sources by array identity (SourceCache), so two different lists
        // are two sources, and one list is the same source on every transaction. Against
        // 6.20.1: [beta] at 6, then an empty transaction keeps the CompletionState.
        val alpha = listOf("alpha")
        val beta = listOf("beta")
        val twoLists: Extension = languageData.of { _, pos, _ ->
            listOf(mapOf("autocomplete" to if (pos.value < 4) alpha else beta))
        }
        val session = completionSession("        ", cursor = 2, extensions = listOf(twoLists))
        fun status() = "status=${completionStatus(session.state)} " +
            "[${currentCompletions(session.state).joinToString(",") { it.label }}]"

        startCompletion(session)
        assertEquals("status=active [alpha]", status())
        closeCompletion(session)
        assertEquals("status=null []", status())

        session.dispatch(TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(6))))
        startCompletion(session)
        assertEquals("status=active [beta]", status())

        val before = session.state.field(completionStateField)
        session.dispatch(TransactionSpec())
        assertSame(before, session.state.field(completionStateField))
    }
}
