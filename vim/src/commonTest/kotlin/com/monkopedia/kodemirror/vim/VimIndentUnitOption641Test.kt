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
package com.monkopedia.kodemirror.vim

import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `getOption("indentUnit")` / `getOption("indentWithTabs")` with a string indent unit (#641),
 * from `@replit/codemirror-vim` 6.4.0's cm_adapter: `facet(indentUnit).length || 2` and
 * `facet(indentUnit) == "\t"`.
 */
class VimIndentUnitOption641Test {

    private fun editor(unit: String?): VimEditor = VimEditor(
        EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "x".asDoc(),
                    extensions = unit?.let { indentUnit.of(it) }
                )
            )
        )
    )

    @Test
    fun options() {
        assertEquals(
            listOf<Any?>(2, false),
            editor(null).let {
                listOf(it.getOption("indentUnit"), it.getOption("indentWithTabs"))
            }
        )
        assertEquals(
            listOf<Any?>(1, true),
            editor("\t").let {
                listOf(it.getOption("indentUnit"), it.getOption("indentWithTabs"))
            }
        )
        assertEquals(
            listOf<Any?>(2, false),
            editor("\t\t").let {
                listOf(it.getOption("indentUnit"), it.getOption("indentWithTabs"))
            }
        )
        assertEquals(
            listOf<Any?>(1, false),
            editor(" ").let {
                listOf(it.getOption("indentUnit"), it.getOption("indentWithTabs"))
            }
        )
        assertEquals(
            listOf<Any?>(4, false),
            editor("    ").let {
                listOf(it.getOption("indentUnit"), it.getOption("indentWithTabs"))
            }
        )
    }
}
