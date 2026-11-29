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
package com.monkopedia.kodemirror.language

import com.monkopedia.kodemirror.lezer.common.NodeIterator
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.Facet
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.LanguageDataKey
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionFilterResult
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.countColumn
import com.monkopedia.kodemirror.state.jsRegex
import com.monkopedia.kodemirror.state.transactionFilter

/**
 * Facet used to register indent services. An indent service is a
 * function that, given an [IndentContext] and a position, returns
 * the desired indentation (in columns), or null if it has no opinion.
 */
val indentService: Facet<(IndentContext, DocPos) -> Int?, List<(IndentContext, DocPos) -> Int?>> =
    Facet.define()

/**
 * Facet that defines the indentation unit: the whitespace one level of indentation inserts.
 * Either a run of spaces or a run of tabs; defaults to two spaces. Mirrors upstream
 * `indentUnit`, which throws for an empty unit, one containing non-whitespace, or one that mixes
 * characters.
 */
val indentUnit: Facet<String, String> = Facet.define(
    combine = { values ->
        if (values.isEmpty()) {
            "  "
        } else {
            val unit = values[0]
            require(
                unit.isNotEmpty() &&
                    !nonWhitespace.containsMatchIn(unit) &&
                    unit.all { it == unit[0] }
            ) {
                "Invalid indent unit: " + quoteForError(unit)
            }
            unit
        }
    }
)

private val nonWhitespace = jsRegex("\\S")

private fun quoteForError(s: String): String = buildString {
    append('"')
    for (c in s) {
        when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\t' -> append("\\t")
            else -> append(c)
        }
    }
    append('"')
}

/**
 * A node prop that attaches indentation strategies to node types
 * in the syntax tree.
 *
 * The function receives a [TreeIndentContext] and returns the desired
 * indentation in columns, or null to fall through to other strategies.
 */
val indentNodeProp: NodeProp<(TreeIndentContext) -> Int?> = NodeProp()

/**
 * Return the column width of an indent unit in the state: the unit's length, or for a tab unit
 * that many times the state's tab size.
 */
fun getIndentUnit(state: EditorState): Int {
    val unit = state.facet(indentUnit)
    return if (unit[0] == '\t') state.tabSize * unit.length else unit.length
}

/**
 * Create an indentation string that covers [cols] columns, using tabs (each [EditorState.tabSize]
 * wide) followed by spaces when the indent unit is a tab, and otherwise the unit's character.
 * A negative [cols] yields an empty string.
 */
fun indentString(state: EditorState, cols: Int): String {
    val result = StringBuilder()
    val ts = state.tabSize
    var ch = state.facet(indentUnit)[0]
    var left = cols
    if (ch == '\t') {
        while (left >= ts) {
            result.append('\t')
            left -= ts
        }
        ch = ' '
    }
    repeat(left.coerceAtLeast(0)) { result.append(ch) }
    return result.toString()
}

/**
 * A line, or the part of one on one side of a simulated break, as [IndentContext.lineAt]
 * reports it: its [text] and the position of its start, [from].
 */
data class IndentLine(val text: String, val from: DocPos)

/**
 * Context object passed to indent services and node prop strategies.
 *
 * Mirrors CodeMirror 6's `IndentContext`. When [simulateBreak] is set, the
 * context computes indentation as if a line break had been inserted at that
 * position (used to answer "what indentation would this position get after
 * pressing Enter"). [simulateDoubleBreak] additionally treats the break
 * position as an empty line (Enter pressed twice).
 *
 * [overrideIndentation], when given, is consulted by [lineIndent] and [column] for the line
 * starting at the given position: a non-null result is used as that line's indentation in
 * place of the document's. [indentRange] uses it so that lines re-indented earlier in the same
 * pass count with their new indentation. Mirrors CodeMirror's
 * `IndentContext.options.overrideIndentation`, where `-1` plays the part of `null`.
 */
