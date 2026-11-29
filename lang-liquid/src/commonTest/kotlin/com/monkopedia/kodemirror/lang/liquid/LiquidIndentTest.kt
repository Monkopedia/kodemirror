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
package com.monkopedia.kodemirror.lang.liquid

import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.language.getIndentation
import com.monkopedia.kodemirror.language.indentRange
import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Indentation inside the HTML overlay walks the layered node stack (`resolveStack`), so
 * Liquid block strategies around the HTML apply, and the overlay's HTML `Document` strategy
 * is consulted at the end of the document (#471). Expected values from
 * @codemirror/lang-liquid 6.3.2 / @codemirror/language 6.12.2
 * (`/home/jmonk/km-040/langcore-npm/probe471.mjs`).
 */
class LiquidIndentTest {
    private fun state(doc: String): EditorState {
        val s = EditorState.create(
            EditorStateConfig(
                doc = doc.asDoc(),
                extensions = ExtensionList(listOf(liquid().extension, indentUnit.of("  ")))
            )
        )
        ensureSyntaxTree(s, s.doc.length, 5000)
        return s
    }

    private fun lineIndents(doc: String): List<Int?> {
        val s = state(doc)
        return (1..s.doc.lines).map { getIndentation(s, s.doc.line(LineNumber(it)).from) }
    }

    private fun reindentAll(doc: String): String {
        val s = state(doc)
        val changes = indentRange(s, DocPos.ZERO, DocPos(s.doc.length))
        return s.update(TransactionSpec(changes = changes)).state.doc.toString()
    }

    @Test
    fun htmlInsideALiquidBlockIndentsByTheBlock() {
        val doc = "{% if x %}\n<div>\nfoo\n</div>\n{% endif %}"
        assertEquals(listOf<Int?>(0, 2, 2, 0, null), lineIndents(doc))
        assertEquals("{% if x %}\n  <div>\n    foo\n  </div>\n{% endif %}", reindentAll(doc))
    }

    @Test
    fun nestedLiquidBlocksEndOnTheOverlayDocument() {
        val doc = "{% if a %}\n{% if b %}\nx\n{% endif %}\n{% endif %}"
        assertEquals(listOf<Int?>(0, 2, 2, 0, null), lineIndents(doc))
    }

    @Test
    fun liquidInsideHtmlKeepsTheHtmlStructure() {
        assertEquals(
            listOf<Int?>(0, 0, 2, 2, 0, 0, 0),
            lineIndents("<div>\n{% if x %}\n<p>\nbar\n</p>\n{% endif %}\n</div>")
        )
        assertEquals(
            listOf<Int?>(0, 0, 2, 0, 0),
            lineIndents("<ul>\n{% for a in b %}\n<li>{{ a }}</li>\n{% endfor %}\n</ul>")
        )
    }
}
