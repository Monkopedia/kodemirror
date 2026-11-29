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

import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.language.syntaxTree
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.state.ChangeByRangeResult
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.Line
import com.monkopedia.kodemirror.state.Text
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.countColumn
import com.monkopedia.kodemirror.state.jsRegex
import com.monkopedia.kodemirror.view.EditorSession

// Ported from @codemirror/lang-markdown 6.5.0 `dist/index.js` 94-395 (#453).

private class Context(
    val node: SyntaxNode,
    val from: Int,
    val to: Int,
    val spaceBefore: String,
    val spaceAfter: String,
    val type: String,
    val item: SyntaxNode?
) {
    fun blank(maxWidth: Int?, trailing: Boolean = true): String {
        var result = spaceBefore + if (node.name == "Blockquote") ">" else ""
        if (maxWidth != null) {
            while (result.length < maxWidth) result += " "
            return result
        }
        for (i in to - from - result.length - spaceAfter.length downTo 1) result += " "
        return result + if (trailing) spaceAfter else ""
    }

    fun marker(doc: Text, add: Int): String {
        val number = if (node.name == "OrderedList") {
            (itemNumber(item!!, doc)!!.groupValues[2].toInt() + add).toString()
        } else {
            ""
        }
        return spaceBefore + number + type + spaceAfter
    }
}

private val blockquoteMarkup = Regex("^ *>( ?)")
private val orderedMarkup = Regex("^( *)\\d+([.)])( *)")
private val bulletMarkup = Regex("^( *)([-+*])( {1,4}\\[[ xX]\\])?( +)")

private fun getContext(node: SyntaxNode, doc: Text): List<Context> {
    val nodes = mutableListOf<SyntaxNode>()
    val context = mutableListOf<Context>()
    var cur: SyntaxNode? = node
    while (cur != null) {
        if (cur.name == "FencedCode") return context
        if (cur.name == "ListItem" || cur.name == "Blockquote") nodes += cur
        cur = cur.parent
    }
    for (i in nodes.indices.reversed()) {
        val n = nodes[i]
        val line = doc.lineAt(DocPos(n.from))
        val startPos = n.from - line.from.value
        val text = line.text.substring(startPos)
        val parentName = n.parent?.name
        var match: MatchResult? = null
        if (n.name == "Blockquote" && blockquoteMarkup.find(text).also { match = it } != null) {
            val m = match!!
            context +=
                Context(n, startPos, startPos + m.value.length, "", m.groupValues[1], ">", null)
        } else if (n.name == "ListItem" &&
            parentName == "OrderedList" &&
            orderedMarkup.find(text).also { match = it } != null
        ) {
            val m = match!!
            var after = m.groupValues[3]
            var len = m.value.length
            if (after.length >= 4) {
                after = after.substring(0, after.length - 4)
                len -= 4
            }
            context +=
                Context(
                    n.parent!!,
                    startPos,
                    startPos + len,
                    m.groupValues[1],
                    after,
                    m.groupValues[2],
                    n
                )
        } else if (n.name == "ListItem" &&
            parentName == "BulletList" &&
            bulletMarkup.find(text).also { match = it } != null
        ) {
            val m = match!!
            var after = m.groupValues[4]
            var len = m.value.length
            if (after.length > 4) {
                after = after.substring(0, after.length - 4)
                len -= 4
            }
            var type = m.groupValues[2]
            if (m.groupValues[3].isNotEmpty()) {
                type +=
                    m.groupValues[3].replaceFirst(Regex("[xX]"), " ")
            }
            context +=
                Context(n.parent!!, startPos, startPos + len, m.groupValues[1], after, type, n)
        }
    }
    return context
}

private val itemNumberRe = jsRegex("^(\\s*)(\\d+)(?=[.)])")

private fun itemNumber(item: SyntaxNode, doc: Text): MatchResult? = itemNumberRe.find(
    doc.sliceString(DocPos(item.from), DocPos(minOf(item.from + 10, doc.length)))
)

private fun renumberList(
    after: SyntaxNode,
    doc: Text,
    changes: MutableList<ChangeSpec>,
    offset: Int = 0
) {
    var prev = -1
    var node = after
    while (true) {
        if (node.name == "ListItem") {
            val m = itemNumber(node, doc)!!
            val number = m.groupValues[2].toInt()
            if (prev >= 0) {
                if (number != prev + 1) return
                changes += ChangeSpec.Single(
                    DocPos(node.from + m.groupValues[1].length),
                    DocPos(node.from + m.value.length),
                    InsertContent.StringContent((prev + 2 + offset).toString())
                )
            }
            prev = number
        }
        node = node.nextSibling ?: break
    }
}