open class IndentContext(
    val state: EditorState,
    val simulateBreak: DocPos? = null,
    val simulateDoubleBreak: Boolean = false,
    val overrideIndentation: ((lineStart: DocPos) -> Int?)?
) {
    /** The 0.3.x constructor shape, kept for binary compatibility; no override. */
    constructor(
        state: EditorState,
        simulateBreak: DocPos? = null,
        simulateDoubleBreak: Boolean = false
    ) : this(state, simulateBreak, simulateDoubleBreak, null)

    /**
     * The context [getIndentation] was called with, which outlives the [TreeIndentContext]
     * built per call; holds per-pass state such as [indentedFrom].
     */
    internal open val root: IndentContext get() = this

    /**
     * The first line start an override-driven pass computed indentation for, used by
     * [StreamLanguage] the way upstream uses its `IndentedFrom` map.
     */
    internal var indentedFrom: Int? = null

    /**
     * The line at [pos], taking [simulateBreak]/[simulateDoubleBreak] into account: if the
     * simulated break falls within the line, [bias] selects the part before or after it
     * (`bias < 0` keeps the content before the break when it sits before [pos]), and with a
     * double break at [pos] the line is empty. Matches CodeMirror's `lineAt`, which returns
     * `{text, from}` rather than a document line.
     */
    fun lineAt(pos: DocPos, bias: Int = 1): IndentLine {
        val (text, from) = lineContentAt(pos, bias)
        return IndentLine(text, DocPos(from))
    }

    /**
     * Return the (text, from) of the line at [pos], splitting the line at
     * [simulateBreak] when one falls within it — matching CodeMirror's
     * `lineAt`. [bias] selects which side of the break to return: `bias < 0`
     * keeps the content strictly before the break when it sits before [pos],
     * otherwise the content after it.
     */
    protected fun lineContentAt(pos: DocPos, bias: Int): Pair<String, Int> {
        val line = state.doc.lineAt(pos)
        val sim = simulateBreak
        if (sim != null && sim >= line.from && sim <= line.to) {
            if (simulateDoubleBreak && sim == pos) {
                return "" to pos.value
            }
            val afterBreak = if (bias < 0) sim < pos else sim <= pos
            return if (afterBreak) {
                line.text.substring(sim.value - line.from.value) to sim.value
            } else {
                line.text.substring(0, sim.value - line.from.value) to line.from.value
            }
        }
        return line.text to line.from.value
    }

    /**
     * The text on the line at [pos], starting from [pos] and capped at 100
     * characters. Honors [simulateBreak]/[simulateDoubleBreak] and [bias].
     * Matches CodeMirror's `textAfterPos`.
     */
    fun textAfterPos(pos: DocPos, bias: Int = 1): String {
        if (simulateDoubleBreak && pos == simulateBreak) return ""
        val (text, from) = lineContentAt(pos, bias)
        val start = pos.value - from
        val end = minOf(text.length, pos.value + 100 - from)
        return text.substring(start, end)
    }

    /**
     * Get the indentation column at the start of the line at [pos], honoring
     * [overrideIndentation].
     */
    fun lineIndent(pos: DocPos, bias: Int = 1): Int {
        val (text, from) = lineContentAt(pos, bias)
        overrideIndentation?.invoke(DocPos(from))?.let { return it }
        return countIndent(text, state.tabSize)
    }

    /**
     * Get the column of a given position, honoring [simulateBreak], [bias] and
     * [overrideIndentation] (which shifts the whole line by the difference between its
     * overridden and actual indentation). Matches CodeMirror's `column`.
     */
    fun column(pos: Int, bias: Int = 1): Int {
        val (text, from) = lineContentAt(DocPos(pos), bias)
        var result = countColumn(text, state.tabSize, pos - from)
        val override = overrideIndentation?.invoke(DocPos(from))
        if (override != null) result += override - countIndent(text, state.tabSize)
        return result
    }

    /** The indent unit size for this state. */
    val unit: Int get() = getIndentUnit(state)
}

/**
 * Extended indent context with access to the syntax tree for
 * tree-based indentation strategies.
 */
