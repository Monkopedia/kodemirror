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
package com.monkopedia.kodemirror.lang.javascript

import com.monkopedia.kodemirror.autocomplete.CompletionConfig
import com.monkopedia.kodemirror.autocomplete.autocompletion
import com.monkopedia.kodemirror.autocomplete.completeFromList
import com.monkopedia.kodemirror.language.CommentTokens
import com.monkopedia.kodemirror.language.FoldRange
import com.monkopedia.kodemirror.language.LRLanguage
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.language.commentTokens
import com.monkopedia.kodemirror.language.continuedIndent
import com.monkopedia.kodemirror.language.delimitedIndent
import com.monkopedia.kodemirror.language.flatIndent
import com.monkopedia.kodemirror.language.foldInside
import com.monkopedia.kodemirror.language.foldNodeProp
import com.monkopedia.kodemirror.language.getIndentUnit
import com.monkopedia.kodemirror.language.indentNodeProp
import com.monkopedia.kodemirror.lezer.common.NodePropSource
import com.monkopedia.kodemirror.lezer.lr.ParserConfig
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.jsRegex
private val jsIndentProp: NodePropSource<*> = indentNodeProp.add { type ->
    when {
        type.name == "IfStatement" ->
            continuedIndent(except = jsRegex("""^\s*(\{|else\b)"""))
        type.name == "TryStatement" ->
            continuedIndent(except = jsRegex("""^\s*(\{|catch\b|finally\b)"""))
        type.name == "LabeledStatement" -> flatIndent
        type.name == "SwitchBody" -> { cx ->
            val after = cx.textAfter
            val closed = jsRegex("""^\s*\}""").containsMatchIn(after)
            val isCase =
                jsRegex("""^\s*(case|default)\b""").containsMatchIn(after)
            val unit = getIndentUnit(cx.state)
            cx.baseIndent + (
                if (closed) {
                    0
                } else if (isCase) {
                    1
                } else {
                    2
                }
                ) * unit
        }
        type.name == "Block" -> delimitedIndent(closing = "}")
        type.name == "ArrowFunction" -> { cx -> cx.baseIndent + cx.unit }
        type.name == "TemplateString" || type.name == "BlockComment" ->
            { _ -> null }
        type.name == "JSXElement" -> { cx ->
            val closed = jsRegex("""^\s*</""").containsMatchIn(cx.textAfter)
            cx.lineIndent(DocPos(cx.node.from)) + if (closed) 0 else cx.unit
        }
        type.name == "JSXEscape" -> { cx ->
            val closed = jsRegex("""\s*\}""").containsMatchIn(cx.textAfter)
            cx.lineIndent(DocPos(cx.node.from)) + if (closed) 0 else cx.unit
        }
        type.name == "JSXOpenTag" || type.name == "JSXSelfClosingTag" -> { cx ->
            cx.column(cx.node.from) + cx.unit
        }
        type.`is`("Statement") || type.name == "Property" ->
            continuedIndent(except = jsRegex("""^\s*\{"""))
        else -> null
    }
}

private val jsFoldProp: NodePropSource<*> = foldNodeProp.add { type ->
    when (type.name) {
        "Block", "ClassBody", "SwitchBody", "EnumBody",
        "ObjectExpression", "ArrayExpression",
        "ObjectType" ->
            { node, _ -> foldInside(node) }
        "BlockComment" -> { node, _ ->
            if (node.to - node.from > 4) {
                FoldRange(DocPos(node.from + 2), DocPos(node.to - 2))
            } else {
                null
            }
        }
        "JSXElement" -> { node, _ ->
            val open = node.firstChild ?: return@add null
            if (open.name == "JSXSelfClosingTag") return@add null
            val close = node.lastChild ?: return@add null
            val to = if (close.type.isError) node.to else close.from
            FoldRange(DocPos(open.to), DocPos(to))
        }
        "JSXSelfClosingTag", "JSXOpenTag" -> { node, _ ->
            val name = node.firstChild?.nextSibling
            val close = node.lastChild
            if (name == null || name.type.isError || close == null) {
                null
            } else {
                val to = if (close.type.isError) node.to else close.from
                FoldRange(DocPos(name.to), DocPos(to))
            }
        }
        else -> null
    }
}

private val jsProps = listOf(jsIndentProp, jsFoldProp)

private val jsLanguageData: Map<String, Any?> = mapOf(
    "closeBrackets" to mapOf("brackets" to listOf("(", "[", "{", "'", "\"", "`")),
    "indentOnInput" to Regex("""^\s*(?:case |default:|\{|\}|<\/)$"""),
    "wordChars" to "\$"
)

/**
 * A language provider based on the Lezer JavaScript parser, extended with
 * highlighting and indentation information.
 */
val javascriptLanguage: LRLanguage = LRLanguage.define(
    parser = jsParser.configure(ParserConfig(props = jsProps)),
    name = "javascript",
    languageData = jsLanguageData
)

/**
 * A language provider for TypeScript.
 */
val typescriptLanguage: LRLanguage = LRLanguage.define(
    parser = jsParser.configure(ParserConfig(props = jsProps, dialect = "ts")),
    name = "typescript",
    languageData = jsLanguageData
)

/**
 * Language provider for JSX.
 */
val jsxLanguage: LRLanguage = LRLanguage.define(
    parser = jsParser.configure(ParserConfig(props = jsProps, dialect = "jsx")),
    name = "jsx",
    languageData = jsLanguageData
)

/**
 * Language provider for JSX + TypeScript.
 */
val tsxLanguage: LRLanguage = LRLanguage.define(
    parser = jsParser.configure(ParserConfig(props = jsProps, dialect = "jsx ts")),
    name = "tsx",
    languageData = jsLanguageData
)

/**
 * JavaScript language support.
 *
 * @param jsx Enable JSX syntax support. When `true`, the returned
 *   language support also includes [autoCloseTags].
 * @param typescript Enable TypeScript syntax support. When `true`,
 *   TypeScript-specific [snippets][typescriptSnippets] are included.
 */
fun javascript(jsx: Boolean = false, typescript: Boolean = false): LanguageSupport {
    val lang = when {
        jsx && typescript -> tsxLanguage
        jsx -> jsxLanguage
        typescript -> typescriptLanguage
        else -> javascriptLanguage
    }

    val snippetList = if (typescript) typescriptSnippets else snippets
    val support = mutableListOf<Extension>(
        commentTokens.of(
            CommentTokens(
                line = "//",
                block = CommentTokens.BlockComment("/*", "*/")
            )
        ),
        autocompletion(
            CompletionConfig(
                override = listOf(
                    localCompletionSource,
                    completeFromList(snippetList)
                )
            )
        )
    )
    if (jsx) support.add(autoCloseTags())

    return LanguageSupport(lang, support = ExtensionList(support))
}
