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

import com.monkopedia.kodemirror.lezer.markdown.MarkdownParser
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.view.keymap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkdownLanguageTest {

    @Test
    fun commonmarkLanguageIsNamedMarkdownAndLacksGfm() {
        assertEquals("markdown", commonmarkLanguage.name)
        // CommonMark has no table syntax; the GFM-extended language does.
        val result = treeToString(commonmarkLanguage.parser.parse("| a |\n| - |\n| b |"))
        assertFalse(result.contains("Table"), "Expected no Table in: $result")
    }

    @Test
    fun markdownLanguageIsNamedMarkdown() {
        assertEquals("markdown", markdownLanguage.name)
        assertTrue(markdownLanguage.parser is MarkdownParser)
    }

    @Test
    fun commonmarkLanguageParsesParagraph() {
        val tree = commonmarkLanguage.parser.parse("hello")
        val result = treeToString(tree)
        assertTrue(
            result.contains("Document"),
            "Expected Document in: $result"
        )
        assertTrue(
            result.contains("Paragraph"),
            "Expected Paragraph in: $result"
        )
    }

    @Test
    fun markdownLanguageParsesHeading() {
        val tree = markdownLanguage.parser.parse("# Hello")
        val result = treeToString(tree)
        assertTrue(
            result.contains("ATXHeading1"),
            "Expected ATXHeading1 in: $result"
        )
    }

    @Test
    fun markdownLanguageParsesGfmTable() {
        val input = "| a | b |\n| - | - |\n| c | d |"
        val tree = markdownLanguage.parser.parse(input)
        val result = treeToString(tree)
        assertTrue(
            result.contains("Table"),
            "Expected Table in: $result"
        )
    }

    @Test
    fun markdownSupportInstallsItsKeymap() {
        val support = markdown()
        assertEquals("markdown", support.language.name)
        val state = EditorState.create(EditorStateConfig(extensions = support.extension))
        assertTrue(
            state.facet(keymap).any {
                it.key == "Enter" &&
                    it.run === insertNewlineContinueMarkup
            }
        )
    }

    @Test
    fun markdownSupportWithoutKeymap() {
        val support = markdown(MarkdownSupportConfig(addKeymap = false))
        val state = EditorState.create(EditorStateConfig(extensions = support.extension))
        assertTrue(state.facet(keymap).none { it.run === insertNewlineContinueMarkup })
    }

    @Test
    fun markdownKeymapIsNotEmpty() {
        assertTrue(
            markdownKeymap.isNotEmpty(),
            "markdownKeymap should not be empty"
        )
    }

    @Test
    fun isHeadingDetectsHeadings() {
        val tree = commonmarkLanguage.parser.parse("# Hello")
        var foundHeading = false
        tree.iterate(
            com.monkopedia.kodemirror.lezer.common.IterateSpec(
                enter = { nodeRef ->
                    val level = isHeading(nodeRef.type)
                    if (level != null) {
                        foundHeading = true
                    }
                    null
                }
            )
        )
        assertTrue(foundHeading, "Should detect heading in tree")
    }

    @Test
    fun isListDetectsLists() {
        val tree = commonmarkLanguage.parser.parse("- item")
        var foundList = false
        tree.iterate(
            com.monkopedia.kodemirror.lezer.common.IterateSpec(
                enter = { nodeRef ->
                    if (isList(nodeRef.type)) {
                        foundList = true
                    }
                    null
                }
            )
        )
        assertTrue(foundList, "Should detect list in tree")
    }
}