class TreeIndentContext(
    state: EditorState,
    val pos: DocPos,
    simulateBreak: DocPos? = null,
    simulateDoubleBreak: Boolean = false,
    overrideIndentation: ((lineStart: DocPos) -> Int?)?
) : IndentContext(state, simulateBreak, simulateDoubleBreak, overrideIndentation) {
    /** The 0.3.x constructor shape, kept for binary compatibility; no override. */
    constructor(
        state: EditorState,
        pos: DocPos,
        simulateBreak: DocPos? = null,
        simulateDoubleBreak: Boolean = false
    ) : this(state, pos, simulateBreak, simulateDoubleBreak, null)

    /** The context the tree indentation was requested with; [continueAt] resumes from it. */
    internal var base: IndentContext? = null

    override val root: IndentContext get() = base?.root ?: this

    /**
     * The entry of the layered node stack (see [Tree.resolveStack]) this context's strategy
     * belongs to. A context built directly, rather than by [getIndentation], starts at the
     * innermost entry for [pos].
     */
    internal var context: NodeIterator? = null
        get() = field ?: syntaxIndentationStack(syntaxTree(state), pos.value).also { field = it }

    /**
     * The syntax node the indentation strategy applies to. Inside a mounted overlay, the
     * entries after it can be host-language nodes that do not structurally enclose it.
     */
    val node: SyntaxNode get() = context!!.node

    /** The text on the line after the indent position. */
    val textAfter: String
        get() = textAfterPos(pos, 1)

    /**
     * The indentation of the reference line for [node]: the line it starts on, unless a node
     * that is not one of its parents covers the start of that line, in which case the line that
     * node starts on is tried, and so on. Matches CodeMirror's `baseIndent`.
     */
    val baseIndent: Int
        get() = baseIndentFor(node)

    /**
     * The indentation of the reference line for a given node (see [baseIndent]). Matches
     * CodeMirror's `baseIndentFor`.
     */
    val baseIndentFor: (SyntaxNode) -> Int = { n ->
        var line = state.doc.lineAt(DocPos(n.from))
        // Skip line starts that are covered by a sibling (or cousin, etc).
        while (true) {
            var atBreak = n.resolve(line.from.value)
            while (true) {
                val parent = atBreak.parent ?: break
                if (parent.from != atBreak.from) break
                atBreak = parent
            }
            if (isParent(atBreak, n)) break
            line = state.doc.lineAt(DocPos(atBreak.from))
        }
        lineIndent(line.from)
    }

    /**
     * Continue looking for an indentation strategy in the nodes after [node] in the layered
     * stack (its parents, crossing into host-language layers from an overlay) and return its
     * result. Use this when a node's strategy defers to an enclosing one. Matches
     * CodeMirror's `TreeIndentContext.continue`.
     */
    fun continueAt(): Int? = indentFor(context!!.next, base ?: this, pos)
}

/**
 * Whether [parent] is [of] or one of its ancestors. Identity, as upstream: `resolve` climbs
 * through the existing ancestor objects and only creates new ones below them, which are never
 * ancestors of [of].
 */
private fun isParent(parent: SyntaxNode, of: SyntaxNode): Boolean {
    var cur: SyntaxNode? = of
    while (cur != null) {
        if (parent === cur) return true
        cur = cur.parent
    }
    return false
}

/**
 * Query the indentation for a position using registered indent services
 * and tree-based indentation strategies.
 *
 * Returns the desired indentation in columns, or null if no service
 * or strategy provides an answer.
 */
fun getIndentation(
    state: EditorState,
    pos: DocPos,
    simulateBreak: DocPos? = null,
    simulateDoubleBreak: Boolean = false
): Int? = getIndentation(IndentContext(state, simulateBreak, simulateDoubleBreak), pos)

/**
 * Query the indentation for a position with an existing [context], whose simulated break and
 * [IndentContext.overrideIndentation] are seen by indent services and tree strategies alike.
 * Matches CodeMirror's `getIndentation(context, pos)`.
 */
fun getIndentation(context: IndentContext, pos: DocPos): Int? {
    val state = context.state
    // Try indent services first
    for (service in state.facet(indentService)) {
        val result = service(context, pos)
        if (result != null) return result
    }

    // Try tree-based indentation, when the tree reaches [pos]
    val tree = syntaxTree(state)
    return if (tree.length >= pos.value) {
        indentFor(syntaxIndentationStack(tree, pos.value), context, pos)
    } else {
        null
    }
}

/**
 * The layered node stack that tree indentation walks at [pos]: [Tree.resolveStack], with the
 * nodes between it and the innermost unfinished node before [pos] spliced in front. Matches
 * CodeMirror's `syntaxIndentation`.
 */
private fun syntaxIndentationStack(ast: Tree, pos: Int): NodeIterator {
    var stack = ast.resolveStack(pos)
    val inner = ast.resolveInner(pos, -1).resolve(pos, 0).enterUnfinishedNodesBefore(pos)
    if (inner != stack.node) {
        val top = stack.node
        val add = mutableListOf<SyntaxNode>()
        var cur: SyntaxNode? = inner
        while (cur != null &&
            !(
                cur.from < top.from ||
                    cur.to > top.to ||
                    cur.from == top.from &&
                    cur.type == top.type
                )
        ) {
            add += cur
            cur = cur.parent
        }
        for (i in add.indices.reversed()) stack = NodeIterator(add[i], stack)
    }
    return stack
}

