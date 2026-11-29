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
package com.monkopedia.kodemirror.commands

import com.monkopedia.kodemirror.language.CommentTokens
import com.monkopedia.kodemirror.language.commentTokens
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.LanguageDataKey
import com.monkopedia.kodemirror.state.Line
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.endPos
import com.monkopedia.kodemirror.state.jsRegex
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.KeyBinding

// Comment commands as `@codemirror/commands` 6.10.2 defines them (#381).

/**
 * Comment or uncomment the current selection: with line comments when the language has them, or
 * with block comments around the selected lines when it only has block comments.
 */
val toggleComment: (EditorSession) -> Boolean = { view ->
    val state = view.state
    val config = getConfig(state, state.doc.lineAt(state.selection.main.from).from)
    when {
        config?.line != null -> toggleLineComment(view)
        config?.block != null -> toggleBlockCommentByLine(view)
        else -> false
    }
}

/** Comment or uncomment the current selection using line comments. */
val toggleLineComment: (EditorSession) -> Boolean = command(CommentOption.Toggle) { option, state ->
    changeLineComment(option, state)
}

/** Comment the current selection using line comments. */
val lineComment: (EditorSession) -> Boolean = command(CommentOption.Comment) { option, state ->
    changeLineComment(option, state)
}

/** Uncomment the current selection using line comments. */
val lineUncomment: (EditorSession) -> Boolean = command(CommentOption.Uncomment) { option, state ->
    changeLineComment(option, state)
}

/** Comment or uncomment the current selection using block comments. */
val toggleBlockComment: (
    EditorSession
) -> Boolean = command(CommentOption.Toggle) { option, state ->
    changeBlockComment(option, state)
}

/** Comment the current selection using block comments. */
val blockComment: (EditorSession) -> Boolean = command(CommentOption.Comment) { option, state ->
    changeBlockComment(option, state)
}

/** Uncomment the current selection using block comments. */
val blockUncomment: (EditorSession) -> Boolean = command(CommentOption.Uncomment) { option, state ->
    changeBlockComment(option, state)
}

/** Comment or uncomment the lines around the current selection using block comments. */
val toggleBlockCommentByLine: (
    EditorSession
) -> Boolean = command(CommentOption.Toggle) { option, state ->
    changeBlockComment(option, state, selectedLineRanges(state))
}

/** Key bindings for comment commands. */
val commentKeymap: List<KeyBinding> = listOf(
    KeyBinding(key = "Ctrl-/", mac = "Meta-/", run = toggleComment),
    KeyBinding(key = "Alt-Shift-a", run = toggleBlockComment)
)

private enum class CommentOption { Toggle, Comment, Uncomment }

/** Upstream's `command`: dispatch what [f] builds, unchanged; false when it builds nothing. */
private fun command(
    option: CommentOption,
    f: (CommentOption, EditorState) -> TransactionSpec?
): (EditorSession) -> Boolean = { view ->
    val state = view.state
    if (state.readOnly) {
        false
    } else {
        val tr = f(option, state)
        if (tr == null) {
            false
        } else {
            view.dispatch(tr)
            true
        }
    }
}

private val commentTokensData = LanguageDataKey<CommentTokens>("commentTokens")

/**
 * Upstream's `getConfig`: the `commentTokens` language data at [pos]. Language packages don't
 * publish that data yet (#612), so the [commentTokens] facet is the fallback.
 */
private fun getConfig(state: EditorState, pos: DocPos): CommentTokens? =
    state.languageDataAt(commentTokensData, pos, 1).firstOrNull() ?: state.facet(commentTokens)

private const val SEARCH_MARGIN = 50

private val leadingSpaceRegex = jsRegex("^\\s*")
private val trailingSpaceRegex = jsRegex("\\s*$")
private val spaceChar = jsRegex("\\s")

private fun leadingSpace(text: String): Int = leadingSpaceRegex.find(text)!!.value.length

private fun trailingSpace(text: String): Int = trailingSpaceRegex.find(text)!!.value.length

