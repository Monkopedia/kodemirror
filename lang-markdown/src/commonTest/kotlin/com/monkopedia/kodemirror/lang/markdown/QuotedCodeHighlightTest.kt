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
package com.monkopedia.kodemirror.lang.markdown

import com.monkopedia.kodemirror.lang.html.htmlLanguage
import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.lezer.highlight.classHighlighter
import com.monkopedia.kodemirror.lezer.highlight.highlightTree
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Fenced HTML inside a Markdown blockquote is parsed as an overlay mount, which `highlightTree`
 * highlighted only from the host tree (#541). Expected spans are `@lezer/highlight` 1.2.3 with
 * `classHighlighter` on the same document (`km-health-20261015-npm/issue-541/small541.mjs`).
 */
class QuotedCodeHighlightTest {
    @Test
    fun overlayMountedContentIsHighlightedLikeUpstream() {
        val text = "> ```html\n> <b class=\"x\">hi</b>\n> ```\n"
        val state = EditorState.create(
            EditorStateConfig(
                doc = text.asDoc(),
                extensions = markdown(
                    MarkdownSupportConfig(codeLanguages = {
                        if (it ==
                            "html"
                        ) {
                            htmlLanguage
                        } else {
                            null
                        }
                    })
                ).extension
            )
        )
        val spans = mutableListOf<String>()
        highlightTree(ensureSyntaxTree(state, text.length)!!, classHighlighter, { a, z, cls ->
            spans.add("$a-$z:$cls")
        })
        assertEquals(
            listOf(
                "0-1:tok-meta", "2-5:tok-meta", "5-9:tok-labelName", "10-11:tok-meta",
                "12-13:tok-punctuation", "13-14:tok-typeName", "15-20:tok-propertyName",
                "20-21:tok-operator", "21-24:tok-string", "24-25:tok-punctuation",
                "27-29:tok-punctuation", "29-30:tok-typeName", "30-31:tok-punctuation",
                "32-33:tok-meta", "34-37:tok-meta"
            ),
            spans
        )
    }
}
