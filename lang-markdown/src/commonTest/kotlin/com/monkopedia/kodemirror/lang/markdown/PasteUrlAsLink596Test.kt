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

import com.monkopedia.kodemirror.lang.javascript.javascript
import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.state.asInsert
import com.monkopedia.kodemirror.state.extensionListOf
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.pasteHandlers
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `pasteURLAsLink` (#596) against `@codemirror/lang-markdown` 6.5.0 in jsdom, a `paste` event
 * with the given text (km-health-20261015-npm/issue-596/paste.mjs, npm-paste.txt). Where no
 * handler takes the paste, the expected value is the default paste: the text replaces the
 * selection, with the cursor after it, which is what `clipboardPaste` does too.
 */
class PasteUrlAsLink596Test {

    private fun paste(enabled: Boolean, doc: String, anchor: Int, head: Int, text: String): String =
        pasteWith(
            markdown(MarkdownSupportConfig(pasteURLAsLink = enabled)).extension,
            doc,
            anchor,
            head,
            text
        )

    private fun pasteWith(
        extension: Extension,
        doc: String,
        anchor: Int,
        head: Int,
        text: String
    ): String {
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = doc.asDoc(),
                    selection = SelectionSpec.EditorSelectionSpec(
                        EditorSelection.create(
                            listOf(EditorSelection.range(DocPos(anchor), DocPos(head)))
                        )
                    ),
                    extensions = extension
                )
            )
        )
        ensureSyntaxTree(session.state, session.state.doc.length, 5000)
        if (session.state.facet(pasteHandlers).none { it(session, text) }) {
            val sel = session.state.selection.main
            session.dispatch(
                TransactionSpec(
                    changes = ChangeSpec.Single(sel.from, sel.to, text.asInsert()),
                    selection = SelectionSpec.CursorSpec(DocPos(sel.from.value + text.length))
                )
            )
        }
        val main = session.state.selection.main
        return "\"" +
            session.state.doc.toString().replace(
                "\\",
                "\\\\"
            ).replace("\"", "\\\"").replace("\n", "\\n") +
            "\"@${main.anchor.value}-${main.head.value}"
    }

    @Test
    fun matchesUpstream() {
        // enabled | doc | anchor | head | pasted | result
        val cases = listOf(
            listOf(
                "true",
                "hello world",
                "0",
                "5",
                "https://x.org",
                "\"[hello](https://x.org) world\"@1-6"
            ),
            listOf(
                "false",
                "hello world",
                "0",
                "5",
                "https://x.org",
                "\"https://x.org world\"@13-13"
            ),
            listOf(
                "true",
                "hello world",
                "0",
                "5",
                "http://x.org",
                "\"[hello](http://x.org) world\"@1-6"
            ),
            listOf(
                "false",
                "hello world",
                "0",
                "5",
                "http://x.org",
                "\"http://x.org world\"@12-12"
            ),
            listOf(
                "true",
                "hello world",
                "6",
                "11",
                "www.x.org",
                "\"hello [world](https://www.x.org)\"@7-12"
            ),
            listOf("false", "hello world", "6", "11", "www.x.org", "\"hello www.x.org\"@15-15"),
            listOf(
                "true",
                "hello world",
                "0",
                "5",
                "mailto:a@b",
                "\"[hello](mailto:a@b) world\"@1-6"
            ),
            listOf("false", "hello world", "0", "5", "mailto:a@b", "\"mailto:a@b world\"@10-10"),
            listOf("true", "hello world", "0", "5", "xmpp:a@b", "\"[hello](xmpp:a@b) world\"@1-6"),
            listOf("false", "hello world", "0", "5", "xmpp:a@b", "\"xmpp:a@b world\"@8-8"),
            listOf("true", "hello world", "0", "5", "ftp://x", "\"ftp://x world\"@7-7"),
            listOf("false", "hello world", "0", "5", "ftp://x", "\"ftp://x world\"@7-7"),
            listOf(
                "true",
                "hello world",
                "0",
                "5",
                "see https://x",
                "\"see https://x world\"@13-13"
            ),
            listOf(
                "false",
                "hello world",
                "0",
                "5",
                "see https://x",
                "\"see https://x world\"@13-13"
            ),
            listOf("true", "hello world", "3", "3", "https://x", "\"helhttps://xlo world\"@12-12"),
            listOf("false", "hello world", "3", "3", "https://x", "\"helhttps://xlo world\"@12-12"),
            listOf(
                "true",
                "hello *world*",
                "0",
                "5",
                "https://x",
                "\"[hello](https://x) *world*\"@1-6"
            ),
            listOf("false", "hello *world*", "0", "5", "https://x", "\"https://x *world*\"@9-9"),
            listOf("true", "hello *world*", "0", "13", "https://x", "\"https://x\"@9-9"),
            listOf("false", "hello *world*", "0", "13", "https://x", "\"https://x\"@9-9"),
            listOf("true", "hello *world*", "7", "12", "https://x", "\"hello *https://x*\"@16-16"),
            listOf("false", "hello *world*", "7", "12", "https://x", "\"hello *https://x*\"@16-16"),
            listOf("true", "`code` x", "1", "5", "https://x", "\"`https://x` x\"@10-10"),
            listOf("false", "`code` x", "1", "5", "https://x", "\"`https://x` x\"@10-10"),
            listOf("true", "[a](u) b", "1", "2", "https://x", "\"[https://x](u) b\"@10-10"),
            listOf("false", "[a](u) b", "1", "2", "https://x", "\"[https://x](u) b\"@10-10"),
            listOf("true", "# Title", "2", "7", "https://x", "\"# [Title](https://x)\"@3-8"),
            listOf("false", "# Title", "2", "7", "https://x", "\"# https://x\"@11-11"),
            listOf("true", "# Title", "0", "7", "https://x", "\"https://x\"@9-9"),
            listOf("false", "# Title", "0", "7", "https://x", "\"https://x\"@9-9"),
            listOf("true", "- item one", "2", "6", "https://x", "\"- [item](https://x) one\"@3-7"),
            listOf("false", "- item one", "2", "6", "https://x", "\"- https://x one\"@11-11"),
            listOf("true", "> quote", "2", "7", "https://x", "\"> [quote](https://x)\"@3-8"),
            listOf("false", "> quote", "2", "7", "https://x", "\"> https://x\"@11-11"),
            listOf("true", "a &amp; b", "0", "1", "https://x", "\"[a](https://x) &amp; b\"@1-2"),
            listOf("false", "a &amp; b", "0", "1", "https://x", "\"https://x &amp; b\"@9-9"),
            listOf("true", "a <b>c</b>", "6", "7", "https://x", "\"a <b>chttps://x/b>\"@15-15"),
            listOf("false", "a <b>c</b>", "6", "7", "https://x", "\"a <b>chttps://x/b>\"@15-15"),
            listOf(
                "true",
                "```js\nlet x\n```",
                "6",
                "9",
                "https://x",
                "\"```js\\nhttps://x x\\n```\"@15-15"
            ),
            listOf(
                "false",
                "```js\nlet x\n```",
                "6",
                "9",
                "https://x",
                "\"```js\\nhttps://x x\\n```\"@15-15"
            ),
            listOf("true", "line\n\nnext", "0", "10", "https://x", "\"https://x\"@9-9"),
            listOf("false", "line\n\nnext", "0", "10", "https://x", "\"https://x\"@9-9"),
            listOf(
                "true",
                "two words",
                "0",
                "9",
                "https://a b",
                "\"[two words](https://a b)\"@1-10"
            ),
            listOf("false", "two words", "0", "9", "https://a b", "\"https://a b\"@11-11"),
            listOf("true", "x\\*y", "0", "4", "https://x", "\"https://x\"@9-9"),
            listOf("false", "x\\*y", "0", "4", "https://x", "\"https://x\"@9-9"),
            listOf(
                "true",
                "hello world",
                "5",
                "0",
                "https://x",
                "\"[hello](https://x) world\"@6-1"
            ),
            listOf("false", "hello world", "5", "0", "https://x", "\"https://x world\"@9-9"),
            listOf("true", "![alt](i) t", "2", "5", "https://x", "\"![https://x](i) t\"@11-11"),
            listOf("false", "![alt](i) t", "2", "5", "https://x", "\"![https://x](i) t\"@11-11"),
            listOf("true", "<!-- c --> t", "5", "6", "https://x", "\"<!-- https://x --> t\"@14-14"),
            listOf(
                "false",
                "<!-- c --> t",
                "5",
                "6",
                "https://x",
                "\"<!-- https://x --> t\"@14-14"
            ),
            listOf("true", "~~s~~ t", "2", "3", "https://x", "\"~~[s](https://x)~~ t\"@3-4"),
            listOf("false", "~~s~~ t", "2", "3", "https://x", "\"~~https://x~~ t\"@11-11")
        )
        val failures = cases.mapNotNull { (enabled, doc, a, h, text, expected) ->
            val got = paste(enabled == "true", doc, a.toInt(), h.toInt(), text)
            if (got == expected) null else "$enabled $doc $a-$h $text: expected $expected, got $got"
        }
        assertEquals("", failures.joinToString("\n"), "${failures.size}/${cases.size} differ")
    }

    @Test
    fun standaloneExtensionOnlyActsInMarkdown() {
        // Upstream guards with markdownLanguage.isActiveAt, so outside Markdown (another language,
        // or none) the paste is left to the default (review of #648).
        val cases = listOf(
            listOf(
                "js",
                "x = \"hello\"",
                "5",
                "10",
                "https://x",
                "\"x = \\\"https://x\\\"\"@14-14"
            ),
            listOf("js", "hello", "0", "5", "https://x", "\"https://x\"@9-9"),
            listOf("plain", "hello world", "0", "5", "https://x", "\"https://x world\"@9-9"),
            listOf("md", "hello world", "0", "5", "https://x", "\"[hello](https://x) world\"@1-6")
        )
        val failures = cases.mapNotNull { (kind, doc, a, h, text, expected) ->
            val extension = when (kind) {
                "js" -> extensionListOf(javascript().extension, pasteURLAsLink)
                "plain" -> pasteURLAsLink
                else -> extensionListOf(
                    markdown(MarkdownSupportConfig(pasteURLAsLink = false)).extension,
                    pasteURLAsLink
                )
            }
            val got = pasteWith(extension, doc, a.toInt(), h.toInt(), text)
            if (got == expected) null else "$kind $doc $a-$h: expected $expected, got $got"
        }
        assertEquals("", failures.joinToString("\n"))
    }

    private operator fun <T> List<T>.component6(): T = this[5]
}
