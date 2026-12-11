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
package com.monkopedia.kodemirror.lang.html

import com.monkopedia.kodemirror.autocomplete.CompletionConfig
import com.monkopedia.kodemirror.autocomplete.autocompletion
import com.monkopedia.kodemirror.lang.css.cssLanguage
import com.monkopedia.kodemirror.lang.javascript.javascriptLanguage
import com.monkopedia.kodemirror.lang.javascript.jsxLanguage
import com.monkopedia.kodemirror.lang.javascript.tsxLanguage
import com.monkopedia.kodemirror.lang.javascript.typescriptLanguage
import com.monkopedia.kodemirror.language.CommentTokens
import com.monkopedia.kodemirror.language.FoldRange
import com.monkopedia.kodemirror.language.LRLanguage
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.language.bracketMatchingHandle
import com.monkopedia.kodemirror.language.commentTokens
import com.monkopedia.kodemirror.language.foldNodeProp
import com.monkopedia.kodemirror.language.indentNodeProp
import com.monkopedia.kodemirror.lezer.lr.LRParser
import com.monkopedia.kodemirror.lezer.lr.ParserConfig
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.jsRegex

// The HTML parser with highlighting, indentation, folding and bracket props, before nesting
// (upstream's `htmlPlain`).
private val htmlPlainParser: LRParser = htmlParser.configure(
    ParserConfig(
        props = listOf(
            bracketMatchingHandle.add { type ->
                if (type.name == "OpenTag" || type.name == "CloseTag") {
                    { node -> node.getChild("TagName") }
                } else {
                    null
                }
            },
            indentNodeProp.add { type ->
                when (type.name) {
                    "Element" -> { cx ->
                        val match = jsRegex("""^(\s*)(<\/)?""").find(cx.textAfter)
                        val matchLen = match?.value?.length ?: 0
                        if (DocPos(cx.node.to) <= cx.pos + matchLen) {
                            cx.continueAt()
                        } else {
                            val hasClosing = match?.groupValues?.get(2)?.isNotEmpty() == true
                            cx.lineIndent(DocPos(cx.node.from)) + if (hasClosing) 0 else cx.unit
                        }
                    }
                    "OpenTag", "CloseTag", "SelfClosingTag" -> { cx ->
                        cx.column(cx.node.from) + cx.unit
                    }
                    "Document" -> { cx ->
                        val wsMatch = jsRegex("""\s*""").find(cx.textAfter)
                        val wsLen = wsMatch?.value?.length ?: 0
                        if (cx.pos + wsLen < DocPos(cx.node.to)) {
                            cx.continueAt()
                        } else {
                            var endElt = cx.node
                            while (true) {
                                val last = endElt.lastChild ?: break
                                if (last.name != "Element" || last.to != endElt.to) break
                                endElt = last
                            }
                            val close = endElt.lastChild
                            if (endElt !== cx.node &&
                                (
                                    close == null ||
                                        (
                                            close.name != "CloseTag" &&
                                                close.name != "SelfClosingTag"
                                            )
                                    )
                            ) {
                                cx.lineIndent(DocPos(endElt.from)) + cx.unit
                            } else {
                                null
                            }
                        }
                    }
                    else -> null
                }
            },
            foldNodeProp.add { type ->
                when (type.name) {
                    "Element" -> { node, _ ->
                        val first = node.firstChild ?: return@add null
                        if (first.name != "OpenTag") return@add null
                        val last = node.lastChild ?: return@add null
                        val to = if (last.name == "CloseTag") last.from else node.to
                        FoldRange(DocPos(first.to), DocPos(to))
                    }
                    else -> null
                }
            }
        )
    )
)

private val jsonParser = (javascriptLanguage.parser as LRParser).configure(
    ParserConfig(top = "SingleExpression")
)

private val ecmaScriptType =
    Regex("^(?:text|application)/(?:x-)?(?:java|ecma)script$|^module$|^$", RegexOption.IGNORE_CASE)
private val jsonScriptType =
    Regex("^(importmap|speculationrules|application/(.+\\+)?json)$", RegexOption.IGNORE_CASE)
