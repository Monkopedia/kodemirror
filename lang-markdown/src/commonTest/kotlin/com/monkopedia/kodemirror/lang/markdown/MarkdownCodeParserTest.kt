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
import com.monkopedia.kodemirror.lang.css.cssLanguage
import com.monkopedia.kodemirror.lang.html.html
import com.monkopedia.kodemirror.lang.javascript.javascriptLanguage
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.IterateSpec
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.lezer.common.TreeCursor
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.Facet
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `markdown()` chooses code parsers as upstream's `getCodeParser` does and parses HTML with
 * `htmlTagLanguage` (#464). Each expected value is `@codemirror/lang-markdown` 6.5.0's full tree,
 * every node including anonymous ones and every mount with its overlay ranges and mounted tree,
 * from `km-health-20261015-npm/nested-trees/trees.mjs` (`md464`, `md464code`).
 */
class MarkdownCodeParserTest {

    private val withCode = MarkdownSupportConfig(
        defaultCodeLanguage = javascriptLanguage,
        codeLanguages = { info ->
            when (info) {
                "js" -> javascriptLanguage
                "css" -> cssLanguage
                else -> null
            }
        }
    )

    private fun dumpTree(support: LanguageSupport, text: String): String {
        val state = EditorState.create(
            EditorStateConfig(doc = text.asDoc(), extensions = support.extension)
        )
        val out = mutableListOf<String>()
        fun dump(tree: Tree, indent: String) {
            tree.iterate(
                IterateSpec(
                    mode = IterMode.INCLUDE_ANONYMOUS or IterMode.IGNORE_MOUNTS,
                    enter = { node ->
                        out.add("$indent${node.name}:${node.from}-${node.to}")
                        val mounted = (node as TreeCursor).tree?.prop(NodeProp.mounted)
                        if (mounted != null) {
                            val ranges =
                                mounted.overlay?.joinToString(",") { "${it.from}-${it.to}" }
                                    ?: "plain"
                            out.add("$indent  MOUNT $ranges ${mounted.tree.type.name}")
                            dump(mounted.tree, "$indent    ")
                        }
                        null
                    }
                )
            )
        }
        dump(ensureSyntaxTree(state, text.length)!!, "")
        return out.joinToString("\n")
    }

    /**
     * An info string no code language matches falls back to `defaultCodeLanguage`.
     */
    @Test
    fun unknownInfoFallsBackToTheDefaultLanguage() = assertEquals(
        """
            Document:0-26
            FencedCode:0-25
              MOUNT 9-21 Script
                Script:0-12
                ExpressionStatement:0-5
                VariableName:0-5
                ⚠:5-5
                ExpressionStatement:5-7
                VariableName:5-7
                ⚠:7-7
                ExpressionStatement:7-10
                VariableName:7-10
                ⚠:10-10
                ExpressionStatement:10-12
                MemberExpression:10-12
                VariableName:10-11
                .:11-12
                ⚠:12-12
            CodeMark:0-3
            CodeInfo:3-8
            CodeText:9-21
            CodeMark:22-25
        """.trimIndent(),
        dumpTree(markdown(withCode), "```cobol\nMOVE A TO B.\n```\n")
    )

    /**
     * `codeLanguages` is asked for the info string up to its first whitespace, so `js title="a"`
     * finds JavaScript.
     */
    @Test
    fun infoStringIsCutAtTheFirstWhitespace() = assertEquals(
        """
            Document:0-60
            FencedCode:0-30
              MOUNT 16-26 Script
                Script:0-10
                VariableDeclaration:0-10
                let:0-3
                VariableDefinition:4-5
                Equals:6-7
                Number:8-9
                ;:9-10
            CodeMark:0-3
            CodeInfo:3-15
            CodeText:16-26
            CodeMark:27-30
            FencedCode:32-59
              MOUNT 13-23 StyleSheet
                StyleSheet:0-10
                RuleSet:0-10
                TagSelector:0-1
                TagName:0-1
                Block:2-10
                {:2-3
                Declaration:4-8
                PropertyName:4-5
                ::5-6
                ValueName:7-8
                }:9-10
            CodeMark:32-35
            CodeInfo:35-44
            CodeText:45-55
            CodeMark:56-59
        """.trimIndent(),
        dumpTree(
            markdown(withCode),
            "```js title=\"a\"\nlet x = 1;\n```\n\n```css  {.x}\na { b: c }\n```\n"
        )
    )

    /**
     * HTML blocks, inline tags and comment blocks are parsed as HTML by default, without close-tag
     * matching, so an unclosed `<p>` is fine.
     */
    @Test
    fun htmlBlocksAndTagsAreParsedAsHtml() = assertEquals(
        """
            Document:0-100
            HTMLBlock:0-29
              MOUNT 0-29 Document
                Document:0-29
                Element:0-29
                OpenTag:0-5
                StartTag:0-1
                TagName:1-4
                EndTag:4-5
                Text:5-6
                Element:6-17
                OpenTag:6-9
                StartTag:6-7
                TagName:7-8
                EndTag:8-9
                Text:9-13
                CloseTag:13-17
                StartCloseTag:13-15
                TagName:15-16
                EndTag:16-17
                Text:17-23
                CloseTag:23-29
                StartCloseTag:23-25
                TagName:25-28
                EndTag:28-29
            Paragraph:31-65
            :38-64
            HTMLTag:38-41
              MOUNT 0-3 Document
                Document:0-3
                Element:0-3
                OpenTag:0-3
                StartTag:0-1
                TagName:1-2
                EndTag:2-3
            :44-64
            HTMLTag:44-48
              MOUNT 0-4 Document
                Document:0-4
                CloseTag:0-4
                StartCloseTag:0-2
                TagName:2-3
                EndTag:3-4
            :53-64
            HTMLTag:53-56
              MOUNT 0-3 Document
                Document:0-3
                Element:0-3
                OpenTag:0-3
                StartTag:0-1
                TagName:1-2
                EndTag:2-3
            :60-64
            HTMLTag:60-64
              MOUNT 0-4 Document
                Document:0-4
                CloseTag:0-4
                StartCloseTag:0-2
                TagName:2-3
                EndTag:3-4
            CommentBlock:67-85
              MOUNT 0-18 Document
                Document:0-18
                Comment:0-18
            HTMLBlock:87-99
              MOUNT 0-12 Document
                Document:0-12
                Element:0-12
                OpenTag:0-3
                StartTag:0-1
                TagName:1-2
                EndTag:2-3
                Text:3-12
        """.trimIndent(),
        dumpTree(
            markdown(),
            "<div>\n<b>bold</b> text\n</div>\n\nInline <b>tag</b> and <i>more</i>.\n\n<!-- a comment -->\n\n<p>\nunclosed\n"
        )
    )

    /**
     * Fences without info, indented code, quoted fences and HTML in a list item, with the default
     * configuration.
     */
    @Test
    fun mixedDocumentMatchesUpstream() = assertEquals(
        """
            Document:0-89
            ATXHeading1:0-7
            HeaderMark:0-1
            FencedCode:9-24
            CodeMark:9-12
            CodeText:13-20
            CodeMark:21-24
            CodeBlock:30-38
            CodeText:30-38
            Blockquote:40-64
            QuoteMark:40-41
            FencedCode:42-64
            CodeMark:42-45
            CodeInfo:45-47
            QuoteMark:48-49
            CodeText:50-58
            QuoteMark:59-60
            CodeMark:61-64
            BulletList:66-88
            ListItem:66-88
            ListMark:66-67
            Paragraph:68-88
            :68-88
            HTMLTag:68-74
              MOUNT 0-6 Document
                Document:0-6
                Element:0-6
                OpenTag:0-6
                StartTag:0-1
                TagName:1-5
                EndTag:5-6
            :81-88
            HTMLTag:81-88
              MOUNT 0-7 Document
                Document:0-7
                CloseTag:0-7
                StartCloseTag:0-2
                TagName:2-6
                EndTag:6-7
        """.trimIndent(),
        dumpTree(
            markdown(),
            "# Mixed\n\n```\nno info\n```\n\n    indented\n\n> ```js\n> quoted()\n> ```\n\n- <span>in list</span>\n"
        )
    )

    /**
     * The same document with `codeLanguages` and a default code language.
     */
    @Test
    fun mixedDocumentWithCodeLanguagesMatchesUpstream() = assertEquals(
        """
            Document:0-89
            ATXHeading1:0-7
            HeaderMark:0-1
            FencedCode:9-24
              MOUNT 4-11 Script
                Script:0-7
                ExpressionStatement:0-3
                VariableName:0-3
                ⚠:3-3
                ExpressionStatement:3-7
                VariableName:3-7
            CodeMark:9-12
            CodeText:13-20
            CodeMark:21-24
            CodeBlock:30-38
              MOUNT 0-8 Script
                Script:0-8
                ExpressionStatement:0-8
                VariableName:0-8
            CodeText:30-38
            Blockquote:40-64
            QuoteMark:40-41
            FencedCode:42-64
              MOUNT 8-16 Script
                Script:0-8
                ExpressionStatement:0-8
                CallExpression:0-8
                VariableName:0-6
                ArgList:6-8
                (:6-7
                ):7-8
            CodeMark:42-45
            CodeInfo:45-47
            QuoteMark:48-49
            CodeText:50-58
            QuoteMark:59-60
            CodeMark:61-64
            BulletList:66-88
            ListItem:66-88
            ListMark:66-67
            Paragraph:68-88
            :68-88
            HTMLTag:68-74
              MOUNT 0-6 Document
                Document:0-6
                Element:0-6
                OpenTag:0-6
                StartTag:0-1
                TagName:1-5
                EndTag:5-6
            :81-88
            HTMLTag:81-88
              MOUNT 0-7 Document
                Document:0-7
                CloseTag:0-7
                StartCloseTag:0-2
                TagName:2-6
                EndTag:6-7
        """.trimIndent(),
        dumpTree(
            markdown(withCode),
            "# Mixed\n\n```\nno info\n```\n\n    indented\n\n> ```js\n> quoted()\n> ```\n\n- <span>in list</span>\n"
        )
    )

    /**
     * `htmlTagLanguage` is the language HTML is parsed with, and its support is included: with
     * `html()`, whose close tags must match, `</span>` after `<div>` is a `MismatchedCloseTag`
     * (the default, without matching, gives `CloseTag`). Expected paths are npm's
     * (`nested-trees/md590.mjs`).
     */
    @Test
    fun htmlTagLanguageParsesHtmlAndAddsItsSupport() {
        val marker = Facet.define<Boolean, Boolean>(combine = { values -> values.any { it } })
        val htmlSupport = html()
        val withMatching = LanguageSupport(
            htmlSupport.language,
            ExtensionList(listOfNotNull(htmlSupport.support, marker.of(true)))
        )
        val text = "<div>\n</span>\n"
        fun innerPath(support: LanguageSupport): Pair<String, EditorState> {
            val state = EditorState.create(
                EditorStateConfig(doc = text.asDoc(), extensions = support.extension)
            )
            val path = mutableListOf<String>()
            var node: SyntaxNode? = ensureSyntaxTree(state, text.length)!!.resolveInner(8, 1)
            while (node != null) {
                path.add("${node.name}:${node.from}-${node.to}")
                node = node.parent
            }
            return path.joinToString(" < ") to state
        }
        assertEquals(
            "TagName:8-12 < CloseTag:6-13 < Element:0-13 < Document:0-13 < HTMLBlock:0-13 < Document:0-14",
            innerPath(markdown()).first
        )
        val (path, state) = innerPath(
            markdown(MarkdownSupportConfig(htmlTagLanguage = withMatching))
        )
        assertEquals(
            "TagName:8-12 < MismatchedCloseTag:6-13 < Element:0-13 < Document:0-13 < HTMLBlock:0-13 < Document:0-14",
            path
        )
        assertTrue(state.facet(marker), "htmlTagLanguage's support is included")
    }
}
