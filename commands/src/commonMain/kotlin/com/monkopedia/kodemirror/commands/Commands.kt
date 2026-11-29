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

import com.monkopedia.kodemirror.language.IndentContext
import com.monkopedia.kodemirror.language.MatchResult
import com.monkopedia.kodemirror.language.getIndentUnit
import com.monkopedia.kodemirror.language.getIndentation
import com.monkopedia.kodemirror.language.indentString
import com.monkopedia.kodemirror.language.matchBrackets
import com.monkopedia.kodemirror.language.syntaxTree
import com.monkopedia.kodemirror.lezer.common.NodeIterator
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.state.ChangeByRangeResult
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.CharCategory
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.SelectionRange
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.countColumn
import com.monkopedia.kodemirror.state.endPos
import com.monkopedia.kodemirror.state.findClusterBreak
import com.monkopedia.kodemirror.state.jsRegex
import com.monkopedia.kodemirror.view.Direction
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.atomicRanges
import com.monkopedia.kodemirror.view.moveByChar
import com.monkopedia.kodemirror.view.moveByGroup
import com.monkopedia.kodemirror.view.moveVertically

// Selection helpers, as upstream's `updateSel`, `setSel`, `moveSel`, `rangeEnd` and `extendSel`.

private fun updateSel(
    sel: EditorSelection,
    by: (SelectionRange) -> SelectionRange
): EditorSelection = EditorSelection.create(sel.ranges.map(by), sel.mainIndex)

private fun setSel(selection: EditorSelection): TransactionSpec = TransactionSpec(
    selection = SelectionSpec.EditorSelectionSpec(selection),
    scrollIntoView = true,
    userEvent = "select"
)

/** Replace each range by [how]; false, with nothing dispatched, when no range changes. */
private fun moveSel(view: EditorSession, how: (SelectionRange) -> SelectionRange): Boolean {
    val selection = updateSel(view.state.selection, how)
    if (selection.eq(view.state.selection, includeAssoc = true)) return false
    view.dispatch(setSel(selection))
    return true
}

/** The cursor a non-empty [range] collapses to when moving [forward]. */
private fun rangeEnd(range: SelectionRange, forward: Boolean): SelectionRange =
    EditorSelection.cursor(if (forward) range.to else range.from)

/** Move each range's head to where [how] puts it, keeping its anchor. */
private fun extendSel(view: EditorSession, how: (SelectionRange) -> SelectionRange): Boolean {
    val selection = updateSel(view.state.selection) { range ->
        val head = how(range)
        EditorSelection.range(
            range.anchor,
            head.head,
            head.goalColumn,
            head.bidiLevel?.takeIf {
                it !=
                    0
            }
        )
    }
    if (selection == view.state.selection) return false
    view.dispatch(setSel(selection))
    return true
}

private fun ltrAtCursor(view: EditorSession): Boolean =
    view.textDirectionAt(view.state.selection.main.head.value) == Direction.LTR

private fun cursorByChar(view: EditorSession, forward: Boolean): Boolean = moveSel(view) { range ->
    if (range.empty) moveByChar(view, range, forward) else rangeEnd(range, forward)
}

private fun byCharLogical(
    state: EditorState,
    range: SelectionRange,
    forward: Boolean
): SelectionRange {
    var pos = range.head
    val line = state.doc.lineAt(pos)
    pos = if (pos == (if (forward) line.to else line.from)) {
        if (forward) minOf(state.doc.endPos, line.to + 1) else maxOf(DocPos.ZERO, line.from - 1)
    } else {
        line.from + findClusterBreak(line.text, pos - line.from, forward)
    }
    return EditorSelection.cursor(pos, if (forward) -1 else 1)
}

private fun moveByCharLogical(view: EditorSession, forward: Boolean): Boolean =
    moveSel(view) { range ->
        if (range.empty) byCharLogical(view.state, range, forward) else rangeEnd(range, forward)
    }

private fun cursorByGroup(view: EditorSession, forward: Boolean): Boolean = moveSel(view) { range ->
    if (range.empty) moveByGroup(view, range, forward) else rangeEnd(range, forward)
}

/** Upstream's `toGroupStart`: accept a group, then any spaces, stopping at the next group. */
private fun toGroupStart(view: EditorSession, pos: DocPos, start: String): (String) -> Boolean {
    val categorize = view.state.charCategorizer(pos)
    val cat = categorize(start)
    var initial = cat != CharCategory.Space
    return { next ->
        val nextCat = categorize(next)
        if (nextCat != CharCategory.Space) {
            initial && nextCat == cat
        } else {
            initial = false
            true
        }
    }
}

private val wordPunctuation = Regex("[\\W_]")

/**
 * Upstream's `moveBySubword`: a group, split at camel-case boundaries, with word punctuation
 * (`_` and the like) as a group of its own. Where the platform has a word segmenter
 * ([segmentWords]), a CJK run is split at its word boundaries, as upstream does with
 * `Intl.Segmenter`; without one the run moves as one group, as upstream does without it.
 */
private fun moveBySubword(
    view: EditorSession,
    range: SelectionRange,
    forward: Boolean
): SelectionRange {
    val categorize = view.state.charCategorizer(range.from)
    var cat: CharCategory? = CharCategory.Space
    var pos = range.from
    var done = false
    var sawUpper = false
    var sawLower = false
    var steps = 0
    val step: (String) -> Boolean = step@{ next ->
        if (done) return@step false
        pos += if (forward) next.length else -next.length
        var nextCat: CharCategory? = categorize(next)
        if (nextCat == CharCategory.Word &&
            next[0].code < 128 &&
            wordPunctuation.containsMatchIn(next)
        ) {
            nextCat = null // Word punctuation is its own category.
        }
        if (cat == CharCategory.Space) cat = nextCat
        if (cat != nextCat) return@step false
        if (cat == CharCategory.Word) {
            if (next.lowercase() == next) {
                if (!forward && sawUpper) return@step false
                sawLower = true
            } else if (sawLower) {
                if (forward) return@step false
                done = true
            } else {
                if (sawUpper && forward) {
                    val ahead = view.state.sliceDoc(pos, pos + 1)
                    if (categorize(ahead) == CharCategory.Word && ahead.lowercase() == ahead) {
                        return@step false
                    }
                }
                sawUpper = true
            }
        }
        steps++
        true
    }
    val end = moveByChar(view, range, forward) { start ->
        step(start)
        step
    }
    if (cat == CharCategory.Word &&
        end.from.value == range.from.value + steps * (if (forward) 1 else -1)
    ) {
        val from = minOf(range.head, end.head)
        val to = maxOf(range.head, end.head)
        val skipped = view.state.sliceDoc(from, to)
        if (skipped.length > 1 && skipped.any { it >= '\u4E00' }) {
            val segments = segmentWords(skipped)
            if (segments != null && segments.size > 1) {
                return if (forward) {
                    EditorSelection.cursor(range.head + segments[1], -1)
                } else {
                    EditorSelection.cursor(end.head + segments.last(), 1)
                }
            }
        }
    }
    return end
}

