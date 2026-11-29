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
import com.monkopedia.kodemirror.language.getIndentUnit
import com.monkopedia.kodemirror.language.getIndentation
import com.monkopedia.kodemirror.language.indentString
import com.monkopedia.kodemirror.state.ChangeByRangeResult
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.Line
import com.monkopedia.kodemirror.state.SelectionRange
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.countColumn
import com.monkopedia.kodemirror.view.EditorSession

/**
 * Add one level of indentation to each line in the selection.
 */
val indentMore: (EditorSession) -> Boolean = { view ->
    changeIndent(view, add = true)
}

/**
 * Remove one level of indentation from each line in the selection.
 */
val indentLess: (EditorSession) -> Boolean = { view ->
    changeIndent(view, add = false)
}

/**
 * Turn [tab-focus mode][EditorSession.setTabFocusMode] on or off. While it is on, the editor's
 * key bindings do not capture Tab or Shift-Tab, so the keyboard can move focus out of the editor.
 */
val toggleTabFocusMode: (EditorSession) -> Boolean = { view ->
    view.setTabFocusMode()
    true
}

/**
 * Turn [tab-focus mode][EditorSession.setTabFocusMode] on for two seconds, or until another key
 * is pressed.
 */
val temporarilySetTabFocusMode: (EditorSession) -> Boolean = { view ->
    view.setTabFocusMode(2000L)
    true
}

/**
 * Auto-indent the lines touched by the selection, replacing each line's
 * existing leading whitespace with the indentation computed by the
 * language's [getIndentation] (indent service / tree strategy).
 *
 * Lines for which `getIndentation` returns `null` (no opinion) are left
 * untouched. When the cursor sits within a line's old indentation, it is
 * moved to the end of the new indentation, matching upstream
 * `@codemirror/commands` `indentSelection`. Lines re-indented earlier in the
 * same pass count with their new indentation (via
 * [IndentContext.overrideIndentation]), so nested lines follow their parents.
 */
val indentSelection: (EditorSession) -> Boolean = { view ->
    val state = view.state
    if (state.readOnly) {
        false
    } else {
        val updated = mutableMapOf<DocPos, Int>()
        val context = IndentContext(state, overrideIndentation = { updated[it] })
        val spec = changeBySelectedLine(state) { line, changes, range ->
            indentLine(context, updated, line, range, changes)
        }
        view.dispatch(spec.copy(userEvent = "indent"))
        true
    }
}

/**
 * Compute and append the re-indentation change for [line], mirroring the
 * per-line body of upstream's `indentSelection`.
 */
private fun indentLine(
    context: IndentContext,
    updated: MutableMap<DocPos, Int>,
    line: Line,
    range: SelectionRange,
    changes: MutableList<ChangeSpec>
) {
    val state = context.state
    var indent = getIndentation(context, line.from) ?: return
    if (line.text.none { !it.isWhitespace() }) indent = 0
    val cur = line.text.takeWhile { it == ' ' || it == '\t' }
    val norm = indentString(state, indent)
    if (cur != norm || range.from < line.from + cur.length) {
        updated[line.from] = indent
        changes.add(
            ChangeSpec.Single(
                line.from,
                line.from + cur.length,
                InsertContent.StringContent(norm)
            )
        )
    }
}

/**
 * Call [f] once for each line touched by the selection (each line only
 * once, even when several ranges touch it), mapping every range through
 * its own changes with assoc 1. Mirrors upstream `changeBySelectedLine`.
 */
private fun changeBySelectedLine(
    state: EditorState,
    f: (Line, MutableList<ChangeSpec>, SelectionRange) -> Unit
): TransactionSpec {
    var atLine = -1
    return state.changeByRange { range ->
        val changes = mutableListOf<ChangeSpec>()
        var pos = range.from
        while (pos <= range.to) {
            val line = state.doc.lineAt(pos)
            if (line.number.value > atLine && (range.empty || range.to > line.from)) {
                f(line, changes, range)
                atLine = line.number.value
            }
            pos = line.to + 1
        }
        val changeSet = state.changes(ChangeSpec.Multi(changes))
        ChangeByRangeResult(
            range = EditorSelection.range(
                changeSet.mapPos(range.anchor, 1),
                changeSet.mapPos(range.head, 1)
            ),
            changes = ChangeSpec.Set(changeSet)
        )
    }
}

private fun changeIndent(view: EditorSession, add: Boolean): Boolean {
    val state = view.state
    if (state.readOnly) return false

    val indentSize = getIndentUnit(state)
    val indent = " ".repeat(indentSize)
    var changed = false
    val spec = changeBySelectedLine(state) { line, changes, _ ->
        if (add) {
            changes.add(
                ChangeSpec.Single(line.from, line.from, InsertContent.StringContent(indent))
            )
            changed = true
            return@changeBySelectedLine
        }
        // Match CM6's indentLess: compute the current column width of
        // leading whitespace, then generate the new (shorter) indent
        // string. Only replace the differing suffix so that the cursor
        // stays in place when it's within the common prefix.
        val space = line.text.takeWhile { it == ' ' || it == '\t' }
        if (space.isEmpty()) return@changeBySelectedLine
        val col = countColumn(space, state.tabSize)
        val newIndent = indentString(state, (col - indentSize).coerceAtLeast(0))
        var keep = 0
        while (
            keep < space.length &&
            keep < newIndent.length &&
            space[keep] == newIndent[keep]
        ) {
            keep++
        }
        changes.add(
            ChangeSpec.Single(
                line.from + keep,
                line.from + space.length,
                InsertContent.StringContent(newIndent.substring(keep))
            )
        )
        changed = true
    }
    if (!changed) return false

    view.dispatch(
        spec.copy(
            scrollIntoView = true,
            userEvent = if (add) "indent.more" else "indent.less",
            annotations = listOf(Transaction.addToHistory.of(true))
        )
    )
    return true
}
