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
package com.monkopedia.kodemirror.test

import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.runKeymap

/**
 * Simulate typing [text] at the current cursor position.
 *
 * Inserts the text at the cursor (or replaces the current selection)
 * and moves the cursor to the end of the inserted text.
 */
fun EditorSession.typeText(text: String) {
    val sel = state.selection.main
    val newPos = sel.from + text.length
    dispatch(
        TransactionSpec(
            changes = ChangeSpec.Single(
                from = sel.from,
                to = if (sel.from != sel.to) sel.to else null,
                insert = InsertContent.StringContent(text)
            ),
            selection = SelectionSpec.CursorSpec(newPos)
        )
    )
}

/**
 * Simulate pressing the key named [key], as the editor handles a key press: the session's key
 * bindings run first (see [runKeymap]), so `"Enter"` does whatever the installed keymap binds to
 * it, e.g. `insertNewlineAndIndent` with `:commands`' `standardKeymap`. When no binding handles
 * the key, a printable key without Ctrl, Alt or Meta (`"a"`, `"Space"`) is typed, as the editor
 * types it; any other key does nothing, as in the editor.
 *
 * So the keys a test presses need the keymap the editor would have, for example
 * `testEditorSession(extensions = keymap.of(standardKeymap))`.
 *
 * @param key A key name in [com.monkopedia.kodemirror.view.KeyBinding.key]'s syntax, e.g.
 *   `"Backspace"`, `"Shift-Tab"` or `"Mod-z"`.
 * @return Whether a key binding handled the key or it was typed.
 */
fun EditorSession.pressKey(key: String): Boolean {
    if (runKeymap(this, key)) return true
    val char = if (key == "Space") " " else key
    if (char.length != 1 || char[0].isISOControl() || !editable) return false
    val sel = state.selection.main
    dispatch(
        TransactionSpec(
            changes = ChangeSpec.Single(sel.from, sel.to, InsertContent.StringContent(char)),
            selection = SelectionSpec.CursorSpec(sel.from + 1),
            userEvent = "input.type"
        )
    )
    return true
}