/** Upstream's `normalizeIndent`: with a tab indent unit, rewrite leading blanks as tabs of width 4. */
private fun normalizeIndent(content: String, state: EditorState): String {
    val blank = content.takeWhile { it == ' ' || it == '\t' }.length
    if (blank == 0 || state.facet(indentUnit) != "\t") return content
    var i = countColumn(content, 4, blank)
    val space = StringBuilder()
    while (i > 0) {
        if (i >= 4) {
            space.append('\t')
            i -= 4
        } else {
            space.append(' ')
            i--
        }
    }
    return space.toString() + content.substring(blank)
}

/**
 * Whether the Markdown language is the innermost language at [pos], approximating upstream's
 * `markdownLanguage.isActiveAt`: the top node of the innermost tree layer at the position is the
 * document's own top node, so nested code and HTML regions do not count.
 */
private fun markdownActiveAt(state: EditorState, pos: Int, side: Int): Boolean {
    val tree: Tree = syntaxTree(state)
    var node: SyntaxNode? = tree.resolveInner(pos, side)
    while (node != null && !node.type.isTop) node = node.parent
    return node == null || node.type === tree.type
}

private val nonSpace = jsRegex("\\S")

/**
 * Returns a command like [insertNewlineContinueMarkup], allowing further configuration. When
 * [nonTightLists] is false, pressing Enter on an empty list item always removes a level of
 * markup instead of turning a tight two-item list into a non-tight one. Matches upstream's
 * `insertNewlineContinueMarkupCommand({nonTightLists})`.
 */
fun insertNewlineContinueMarkupCommand(nonTightLists: Boolean = true): (EditorSession) -> Boolean =
    { view ->
        val state = view.state
        val tree = syntaxTree(state)
        val doc = state.doc
        var dont = false
        val spec = state.changeByRange { range ->
            if (!range.empty ||
                !markdownActiveAt(state, range.from.value, -1) &&
                !markdownActiveAt(state, range.from.value, 1)
            ) {
                dont = true
                return@changeByRange ChangeByRangeResult(range)
            }
            val pos = range.from.value
            val line = doc.lineAt(range.from)
            val lineFrom = line.from.value
            val context = getContext(tree.resolveInner(pos, -1), doc).toMutableList()
            while (context.isNotEmpty() &&
                context.last().from > pos - lineFrom
            ) {
                context.removeAt(context.lastIndex)
            }
            if (context.isEmpty()) {
                dont = true
                return@changeByRange ChangeByRangeResult(range)
            }
            val inner = context.last()
            if (inner.to - inner.spaceAfter.length > pos - lineFrom) {
                dont = true
                return@changeByRange ChangeByRangeResult(range)
            }
            val emptyLine = pos >= inner.to - inner.spaceAfter.length &&
                !nonSpace.containsMatchIn(line.text.substring(minOf(inner.to, line.text.length)))
            // Empty line in list
            if (inner.item != null && emptyLine) {
                val first = inner.node.firstChild!!
                val second = inner.node.getChild("ListItem", "ListItem")
                // Not second item or blank line before: delete a level of markup
                if (first.to >= pos ||
                    second != null &&
                    second.to < pos ||
                    lineFrom > 0 &&
                    !jsRegex("[^\\s>]").containsMatchIn(doc.lineAt(DocPos(lineFrom - 1)).text) ||
                    !nonTightLists
                ) {
                    val next = if (context.size > 1) context[context.size - 2] else null
                    val delTo: Int
                    var insert = ""
                    if (next?.item != null) { // Re-add marker for the list at the next level
                        delTo = lineFrom + next.from
                        insert = next.marker(doc, 1)
                    } else {
                        delTo = lineFrom + (next?.to ?: 0)
                    }
                    val changes = mutableListOf<ChangeSpec>(
                        ChangeSpec.Single(
                            DocPos(delTo),
                            DocPos(pos),
                            InsertContent.StringContent(insert)
                        )
                    )
                    if (inner.node.name == "OrderedList") renumberList(inner.item, doc, changes, -2)
                    if (next != null &&
                        next.node.name == "OrderedList"
                    ) {
                        renumberList(next.item!!, doc, changes)
                    }
                    return@changeByRange ChangeByRangeResult(
                        EditorSelection.cursor(DocPos(delTo + insert.length)),
                        ChangeSpec.Multi(changes)
                    )
                } else { // Move second item down, making tight two-item list non-tight
                    val insert = blankLine(context, state, line)
                    return@changeByRange ChangeByRangeResult(
                        EditorSelection.cursor(DocPos(pos + insert.length + 1)),
                        ChangeSpec.Single(
                            line.from,
                            insert = InsertContent.StringContent(
                                insert + state.lineBreak
                            )
                        )
                    )
                }
            }
            if (inner.node.name == "Blockquote" && emptyLine && lineFrom > 0) {
                val prevLine = doc.lineAt(DocPos(lineFrom - 1))
                val quoted = jsRegex(">\\s*\$").find(prevLine.text)
                // Two aligned empty quoted lines in a row
                if (quoted != null && quoted.range.first == inner.from) {
                    val changes = state.changes(
                        ChangeSpec.Multi(
                            listOf(
                                ChangeSpec.Single(
                                    DocPos(prevLine.from.value + quoted.range.first),
                                    prevLine.to
                                ),
                                ChangeSpec.Single(DocPos(lineFrom + inner.from), line.to)
                            )
                        )
                    )
                    return@changeByRange ChangeByRangeResult(
                        range.map(changes),
                        ChangeSpec.Set(changes)
                    )
                }
            }
            val changes = mutableListOf<ChangeSpec>()
            if (inner.node.name == "OrderedList") renumberList(inner.item!!, doc, changes)
            val continued = inner.item != null && inner.item.from < lineFrom
            var insert = ""
            // If not dedented
            if (!continued ||
                jsRegex("^[\\s\\d.)\\-+*>]*").find(line.text)!!.value.length >= inner.to
            ) {
                val e = context.size - 1
                for (i in 0..e) {
                    insert += if (i == e && !continued) {
                        context[i].marker(doc, 1)
                    } else {
                        context[i].blank(
                            if (i <
                                e
                            ) {
                                countColumn(line.text, 4, context[i + 1].from) - insert.length
                            } else {
                                null
                            }
                        )
                    }
                }
            }
            var from = pos
            while (from > lineFrom && line.text[from - lineFrom - 1].isJsWhitespace()) from--
            insert = normalizeIndent(insert, state)
            if (nonTightList(inner.node, doc)) {
                insert =
                    blankLine(context, state, line) + state.lineBreak + insert
            }
            changes +=
                ChangeSpec.Single(
                    DocPos(from),
                    DocPos(pos),
                    InsertContent.StringContent(
                        state.lineBreak + insert
                    )
                )
            ChangeByRangeResult(
                EditorSelection.cursor(DocPos(from + insert.length + 1)),
                ChangeSpec.Multi(changes)
            )
        }
        if (dont) {
            false
        } else {
            view.dispatch(spec.copy(scrollIntoView = true, userEvent = "input"))
            true
        }
    }

