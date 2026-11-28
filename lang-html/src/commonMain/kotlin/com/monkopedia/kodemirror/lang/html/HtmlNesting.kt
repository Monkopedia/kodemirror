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

import com.monkopedia.kodemirror.lezer.common.Input
import com.monkopedia.kodemirror.lezer.common.NestedParse
import com.monkopedia.kodemirror.lezer.common.ParseOverlay
import com.monkopedia.kodemirror.lezer.common.ParseWrapper
import com.monkopedia.kodemirror.lezer.common.Parser
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.lezer.common.SyntaxNodeRef
import com.monkopedia.kodemirror.lezer.common.TextRange
import com.monkopedia.kodemirror.lezer.common.TreeCursor
import com.monkopedia.kodemirror.lezer.common.parseMixed

/**
 * A language to parse the content of [tag] elements with. When [attrs] is given, it is called
 * with the element's attributes (name to unquoted value) and must return true for [parser] to be
 * used. `script`, `style` and `textarea` contents are parsed as their whole text; any other tag's
 * content is parsed as an overlay between its open and close tags.
 */
data class NestedLanguage(
    val tag: String,
    val parser: Parser,
    val attrs: ((Map<String, String>) -> Boolean)? = null
)

/**
 * A language to parse the value of attributes called [name] with, optionally only on elements
 * named [tagName].
 */
data class NestedAttribute(val name: String, val parser: Parser, val tagName: String? = null)

/**
 * `@lezer/html`'s `configureNesting`: a parse wrapper that parses `script`, `style` and
 * `textarea` content, other tags listed in [tags], and the attribute values listed in
 * [attributes] with the given languages. The first matching entry wins.
 */
fun configureNesting(
    tags: List<NestedLanguage> = emptyList(),
    attributes: List<NestedAttribute> = emptyList()
): ParseWrapper {
    val script = tags.filter { it.tag == "script" }
    val style = tags.filter { it.tag == "style" }
    val textarea = tags.filter { it.tag == "textarea" }
    val other = tags.filter { it.tag != "script" && it.tag != "style" && it.tag != "textarea" }
    val attrs = if (attributes.isEmpty()) null else attributes.groupBy { it.name }

    return parseMixed { ref, input ->
        when (ref.name) {
            "ScriptText" -> return@parseMixed maybeNest(ref, input, script)
            "StyleText" -> return@parseMixed maybeNest(ref, input, style)
            "TextareaText" -> return@parseMixed maybeNest(ref, input, textarea)
        }

        if (ref.name == "Element" && other.isNotEmpty()) {
            val n = ref.node
            val open = n.firstChild
            val tagName = open?.let { findTagName(it, input) }
            if (open != null && tagName != null) {
                var elementAttrs: Map<String, String>? = null
                for (tag in other) {
                    if (tag.tag != tagName) continue
                    if (tag.attrs != null &&
                        !tag.attrs.invoke(
                            elementAttrs ?: getAttrs(open, input).also { elementAttrs = it }
                        )
                    ) {
                        continue
                    }
                    val close = n.lastChild ?: continue
                    val to = if (close.name == "CloseTag") close.from else n.to
                    if (to > open.to) {
                        return@parseMixed NestedParse(
                            tag.parser,
                            overlay = ParseOverlay.Ranges(listOf(TextRange(open.to, to)))
                        )
                    }
                }
            }
        }

        if (attrs != null && ref.name == "Attribute") {
            val n = ref.node
            val nameNode = n.firstChild
            if (nameNode != null) {
                val matches = attrs[input.read(nameNode.from, nameNode.to)]
                if (matches != null) {
                    for (attr in matches) {
                        if (attr.tagName != null) {
                            val parentOpen = n.parent
                            if (parentOpen == null ||
                                attr.tagName != findTagName(parentOpen, input)
                            ) {
                                continue
                            }
                        }
                        val value = n.lastChild ?: continue
                        if (value.name == "AttributeValue") {
                            val from = value.from + 1
                            // Upstream also tests `last.isError` here to keep an unclosed value's
                            // last character, but a SyntaxNode has no such property, so it always
                            // trims the closing quote's position. That is what is ported.
                            val to = value.to - 1
                            if (to > from) {
                                return@parseMixed NestedParse(
                                    attr.parser,
                                    overlay = ParseOverlay.Ranges(listOf(TextRange(from, to))),
                                    bracketed = true
                                )
                            }
                        } else if (value.name == "UnquotedAttributeValue") {
                            return@parseMixed NestedParse(
                                attr.parser,
                                overlay = ParseOverlay.Ranges(
                                    listOf(TextRange(value.from, value.to))
                                )
                            )
                        }
                    }
                }
            }
        }
        null
    }
}

private val SyntaxNodeRef.node: SyntaxNode
    get() = (this as TreeCursor).node

private fun getAttrs(openTag: SyntaxNode, input: Input): Map<String, String> {
    val attrs = mutableMapOf<String, String>()
    for (att in openTag.getChildren("Attribute")) {
        val name = att.getChild("AttributeName") ?: continue
        val value = att.getChild("AttributeValue") ?: att.getChild("UnquotedAttributeValue")
        attrs[input.read(name.from, name.to)] = when {
            value == null -> ""
            value.name == "AttributeValue" -> input.read(value.from + 1, value.to - 1)
            else -> input.read(value.from, value.to)
        }
    }
    return attrs
}

private fun findTagName(openTag: SyntaxNode, input: Input): String {
    val tagName = openTag.getChild("TagName")
    return if (tagName != null) input.read(tagName.from, tagName.to) else " "
}

/** The attributes of the element whose text [ref] is (none if it has no open tag). */
private fun openTagAttrs(ref: SyntaxNodeRef, input: Input): Map<String, String> =
    ref.node.parent?.firstChild?.let { getAttrs(it, input) } ?: emptyMap()

/** `script`, `style` or `textarea` content: the first entry whose [NestedLanguage.attrs] match. */
private fun maybeNest(ref: SyntaxNodeRef, input: Input, tags: List<NestedLanguage>): NestedParse? {
    var attrs: Map<String, String>? = null
    for (tag in tags) {
        val matches = tag.attrs == null ||
            tag.attrs.invoke(attrs ?: openTagAttrs(ref, input).also { attrs = it })
        if (matches) return NestedParse(tag.parser, bracketed = true)
    }
    return null
}
