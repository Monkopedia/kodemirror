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

import com.monkopedia.kodemirror.language.Language
import com.monkopedia.kodemirror.lezer.markdown.MarkdownExtension
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * The 0.3.x `MarkdownSupportConfig` members a binary compiled against 0.3.x links to (#464). They
 * are hidden from source, so only reflection can call them.
 */
class MarkdownSupportConfigBinaryCompatTest {
    private val params = arrayOf(
        Language::class.java,
        Function1::class.java,
        Boolean::class.javaPrimitiveType,
        Language::class.java,
        MarkdownExtension::class.java
    )

    @Test
    fun oldConstructorLeavesHtmlTagLanguageUnset() {
        val config = MarkdownSupportConfig::class.java.getConstructor(*params)
            .newInstance(null, null, false, commonmarkLanguage, null)
        assertEquals(false, config.addKeymap)
        assertEquals(null, config.htmlTagLanguage)
    }

    @Test
    fun oldCopyKeepsHtmlTagLanguage() {
        val htmlTag = markdown().let { MarkdownSupportConfig(htmlTagLanguage = it) }
        val copy = MarkdownSupportConfig::class.java.getMethod("copy", *params)
            .invoke(htmlTag, null, null, false, commonmarkLanguage, null) as MarkdownSupportConfig
        assertEquals(false, copy.addKeymap)
        assertSame(htmlTag.htmlTagLanguage, copy.htmlTagLanguage)
    }

    @Test
    fun oldCopyKeepsTheNewerFields() {
        // #596's fields survive a 0.3.x-shaped copy.
        val original =
            MarkdownSupportConfig(codeLanguageDescriptions = emptyList(), completeHTMLTags = false)
        val copy = MarkdownSupportConfig::class.java.getMethod("copy", *params)
            .invoke(original, null, null, true, commonmarkLanguage, null) as MarkdownSupportConfig
        assertEquals(emptyList(), copy.codeLanguageDescriptions)
        assertEquals(false, copy.completeHTMLTags)
    }
}