private fun cursorBySubword(view: EditorSession, forward: Boolean): Boolean =
    moveSel(view) { range ->
        if (range.empty) moveBySubword(view, range, forward) else rangeEnd(range, forward)
    }

private val notSpaceOrPunctuation = Regex("[^\\s,.;:]")

private fun interestingNode(
    state: EditorState,
    node: SyntaxNode,
    bracketProp: NodeProp<List<String>>
): Boolean {
    if (node.type.prop(bracketProp) != null) return true
    val len = node.to - node.from
    return (
        len > 0 &&
            (
                len > 2 ||
                    notSpaceOrPunctuation.containsMatchIn(
                        state.sliceDoc(DocPos(node.from), DocPos(node.to))
                    )
                )
        ) ||
        node.firstChild != null
}

/** Upstream's `moveBySyntax`: over the next interesting node, or to its matching bracket. */
private fun moveBySyntax(
    state: EditorState,
    start: SelectionRange,
    forward: Boolean
): SelectionRange {
    var pos = syntaxTree(state).resolveInner(start.head.value)
    val bracketProp = if (forward) NodeProp.closedBy else NodeProp.openedBy
    var at = start.head.value
    while (true) {
        val next = (if (forward) pos.childAfter(at) else pos.childBefore(at)) ?: break
        if (interestingNode(state, next, bracketProp)) {
            pos = next
        } else {
            at = if (forward) next.to else next.from
        }
    }
    val bracket = pos.type.prop(bracketProp)
    val match = if (bracket != null) {
        if (forward) {
            matchBrackets(
                state,
                DocPos(pos.from),
                1
            )
        } else {
            matchBrackets(state, DocPos(pos.to), -1)
        }
    } else {
        null
    }
    val matchEnd = match?.end
    val newPos = if (match != null && match.matched && matchEnd != null) {
        if (forward) matchEnd.to else matchEnd.from
    } else {
        DocPos(if (forward) pos.to else pos.from)
    }
    return EditorSelection.cursor(newPos, if (forward) -1 else 1)
}

private fun cursorByLine(view: EditorSession, forward: Boolean): Boolean = moveSel(view) { range ->
    if (!range.empty) {
        rangeEnd(range, forward)
    } else {
        val moved = moveVertically(view, range, forward)
        if (moved.head != range.head) moved else moveToLineBoundary(view, range, forward)
    }
}

/**
 * Upstream's `EditorView.moveToLineBoundary` without its wrap-point branch: the start or end of the
 * line. Upstream finds wrap points through the line wrapping facet and coordinates, which the port
 * also has (`lineWrapping`, `coordsAtPos`, `posAtCoords`); porting that branch is #606.
 */
private fun moveToLineBoundary(
    view: EditorSession,
    start: SelectionRange,
    forward: Boolean
): SelectionRange {
    val line = view.state.doc.lineAt(start.head)
    return EditorSelection.cursor(if (forward) line.to else line.from, if (forward) -1 else 1)
}

private val leadingSpace = Regex("^\\s*")

/** Upstream's `moveByLineBoundary`: the line edge, or going backward the end of its indentation. */
private fun moveByLineBoundary(
    view: EditorSession,
    start: SelectionRange,
    forward: Boolean
): SelectionRange {
    val line = view.state.doc.lineAt(start.head)
    var moved = moveToLineBoundary(view, start, forward)
    if (!forward && moved.head == line.from && line.length > 0) {
        val text = view.state.sliceDoc(line.from, minOf(line.from + 100, line.to))
        val space = leadingSpace.find(text)?.value?.length ?: 0
        if (space > 0 &&
            start.head != line.from + space
        ) {
            moved = EditorSelection.cursor(line.from + space)
        }
    }
    return moved
}

// --- Cursor movement commands ---

/** Move the selection one character to the left (backward in left-to-right text). */
val cursorCharLeft: (EditorSession) -> Boolean = { view ->
    cursorByChar(view, !ltrAtCursor(view))
}

/** Move the selection one character to the right. */
val cursorCharRight: (EditorSession) -> Boolean = { view ->
    cursorByChar(view, ltrAtCursor(view))
}

/** Move the selection one character forward. */
val cursorCharForward: (EditorSession) -> Boolean = { view ->
    cursorByChar(view, true)
}

/** Move the selection one character backward. */
val cursorCharBackward: (EditorSession) -> Boolean = { view ->
    cursorByChar(view, false)
}

/** Move the selection one character forward, in logical (non-text-direction-aware) string index order. */
val cursorCharForwardLogical: (EditorSession) -> Boolean = { view ->
    moveByCharLogical(view, true)
}

/** Move the selection one character backward, in logical string index order. */
val cursorCharBackwardLogical: (EditorSession) -> Boolean = { view ->
    moveByCharLogical(view, false)
}

/** Move the selection to the left across one group of word or non-word (but also non-space) characters. */
val cursorGroupLeft: (EditorSession) -> Boolean = { view ->
    cursorByGroup(view, !ltrAtCursor(view))
}

/** Move the selection one group to the right. */
val cursorGroupRight: (EditorSession) -> Boolean = { view ->
    cursorByGroup(view, ltrAtCursor(view))
}

