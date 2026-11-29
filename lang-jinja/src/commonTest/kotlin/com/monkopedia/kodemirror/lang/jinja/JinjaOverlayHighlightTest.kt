/*
 * Copyright 2025 Jason Monk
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
package com.monkopedia.kodemirror.lang.jinja

import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.lezer.highlight.classHighlighter
import com.monkopedia.kodemirror.lezer.highlight.highlightTree
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * HTML inside a Jinja template is parsed as an overlay mount, which `highlightTree` highlighted
 * only from the host tree (#541). Expected spans are `@lezer/highlight` 1.2.3 with
 * `classHighlighter` on the same document (`km-health-20261015-npm/issue-541/small541.mjs`).
 */
class JinjaOverlayHighlightTest {
    @Test
    fun overlayMountedContentIsHighlightedLikeUpstream() {
        val text = "<p>{% if a %}<i>{{ b }}</i>{% endif %}</p>"
        val state = EditorState.create(
            EditorStateConfig(doc = text.asDoc(), extensions = jinja().extension)
        )
        val spans = mutableListOf<String>()
        highlightTree(ensureSyntaxTree(state, text.length)!!, classHighlighter, { a, z, cls ->
            spans.add("$a-$z:$cls")
        })
        assertEquals(
            listOf(
                "0-1:tok-punctuation", "1-2:tok-typeName", "2-3:tok-punctuation",
                "3-5:tok-punctuation", "6-8:tok-keyword", "9-10:tok-variableName",
                "11-13:tok-punctuation", "13-14:tok-punctuation", "14-15:tok-typeName",
                "15-16:tok-punctuation", "16-18:tok-punctuation", "19-20:tok-variableName",
                "21-23:tok-punctuation", "23-25:tok-punctuation", "25-26:tok-typeName",
                "26-27:tok-punctuation", "27-29:tok-punctuation", "30-35:tok-keyword",
                "36-38:tok-punctuation", "38-40:tok-punctuation", "40-41:tok-typeName",
                "41-42:tok-punctuation"
            ),
            spans
        )
    }
}
