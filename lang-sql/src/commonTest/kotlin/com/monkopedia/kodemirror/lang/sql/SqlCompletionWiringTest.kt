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
package com.monkopedia.kodemirror.lang.sql

import com.monkopedia.kodemirror.autocomplete.Completion
import com.monkopedia.kodemirror.autocomplete.CompletionContext
import com.monkopedia.kodemirror.autocomplete.completionConfig
import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `sql()` registers schema completion (when a schema is given) and keyword completion, as
 * `@codemirror/lang-sql` 6.10.0 does (#453). Expected values from npm
 * (`/home/jmonk/km-040/langcore-npm/probe453sql.mjs` / `.out`): per source, `from`, the option
 * count and the first three labels in sorted order, or `null`.
 */
class SqlCompletionWiringTest {
    private val schema: SqlSchema = mapOf(
        "users" to listOf("id", "name"),
        "orders" to listOf("id", "total")
    )

    private fun results(config: SqlCompletionConfig, marked: String): List<String> {
        val pos = marked.indexOf('|')
        val doc = marked.removeRange(pos, pos + 1)
        val state = EditorState.create(
            EditorStateConfig(doc = doc.asDoc(), extensions = sql(config).extension)
        )
        ensureSyntaxTree(state, doc.length, 5000)
        val sources = state.facet(completionConfig).override.orEmpty()
        return sources.map { source ->
            source(CompletionContext(state, DocPos(pos), true))?.let { r ->
                val first = r.options.map { it.label }.sorted().take(3).joinToString(",")
                "${r.from.value}:${r.options.size}:$first"
            } ?: "null"
        }
    }

    @Test
    fun keywordCompletionWithoutASchema() {
        assertEquals(listOf("0:295:absolute,action,add"), results(SqlCompletionConfig(), "SEL|"))
        assertEquals(
            listOf("14:295:absolute,action,add"),
            results(SqlCompletionConfig(), "select * from u|")
        )
        assertEquals(listOf("null"), results(SqlCompletionConfig(), "select users.|"))
    }

    @Test
    fun schemaCompletionComesFirstWhenASchemaIsGiven() {
        val config = SqlCompletionConfig(schema = schema)
        assertEquals(
            listOf("14:2:orders,users", "14:295:absolute,action,add"),
            results(config, "select * from u|")
        )
        assertEquals(listOf("13:2:id,name", "null"), results(config, "select users.|"))
    }

    @Test
    fun configReachesTheSources() {
        assertEquals(
            listOf("0:295:ABSOLUTE,ACTION,ADD"),
            results(SqlCompletionConfig(upperCaseKeywords = true), "SEL|")
        )
        assertEquals(
            listOf("0:2:orders,users", "0:831:abort,abs,absent"),
            results(SqlCompletionConfig(dialect = PostgreSQL, schema = schema), "SEL|")
        )
        // npm: a custom keywordCompletion builds every keyword option (probe574.mjs).
        assertEquals(
            listOf("0:295:absolute!,action!,add!"),
            results(
                SqlCompletionConfig(
                    keywordCompletion = { label, type ->
                        Completion(label = "$label!", type = type)
                    }
                ),
                "SEL|"
            )
        )
    }
}