private fun isSpace(c: Char?): Boolean = c != null && spaceChar.matches(c.toString())

private class CommentEdge(val pos: DocPos, val margin: Int)

private class BlockCommentAt(val open: CommentEdge, val close: CommentEdge)

/** Upstream's `findBlockComment`: whether [from]..[to] is, or is inside, a block comment. */
private fun findBlockComment(
    state: EditorState,
    token: CommentTokens.BlockComment,
    from: DocPos,
    to: DocPos
): BlockCommentAt? {
    val open = token.open
    val close = token.close
    val textBefore = state.sliceDoc(maxOf(DocPos.ZERO, from - SEARCH_MARGIN), from)
    val textAfter = state.sliceDoc(to, minOf(state.doc.endPos, to + SEARCH_MARGIN))
    val spaceBefore = trailingSpace(textBefore)
    val spaceAfter = leadingSpace(textAfter)
    val beforeOff = textBefore.length - spaceBefore
    if (textBefore.substring(maxOf(0, beforeOff - open.length), beforeOff) == open &&
        textAfter.substring(spaceAfter, minOf(textAfter.length, spaceAfter + close.length)) == close
    ) {
        return BlockCommentAt(
            CommentEdge(from - spaceBefore, if (spaceBefore > 0) 1 else 0),
            CommentEdge(to + spaceAfter, if (spaceAfter > 0) 1 else 0)
        )
    }
    val startText: String
    val endText: String
    if (to - from <= 2 * SEARCH_MARGIN) {
        startText = state.sliceDoc(from, to)
        endText = startText
    } else {
        startText = state.sliceDoc(from, from + SEARCH_MARGIN)
        endText = state.sliceDoc(to - SEARCH_MARGIN, to)
    }
    val startSpace = leadingSpace(startText)
    val endSpace = trailingSpace(endText)
    val endOff = endText.length - endSpace - close.length
    if (startText.substring(
            startSpace,
            minOf(startText.length, startSpace + open.length)
        ) == open &&
        endOff >= 0 &&
        endText.substring(endOff, minOf(endText.length, endOff + close.length)) == close
    ) {
        val afterOpen = startText.getOrNull(startSpace + open.length)
        val beforeClose = endText.getOrNull(endOff - 1)
        return BlockCommentAt(
            CommentEdge(
                from + startSpace + open.length,
                if (isSpace(afterOpen)) 1 else 0
            ),
            CommentEdge(
                to - endSpace - close.length,
                if (isSpace(beforeClose)) 1 else 0
            )
        )
    }
    return null
}

private class LineRange(val from: DocPos, var to: DocPos)

/** Upstream's `selectedLineRanges`: the selected lines, from their indentation to their end. */
private fun selectedLineRanges(state: EditorState): List<LineRange> {
    val ranges = mutableListOf<LineRange>()
    for (r in state.selection.ranges) {
        val fromLine = state.doc.lineAt(r.from)
        var toLine = if (r.to <= fromLine.to) fromLine else state.doc.lineAt(r.to)
        if (toLine.from > fromLine.from && toLine.from == r.to) {
            toLine = if (r.to == fromLine.to + 1) fromLine else state.doc.lineAt(r.to - 1)
        }
        val last = ranges.lastOrNull()
        if (last != null && last.to > fromLine.from) {
            last.to = toLine.to
        } else {
            ranges.add(LineRange(fromLine.from + leadingSpace(fromLine.text), toLine.to))
        }
    }
    return ranges
}