/** Move the selection one group forward. */
val cursorGroupForward: (EditorSession) -> Boolean = { view ->
    cursorByGroup(view, true)
}

/** Move the selection one group backward. */
val cursorGroupBackward: (EditorSession) -> Boolean = { view ->
    cursorByGroup(view, false)
}

/**
 * Move the cursor one group forward in the default Windows style, where it moves to the start of
 * the next group.
 */
val cursorGroupForwardWin: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range ->
        if (range.empty) {
            moveByChar(view, range, true) { start -> toGroupStart(view, range.head, start) }
        } else {
            rangeEnd(range, true)
        }
    }
}

/** Move the cursor over the next syntactic element to the left. */
val cursorSyntaxLeft: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> moveBySyntax(view.state, range, !ltrAtCursor(view)) }
}

/** Move the cursor over the next syntactic element to the right. */
val cursorSyntaxRight: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> moveBySyntax(view.state, range, ltrAtCursor(view)) }
}

/** Move the selection one line up. */
val cursorLineUp: (EditorSession) -> Boolean = { view ->
    cursorByLine(view, false)
}

/** Move the selection one line down. */
val cursorLineDown: (EditorSession) -> Boolean = { view ->
    cursorByLine(view, true)
}

/** Move the selection to the start of the line. */
val cursorLineStart: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> EditorSelection.cursor(view.state.doc.lineAt(range.head).from, 1) }
}

/** Move the selection to the end of the line. */
val cursorLineEnd: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> EditorSelection.cursor(view.state.doc.lineAt(range.head).to, -1) }
}

/** Move the selection to the next line wrap point, or to the end of the line if there isn't one left on this line. */
val cursorLineBoundaryForward: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> moveByLineBoundary(view, range, true) }
}

/**
 * Move the selection to the previous line wrap point, or failing that to the start of the line. If
 * the line is indented, and the cursor isn't already at the end of the indentation, this moves to
 * the end of the indentation instead of the start of the line.
 */
val cursorLineBoundaryBackward: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> moveByLineBoundary(view, range, false) }
}

/** Move the selection one line wrap point to the left. */
val cursorLineBoundaryLeft: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> moveByLineBoundary(view, range, !ltrAtCursor(view)) }
}

/** Move the selection one line wrap point to the right. */
val cursorLineBoundaryRight: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range -> moveByLineBoundary(view, range, ltrAtCursor(view)) }
}

/** Move the selection to the start of the document. */
val cursorDocStart: (EditorSession) -> Boolean = { view ->
    view.dispatch(setSel(EditorSelection.single(DocPos.ZERO)))
    true
}

/** Move the selection to the end of the document. */
val cursorDocEnd: (EditorSession) -> Boolean = { view ->
    view.dispatch(setSel(EditorSelection.single(view.state.doc.endPos)))
    true
}

/** Move the selection one page up. */
val cursorPageUp: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range ->
        if (range.empty) moveByPage(view, range, forward = false) else rangeEnd(range, false)
    }
}

/** Move the selection one page down. */
val cursorPageDown: (EditorSession) -> Boolean = { view ->
    moveSel(view) { range ->
        if (range.empty) moveByPage(view, range, forward = true) else rangeEnd(range, true)
    }
}

/**
 * Move the cursor by one page worth of lines.
 *
 * Computes the visible line count from the first and last visible line
 * coordinates. Falls back to a default of 20 lines when coordinates
 * are unavailable.
 */
private fun moveByPage(
    view: EditorSession,
    sel: SelectionRange,
    forward: Boolean,
    extend: Boolean = false
): SelectionRange {
    val doc = view.state.doc
    val currentLine = doc.lineAt(sel.head)
    val goalCol = sel.goalColumn
        ?: (sel.head.value - currentLine.from.value)

    // Try to compute page size from editor coordinates
    val pageLines = estimatePageSize(view, sel) ?: DEFAULT_PAGE_SIZE
    val dir = if (forward) 1 else -1
    val targetLineNum = (currentLine.number.value + dir * pageLines)
        .coerceIn(1, doc.lines)
    val targetLine = doc.line(LineNumber(targetLineNum))
    val targetCol = goalCol.coerceAtMost(targetLine.text.length)
    val newPos = DocPos(targetLine.from.value + targetCol)

    val anchor = if (extend) sel.anchor else newPos
    return if (extend) {
        EditorSelection.range(anchor, newPos, goalColumn = goalCol)
    } else {
        EditorSelection.cursor(newPos, goalColumn = goalCol)
    }
}

/**
 * Estimate the number of lines visible in one "page" of the editor.
 *
 * Uses coordinates of two lines to determine line height, then divides
 * the total visible area by line height.
 */
private fun estimatePageSize(view: EditorSession, sel: SelectionRange): Int? {
    val doc = view.state.doc
    val line = doc.lineAt(sel.head)
    val coords = view.coordsAtPos(sel.head.value, 1) ?: return null
    val lineHeight = coords.bottom - coords.top
    if (lineHeight <= 0f) return null

    // Get the position of the first line to compute visible area
    val firstLineCoords = view.coordsAtPos(0, 1) ?: return null
    val lastLine = doc.line(LineNumber(doc.lines))
    val lastLineCoords = view.coordsAtPos(lastLine.from.value, 1) ?: return null

    val totalHeight = lastLineCoords.bottom - firstLineCoords.top
    val visibleLines = (totalHeight / lineHeight).toInt().coerceAtLeast(1)
    // Use the smaller of visible lines and document lines as page size
    // Subtract a margin (5 lines like CM6 does: "height - 5")
    return (visibleLines - 1).coerceAtLeast(1)
}

private const val DEFAULT_PAGE_SIZE = 20

// --- Selection commands ---

/** Move the selection head one character to the left, leaving the anchor in place. */
val selectCharLeft: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByChar(view, range, !ltrAtCursor(view)) }
}

/** Move the selection head one character to the right. */
val selectCharRight: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByChar(view, range, ltrAtCursor(view)) }
}