/**
 * This command, when invoked in Markdown context with cursor selection(s), will create a new
 * line with the markup for blockquotes and lists that were active on the old line. If the cursor
 * was directly after the end of the markup for the old line, trailing whitespace and list markers
 * are removed from that line.
 *
 * The command does nothing in non-Markdown context, so it should not be used as the only binding
 * for Enter (even in a Markdown document, HTML and code regions might use a different language).
 */
val insertNewlineContinueMarkup: (EditorSession) -> Boolean =
    insertNewlineContinueMarkupCommand()

private fun isMark(node: SyntaxNode): Boolean = node.name == "QuoteMark" || node.name == "ListMark"

private fun nonTightList(node: SyntaxNode, doc: Text): Boolean {
    if (node.name != "OrderedList" && node.name != "BulletList") return false
    val first = node.firstChild!!
    val second = node.getChild("ListItem", "ListItem") ?: return false
    val line1 = doc.lineAt(DocPos(first.to))
    val line2 = doc.lineAt(DocPos(second.from))
    val empty = jsRegex("^[\\s>]*\$").matches(line1.text)
    return line1.number.value + (if (empty) 0 else 1) < line2.number.value
}

private fun blankLine(context: List<Context>, state: EditorState, line: Line): String {
    var insert = ""
    val e = context.size - 2
    for (i in 0..e) {
        insert += context[i].blank(
            if (i < e) countColumn(line.text, 4, context[i + 1].from) - insert.length else null,
            i < e
        )
    }
    return normalizeIndent(insert, state)
}

private fun contextNodeForDelete(tree: Tree, pos: Int): SyntaxNode {
    var node = tree.resolveInner(pos, -1)
    var scan = pos
    if (isMark(node)) {
        scan = node.from
        node = node.parent!!
    }
    while (true) {
        val prev = node.childBefore(scan) ?: break
        if (isMark(prev)) {
            scan = prev.from
        } else if (prev.name == "OrderedList" || prev.name == "BulletList") {
            node = prev.lastChild!!
            scan = node.to
        } else {
            break
        }
    }
    return node
}

