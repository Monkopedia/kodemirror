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
package com.monkopedia.kodemirror.lang.liquid

import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.lezer.highlight.classHighlighter
import com.monkopedia.kodemirror.lezer.highlight.highlightTree
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * HTML inside a Liquid template is parsed as an overlay mount, which `highlightTree` highlighted
 * only from the host tree (#541). Expected spans are `@lezer/highlight` 1.2.3 with
 * `classHighlighter` on the same document (`km-health-20261015-npm/issue-541/small541.mjs`).
 */
class LiquidOverlayHighlightTest {
    @Test
    fun overlayMountedContentIsHighlightedLikeUpstream() {
        val text = "<b class=\"x\">{{ name | upcase }}</b>"
        val state = EditorState.create(
            EditorStateConfig(doc = text.asDoc(), extensions = liquid().extension)
        )
        val spans = mutableListOf<String>()
        highlightTree(ensureSyntaxTree(state, text.length)!!, classHighlighter, { a, z, cls ->
            spans.add("$a-$z:$cls")
        })
        assertEquals(
            listOf(
                "0-1:tok-punctuation", "1-2:tok-typeName", "3-8:tok-propertyName",
                "8-9:tok-operator", "9-12:tok-string", "12-13:tok-punctuation",
                "13-15:tok-punctuation", "16-20:tok-variableName", "21-22:tok-punctuation",
                "23-29:tok-variableName", "30-32:tok-punctuation", "32-34:tok-punctuation",
                "34-35:tok-typeName", "35-36:tok-punctuation"
            ),
            spans
        )
    }
}