/** Move the selection head one character forward. */
val selectCharForward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByChar(view, range, true) }
}

/** Move the selection head one character backward. */
val selectCharBackward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByChar(view, range, false) }
}

/** Move the selection head one character forward by logical (non-direction aware) string index order. */
val selectCharForwardLogical: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> byCharLogical(view.state, range, true) }
}

/** Move the selection head one character backward by logical string index order. */
val selectCharBackwardLogical: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> byCharLogical(view.state, range, false) }
}

/** Move the selection head one group to the left. */
val selectGroupLeft: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByGroup(view, range, !ltrAtCursor(view)) }
}

/** Move the selection head one group to the right. */
val selectGroupRight: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByGroup(view, range, ltrAtCursor(view)) }
}

/** Move the selection head one group forward. */
val selectGroupForward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByGroup(view, range, true) }
}

/** Move the selection head one group backward. */
val selectGroupBackward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByGroup(view, range, false) }
}

/**
 * Move the selection head one group forward in the default Windows style, skipping to the start of
 * the next group.
 */
val selectGroupForwardWin: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range ->
        moveByChar(view, range, true) { start -> toGroupStart(view, range.head, start) }
    }
}

/** Move the selection head over the next syntactic element to the left. */
val selectSyntaxLeft: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveBySyntax(view.state, range, !ltrAtCursor(view)) }
}

/** Move the selection head over the next syntactic element to the right. */
val selectSyntaxRight: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveBySyntax(view.state, range, ltrAtCursor(view)) }
}

/** Move the selection head one line up. */
val selectLineUp: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveVertically(view, range, forward = false) }
}

/** Move the selection head one line down. */
val selectLineDown: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveVertically(view, range, forward = true) }
}

/** Move the selection head to the start of the line. */
val selectLineStart: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> EditorSelection.cursor(view.state.doc.lineAt(range.head).from) }
}

/** Move the selection head to the end of the line. */
val selectLineEnd: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> EditorSelection.cursor(view.state.doc.lineAt(range.head).to) }
}

/** Move the selection head to the next line boundary. */
val selectLineBoundaryForward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByLineBoundary(view, range, true) }
}

/** Move the selection head to the previous line boundary. */
val selectLineBoundaryBackward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByLineBoundary(view, range, false) }
}

/** Move the selection head one line boundary to the left. */
val selectLineBoundaryLeft: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByLineBoundary(view, range, !ltrAtCursor(view)) }
}

/** Move the selection head one line boundary to the right. */
val selectLineBoundaryRight: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByLineBoundary(view, range, ltrAtCursor(view)) }
}

/** Move the selection head one page up. */
val selectPageUp: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByPage(view, range, forward = false) }
}

/** Move the selection head one page down. */
val selectPageDown: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveByPage(view, range, forward = true) }
}

/** Move the selection head to the start of the document. */
val selectDocStart: (EditorSession) -> Boolean = { view ->
    view.dispatch(setSel(EditorSelection.single(view.state.selection.main.anchor, DocPos.ZERO)))
    true
}

/** Move the selection head to the end of the document. */
val selectDocEnd: (EditorSession) -> Boolean = { view ->
    view.dispatch(
        setSel(EditorSelection.single(view.state.selection.main.anchor, view.state.doc.endPos))
    )
    true
}

/** Select the entire document. */
val selectAll: (EditorSession) -> Boolean = { view ->
    view.dispatch(
        TransactionSpec(
            selection = SelectionSpec.EditorSelectionSpec(
                EditorSelection.single(DocPos.ZERO, view.state.doc.endPos)
            ),
            userEvent = "select"
        )
    )
    true
}

/** Expand the selection to cover entire lines. */
val selectLine: (EditorSession) -> Boolean = { view ->
    val state = view.state
    val ranges = selectedLineBlocks(state).map { block ->
        EditorSelection.range(block.from, minOf(block.to + 1, state.doc.endPos))
    }
    view.dispatch(
        TransactionSpec(
            selection = SelectionSpec.EditorSelectionSpec(EditorSelection.create(ranges)),
            userEvent = "select"
        )
    )
    true
}

// --- Deletion commands ---

/**
 * Delete the selection, or, for cursor selections, the character or indentation unit before the
 * cursor.
 */
val deleteCharBackward: (EditorSession) -> Boolean = { view -> deleteByChar(view, false, true) }

/** Delete the selection or the character after the cursor. */
val deleteCharForward: (EditorSession) -> Boolean = { view -> deleteByChar(view, true, false) }

/**
 * Delete the selection or the character before the cursor. Unlike [deleteCharBackward], this never
 * deletes a whole indentation unit in one go.
 */
val deleteCharBackwardStrict: (
    EditorSession
) -> Boolean = { view -> deleteByChar(view, false, false) }

/** Delete one word group backward. */
val deleteGroupBackward: (EditorSession) -> Boolean = { view ->
    deleteByGroup(view, forward = false)
}

/** Delete one word group forward. */
val deleteGroupForward: (EditorSession) -> Boolean = { view ->
    deleteByGroup(view, forward = true)
}

/**
 * Shared implementation for [deleteGroupBackward] and [deleteGroupForward].
 * Matches the upstream CM6 `deleteByGroup` logic, using [findClusterBreak]
 * for proper Unicode cluster handling and skipping groups of whitespace
 * only when they consist of a single space.
 */
private fun deleteByGroup(view: EditorSession, forward: Boolean): Boolean = deleteBy(view) { sel ->
    val state = view.state
    var pos = sel.head
    val line = state.doc.lineAt(pos)
    val categorize = state.charCategorizer(pos)
    var cat: CharCategory? = null
    while (true) {
        if (pos == (if (forward) line.to else line.from)) {
            if (pos == sel.head &&
                line.number != (
                    if (forward) LineNumber(state.doc.lines) else LineNumber.FIRST
                    )
            ) {
                pos += if (forward) 1 else -1
            }
            break
        }
        val next = DocPos(
            findClusterBreak(line.text, (pos - line.from), forward) +
                line.from.value
        )
        val nextCharFrom = minOf(pos, next)
        val nextCharTo = maxOf(pos, next)
        val nextChar = line.text.substring(
            (nextCharFrom - line.from),
            (nextCharTo - line.from)
        )
        val nextCat = categorize(nextChar)
        if (cat != null && nextCat != cat) break
        if (nextChar != " " || pos != sel.head) cat = nextCat
        pos = next
    }
    pos
}

