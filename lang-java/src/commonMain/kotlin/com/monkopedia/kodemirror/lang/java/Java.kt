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
package com.monkopedia.kodemirror.lang.java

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
import com.monkopedia.kodemirror.lezer.lr.ParserConfig
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.jsRegex
/**
 * A language provider based on the Lezer Java parser, extended with
 * highlighting and indentation information.
 */
val javaLanguage: LRLanguage = LRLanguage.define(
    parser = javaParser.configure(
        ParserConfig(
            props = listOf(
                indentNodeProp.add { type ->
                    when {
                        type.name == "IfStatement" ->
                            continuedIndent(except = jsRegex("""^\s*(\{|else\b)"""))
                        type.name == "TryStatement" ->
                            continuedIndent(except = jsRegex("""^\s*(\{|catch|finally)\b"""))
                        type.name == "LabeledStatement" -> flatIndent
                        type.name == "SwitchBlock" -> { cx ->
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
                        type.name == "BlockComment" -> { _ -> null }
                        type.`is`("Statement") ->
                            continuedIndent(except = Regex("""^\{"""))
                        else -> null
                    }
                },
                foldNodeProp.add { type ->
                    when (type.name) {
                        "Block", "SwitchBlock", "ClassBody",
                        "ElementValueArrayInitializer", "ModuleBody",
                        "EnumBody", "ConstructorBody", "InterfaceBody",
                        "ArrayInitializer" -> { node, _ -> foldInside(node) }
                        "BlockComment" -> { node, _ ->
                            if (node.to - node.from > 4) {
                                FoldRange(DocPos(node.from + 2), DocPos(node.to - 2))
                            } else {
                                null
                            }
                        }
                        else -> null
                    }
                }
            )
        )
    ),
    name = "java",
    languageData = mapOf(
        "indentOnInput" to Regex("""^\s*(?:case |default:|\{|\})$""")
    )
)

/**
 * Java language support.
 */
fun java(): LanguageSupport = LanguageSupport(
    javaLanguage,
    support = commentTokens.of(
        CommentTokens(
            line = "//",
            block = CommentTokens.BlockComment("/*", "*/")
        )
    )
)