/** Upstream's `changeBlockComment` over [ranges] (by default, the selection). */
private fun changeBlockComment(
    option: CommentOption,
    state: EditorState,
    ranges: List<LineRange> = state.selection.ranges.map { LineRange(it.from, it.to) }
): TransactionSpec? {
    val tokens = ranges.map { getConfig(state, it.from)?.block }
    if (!tokens.all { it != null }) return null
    val blocks = tokens.map { it!! }
    val comments = ranges.mapIndexed { i, r -> findBlockComment(state, blocks[i], r.from, r.to) }
    if (option != CommentOption.Uncomment && !comments.all { it != null }) {
        val changes = ranges.flatMapIndexed { i, range ->
            if (comments[i] != null) {
                emptyList()
            } else {
                listOf(
                    ChangeSpec.Single(
                        range.from,
                        range.from,
                        InsertContent.StringContent(
                            blocks[i].open + " "
                        )
                    ),
                    ChangeSpec.Single(
                        range.to,
                        range.to,
                        InsertContent.StringContent(
                            " " + blocks[i].close
                        )
                    )
                )
            }
        }
        return TransactionSpec(changes = ChangeSpec.Set(state.changes(ChangeSpec.Multi(changes))))
    }
    if (option != CommentOption.Comment && comments.any { it != null }) {
        val changes = mutableListOf<ChangeSpec>()
        for (i in comments.indices) {
            val comment = comments[i] ?: continue
            val token = blocks[i]
            changes.add(
                ChangeSpec.Single(
                    comment.open.pos - token.open.length,
                    comment.open.pos + comment.open.margin
                )
            )
            changes.add(
                ChangeSpec.Single(
                    comment.close.pos - comment.close.margin,
                    comment.close.pos + token.close.length
                )
            )
        }
        return TransactionSpec(changes = ChangeSpec.Multi(changes))
    }
    return null
}

private class LineCommentInfo(
    val line: Line,
    val comment: Int,
    val token: String,
    var indent: Int,
    val empty: Boolean,
    var single: Boolean = false
)

/** Upstream's `changeLineComment` over the selection's ranges. */
private fun changeLineComment(option: CommentOption, state: EditorState): TransactionSpec? {
    val lines = mutableListOf<LineCommentInfo>()
    var prevLine = -1
    ranges@ for (range in state.selection.ranges) {
        val from = range.from
        val to = range.to
        val startI = lines.size
        var minIndent = Int.MAX_VALUE
        var token: String? = null
        var pos = from
        while (pos <= to) {
            val line = state.doc.lineAt(pos)
            if (token == null) {
                token = getConfig(state, line.from)?.line ?: continue@ranges
            }
            if (line.from.value > prevLine && (from == to || to > line.from)) {
                prevLine = line.from.value
                val indent = leadingSpace(line.text)
                val empty = indent == line.length
                val comment = if (line.text.startsWith(token, indent)) indent else -1
                if (indent < line.text.length && indent < minIndent) minIndent = indent
                lines.add(LineCommentInfo(line, comment, token, indent, empty))
            }
            pos = line.to + 1
        }
        if (minIndent < Int.MAX_VALUE) {
            for (i in startI until lines.size) {
                if (lines[i].indent < lines[i].line.text.length) lines[i].indent = minIndent
            }
        }
        if (lines.size == startI + 1) lines[startI].single = true
    }
    if (option != CommentOption.Uncomment &&
        lines.any { it.comment < 0 && (!it.empty || it.single) }
    ) {
        val changes = lines.filter { it.single || !it.empty }.map {
            val at = it.line.from + it.indent
            ChangeSpec.Single(at, at, InsertContent.StringContent(it.token + " "))
        }
        val changeSet = state.changes(ChangeSpec.Multi(changes))
        return TransactionSpec(
            changes = ChangeSpec.Set(changeSet),
            selection = SelectionSpec.EditorSelectionSpec(state.selection.map(changeSet, 1))
        )
    }
    if (option != CommentOption.Comment && lines.any { it.comment >= 0 }) {
        val changes = lines.filter { it.comment >= 0 }.map {
            val from = it.line.from + it.comment
            var to = from + it.token.length
            if (it.line.text.getOrNull(to - it.line.from) == ' ') to += 1
            ChangeSpec.Single(from, to)
        }
        return TransactionSpec(changes = ChangeSpec.Multi(changes))
    }
    return null
}