/**
 * Delete to the start of the next word group (Windows
 * convention). Deletes through trailing whitespace to the
 * beginning of the next word.
 *
 * @see cursorGroupForwardWin
 */
val deleteGroupForwardWin: (EditorSession) -> Boolean = { view ->
    deleteBy(view) { sel ->
        moveByChar(view, sel, true) { start -> toGroupStart(view, sel.head, start) }.head
    }
}

/**
 * Delete the selection, or, if it is a cursor selection, delete to the start of the line or the
 * next line wrap before the cursor. Without line wrapping that is the start of the line; at the
 * start of a line, the line break before it.
 */
val deleteLineBoundaryBackward: (EditorSession) -> Boolean = { view ->
    deleteBy(view) { sel ->
        val lineStart = view.state.doc.lineAt(sel.head).from
        if (sel.head > lineStart) lineStart else maxOf(DocPos.ZERO, sel.head - 1)
    }
}

/**
 * Delete the selection, or, if it is a cursor selection, delete to the end of the line or the next
 * line wrap after the cursor. Without line wrapping that is the end of the line; at the end of a
 * line, the line break after it.
 */
val deleteLineBoundaryForward: (EditorSession) -> Boolean = { view ->
    deleteBy(view) { sel ->
        val lineEnd = view.state.doc.lineAt(sel.head).to
        if (sel.head < lineEnd) lineEnd else minOf(view.state.doc.endPos, sel.head + 1)
    }
}

/**
 * Delete the selection, or, if it is a cursor selection, delete to the start of the line. If the
 * cursor is directly at the start of the line, delete the line break before it.
 */
val deleteToLineStart: (EditorSession) -> Boolean = { view ->
    deleteBy(view) { sel ->
        val lineStart = view.state.doc.lineAt(sel.head).from
        if (sel.head > lineStart) lineStart else maxOf(DocPos.ZERO, sel.head - 1)
    }
}

/**
 * Delete the selection, or, if it is a cursor selection, delete to the end of the line. If the
 * cursor is directly at the end of the line, delete the line break after it.
 */
val deleteToLineEnd: (EditorSession) -> Boolean = { view ->
    deleteBy(view) { sel ->
        val lineEnd = view.state.doc.lineAt(sel.head).to
        if (sel.head < lineEnd) lineEnd else minOf(view.state.doc.endPos, sel.head + 1)
    }
}

/** Delete the selected line(s), including a line break. */
val deleteLine: (EditorSession) -> Boolean = { view ->
    val state = view.state
    if (state.readOnly) {
        false
    } else {
        val docEnd = state.doc.endPos
        val changes = state.changes(
            ChangeSpec.Multi(
                selectedLineBlocks(state).map { block ->
                    // Take the line break before the block, or after it
                    // when the block starts the document.
                    if (block.from > DocPos.ZERO) {
                        ChangeSpec.Single(block.from - 1, block.to)
                    } else if (block.to < docEnd) {
                        ChangeSpec.Single(block.from, block.to + 1)
                    } else {
                        ChangeSpec.Single(block.from, block.to)
                    }
                }
            )
        )
        val selection = EditorSelection.create(
            state.selection.ranges.map { moveVertically(view, it, forward = true) },
            state.selection.mainIndex
        ).map(changes)
        view.dispatch(
            TransactionSpec(
                changes = ChangeSpec.Set(changes),
                selection = SelectionSpec.EditorSelectionSpec(selection),
                scrollIntoView = true,
                userEvent = "delete.line",
                annotations = listOf(Transaction.addToHistory.of(true))
            )
        )
        true
    }
}

/**
 * Remove trailing whitespace from every line in the document.
 *
 * This command does not require a selection — it operates on the
 * entire document.
 */
val deleteTrailingWhitespace: (EditorSession) -> Boolean = { view ->
    val state = view.state
    if (state.readOnly) {
        false
    } else {
        val trailingWs = jsRegex("\\s+$")
        val changes = mutableListOf<ChangeSpec>()
        for (i in 1..state.doc.lines) {
            val line = state.doc.line(LineNumber(i))
            val match = trailingWs.find(line.text)
            if (match != null) {
                changes.add(
                    ChangeSpec.Single(line.from + match.range.first, line.to)
                )
            }
        }
        if (changes.isEmpty()) {
            false
        } else {
            view.dispatch(
                TransactionSpec(
                    changes = ChangeSpec.Multi(changes),
                    userEvent = "delete"
                )
            )
            true
        }
    }
}

/**
 * Upstream's `deleteBy`: delete each non-empty range, or from each cursor to where [by] puts it,
 * widened over any [atomicRanges] the deletion would cut into. False, with nothing dispatched,
 * when nothing would be deleted.
 */
private fun deleteBy(view: EditorSession, by: (SelectionRange) -> DocPos): Boolean {
    val state = view.state
    if (state.readOnly) return false
    var event = "delete.selection"
    val spec = state.changeByRange { range ->
        var from = range.from
        var to = range.to
        if (from == to) {
            var towards = by(range)
            if (towards < from) {
                event = "delete.backward"
                towards = skipAtomic(view, towards, false)
            } else if (towards > from) {
                event = "delete.forward"
                towards = skipAtomic(view, towards, true)
            }
            from = minOf(from, towards)
            to = maxOf(to, towards)
        } else {
            from = skipAtomic(view, from, false)
            to = skipAtomic(view, to, true)
        }
        if (from == to) {
            ChangeByRangeResult(range = range)
        } else {
            ChangeByRangeResult(
                range = EditorSelection.cursor(from, if (from < range.head) -1 else 1),
                changes = ChangeSpec.Single(from, to)
            )
        }
    }
    if ((spec.changes as ChangeSpec.Set).changeSet.empty) return false
    view.dispatch(spec.copy(scrollIntoView = true, userEvent = event))
    return true
}

