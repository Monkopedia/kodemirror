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
package com.monkopedia.kodemirror.lang.liquid

import com.monkopedia.kodemirror.autocomplete.CompletionConfig
import com.monkopedia.kodemirror.autocomplete.autocompletion
import com.monkopedia.kodemirror.lang.html.html
import com.monkopedia.kodemirror.language.FoldRange
import com.monkopedia.kodemirror.language.LRLanguage
import com.monkopedia.kodemirror.language.Language
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.language.TreeIndentContext
import com.monkopedia.kodemirror.language.delimitedIndent
import com.monkopedia.kodemirror.language.foldNodeProp
import com.monkopedia.kodemirror.language.indentNodeProp
import com.monkopedia.kodemirror.lezer.common.NestedParse
import com.monkopedia.kodemirror.lezer.common.ParseOverlay
import com.monkopedia.kodemirror.lezer.common.ParseOverlayMatch
import com.monkopedia.kodemirror.lezer.common.SyntaxNodeRef
import com.monkopedia.kodemirror.lezer.common.parseMixed
import com.monkopedia.kodemirror.lezer.lr.ParserConfig
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.jsRegex
private fun directiveIndent(except: Regex): (TreeIndentContext) -> Int? = { context ->
    val back = except.containsMatchIn(context.textAfter)
    context.lineIndent(DocPos(context.node.from)) + (if (back) 0 else context.unit)
}

/**
 * The Liquid tag language (without HTML wrapping).
 */
val liquidTagLanguage: LRLanguage = LRLanguage.define(
    parser = liquidParser.configure(
        ParserConfig(
            props = listOf(
                liquidHighlighting,
                indentNodeProp.add { type ->
                    when (type.name) {
                        "Tag" -> delimitedIndent(closing = "%}")
                        "UnlessDirective", "ForDirective", "TablerowDirective",
                        "CaptureDirective" ->
                            directiveIndent(jsRegex("""^\s*(\{%-?\s*)?end\w"""))
                        "IfDirective" ->
                            directiveIndent(jsRegex("""^\s*(\{%-?\s*)?(endif|else|elsif)\b"""))
                        "CaseDirective" ->
                            directiveIndent(jsRegex("""^\s*(\{%-?\s*)?(endcase|when)\b"""))
                        else -> null
                    }
                },
                foldNodeProp.add { type ->
                    when (type.name) {
                        "UnlessDirective", "ForDirective", "TablerowDirective",
                        "CaptureDirective", "IfDirective", "CaseDirective",
                        "RawDirective", "Comment" ->
                            { tree, _ ->
                                val first = tree.firstChild ?: return@add null
                                if (first.name != "Tag") return@add null
                                val last = tree.lastChild ?: return@add null
                                val to = if (last.name == "EndTag") last.from else tree.to
                                FoldRange(DocPos(first.to), DocPos(to))
                            }
                        else -> null
                    }
                }
            )
        )
    ),
    name = "liquid",
    languageData = mapOf(
        "indentOnInput" to Regex("""^\s*\{%-?\s*(?:end|elsif|else|when|)$""")
    )
)

private val baseHTML = html()

/**
 * Create a Liquid language configured to overlay HTML parsing on Text/RawText nodes.
 */
fun makeLiquid(baseLanguage: Language): LRLanguage {
    val wrap = parseMixed { node: SyntaxNodeRef, _ ->
        if (node.type.isTop) {
            NestedParse(
                parser = baseLanguage.parser,
                overlay = ParseOverlay.Predicate { child: SyntaxNodeRef ->
                    if (child.name == "Text" || child.name == "RawText") {
                        ParseOverlayMatch.FullNode
                    } else {
                        null
                    }
                }
            )
        } else {
            null
        }
    }
    return liquidTagLanguage.configure(ParserConfig(wrap = wrap), "liquid")
}

/**
 * A language provider for Liquid templates.
 */
val liquidLanguage: LRLanguage = makeLiquid(baseHTML.language)

/**
 * Liquid template support.
 *
 * @param config Optional configuration for completion behaviour.
 * @param base Optional base HTML language support to use (defaults to [html]).
 */
fun liquid(
    config: LiquidCompletionConfig = LiquidCompletionConfig(),
    base: LanguageSupport = baseHTML
): LanguageSupport {
    val lang = if (base.language == baseHTML.language) liquidLanguage else makeLiquid(base.language)
    val extensions = mutableListOf<Extension>()
    base.support?.let { extensions.add(it) }
    extensions.add(
        base.language.data.of(mapOf("closeBrackets" to mapOf("brackets" to listOf("{"))))
    )
    extensions.add(
        autocompletion(
            CompletionConfig(override = listOf(liquidCompletionSource(config)))
        )
    )
    return LanguageSupport(
        lang,
        support = ExtensionList(extensions)
    )
}
