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

import com.monkopedia.kodemirror.autocomplete.CompletionContext
import com.monkopedia.kodemirror.autocomplete.CompletionSource
import com.monkopedia.kodemirror.lang.css.css
import com.monkopedia.kodemirror.lang.javascript.javascript
import com.monkopedia.kodemirror.language.LanguageDescription
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.language.syntaxTree
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.LanguageDataKey
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `markdown()`'s `LanguageDescription` code languages, `LanguageSupport` default code language
 * and HTML tag completion, against `@codemirror/lang-markdown` 6.5.0 (#596). Expected values from
 * km-health-20261015-npm/issue-596/probe.mjs (npm.txt).
 */
class MarkdownOptions596Test {

    private val cssDesc = LanguageDescription("CSS", load = { css() })
    private val jsDesc =
        LanguageDescription("JavaScript", alias = listOf("js"), load = { javascript() })

    private fun config(label: String) = when (label) {
        "descs" -> MarkdownSupportConfig(codeLanguageDescriptions = listOf(cssDesc, jsDesc))
        "descs+default" -> MarkdownSupportConfig(
            codeLanguageDescriptions = listOf(cssDesc, jsDesc),
            defaultCodeLanguage = css().language
        )
        else -> MarkdownSupportConfig(defaultCodeLanguageSupport = javascript())
    }

    /** The node path from the start of line 2, plus one, up to the document. */
    private fun pathAtLine2(state: EditorState): String {
        ensureSyntaxTree(state, state.doc.length, 5000)
        val pos = state.doc.line(LineNumber(2)).from.value + 1
        val path = mutableListOf<String>()
        var n: SyntaxNode? = syntaxTree(state).resolveInner(pos, 1)
        while (n != null) {
            path.add(n.name)
            n = n.parent
        }
        return path.joinToString("<")
    }

    @Test
    fun codeLanguages() {
        val cases = listOf(
            Triple(
                "descs",
                "```js\nlet x = 1\n```",
                "let<VariableDeclaration<Script<FencedCode<Document"
            ),
            Triple(
                "descs+default",
                "```js\nlet x = 1\n```",
                "let<VariableDeclaration<Script<FencedCode<Document"
            ),
            Triple(
                "supportDefault",
                "```js\nlet x = 1\n```",
                "let<VariableDeclaration<Script<FencedCode<Document"
            ),
            Triple(
                "descs",
                "```css\na { color: red }\n```",
                "RuleSet<StyleSheet<FencedCode<Document"
            ),
            Triple(
                "descs+default",
                "```css\na { color: red }\n```",
                "RuleSet<StyleSheet<FencedCode<Document"
            ),
            Triple(
                "supportDefault",
                "```css\na { color: red }\n```",
                "VariableName<ExpressionStatement<Script<FencedCode<Document"
            ),
            Triple(
                "descs",
                "```javascript extra\nf()\n```",
                "(<ArgList<CallExpression<ExpressionStatement<Script<FencedCode<Document"
            ),
            Triple(
                "descs+default",
                "```javascript extra\nf()\n```",
                "(<ArgList<CallExpression<ExpressionStatement<Script<FencedCode<Document"
            ),
            Triple(
                "supportDefault",
                "```javascript extra\nf()\n```",
                "(<ArgList<CallExpression<ExpressionStatement<Script<FencedCode<Document"
            ),
            Triple("descs", "```node.js\nf()\n```", "CodeText<FencedCode<Document"),
            Triple(
                "descs+default",
                "```node.js\nf()\n```",
                "(<\u26a0<StyleSheet<FencedCode<Document"
            ),
            Triple(
                "supportDefault",
                "```node.js\nf()\n```",
                "(<ArgList<CallExpression<ExpressionStatement<Script<FencedCode<Document"
            ),
            Triple("descs", "```unknown\nf()\n```", "CodeText<FencedCode<Document"),
            Triple(
                "descs+default",
                "```unknown\nf()\n```",
                "(<\u26a0<StyleSheet<FencedCode<Document"
            ),
            Triple(
                "supportDefault",
                "```unknown\nf()\n```",
                "(<ArgList<CallExpression<ExpressionStatement<Script<FencedCode<Document"
            ),
            Triple("descs", "```\nf()\n```", "CodeText<FencedCode<Document"),
            Triple("descs+default", "```\nf()\n```", "(<\u26a0<StyleSheet<FencedCode<Document"),
            Triple(
                "supportDefault",
                "```\nf()\n```",
                "(<ArgList<CallExpression<ExpressionStatement<Script<FencedCode<Document"
            )
        )
        val failures = cases.mapNotNull { (label, doc, expected) ->
            val state = EditorState.create(
                EditorStateConfig(doc = doc.asDoc(), extensions = markdown(config(label)).extension)
            )
            val got = pathAtLine2(state)
            if (got == expected) null else "$label $doc: expected $expected, got $got"
        }
        assertEquals("", failures.joinToString("\n"))
    }

    @Test
    fun defaultCodeLanguageSupportAddsItsExtensions() {
        val sup = LanguageSupport(css().language, EditorState.tabSize.of(7))
        val doc = "```\na{}\n```".asDoc()
        val withSupport = EditorState.create(
            EditorStateConfig(
                doc = doc,
                extensions = markdown(
                    MarkdownSupportConfig(defaultCodeLanguageSupport = sup)
                ).extension
            )
        )
        val withLanguage = EditorState.create(
            EditorStateConfig(
                doc = doc,
                extensions = markdown(
                    MarkdownSupportConfig(defaultCodeLanguage = sup.language)
                ).extension
            )
        )
        assertEquals(
            listOf<Any>(
                7,
                4,
                "{<Block<RuleSet<StyleSheet<FencedCode<Document",
                "{<Block<RuleSet<StyleSheet<FencedCode<Document"
            ),
            listOf<Any>(
                withSupport.tabSize,
                withLanguage.tabSize,
                pathAtLine2(withSupport),
                pathAtLine2(withLanguage)
            )
        )
    }

    private val autocomplete = LanguageDataKey<Any?>("autocomplete")

    @Test
    fun htmlTagCompletion() {
        // completeHTMLTags | doc | pos | from-to:count:first three labels, or none
        val cases = listOf(
            listOf("true", "<", "1", "0-1:112:<a,<abbr,<address"),
            listOf("false", "<", "1", "none"),
            listOf("true", "a <d", "4", "2-4:112:<a,<abbr,<address"),
            listOf("false", "a <d", "4", "none"),
            listOf("true", "x", "1", "none"),
            listOf("false", "x", "1", "none"),
            listOf("true", "`<d`", "3", "1-3:112:<a,<abbr,<address"),
            listOf("false", "`<d`", "3", "none"),
            listOf("true", "```\n<d\n```", "6", "none"),
            listOf("false", "```\n<d\n```", "6", "none"),
            listOf("true", "[<d](u)", "3", "none"),
            listOf("false", "[<d](u)", "3", "none"),
            listOf("true", "<!-- <d -->", "7", "none"),
            listOf("false", "<!-- <d -->", "7", "none"),
            listOf("true", "    <d", "6", "none"),
            listOf("false", "    <d", "6", "none"),
            listOf("true", "> <sp", "5", "2-5:112:<a,<abbr,<address"),
            listOf("false", "> <sp", "5", "none"),
            listOf("true", "- <a", "4", "2-4:112:<a,<abbr,<address"),
            listOf("false", "- <a", "4", "none"),
            listOf("true", "<my-el", "6", "0-6:112:<a,<abbr,<address"),
            listOf("false", "<my-el", "6", "none"),
            listOf("true", "a<b", "3", "1-3:112:<a,<abbr,<address"),
            listOf("false", "a<b", "3", "none"),
            listOf("true", "<?x <d ?>", "6", "none"),
            listOf("false", "<?x <d ?>", "6", "none"),
            listOf("true", "![<i](u)", "4", "none"),
            listOf("false", "![<i](u)", "4", "none"),
            listOf("true", "<dxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", "32", "none"),
            listOf("false", "<dxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", "32", "none"),
            listOf("true", "<xxxxxxxxxxxxxxxxxxxxxxxxx", "26", "none"),
            listOf("false", "<xxxxxxxxxxxxxxxxxxxxxxxxx", "26", "none"),
            listOf("true", "<xxxxxxxxxxxxxxxxxxxxxxxx", "25", "0-25:112:<a,<abbr,<address"),
            listOf("false", "<xxxxxxxxxxxxxxxxxxxxxxxx", "25", "none")
        )
        val failures = cases.mapNotNull { (cht, doc, pos, expected) ->
            val p = pos.toInt()
            val state = EditorState.create(
                EditorStateConfig(
                    doc = doc.asDoc(),
                    selection = SelectionSpec.CursorSpec(DocPos(p)),
                    extensions = markdown(
                        MarkdownSupportConfig(completeHTMLTags = cht == "true")
                    ).extension
                )
            )
            ensureSyntaxTree(state, state.doc.length, 5000)
            @Suppress("UNCHECKED_CAST")
            val got = state.languageDataAt(autocomplete, DocPos(p))
                .mapNotNull { (it as CompletionSource)(CompletionContext(state, DocPos(p), false)) }
                .joinToString(";") { r ->
                    "${r.from.value}-${r.to?.value}:${r.options.size}:" +
                        r.options.take(3).joinToString(",") { it.label }
                }
                .ifEmpty { "none" }
            if (got == expected) null else "$cht $doc@$pos: expected $expected, got $got"
        }
        assertEquals("", failures.joinToString("\n"))
    }
}