/** Upstream's `skipAtomic`: move [pos] out of any atomic range it falls strictly inside. */
private fun skipAtomic(view: EditorSession, pos: DocPos, forward: Boolean): DocPos {
    var result = pos
    for (ranges in view.state.facet(atomicRanges)) {
        ranges.between(result, result) { from, to, _ ->
            if (from < result.value && to > result.value) result = DocPos(if (forward) to else from)
            null
        }
    }
    return result
}

// Upstream's regular expressions here use JavaScript's `\s`, so these go through [jsRegex].
private val jsWhitespaceChar = jsRegex("\\s")
private val leadingJsWhitespace = jsRegex("^\\s*")
private val nonSpace = jsRegex("\\S")

private fun isJsWhitespace(c: Char): Boolean = jsWhitespaceChar.matches(c.toString())

private val nonSpaceOrTab = Regex("[^ \\t]")
private val variationSelector = Regex("[\\ufe00-\\ufe0f]")

/**
 * Upstream's `deleteByChar`. Going backward with [byIndentUnit] through leading whitespace, delete
 * back to the previous indentation-unit column (or one tab). Otherwise delete one grapheme cluster,
 * except that going backward only one extending character (such as a combining mark) goes, while a
 * variation selector goes together with its base; at a line edge, delete the line break.
 */
private fun deleteByChar(view: EditorSession, forward: Boolean, byIndentUnit: Boolean): Boolean =
    deleteBy(view) { range ->
        val state = view.state
        var pos = range.from
        val line = state.doc.lineAt(pos)
        val before = line.text.substring(0, pos - line.from)
        if (byIndentUnit &&
            !forward &&
            pos > line.from &&
            pos < line.from + 200 &&
            !nonSpaceOrTab.containsMatchIn(before)
        ) {
            if (before.last() == '\t') return@deleteBy pos - 1
            val unit = getIndentUnit(state)
            val col = countColumn(before, state.tabSize)
            val drop = (col % unit).takeIf { it != 0 } ?: unit
            var i = 0
            while (i < drop && before[before.length - 1 - i] == ' ') {
                pos -= 1
                i++
            }
            pos
        } else {
            var targetPos =
                line.from + findClusterBreak(line.text, pos - line.from, forward, forward)
            if (targetPos == pos && line.number.value != (if (forward) state.doc.lines else 1)) {
                targetPos += if (forward) 1 else -1
            } else if (!forward &&
                variationSelector.containsMatchIn(
                    line.text.substring(
                        targetPos - line.from,
                        pos - line.from
                    )
                )
            ) {
                targetPos =
                    line.from + findClusterBreak(line.text, targetPos - line.from, false, false)
            }
            targetPos
        }
    }

// --- Text insertion commands ---

/** Insert a newline. */
val insertNewline: (EditorSession) -> Boolean = { view ->
    if (view.state.readOnly) {
        false
    } else {
        view.dispatch(
            view.state.replaceSelection(view.state.lineBreak).copy(
                scrollIntoView = true,
                userEvent = "input"
            )
        )
        true
    }
}

/**
 * Upstream's `isBetweenBrackets`: the range to replace when Enter "explodes" a bracket pair, either
 * the cursor itself between `()`, `[]` or `{}`, or the space between two syntax nodes the language
 * marks as a matching pair on one line.
 */
private fun isBetweenBrackets(state: EditorState, pos: DocPos): Pair<DocPos, DocPos>? {
    val around = state.sliceDoc(maxOf(DocPos.ZERO, pos - 1), minOf(state.doc.endPos, pos + 1))
    if (around == "()" || around == "[]" || around == "{}") return pos to pos
    val context = syntaxTree(state).resolveInner(pos.value)
    val before = context.childBefore(pos.value)
    val after = context.childAfter(pos.value)
    if (before != null && after != null && before.to <= pos.value && after.from >= pos.value) {
        val closedBy = before.type.prop(NodeProp.closedBy)
        if (closedBy != null &&
            after.name in closedBy &&
            state.doc.lineAt(DocPos(before.to)).from == state.doc.lineAt(DocPos(after.from)).from &&
            !nonSpace.containsMatchIn(state.sliceDoc(DocPos(before.to), DocPos(after.from)))
        ) {
            return DocPos(before.to) to DocPos(after.from)
        }
    }
    return null
}

/**
 * Replace the selection with a newline and indent the newly created line(s). If the current line
 * consists only of whitespace, this also deletes that whitespace. When the cursor is between
 * matching brackets, an additional newline is inserted after the cursor.
 */
val insertNewlineAndIndent: (
    EditorSession
) -> Boolean = { view -> newlineAndIndent(view, atEof = false) }

/** Upstream's `newlineAndIndent`: [insertNewlineAndIndent], or with [atEof] [insertBlankLine]. */
private fun newlineAndIndent(view: EditorSession, atEof: Boolean): Boolean {
    val state = view.state
    if (state.readOnly) return false
    val spec = state.changeByRange { range ->
        var from = range.from
        var to = range.to
        val line = state.doc.lineAt(from)
        val explode = if (!atEof && from == to) isBetweenBrackets(state, from) else null
        if (atEof) {
            from = (if (to <= line.to) line else state.doc.lineAt(to)).to
            to = from
        }
        val cx = IndentContext(state, simulateBreak = from, simulateDoubleBreak = explode != null)
        val indent = getIndentation(cx, from)
            ?: countColumn(
                leadingJsWhitespace.find(state.doc.lineAt(from).text)?.value ?: "",
                state.tabSize
            )
        while (to < line.to && isJsWhitespace(line.text[to - line.from])) to += 1
        if (explode != null) {
            from = explode.first
            to = explode.second
        } else if (from > line.from &&
            from < line.from + 100 &&
            // Upstream slices the line by a document position here, not a line offset.
            !nonSpace.containsMatchIn(line.text.take(from.value))
        ) {
            from = line.from
        }
        val insert = mutableListOf("", indentString(state, indent))
        if (explode != null) insert.add(indentString(state, cx.lineIndent(line.from, -1)))
        ChangeByRangeResult(
            range = EditorSelection.cursor(from + 1 + insert[1].length),
            changes = ChangeSpec.Single(
                from,
                to,
                InsertContent.StringContent(insert.joinToString("\n"))
            )
        )
    }
    view.dispatch(spec.copy(scrollIntoView = true, userEvent = "input"))
    return true
}