/**
 * Run the first indentation strategy found along [stack], each with a fresh
 * [TreeIndentContext] on [base]. Matches CodeMirror's `indentFor`.
 */
private fun indentFor(stack: NodeIterator?, base: IndentContext, pos: DocPos): Int? {
    var cur = stack
    while (cur != null) {
        val strategy = indentStrategy(cur.node)
        if (strategy != null) {
            val cx = TreeIndentContext(
                base.state,
                pos,
                base.simulateBreak,
                base.simulateDoubleBreak,
                base.overrideIndentation
            )
            cx.base = base
            cx.context = cur
            return strategy(cx)
        }
        cur = cur.next
    }
    return 0
}

private fun indentStrategy(node: SyntaxNode): ((TreeIndentContext) -> Int?)? {
    val strategy = node.type.prop(indentNodeProp)
    if (strategy != null) return strategy
    val first = node.firstChild
    val close = first?.type?.prop(NodeProp.closedBy)
    if (first != null && close != null) {
        val last = node.lastChild
        val closedAt = if (last != null && close.contains(last.name)) last.from else null
        return { cx ->
            delimitedStrategy(
                cx,
                align = true,
                units = 1,
                closing = null,
                closedAt = if (closedAt != null && !ignoreClosed(cx)) closedAt else null
            )
        }
    }
    return if (node.parent == null) { _ -> 0 } else null
}

private fun ignoreClosed(cx: TreeIndentContext): Boolean =
    cx.pos == cx.simulateBreak && cx.simulateDoubleBreak

private fun bracketedAligned(context: TreeIndentContext): Pair<Int, Int>? {
    val tree = context.node
    val openToken = tree.childAfter(tree.from) ?: return null
    val last = tree.lastChild
    val sim = context.simulateBreak
    val openLine = context.state.doc.lineAt(DocPos(openToken.from))
    val lineEnd = if (sim == null || sim <= openLine.from) {
        openLine.to.value
    } else {
        minOf(openLine.to.value, sim.value)
    }
    var pos = openToken.to
    while (true) {
        val next = tree.childAfter(pos) ?: return null
        if (last != null && next.from >= last.from) return null
        if (!next.type.isSkipped) {
            if (next.from >= lineEnd) return null
            val afterOpen = openLine.text.substring(openToken.to - openLine.from.value)
            val space = afterOpen.takeWhile { it == ' ' }.length
            return Pair(openToken.from, openToken.to + space)
        }
        pos = next.to
    }
}

internal fun delimitedStrategy(
    context: TreeIndentContext,
    align: Boolean,
    units: Int,
    closing: String? = null,
    closedAt: Int? = null
): Int {
    val after = context.textAfter
    val space = after.takeWhile { it == ' ' || it == '\t' }.length
    val closed = (
        closing != null &&
            after.length >= space + closing.length &&
            after.substring(space, space + closing.length) == closing
        ) ||
        closedAt == context.pos.value + space
    val aligned = if (align) bracketedAligned(context) else null
    if (aligned != null) {
        return if (closed) {
            context.column(aligned.first)
        } else {
            context.column(aligned.second)
        }
    }
    return context.baseIndent + if (closed) 0 else context.unit * units
}

/**
 * Generate a [ChangeSpec.Multi] that re-indents every line in the
 * given range.
 */
fun indentRange(state: EditorState, from: DocPos, to: DocPos): ChangeSpec? {
    val changes = mutableListOf<ChangeSpec>()
    val startLine = state.doc.lineAt(from)
    val endLine = state.doc.lineAt(to)
    // Lines already re-indented in this pass report their new indentation, so lines below
    // them indent relative to it (upstream's `updated` map).
    val updated = mutableMapOf<DocPos, Int>()
    val context = IndentContext(state, overrideIndentation = { updated[it] })

    for (lineNum in startLine.number.value..endLine.number.value) {
        val line = state.doc.line(LineNumber(lineNum))
        var desired = getIndentation(context, line.from) ?: continue
        // Whitespace-only lines are emptied rather than indented.
        if (line.text.all(::isJsSpace)) desired = 0
        val currentLen = currentIndentLength(line.text)
        val newIndent = indentString(state, desired)
        if (line.text.substring(0, currentLen) == newIndent) continue
        updated[line.from] = desired
        changes.add(
            ChangeSpec.Single(
                line.from,
                line.from + currentLen,
                InsertContent.StringContent(newIndent)
            )
        )
    }

    return if (changes.isEmpty()) null else ChangeSpec.Multi(changes)
}