private val cssStyleType = Regex("^(text/)?(x-)?(stylesheet|css)$", RegexOption.IGNORE_CASE)

/**
 * The languages `htmlLanguage` nests in `script` and `style` elements, chosen by `type` and
 * `lang` as in `@codemirror/lang-html`.
 */
private val defaultNesting = listOf(
    NestedLanguage("script", typescriptLanguage.parser) {
        it["type"] == "text/typescript" ||
            it["lang"] == "ts"
    },
    NestedLanguage("script", jsxLanguage.parser) {
        it["type"] == "text/babel" ||
            it["type"] == "text/jsx"
    },
    NestedLanguage("script", tsxLanguage.parser) { it["type"] == "text/typescript-jsx" },
    NestedLanguage("script", jsonParser) {
        jsonScriptType.containsMatchIn(it["type"] ?: "undefined")
    },
    NestedLanguage("script", javascriptLanguage.parser) { attrs ->
        val type = attrs["type"]
        type.isNullOrEmpty() || ecmaScriptType.containsMatchIn(type)
    },
    NestedLanguage("style", cssLanguage.parser) { attrs ->
        val lang = attrs["lang"]
        val type = attrs["type"]
        (lang.isNullOrEmpty() || lang == "css") &&
            (type.isNullOrEmpty() || cssStyleType.containsMatchIn(type))
    }
)

private val eventAttributes = (
    "beforeunload copy cut dragstart dragover dragleave dragenter dragend " +
        "drag paste focus blur change click load mousedown mouseenter mouseleave " +
        "mouseup keydown keyup resize scroll unload"
    ).split(" ").map { "on$it" }

/** `style` attributes as CSS declarations, and event-handler attributes as JavaScript. */
private val defaultAttrs = listOf(
    NestedAttribute(
        "style",
        (cssLanguage.parser as LRParser).configure(ParserConfig(top = "Styles"))
    )
) + eventAttributes.map { NestedAttribute(it, javascriptLanguage.parser) }

/**
 * A language provider based on the Lezer HTML parser, extended with highlighting and indentation
 * information, and with JavaScript and CSS parsing in `script` and `style` elements and in
 * event-handler and `style` attributes.
 */
val htmlLanguage: LRLanguage = LRLanguage.define(
    parser = htmlPlainParser.configure(
        ParserConfig(wrap = configureNesting(defaultNesting, defaultAttrs))
    ),
    name = "html",
    languageData = mapOf(
        "indentOnInput" to Regex("""^\s*<\/\w+\W$"""),
        "wordChars" to "-_"
    )
)

/**
 * HTML language support with autocompletion and auto-closing tags.
 *
 * @param config Optional completion configuration for extending the
 *   default HTML schema with additional tags or attributes.
 * @param selfClosingTags Whether to include [autoCloseTags] support
 *   (enabled by default).
 * @param nestedLanguages Languages to nest in elements, tried before the default `script` and
 *   `style` languages.
 * @param nestedAttributes Languages to nest in attribute values, tried before the default `style`
 *   and event-handler attributes.
 */
fun html(
    config: HtmlCompletionConfig = HtmlCompletionConfig(),
    selfClosingTags: Boolean = true,
    nestedLanguages: List<NestedLanguage> = emptyList(),
    nestedAttributes: List<NestedAttribute> = emptyList()
): LanguageSupport {
    val support = mutableListOf<Extension>(
        commentTokens.of(
            CommentTokens(
                block = CommentTokens.BlockComment("<!--", "-->")
            )
        ),
        autocompletion(
            CompletionConfig(override = listOf(htmlCompletionSourceWith(config)))
        )
    )
    if (selfClosingTags) support.add(autoCloseTags)

    val language = if (nestedLanguages.isEmpty() && nestedAttributes.isEmpty()) {
        htmlLanguage
    } else {
        LRLanguage.define(
            parser = htmlPlainParser.configure(
                ParserConfig(
                    wrap = configureNesting(
                        nestedLanguages + defaultNesting,
                        nestedAttributes + defaultAttrs
                    )
                )
            ),
            name = "html"
        )
    }
    return LanguageSupport(language, support = ExtensionList(support))
}