/**
 * Insert a newline and auto-indent. This is an alias for
 * [insertNewlineAndIndent], exported as a separate name to match
 * the upstream CodeMirror API.
 */
val newlineAndIndent: (EditorSession) -> Boolean = insertNewlineAndIndent

/**
 * Insert a tab character at the cursor, or indent the selected lines
 * with [indentMore] when any range is non-empty.
 */
val insertTab: (EditorSession) -> Boolean = { view ->
    if (view.state.readOnly) {
        false
    } else if (view.state.selection.ranges.any { !it.empty }) {
        indentMore(view)
    } else {
        view.dispatch(
            view.state.replaceSelection("\t").copy(
                scrollIntoView = true,
                userEvent = "input"
            )
        )
        true
    }
}

/**
 * Insert a newline, but keep the cursor before it
 * (splits the line without moving cursor down).
 */
val splitLine: (EditorSession) -> Boolean = { view ->
    if (view.state.readOnly) {
        false
    } else {
        val state = view.state
        val spec = state.changeByRange { sel ->
            ChangeByRangeResult(
                range = EditorSelection.cursor(sel.from),
                changes = ChangeSpec.Single(
                    sel.from,
                    sel.to,
                    InsertContent.StringContent(state.lineBreak)
                )
            )
        }
        view.dispatch(
            spec.copy(
                scrollIntoView = true,
                userEvent = "input"
            )
        )
        true
    }
}

/** Swap the characters (grapheme clusters) before and after the cursor. */
val transposeChars: (EditorSession) -> Boolean = { view ->
    val state = view.state
    val canTranspose: (SelectionRange) -> Boolean = {
        it.empty && it.from > DocPos.ZERO && it.from < state.doc.endPos
    }
    if (state.readOnly || state.selection.ranges.none(canTranspose)) {
        false
    } else {
        val spec = state.changeByRange { sel ->
            if (!canTranspose(sel)) {
                ChangeByRangeResult(range = sel)
            } else {
                val pos = sel.from
                val line = state.doc.lineAt(pos)
                val col = pos - line.from
                val from = if (pos == line.from) {
                    pos - 1
                } else {
                    line.from + findClusterBreak(line.text, col, forward = false)
                }
                val to = if (pos == line.to) {
                    pos + 1
                } else {
                    line.from + findClusterBreak(line.text, col, forward = true)
                }
                ChangeByRangeResult(
                    range = EditorSelection.cursor(to),
                    changes = ChangeSpec.Single(
                        from,
                        to,
                        InsertContent.StringContent(
                            state.sliceDoc(pos, to) + state.sliceDoc(from, pos)
                        )
                    )
                )
            }
        }
        view.dispatch(
            spec.copy(
                scrollIntoView = true,
                userEvent = "move.character"
            )
        )
        true
    }
}

// --- Simplify / collapse selection ---

/**
 * Simplify the current selection. When multiple ranges are selected, reduce it to its main range.
 * Otherwise, if the selection is non-empty, convert it to a cursor selection.
 */
val simplifySelection: (EditorSession) -> Boolean = { view ->
    val cur = view.state.selection
    val selection = when {
        cur.ranges.size > 1 -> EditorSelection.create(listOf(cur.main))
        !cur.main.empty -> EditorSelection.create(listOf(EditorSelection.cursor(cur.main.head)))
        else -> null
    }
    if (selection == null) {
        false
    } else {
        view.dispatch(setSel(selection))
        true
    }
}

// --- Multi-cursor commands ---

/**
 * Add a cursor on the line above each existing cursor head.
 * Creates a new selection range at the vertically projected
 * position, keeping all existing selections.
 */
val addCursorAbove: (EditorSession) -> Boolean = { view ->
    addCursorVertically(view, forward = false)
}

/**
 * Add a cursor on the line below each existing cursor head.
 *
 * @see addCursorAbove
 */
val addCursorBelow: (EditorSession) -> Boolean = { view ->
    addCursorVertically(view, forward = true)
}

// --- Blank line insertion ---

/** Create a blank, indented line below the current line. */
val insertBlankLine: (EditorSession) -> Boolean = { view -> newlineAndIndent(view, atEof = true) }

/**
 * Insert a newline and copy the leading whitespace from the current line
 * without any smart indentation logic.
 */
val insertNewlineKeepIndent: (EditorSession) -> Boolean = { view ->
    if (view.state.readOnly) {
        false
    } else {
        val state = view.state
        val spec = state.changeByRange { sel ->
            val line = state.doc.lineAt(sel.head)
            val indent = line.text.takeWhile { it == ' ' || it == '\t' }
            val insert = state.lineBreak + indent
            ChangeByRangeResult(
                range = EditorSelection.cursor(sel.from + insert.length),
                changes = ChangeSpec.Single(
                    sel.from,
                    sel.to,
                    InsertContent.StringContent(insert)
                )
            )
        }
        view.dispatch(
            spec.copy(
                scrollIntoView = true,
                userEvent = "input"
            )
        )
        true
    }
}

// --- Subword movement commands ---

/** Move the selection one group or camel-case subword forward. */
val cursorSubwordForward: (EditorSession) -> Boolean = { view ->
    cursorBySubword(view, true)
}

/** Move the selection one group or camel-case subword backward. */
val cursorSubwordBackward: (EditorSession) -> Boolean = { view ->
    cursorBySubword(view, false)
}

/** Move the selection head one group or camel-case subword forward. */
val selectSubwordForward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveBySubword(view, range, true) }
}

/** Move the selection head one group or subword backward. */
val selectSubwordBackward: (EditorSession) -> Boolean = { view ->
    extendSel(view) { range -> moveBySubword(view, range, false) }
}

