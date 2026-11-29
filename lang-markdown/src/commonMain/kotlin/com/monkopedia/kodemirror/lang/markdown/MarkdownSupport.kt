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

import com.monkopedia.kodemirror.lang.html.html
import com.monkopedia.kodemirror.lang.html.htmlLanguage
import com.monkopedia.kodemirror.language.LRLanguage
import com.monkopedia.kodemirror.language.Language
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.lezer.common.Parser
import com.monkopedia.kodemirror.lezer.lr.LRParser
import com.monkopedia.kodemirror.lezer.lr.ParserConfig
import com.monkopedia.kodemirror.lezer.markdown.MarkdownExtension
import com.monkopedia.kodemirror.lezer.markdown.MarkdownParser
import com.monkopedia.kodemirror.lezer.markdown.ParseCodeConfig
import com.monkopedia.kodemirror.lezer.markdown.markdownExtensionOf
import com.monkopedia.kodemirror.lezer.markdown.parseCode
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.Prec
import com.monkopedia.kodemirror.view.KeyBinding
import com.monkopedia.kodemirror.view.keymap

val markdownKeymap: List<KeyBinding> = listOf(
    KeyBinding(key = "Enter", run = insertNewlineContinueMarkup),
    KeyBinding(key = "Backspace", run = deleteMarkupBackward)
)

/**
 * Upstream's `htmlNoMatch`, `html({matchClosingTags: false})`: HTML whose close tags need not
 * match their open tags, since an HTML block or inline tag in Markdown is usually a fragment.
 */
private val htmlNoMatch: LanguageSupport by lazy {
    LanguageSupport(
        LRLanguage.define(
            (htmlLanguage.parser as LRParser).configure(ParserConfig(dialect = "noMatch")),
            name = "html"
        ),
        html().support
    )
}

/**
 * @param htmlTagLanguage The language HTML blocks and inline tags are parsed with, and whose
 *   support extensions are included. Defaults to HTML without close-tag matching.
 */
data class MarkdownSupportConfig(
    val defaultCodeLanguage: Language? = null,
    val codeLanguages: ((info: String) -> Language?)? = null,
    val addKeymap: Boolean = true,
    val base: Language = commonmarkLanguage,
    val extensions: MarkdownExtension? = null,
    val htmlTagLanguage: LanguageSupport? = null
) {
    /** The 0.3.x constructor, kept for binary compatibility. */
    @Deprecated("Binary compatibility with 0.3.x", level = DeprecationLevel.HIDDEN)
    constructor(
        defaultCodeLanguage: Language? = null,
        codeLanguages: ((info: String) -> Language?)? = null,
        addKeymap: Boolean = true,
        base: Language = commonmarkLanguage,
        extensions: MarkdownExtension? = null
    ) : this(defaultCodeLanguage, codeLanguages, addKeymap, base, extensions, null)

    /** The 0.3.x `copy`, kept for binary compatibility. It keeps [htmlTagLanguage]. */
    @Deprecated("Binary compatibility with 0.3.x", level = DeprecationLevel.HIDDEN)
    fun copy(
        defaultCodeLanguage: Language? = this.defaultCodeLanguage,
        codeLanguages: ((info: String) -> Language?)? = this.codeLanguages,
        addKeymap: Boolean = this.addKeymap,
        base: Language = this.base,
        extensions: MarkdownExtension? = this.extensions
    ): MarkdownSupportConfig = MarkdownSupportConfig(
        defaultCodeLanguage,
        codeLanguages,
        addKeymap,
        base,
        extensions,
        htmlTagLanguage
    )
}

private val leadingNonSpace = Regex("""^\S*""")

/**
 * Upstream's `getCodeParser`: the info string is cut at its first whitespace before
 * [languages] is asked, and anything it does not find falls back to [defaultLanguage].
 */
private fun getCodeParser(
    languages: ((String) -> Language?)?,
    defaultLanguage: Language?
): (String) -> Parser? = { info ->
    val found = if (info.isNotEmpty() && languages != null) {
        languages(leadingNonSpace.find(info)?.value ?: "")
    } else {
        null
    }
    found?.parser ?: defaultLanguage?.parser
}

fun markdown(config: MarkdownSupportConfig = MarkdownSupportConfig()): LanguageSupport {
    val parser = config.base.parser
    require(parser is MarkdownParser) {
        "Base parser provided to `markdown` should be a Markdown parser"
    }

    val extensions = mutableListOf<MarkdownExtension>()
    if (config.extensions != null) extensions.add(config.extensions)

    val htmlTagLanguage = config.htmlTagLanguage ?: htmlNoMatch
    val support = mutableListOf<Extension>()
    htmlTagLanguage.support?.let { support.add(it) }
    support.add(headerIndent)

    val codeParser: ((String) -> Parser?)? =
        if (config.codeLanguages != null || config.defaultCodeLanguage != null) {
            getCodeParser(config.codeLanguages, config.defaultCodeLanguage)
        } else {
            null
        }

    extensions.add(
        parseCode(
            ParseCodeConfig(codeParser = codeParser, htmlParser = htmlTagLanguage.language.parser)
        )
    )

    if (config.addKeymap) {
        support.add(Prec.high(keymap.of(markdownKeymap)))
    }

    val allExtensions = if (extensions.size == 1) {
        extensions[0]
    } else {
        markdownExtensionOf(*extensions.toTypedArray())
    }

    val lang = mkLang(parser.configure(allExtensions))
    return LanguageSupport(lang, ExtensionList(support))
}
