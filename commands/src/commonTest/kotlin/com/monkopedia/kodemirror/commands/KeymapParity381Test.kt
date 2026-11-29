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

import com.monkopedia.kodemirror.view.KeyBinding
import com.monkopedia.kodemirror.view.clipboardCopy
import com.monkopedia.kodemirror.view.clipboardCut
import com.monkopedia.kodemirror.view.clipboardPaste
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The keymaps against `@codemirror/commands` 6.10.2 (#381): every binding, its platform keys,
 * commands and `preventDefault`, in upstream's order (`km-health-20261015-npm/issue-381/
 * keymap-list.mjs`). Two documented differences are applied to upstream's lists: `Alt-A` is
 * spelled `Alt-Shift-a`, as the port names shifted letters, and `toggleTabFocusMode`, which the
 * port lacks, is left out. The port's own extra bindings are removed from its lists before
 * comparing.
 */
class KeymapParity381Test {

    private val portOnly = setOf(clipboardCopy, clipboardCut, clipboardPaste, selectNextOccurrence)

    private fun withoutPortOnly(list: List<KeyBinding>) = list.filter { it.run !in portOnly }

    @Test
    fun keymapsMatchUpstream() {
        val emacsStyleUpstream = listOf(
            KeyBinding(
                key = "Ctrl-b",
                run = cursorCharLeft,
                shift = selectCharLeft,
                preventDefault = true
            ),
            KeyBinding(key = "Ctrl-f", run = cursorCharRight, shift = selectCharRight),
            KeyBinding(key = "Ctrl-p", run = cursorLineUp, shift = selectLineUp),
            KeyBinding(key = "Ctrl-n", run = cursorLineDown, shift = selectLineDown),
            KeyBinding(key = "Ctrl-a", run = cursorLineStart, shift = selectLineStart),
            KeyBinding(key = "Ctrl-e", run = cursorLineEnd, shift = selectLineEnd),
            KeyBinding(key = "Ctrl-d", run = deleteCharForward),
            KeyBinding(key = "Ctrl-h", run = deleteCharBackward),
            KeyBinding(key = "Ctrl-k", run = deleteToLineEnd),
            KeyBinding(key = "Ctrl-Alt-h", run = deleteGroupBackward),
            KeyBinding(key = "Ctrl-o", run = splitLine),
            KeyBinding(key = "Ctrl-t", run = transposeChars),
            KeyBinding(key = "Ctrl-v", run = cursorPageDown)
        )
        val standardUpstream = listOf(
            KeyBinding(
                key = "ArrowLeft",
                run = cursorCharLeft,
                shift = selectCharLeft,
                preventDefault = true
            ),
            KeyBinding(
                key = "Mod-ArrowLeft",
                mac = "Alt-ArrowLeft",
                run = cursorGroupLeft,
                shift = selectGroupLeft,
                preventDefault = true
            ),
            KeyBinding(
                mac = "Cmd-ArrowLeft",
                run = cursorLineBoundaryLeft,
                shift = selectLineBoundaryLeft,
                preventDefault = true
            ),
            KeyBinding(
                key = "ArrowRight",
                run = cursorCharRight,
                shift = selectCharRight,
                preventDefault = true
            ),
            KeyBinding(
                key = "Mod-ArrowRight",
                mac = "Alt-ArrowRight",
                run = cursorGroupRight,
                shift = selectGroupRight,
                preventDefault = true
            ),
            KeyBinding(
                mac = "Cmd-ArrowRight",
                run = cursorLineBoundaryRight,
                shift = selectLineBoundaryRight,
                preventDefault = true
            ),
            KeyBinding(
                key = "ArrowUp",
                run = cursorLineUp,
                shift = selectLineUp,
                preventDefault = true
            ),
            KeyBinding(mac = "Cmd-ArrowUp", run = cursorDocStart, shift = selectDocStart),
            KeyBinding(mac = "Ctrl-ArrowUp", run = cursorPageUp, shift = selectPageUp),
            KeyBinding(
                key = "ArrowDown",
                run = cursorLineDown,
                shift = selectLineDown,
                preventDefault = true
            ),
            KeyBinding(mac = "Cmd-ArrowDown", run = cursorDocEnd, shift = selectDocEnd),
            KeyBinding(mac = "Ctrl-ArrowDown", run = cursorPageDown, shift = selectPageDown),
            KeyBinding(key = "PageUp", run = cursorPageUp, shift = selectPageUp),
            KeyBinding(key = "PageDown", run = cursorPageDown, shift = selectPageDown),
            KeyBinding(
                key = "Home",
                run = cursorLineBoundaryBackward,
                shift = selectLineBoundaryBackward,
                preventDefault = true
            ),
            KeyBinding(key = "Mod-Home", run = cursorDocStart, shift = selectDocStart),
            KeyBinding(
                key = "End",
                run = cursorLineBoundaryForward,
                shift = selectLineBoundaryForward,
                preventDefault = true
            ),
            KeyBinding(key = "Mod-End", run = cursorDocEnd, shift = selectDocEnd),
            KeyBinding(key = "Enter", run = insertNewlineAndIndent, shift = insertNewlineAndIndent),
            KeyBinding(key = "Mod-a", run = selectAll),
            KeyBinding(
                key = "Backspace",
                run = deleteCharBackward,
                shift = deleteCharBackward,
                preventDefault = true
            ),
            KeyBinding(key = "Delete", run = deleteCharForward, preventDefault = true),
            KeyBinding(
                key = "Mod-Backspace",
                mac = "Alt-Backspace",
                run = deleteGroupBackward,
                preventDefault = true
            ),
            KeyBinding(
                key = "Mod-Delete",
                mac = "Alt-Delete",
                run = deleteGroupForward,
                preventDefault = true
            ),
            KeyBinding(
                mac = "Mod-Backspace",
                run = deleteLineBoundaryBackward,
                preventDefault = true
            ),
            KeyBinding(mac = "Mod-Delete", run = deleteLineBoundaryForward, preventDefault = true),
            KeyBinding(mac = "Ctrl-b", run = cursorCharLeft, shift = selectCharLeft),
            KeyBinding(mac = "Ctrl-f", run = cursorCharRight, shift = selectCharRight),
            KeyBinding(mac = "Ctrl-p", run = cursorLineUp, shift = selectLineUp),
            KeyBinding(mac = "Ctrl-n", run = cursorLineDown, shift = selectLineDown),
            KeyBinding(mac = "Ctrl-a", run = cursorLineStart, shift = selectLineStart),
            KeyBinding(mac = "Ctrl-e", run = cursorLineEnd, shift = selectLineEnd),
            KeyBinding(mac = "Ctrl-d", run = deleteCharForward),
            KeyBinding(mac = "Ctrl-h", run = deleteCharBackward),
            KeyBinding(mac = "Ctrl-k", run = deleteToLineEnd),
            KeyBinding(mac = "Ctrl-Alt-h", run = deleteGroupBackward),
            KeyBinding(mac = "Ctrl-o", run = splitLine),
            KeyBinding(mac = "Ctrl-t", run = transposeChars),
            KeyBinding(mac = "Ctrl-v", run = cursorPageDown)
        )
        val defaultUpstream = listOf(
            KeyBinding(
                key = "Alt-ArrowLeft",
                mac = "Ctrl-ArrowLeft",
                run = cursorSyntaxLeft,
                shift = selectSyntaxLeft
            ),
            KeyBinding(
                key = "Alt-ArrowRight",
                mac = "Ctrl-ArrowRight",
                run = cursorSyntaxRight,
                shift = selectSyntaxRight
            ),
            KeyBinding(key = "Alt-ArrowUp", run = moveLineUp),
            KeyBinding(key = "Shift-Alt-ArrowUp", run = copyLineUp),
            KeyBinding(key = "Alt-ArrowDown", run = moveLineDown),
            KeyBinding(key = "Shift-Alt-ArrowDown", run = copyLineDown),
            KeyBinding(key = "Mod-Alt-ArrowUp", run = addCursorAbove),
            KeyBinding(key = "Mod-Alt-ArrowDown", run = addCursorBelow),
            KeyBinding(key = "Escape", run = simplifySelection),
            KeyBinding(key = "Mod-Enter", run = insertBlankLine),
            KeyBinding(key = "Alt-l", mac = "Ctrl-l", run = selectLine),
            KeyBinding(key = "Mod-i", run = selectParentSyntax, preventDefault = true),
            KeyBinding(key = "Mod-[", run = indentLess),
            KeyBinding(key = "Mod-]", run = indentMore),
            KeyBinding(key = "Mod-Alt-\\", run = indentSelection),
            KeyBinding(key = "Shift-Mod-k", run = deleteLine),
            KeyBinding(key = "Shift-Mod-\\", run = cursorMatchingBracket),
            KeyBinding(key = "Mod-/", run = toggleComment),
            KeyBinding(key = "Alt-Shift-a", run = toggleBlockComment),
            KeyBinding(
                key = "ArrowLeft",
                run = cursorCharLeft,
                shift = selectCharLeft,
                preventDefault = true
            ),
            KeyBinding(
                key = "Mod-ArrowLeft",
                mac = "Alt-ArrowLeft",
                run = cursorGroupLeft,
                shift = selectGroupLeft,
                preventDefault = true
            ),
            KeyBinding(
                mac = "Cmd-ArrowLeft",
                run = cursorLineBoundaryLeft,
                shift = selectLineBoundaryLeft,
                preventDefault = true
            ),
            KeyBinding(
                key = "ArrowRight",
                run = cursorCharRight,
                shift = selectCharRight,
                preventDefault = true
            ),
            KeyBinding(
                key = "Mod-ArrowRight",
                mac = "Alt-ArrowRight",
                run = cursorGroupRight,
                shift = selectGroupRight,
                preventDefault = true
            ),
            KeyBinding(
                mac = "Cmd-ArrowRight",
                run = cursorLineBoundaryRight,
                shift = selectLineBoundaryRight,
                preventDefault = true
            ),
            KeyBinding(
                key = "ArrowUp",
                run = cursorLineUp,
                shift = selectLineUp,
                preventDefault = true
            ),
            KeyBinding(mac = "Cmd-ArrowUp", run = cursorDocStart, shift = selectDocStart),
            KeyBinding(mac = "Ctrl-ArrowUp", run = cursorPageUp, shift = selectPageUp),
            KeyBinding(
                key = "ArrowDown",
                run = cursorLineDown,
                shift = selectLineDown,
                preventDefault = true
            ),
            KeyBinding(mac = "Cmd-ArrowDown", run = cursorDocEnd, shift = selectDocEnd),
            KeyBinding(mac = "Ctrl-ArrowDown", run = cursorPageDown, shift = selectPageDown),
            KeyBinding(key = "PageUp", run = cursorPageUp, shift = selectPageUp),
            KeyBinding(key = "PageDown", run = cursorPageDown, shift = selectPageDown),
            KeyBinding(
                key = "Home",
                run = cursorLineBoundaryBackward,
                shift = selectLineBoundaryBackward,
                preventDefault = true
            ),
            KeyBinding(key = "Mod-Home", run = cursorDocStart, shift = selectDocStart),
            KeyBinding(
                key = "End",
                run = cursorLineBoundaryForward,
                shift = selectLineBoundaryForward,
                preventDefault = true
            ),
            KeyBinding(key = "Mod-End", run = cursorDocEnd, shift = selectDocEnd),
            KeyBinding(key = "Enter", run = insertNewlineAndIndent, shift = insertNewlineAndIndent),
            KeyBinding(key = "Mod-a", run = selectAll),
            KeyBinding(
                key = "Backspace",
                run = deleteCharBackward,
                shift = deleteCharBackward,
                preventDefault = true
            ),
            KeyBinding(key = "Delete", run = deleteCharForward, preventDefault = true),
            KeyBinding(
                key = "Mod-Backspace",
                mac = "Alt-Backspace",
                run = deleteGroupBackward,
                preventDefault = true
            ),
            KeyBinding(
                key = "Mod-Delete",
                mac = "Alt-Delete",
                run = deleteGroupForward,
                preventDefault = true
            ),
            KeyBinding(
                mac = "Mod-Backspace",
                run = deleteLineBoundaryBackward,
                preventDefault = true
            ),
            KeyBinding(mac = "Mod-Delete", run = deleteLineBoundaryForward, preventDefault = true),
            KeyBinding(mac = "Ctrl-b", run = cursorCharLeft, shift = selectCharLeft),
            KeyBinding(mac = "Ctrl-f", run = cursorCharRight, shift = selectCharRight),
            KeyBinding(mac = "Ctrl-p", run = cursorLineUp, shift = selectLineUp),
            KeyBinding(mac = "Ctrl-n", run = cursorLineDown, shift = selectLineDown),
            KeyBinding(mac = "Ctrl-a", run = cursorLineStart, shift = selectLineStart),
            KeyBinding(mac = "Ctrl-e", run = cursorLineEnd, shift = selectLineEnd),
            KeyBinding(mac = "Ctrl-d", run = deleteCharForward),
            KeyBinding(mac = "Ctrl-h", run = deleteCharBackward),
            KeyBinding(mac = "Ctrl-k", run = deleteToLineEnd),
            KeyBinding(mac = "Ctrl-Alt-h", run = deleteGroupBackward),
            KeyBinding(mac = "Ctrl-o", run = splitLine),
            KeyBinding(mac = "Ctrl-t", run = transposeChars),
            KeyBinding(mac = "Ctrl-v", run = cursorPageDown)
        )
        val historyUpstream = listOf(
            KeyBinding(key = "Mod-z", run = undo, preventDefault = true),
            KeyBinding(key = "Mod-y", mac = "Mod-Shift-z", run = redo, preventDefault = true),
            KeyBinding(linux = "Ctrl-Shift-z", run = redo, preventDefault = true),
            KeyBinding(key = "Mod-u", run = undoSelection, preventDefault = true),
            KeyBinding(
                key = "Alt-u",
                mac = "Mod-Shift-u",
                run = redoSelection,
                preventDefault = true
            )
        )
        assertEquals(emacsStyleUpstream, emacsStyleKeymap)
        assertEquals(standardUpstream, withoutPortOnly(standardKeymap))
        assertEquals(defaultUpstream, withoutPortOnly(defaultKeymap))
        assertEquals(historyUpstream, historyKeymap)
    }
}