// --- Bracket matching commands ---

/**
 * The bracket match around [pos]: a bracket ending or starting at [pos], then one just
 * before or after it, in upstream's `toMatchingBracket` order.
 */
private fun bracketMatchNear(state: EditorState, pos: DocPos): MatchResult? =
    matchBrackets(state, pos, -1)
        ?: matchBrackets(state, pos, 1)
        ?: (if (pos > DocPos.ZERO) matchBrackets(state, pos - 1, 1) else null)
        ?: (if (pos < state.doc.endPos) matchBrackets(state, pos + 1, -1) else null)

private fun toMatchingBracket(view: EditorSession, extend: Boolean): Boolean {
    val state = view.state
    var found = false
    val selection = updateSel(state.selection) { range ->
        val matching = bracketMatchNear(state, range.head)
        val end = matching?.end
        if (matching == null || end == null) {
            range
        } else {
            found = true
            val head = if (matching.start.from == range.head) end.to else end.from
            if (extend) EditorSelection.range(range.anchor, head) else EditorSelection.cursor(head)
        }
    }
    if (!found) return false
    view.dispatch(setSel(selection))
    return true
}

/** Move the selection to the bracket matching the one it is currently on, if any. */
val cursorMatchingBracket: (EditorSession) -> Boolean = { view ->
    toMatchingBracket(view, extend = false)
}

/** Extend the selection to the bracket matching the one the selection head is currently on, if any. */
val selectMatchingBracket: (EditorSession) -> Boolean = { view ->
    toMatchingBracket(view, extend = true)
}

/**
 * Select the next syntactic construct that is larger than the selection. This only works insofar as
 * the language provider builds a full syntax tree.
 */
val selectParentSyntax: (EditorSession) -> Boolean = { view ->
    val state = view.state
    val selection = updateSel(state.selection) { range ->
        val tree = syntaxTree(state)
        var stack = tree.resolveStack(range.from.value, 1)
        if (range.empty) {
            val stackBefore = tree.resolveStack(range.from.value, -1)
            if (stackBefore.node.from >= stack.node.from && stackBefore.node.to <= stack.node.to) {
                stack = stackBefore
            }
        }
        var cur: NodeIterator? = stack
        var result = range
        while (cur != null) {
            val node = cur.node
            if (
                (
                    (node.from < range.from.value && node.to >= range.to.value) ||
                        (node.to > range.to.value && node.from <= range.from.value)
                    ) &&
                cur.next != null
            ) {
                result = EditorSelection.range(DocPos(node.to), DocPos(node.from))
                break
            }
            cur = cur.next
        }
        result
    }
    if (selection == state.selection) {
        false
    } else {
        view.dispatch(setSel(selection))
        true
    }
}

/**
 * Select the next occurrence of the current selection text (Ctrl-D style).
 *
 * If the cursor has no selection, selects the current word.
 * If the cursor has a selection, finds and adds the next occurrence
 * of the selected text as an additional selection range.
 */
val selectNextOccurrence: (EditorSession) -> Boolean = { view ->
    val state = view.state
    val sel = state.selection.main
    if (sel.empty) {
        // No selection: select the word at cursor
        val word = state.wordAt(sel.head)
        if (word != null) {
            view.dispatch(
                TransactionSpec(
                    selection = SelectionSpec.EditorSelectionSpec(
                        EditorSelection.single(word.from, word.to)
                    ),
                    userEvent = "select"
                )
            )
            true
        } else {
            false
        }
    } else {
        // Has selection: find next occurrence and add it
        val searchText = state.sliceDoc(sel.from, sel.to)
        val docLen = state.doc.length
        val existingRanges = state.selection.ranges

        // Search forward from the end of the current main selection
        var found: Pair<DocPos, DocPos>? = null
        val searchStart = sel.to
        // Search from current position to end of document
        for (i in searchStart.value..docLen - searchText.length) {
            val pos = DocPos(i)
            if (state.sliceDoc(pos, pos + searchText.length) == searchText) {
                // Make sure this range doesn't overlap an existing selection
                val overlaps = existingRanges.any { r ->
                    pos < r.to && pos + searchText.length > r.from
                }
                if (!overlaps) {
                    found = pos to (pos + searchText.length)
                    break
                }
            }
        }
        // Wrap around if not found
        if (found == null) {
            for (i in 0..searchStart.value - 1) {
                val pos = DocPos(i)
                if (i + searchText.length > docLen) break
                if (state.sliceDoc(pos, pos + searchText.length) == searchText) {
                    val overlaps = existingRanges.any { r ->
                        pos < r.to && pos + searchText.length > r.from
                    }
                    if (!overlaps) {
                        found = pos to (pos + searchText.length)
                        break
                    }
                }
            }
        }

        if (found != null) {
            val newRange = EditorSelection.range(found.first, found.second)
            val allRanges = existingRanges.toList() + newRange
            view.dispatch(
                TransactionSpec(
                    selection = SelectionSpec.EditorSelectionSpec(
                        EditorSelection.create(
                            allRanges,
                            allRanges.size - 1
                        )
                    ),
                    scrollIntoView = true,
                    userEvent = "select"
                )
            )
            true
        } else {
            false
        }
    }
}

// --- Helper functions for new command variants ---

/**
 * Add a new cursor above or below each existing cursor head.
 */
private fun addCursorVertically(view: EditorSession, forward: Boolean): Boolean {
    val state = view.state
    val newRanges = mutableListOf<SelectionRange>()
    newRanges.addAll(state.selection.ranges)

    for (sel in state.selection.ranges) {
        val projected = moveVertically(view, sel, forward)
        // Only add if the new position is different from the original
        if (projected.head != sel.head) {
            newRanges.add(EditorSelection.cursor(projected.head))
        }
    }

    if (newRanges.size == state.selection.ranges.size) return false

    val newSel = EditorSelection.create(newRanges, newRanges.size - 1)
    view.dispatch(
        TransactionSpec(
            selection = SelectionSpec.EditorSelectionSpec(newSel),
            scrollIntoView = true,
            userEvent = "select"
        )
    )
    return true
}