/**
 * Standard indent strategy: indent one level inside delimiters.
 *
 * @param closing  The closing delimiter character to detect for outdent.
 * @param align    Whether to align content with the opening delimiter.
 * @param units    Number of indent units to add (default 1).
 */
fun delimitedIndent(
    closing: String? = null,
    align: Boolean = true,
    units: Int = 1
): (TreeIndentContext) -> Int? = { cx ->
    delimitedStrategy(cx, align, units, closing)
}

/**
 * Standard indent strategy: continue the indentation of the previous line,
 * optionally with additional units.
 *
 * @param units Number of indent units to add.
 * @param except When the text after the cursor matches this regex, return
 *   [baseIndent] without extra indentation.
 */
fun continuedIndent(units: Int = 1, except: Regex? = null): (TreeIndentContext) -> Int? = { cx ->
    val unit = getIndentUnit(cx.state)
    if (except != null && except.containsMatchIn(cx.textAfter)) {
        cx.baseIndent
    } else {
        cx.baseIndent + unit * units
    }
}

/**
 * Standard indent strategy: align a node's content to its base indentation.
 */
val flatIndent: (TreeIndentContext) -> Int? = { it.baseIndent }

/** Count the number of columns in the leading whitespace of a string. */
internal fun countIndent(text: String, tabSize: Int = 4): Int {
    var cols = 0
    for (ch in text) {
        if (!isJsSpace(ch)) break
        cols += if (ch == '\t') tabSize - (cols % tabSize) else 1
    }
    return cols
}

/** Get the length (in characters) of the leading whitespace. */
internal fun currentIndentLength(text: String): Int {
    var i = 0
    while (i < text.length && isJsSpace(text[i])) i++
    return i
}

/**
 * Extension that automatically re-indents the current line when the
 * user types a character that triggers indentation changes (e.g. a
 * closing brace).
 *
 * Language data providers register `"indentOnInput"` [Regex] entries
 * that are tested against the text from the start of the line to the
 * cursor. When a match is found and the computed indentation differs
 * from the current one, the line is re-indented.
 */
val indentOnInput: Extension = transactionFilter.of { tr ->
    if (!tr.docChanged || !tr.isUserEvent("input.type")) {
        return@of TransactionFilterResult.Filtered(tr)
    }

    val state = tr.state
    val changes = mutableListOf<ChangeSpec>()
    val selRanges = mutableListOf<SelectionSpec>()
    var changed = false

    for (range in state.selection.ranges) {
        val pos: DocPos = range.head
        val line = state.doc.lineAt(pos)
        val col: Int = pos - line.from
        val lineText = line.text
        val upToCursor = lineText.substring(0, minOf(col, lineText.length))

        val triggers = state.languageDataAt(LanguageDataKey.INDENT_ON_INPUT, pos)
        val matches = triggers.any { it.containsMatchIn(upToCursor) }
        if (!matches) continue

        val desired = getIndentation(state, line.from) ?: continue
        val current = countIndent(lineText, state.tabSize)
        if (current == desired) continue

        val currentLen = currentIndentLength(lineText)
        val newIndent = indentString(state, desired)
        changes.add(
            ChangeSpec.Single(
                line.from,
                line.from + currentLen,
                InsertContent.StringContent(newIndent)
            )
        )
        val cursorShift = newIndent.length - currentLen
        selRanges.add(SelectionSpec.CursorSpec(pos + cursorShift))
        changed = true
    }

    if (changed) {
        TransactionFilterResult.Specs(
            listOf(
                TransactionSpec(
                    changes = if (changes.size == 1) {
                        changes[0]
                    } else {
                        ChangeSpec.Multi(changes)
                    },
                    selection = if (selRanges.size == 1) {
                        selRanges[0]
                    } else {
                        null
                    },
                    userEvent = "input.type"
                )
            )
        )
    } else {
        TransactionFilterResult.Filtered(tr)
    }
}
