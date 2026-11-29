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
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.state.languageData
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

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

    private fun open(cursor: Int, vararg extensions: Extension): String {
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "aa      ".asDoc(),
                    selection = SelectionSpec.CursorSpec(DocPos(cursor)),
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
}