/**
 * This command will, when invoked in a Markdown context with the cursor directly after list or
 * blockquote markup, delete one level of markup. When the markup is for a list, it will be
 * replaced by spaces on the first invocation (a further invocation will delete the spaces), to
 * make it easy to continue a list.
 *
 * When not after Markdown block markup, this command will return false, so it is intended to be
 * bound alongside other deletion commands, with a higher precedence than the more generic
 * commands.
 */
val deleteMarkupBackward: (EditorSession) -> Boolean = { view ->
    val state = view.state
    val tree = syntaxTree(state)
    val doc = state.doc
    var dont = false
    val spec = state.changeByRange { range ->
        val pos = range.from.value
        if (range.empty && markdownActiveAt(state, pos, -1)) {
            val line = doc.lineAt(range.from)
            val lineFrom = line.from.value
            val context = getContext(contextNodeForDelete(tree, pos), doc)
            if (context.isNotEmpty()) {
                val inner = context.last()
                val spaceEnd =
                    inner.to - inner.spaceAfter.length + if (inner.spaceAfter.isNotEmpty()) 1 else 0
                // Delete extra trailing space after markup
                if (pos - lineFrom > spaceEnd &&
                    !nonSpace.containsMatchIn(line.text.substring(spaceEnd, pos - lineFrom))
                ) {
                    return@changeByRange ChangeByRangeResult(
                        EditorSelection.cursor(DocPos(lineFrom + spaceEnd)),
                        ChangeSpec.Single(DocPos(lineFrom + spaceEnd), DocPos(pos))
                    )
                }
                if (pos - lineFrom == spaceEnd &&
                    // Only apply this if we're on the line that has the construct's syntax, or
                    // there's only indentation in the target range
                    (
                        inner.item == null ||
                            lineFrom <= inner.item.from ||
                            !nonSpace.containsMatchIn(line.text.substring(0, inner.to))
                        )
                ) {
                    val start = lineFrom + inner.from
                    // Replace a list item marker with blank space
                    if (inner.item != null &&
                        inner.node.from < inner.item.from &&
                        nonSpace.containsMatchIn(line.text.substring(inner.from, inner.to))
                    ) {
                        var insert = inner.blank(
                            countColumn(line.text, 4, inner.to) -
                                countColumn(line.text, 4, inner.from)
                        )
                        if (start == lineFrom) insert = normalizeIndent(insert, state)
                        return@changeByRange ChangeByRangeResult(
                            EditorSelection.cursor(DocPos(start + insert.length)),
                            ChangeSpec.Single(
                                DocPos(start),
                                DocPos(lineFrom + inner.to),
                                InsertContent.StringContent(insert)
                            )
                        )
                    }
                    // Delete one level of indentation
                    if (start < pos) {
                        return@changeByRange ChangeByRangeResult(
                            EditorSelection.cursor(DocPos(start)),
                            ChangeSpec.Single(DocPos(start), DocPos(pos))
                        )
                    }
                }
            }
        }
        dont = true
        ChangeByRangeResult(range)
    }
    if (dont) {
        false
    } else {
        view.dispatch(spec.copy(scrollIntoView = true, userEvent = "delete"))
        true
    }
}

/** JavaScript `\s`, as upstream's `/\s/` tests it. */
private val jsSpace = jsRegex("\\s")

private fun Char.isJsWhitespace(): Boolean = jsSpace.matches(toString())

/**
 * Renumber the ordered list containing [pos] so its items count up from 1. A kodemirror
 * addition; upstream renumbers only the items following an edit.
 */
fun renumberList(state: EditorState, pos: Int): TransactionSpec? {
    val tree = syntaxTree(state)
    val node = tree.resolveInner(pos, -1)
    var listNode: SyntaxNode? = node
    while (listNode != null && listNode.name != "OrderedList") {
        listNode = listNode.parent
    }
    if (listNode == null) return null

    val specs = mutableListOf<ChangeSpec.Single>()
    var number = 1
    var child = listNode.firstChild
    while (child != null) {
        if (child.name == "ListItem") {
            val mark = child.firstChild
            if (mark != null && mark.name == "ListMark") {
                val text = state.doc.sliceString(DocPos(mark.from), DocPos(mark.to))
                val match = Regex("^(\\d+)([.)])").find(text)
                if (match != null) {
                    val newText = "$number${match.groupValues[2]}"
                    if (newText != text) {
                        specs.add(
                            ChangeSpec.Single(
                                from = DocPos(mark.from),
                                to = DocPos(mark.to),
                                insert = InsertContent.StringContent(newText)
                            )
                        )
                    }
                }
                number++
            }
        }
        child = child.nextSibling
    }
    return if (specs.isNotEmpty()) {
        TransactionSpec(
            changes = if (specs.size == 1) specs[0] else ChangeSpec.Multi(specs)
        )
    } else {
        null
    }
}
