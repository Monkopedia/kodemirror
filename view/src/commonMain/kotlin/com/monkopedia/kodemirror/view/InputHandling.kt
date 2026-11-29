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
package com.monkopedia.kodemirror.view

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.Line
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.SelectionRange
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asInsert
import com.monkopedia.kodemirror.state.countColumn
import com.monkopedia.kodemirror.state.findColumn

/**
 * Build a string key identifier from a Compose [KeyEvent].
 *
 * Produces something like `"Ctrl-Alt-Enter"` in the same format used by
 * [KeyBinding.key].
 */
internal fun keyEventToName(event: KeyEvent): String {
    val parts = mutableListOf<String>()
    if (event.isAltPressed) parts.add("Alt")
    if (event.isCtrlPressed) parts.add("Ctrl")
    if (event.isMetaPressed) parts.add("Meta")
    if (event.isShiftPressed) parts.add("Shift")
    // Special keys (Enter, Tab, arrows, etc.) always use physical key names.
    // Letter/digit/symbol keys prefer the layout-aware name so shortcuts
    // respect the user's keyboard layout (e.g. Dvorak).
    val keyName = if (isSpecialKey(event.key)) {
        keyName(event.key)
    } else {
        val layoutKey = keyEventLayoutKey(event)?.lowercase()
        // Normalize space character to "Space" for consistent key binding
        // matching (browser reports " " but bindings use "Space").
        if (layoutKey == " ") "Space" else layoutKey ?: keyName(event.key)
    }
    parts.add(keyName)
    return parts.joinToString("-")
}

private fun keyName(key: Key): String = when (key) {
    Key.Enter -> "Enter"
    Key.Escape -> "Escape"
    Key.Tab -> "Tab"
    Key.Spacebar -> "Space"
    Key.Backspace -> "Backspace"
    Key.Delete -> "Delete"
    Key.DirectionLeft -> "ArrowLeft"
    Key.DirectionRight -> "ArrowRight"
    Key.DirectionUp -> "ArrowUp"
    Key.DirectionDown -> "ArrowDown"
    Key.MoveHome -> "Home"
    Key.MoveEnd -> "End"
    Key.PageUp -> "PageUp"
    Key.PageDown -> "PageDown"
    Key.F1 -> "F1"
    Key.F2 -> "F2"
    Key.F3 -> "F3"
    Key.F4 -> "F4"
    Key.F5 -> "F5"
    Key.F6 -> "F6"
    Key.F7 -> "F7"
    Key.F8 -> "F8"
    Key.F9 -> "F9"
    Key.F10 -> "F10"
    Key.F11 -> "F11"
    Key.F12 -> "F12"
    Key.A -> "a"
    Key.B -> "b"
    Key.C -> "c"
    Key.D -> "d"
    Key.E -> "e"
    Key.F -> "f"
    Key.G -> "g"
    Key.H -> "h"
    Key.I -> "i"
    Key.J -> "j"
    Key.K -> "k"
    Key.L -> "l"
    Key.M -> "m"
    Key.N -> "n"
    Key.O -> "o"
    Key.P -> "p"
    Key.Q -> "q"
    Key.R -> "r"
    Key.S -> "s"
    Key.T -> "t"
    Key.U -> "u"
    Key.V -> "v"
    Key.W -> "w"
    Key.X -> "x"
    Key.Y -> "y"
    Key.Z -> "z"
    Key.Zero -> "0"
    Key.One -> "1"
    Key.Two -> "2"
    Key.Three -> "3"
    Key.Four -> "4"
    Key.Five -> "5"
    Key.Six -> "6"
    Key.Seven -> "7"
    Key.Eight -> "8"
    Key.Nine -> "9"
    else -> key.toString()
}

/**
 * Whether this [Key] represents a special (non-character) key whose name
 * should always come from the physical key code, not the keyboard layout.
 */
private fun isSpecialKey(key: Key): Boolean = when (key) {
    Key.Enter, Key.Escape, Key.Tab, Key.Spacebar, Key.Backspace, Key.Delete,
    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown,
    Key.MoveHome, Key.MoveEnd, Key.PageUp, Key.PageDown,
    Key.F1, Key.F2, Key.F3, Key.F4, Key.F5, Key.F6,
    Key.F7, Key.F8, Key.F9, Key.F10, Key.F11, Key.F12,
    Key.ShiftLeft, Key.ShiftRight,
    Key.CtrlLeft, Key.CtrlRight,
    Key.AltLeft, Key.AltRight,
    Key.MetaLeft, Key.MetaRight -> true
    else -> false
}

/**
 * Whether [os] names a member of the macOS keyboard family — the platforms the
 * `mac` binding overrides and the `Mod` → `Meta` substitution describe.
 *
 * iOS is a member deliberately. `platformOsName()` used to answer `"Mac"` on
 * *every* Kotlin/Native target, so iOS resolved the `mac` overrides by accident
 * rather than by decision (#217). Now that iOS answers `"iOS"`, this predicate
 * is the only thing keeping it there — `"iOS"` matches neither `"mac"` nor
 * `"darwin"`, so an honest OS name without this widening would silently flip
 * every iOS user from Cmd bindings to Ctrl bindings. Fixing the name and
 * widening the family are one change, not two, and their net effect on what
 * anything binds is nil.
 *
 * Whether iOS *should* diverge from macOS is a separate product question; this
 * predicate deliberately preserves shipped behaviour and forecloses nothing.
 */
internal fun isMacFamilyOs(os: String): Boolean = os.contains("mac", ignoreCase = true) ||
    os.contains("darwin", ignoreCase = true) ||
    os.contains("ios", ignoreCase = true)

/**
 * Resolve the effective key name for a binding on the current platform.
 *
 * Prefers platform-specific overrides (mac/linux/win) when available,
 * falling back to the generic [KeyBinding.key]. The `Mod-` prefix is
 * resolved to `Meta-` on macOS and `Ctrl-` on other platforms, matching
 * the CodeMirror convention.
 *
 * @param os The operating-system name to resolve against. Defaults to the
 *   detected [currentOs]; callers pass an explicit value to ask what a binding
 *   would resolve to on another platform.
 */
internal fun resolveBindingKey(binding: KeyBinding, os: String = currentOs): String? {
    val isMac = isMacFamilyOs(os)
    val platformKey = when {
        isMac -> binding.mac
        os.contains("win", ignoreCase = true) -> binding.win
        os.contains("linux", ignoreCase = true) ||
            os.contains("nux", ignoreCase = true) -> binding.linux
        else -> null
    }
    val key = platformKey ?: binding.key ?: return null
    val resolved = if ("Mod" in key) {
        key.replace("Mod", if (isMac) "Meta" else "Ctrl")
    } else {
        key
    }
    return normalizeKeyName(resolved)
}

/**
 * Normalize modifier order in a key name to match [keyEventToName] output.
 *
 * Ensures modifiers always appear in the order Alt-Ctrl-Meta-Shift,
 * regardless of the order they appear in the binding string.
 */
private fun normalizeKeyName(name: String): String {
    val parts = name.split("-")
    if (parts.size <= 1) return name
    val modifiers = mutableListOf<String>()
    val keyParts = mutableListOf<String>()
    for (part in parts) {
        when (part) {
            "Alt", "Ctrl", "Meta", "Shift" -> modifiers.add(part)
            else -> keyParts.add(part)
        }
    }
    if (modifiers.isEmpty()) return name
    // Sort modifiers in canonical order: Alt, Ctrl, Meta, Shift
    val order = listOf("Alt", "Ctrl", "Meta", "Shift")
    modifiers.sortBy { order.indexOf(it) }
    return (modifiers + keyParts).joinToString("-")
}

/**
 * The current operating system name, used to resolve platform-specific
 * key bindings. Set this to override automatic detection.
 *
 * Recognized values: `"Mac"`, `"iOS"`, `"Linux"`, `"Windows"`. Anything
 * [isMacFamilyOs] accepts resolves the `mac` overrides.
 */
internal var currentOs: String = platformOsName()

/**
 * Dispatch a key event to the view's key bindings.
 *
 * Returns true if the event was handled (the composable should then call
 * `onKeyEvent { true }` to consume the event).
 *
 * Checks platform-specific key overrides (mac/linux/win), the shift
 * variant, and the any handler.
 */
internal fun handleKeyEvent(view: EditorSession, event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val isShift = event.isShiftPressed
    val plainShiftChar = if (
        isShift &&
        !event.isCtrlPressed &&
        !event.isAltPressed &&
        !event.isMetaPressed &&
        !isSpecialKey(event.key)
    ) {
        keyEventLayoutKey(event)?.takeIf { it.length == 1 && it != " " }
    } else {
        null
    }
    // A character typed with Shift alone is named as typed, without Shift ("A"), with "Shift-A"
    // as the second name; see [runKeyBindings].
    val name = plainShiftChar ?: keyEventToName(event)

    // Build the name without Shift for shift-variant matching
    val nameWithoutShift = if (isShift) {
        keyEventToNameWithoutShift(event)
    } else {
        null
    }

    // CM6-style fallback: when Shift + modifier (Ctrl/Alt/Meta) is pressed
    // and the layout key is a shifted symbol (e.g., "|" from Shift+\), also
    // try matching with the unshifted base character and explicit Shift
    // modifier. This makes bindings like "Ctrl-Shift-\" work even though
    // the layout key is "|".
    val physicalKeyName: String? = if (
        isShift &&
        (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed)
    ) {
        val layoutKey = keyEventLayoutKey(event)
        if (layoutKey != null && layoutKey.length == 1) {
            val base = UNSHIFTED_SYMBOLS[layoutKey[0]]
            if (base != null && base.toString() != layoutKey) {
                // Build name with Shift + unshifted base
                buildString {
                    if (event.isAltPressed) append("Alt-")
                    if (event.isCtrlPressed) append("Ctrl-")
                    if (event.isMetaPressed) append("Meta-")
                    append("Shift-")
                    append(base)
                }
            } else {
                null
            }
        } else {
            null
        }
    } else {
        null
    }

    return runKeyBindings(
        view,
        name,
        nameWithoutShift,
        physicalKeyName,
        isShift,
        shiftedCharName = plainShiftChar?.let { "Shift-$it" }
    ) { binding ->
        binding.any?.invoke(view, event) ?: false
    }
}

/**
 * Run the view's key bindings against an already-resolved key *name*.
 *
 * This is the whole binding-resolution order, shared by [handleKeyEvent] and
 * [handleRawKeyEvent] and usable by a caller that has a key name but no Compose
 * [KeyEvent] (a keymap parity test, say), so none of them re-implements it. A
 * parallel copy of this loop drifts from the real one silently, and the drift
 * shows up as a platform-only bug or a test that agrees with itself (#234).
 *
 * @param name The full key name, modifiers first in `Alt-Ctrl-Meta-Shift`
 *   order, e.g. `"Ctrl-Shift-ArrowRight"`.
 * @param nameWithoutShift [name] with `Shift-` removed, or null when Shift is
 *   not held. Used to reach [KeyBinding.shift].
 * @param physicalKeyName Optional fallback name built from the *unshifted*
 *   base character (e.g. `"Ctrl-Shift-\"` for a `Ctrl-Shift-|` event).
 * @param isShift Whether Shift is held.
 * @param shiftedCharName For a character typed with Shift and no other modifier, its name with
 *   `Shift-` (`"Shift-A"`), tried against every binding once [name] (`"A"`) matched none.
 *   This is `@codemirror/view`'s `runHandlers`: a character key is named first without `Shift-`
 *   and then with it, as typed, so Shift+A reaches `A` and then `Shift-A`, and never `Shift-a`.
 *   It lower-cases a letter only through `base[keyCode]`, when Ctrl, Alt or Meta is also held
 *   (`Ctrl-Shift-k`), which is how both callers name those keys.
 * @param runAny Runs a binding's catch-all handler for this key: [KeyBinding.any]
 *   with the Compose event, or [KeyBinding.anyRaw] with the raw key. Called for
 *   bindings with no key, and for keyed bindings whose key matches [name].
 *   Returns false when there is nothing to call, which is the default.
 */
internal fun runKeyBindings(
    view: EditorSession,
    name: String,
    nameWithoutShift: String?,
    physicalKeyName: String?,
    isShift: Boolean,
    shiftedCharName: String? = null,
    runAny: (KeyBinding) -> Boolean = { false }
): Boolean {
    // Reverse so later extensions (higher precedence) are checked first,
    // matching CM6's behavior where later keymap extensions override earlier ones.
    val bindings = view.state.facet(keymap).asReversed()

    for (binding in bindings) {
        val bindingKey = resolveBindingKey(binding)

        // Catch-all: a binding with no key sees every key
        if (bindingKey == null) {
            if (runAny(binding)) return true
            continue
        }

        // Direct match: full name matches binding key
        if (bindingKey == name) {
            val result = binding.run?.invoke(view) ?: false
            if (result) return true
        }

        // Physical key fallback: try the unshifted base key with Shift
        if (physicalKeyName != null && bindingKey == physicalKeyName) {
            val result = binding.run?.invoke(view) ?: false
            if (result) return true
        }

        // Shift variant: event has Shift, and the base key (without Shift)
        // matches. Call binding.shift if available.
        if (isShift &&
            nameWithoutShift != null &&
            binding.shift != null &&
            bindingKey == nameWithoutShift
        ) {
            val result = binding.shift.invoke(view)
            if (result) return true
        }

        // Any handler: called for every key event matching the base key
        if (bindingKey == name && runAny(binding)) return true
    }
    if (shiftedCharName != null) {
        for (binding in bindings) {
            if (resolveBindingKey(binding) != shiftedCharName) continue
            if (binding.run?.invoke(view) == true) return true
            if (runAny(binding)) return true
        }
    }
    return false
}

/**
 * Build a key name from a [KeyEvent] with the Shift modifier stripped.
 */
private fun keyEventToNameWithoutShift(event: KeyEvent): String {
    val parts = mutableListOf<String>()
    if (event.isAltPressed) parts.add("Alt")
    if (event.isCtrlPressed) parts.add("Ctrl")
    if (event.isMetaPressed) parts.add("Meta")
    // Shift intentionally omitted
    val name = if (isSpecialKey(event.key)) {
        keyName(event.key)
    } else {
        val layoutKey = keyEventLayoutKey(event)
        if (layoutKey == " ") "Space" else layoutKey ?: keyName(event.key)
    }
    parts.add(name)
    return parts.joinToString("-")
}

/**
 * Handle character input from a key event.
 *
 * If the key event represents a printable character that wasn't consumed by
 * key bindings, insert it into the document at the current cursor position.
 *
 * @return true if a character was inserted (the event should be consumed).
 */
internal fun handleCharacterInput(view: EditorSession, event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    // Don't insert for modified keys (Ctrl+A, Alt+X, etc.)
    if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
    val char = keyEventCharacter(event) ?: return false
    val sel = view.state.selection.main
    view.dispatch(
        TransactionSpec(
            changes = ChangeSpec.Single(
                from = sel.from,
                to = sel.to,
                insert = char.toString().asInsert()
            )
        )
    )
    return true
}

/**
 * Handle a raw key event from the platform's document-level listener.
 *
 * This is called when Skiko doesn't generate a Compose KeyEvent for a key
 * (e.g., symbol keys like `/`, `?`, `~` on the canvas). It routes the key
 * through the keymap's `any` handlers (which includes vim) and falls back
 * to text insertion for unconsumed printable characters.
 *
 * @return true if the key was handled (caller should preventDefault).
 */
internal fun handleRawKeyEvent(
    view: EditorSession,
    key: String,
    ctrl: Boolean,
    alt: Boolean,
    meta: Boolean,
    shift: Boolean
): Boolean {
    // Ignore modifier-only keys
    if (key in setOf("Shift", "Control", "Alt", "Meta", "CapsLock")) return false

    // Build the key name for keymap matching.
    val normalizedKey = if (shift && key.length == 1 && key[0].isLetter()) {
        key.uppercase()
    } else if (shift && key.length == 1) {
        SHIFTED_SYMBOLS[key[0]]?.toString() ?: key
    } else {
        key
    }

    // A character typed with Shift alone is named as typed ("A", "?"), with "Shift-A" as the
    // second name, as handleKeyEvent names it; see [runKeyBindings].
    val plainShiftChar = shift &&
        !ctrl &&
        !alt &&
        !meta &&
        normalizedKey.length == 1 &&
        normalizedKey != " "

    // Build the full key name with modifiers (e.g., "Ctrl-Shift-\"). With Ctrl, Alt or Meta
    // held, a letter is named in lower case after Shift- ("Ctrl-Shift-k"), as handleKeyEvent
    // names it and as upstream's base[keyCode] lookup does (#234).
    val fullName = if (plainShiftChar) {
        normalizedKey
    } else {
        buildString {
            if (alt) append("Alt-")
            if (ctrl) append("Ctrl-")
            if (meta) append("Meta-")
            if (shift) append("Shift-")
            append(if (normalizedKey.length == 1) normalizedKey.lowercase() else normalizedKey)
        }
    }

    // Also build a physical-key fallback name for shifted symbols with
    // modifiers. When Shift + another modifier is pressed and the key
    // is a shifted symbol (e.g., "|" from Shift+\), try the unshifted
    // base character with explicit Shift (e.g., "Ctrl-Shift-\").
    val physicalName: String? = if (
        shift &&
        (ctrl || alt || meta) &&
        normalizedKey.length == 1
    ) {
        val base = UNSHIFTED_SYMBOLS[normalizedKey[0]]
        if (base != null && base.toString() != normalizedKey) {
            buildString {
                if (alt) append("Alt-")
                if (ctrl) append("Ctrl-")
                if (meta) append("Meta-")
                append("Shift-")
                append(base)
            }
        } else {
            null
        }
    } else {
        null
    }

    // Build name without shift for shift-variant matching
    val nameWithoutShift: String? = if (shift) {
        buildString {
            if (alt) append("Alt-")
            if (ctrl) append("Ctrl-")
            if (meta) append("Meta-")
            append(normalizedKey)
        }
    } else {
        null
    }

    val handled = runKeyBindings(
        view,
        fullName,
        nameWithoutShift,
        physicalName,
        shift,
        shiftedCharName = if (plainShiftChar) "Shift-$normalizedKey" else null
    ) {
        it.anyRaw?.invoke(view, normalizedKey, ctrl, alt, meta, shift) ?: false
    }
    if (handled) return true

    // Not consumed by keymap -- check if it should be inserted as text
    if (!view.state.facet(editable)) return false
    val shouldSuppress = view.state.facet(inputSuppressor).any { it.invoke() }
    if (!shouldSuppress &&
        normalizedKey.length == 1 &&
        !normalizedKey[0].isISOControl() &&
        !ctrl &&
        !alt &&
        !meta
    ) {
        val sel = view.state.selection.main
        val newCursor = DocPos(sel.from.value + normalizedKey.length)
        view.dispatch(
            TransactionSpec(
                changes = ChangeSpec.Single(
                    from = sel.from,
                    to = sel.to,
                    insert = normalizedKey.asInsert()
                ),
                selection = SelectionSpec.CursorSpec(newCursor),
                userEvent = "input.type"
            )
        )
        return true
    }

    return false
}

/**
 * Simulate a press of the key named [key] on [view], through the same path the editor takes for
 * a platform key press that has no Compose key event ([handleRawKeyEvent]): the key bindings run,
 * including catch-all handlers such as vim's, and an unhandled printable key is typed unless an
 * [inputSuppressor] holds it back. Returns whether the key was handled or typed.
 *
 * [key] uses [KeyBinding.key]'s syntax, modifiers before the key, e.g. `"Enter"`, `"Shift-Tab"`,
 * `"Mod-z"` or `"x"`. `Mod` resolves as it does in a binding; `Space` is the space key.
 */
fun simulateKeyPress(view: EditorSession, key: String): Boolean {
    val parts = key.split(Regex("-(?!$)"))
    val modifiers = parts.dropLast(1).map {
        if (it == "Mod") if (isMacFamilyOs(currentOs)) "Meta" else "Ctrl" else it
    }
    val name = parts.last().let { if (it == "Space") " " else it }
    return handleRawKeyEvent(
        view,
        name,
        ctrl = "Ctrl" in modifiers,
        alt = "Alt" in modifiers,
        meta = "Meta" in modifiers,
        shift = "Shift" in modifiers
    )
}

// US-layout shift map for converting unshifted symbols to their shifted variant
private val SHIFTED_SYMBOLS = mapOf(
    '1' to '!', '2' to '@', '3' to '#', '4' to '$', '5' to '%',
    '6' to '^', '7' to '&', '8' to '*', '9' to '(', '0' to ')',
    '-' to '_', '=' to '+', '[' to '{', ']' to '}', '\\' to '|',
    ';' to ':', '\'' to '"', ',' to '<', '.' to '>', '/' to '?',
    '`' to '~'
)

// Reverse map: shifted symbol → unshifted base character.
// Used by the keymap fallback when Shift + modifier keys are pressed.
private val UNSHIFTED_SYMBOLS: Map<Char, Char> =
    SHIFTED_SYMBOLS.entries.associate { (k, v) -> v to k }

/**
 * The keydowns the document-level key handler has run through [handleRawKeyEvent], each with
 * its verdict, kept until the Compose [KeyEvent] for the same keystroke reaches the editor.
 *
 * On wasmJs every keydown passes that handler first, but Compose delivers only some of them,
 * and those aimed at its hidden `<textarea>` not until the next animation frame: a typed
 * character never arrives as a key event, while a Shift or a Backspace arrives a frame late,
 * after the keys typed since. A single "the last keydown was handled" flag paired such a late
 * key with whichever key came last, so a Shift ran the character typed after it, or a
 * Backspace ran twice (#515). Matching by key finds the keystroke's own entry; the entries
 * before it are keystrokes Compose skipped.
 */
internal class RawKeyLog {
    private class Entry(
        val key: String,
        val ctrl: Boolean,
        val alt: Boolean,
        val meta: Boolean,
        val shift: Boolean,
        val handled: Boolean
    )

    private val entries = ArrayDeque<Entry>()

    fun record(
        key: String,
        ctrl: Boolean,
        alt: Boolean,
        meta: Boolean,
        shift: Boolean,
        handled: Boolean
    ) {
        entries.addLast(Entry(key, ctrl, alt, meta, shift, handled))
        // Typed characters are never claimed; drop the oldest rather than grow.
        if (entries.size > CAPACITY) entries.removeFirst()
    }

    /**
     * The document handler's verdict on [event]'s keystroke, or null when it never saw it
     * (an event that did not come from the browser, such as a test's).
     */
    fun claim(event: KeyEvent): Boolean? {
        val index = entries.indexOfFirst { it.isFor(event) }
        if (index < 0) return null
        repeat(index) { entries.removeFirst() }
        return entries.removeFirst().handled
    }

    private fun Entry.isFor(event: KeyEvent): Boolean {
        if (ctrl != event.isCtrlPressed ||
            alt != event.isAltPressed ||
            meta != event.isMetaPressed ||
            shift != event.isShiftPressed
        ) {
            return false
        }
        // A one-character DOM key is a character, which Compose's event carries as its code
        // point; anything longer is a named key ("Enter", "Shift").
        return if (key.length == 1) {
            (event.key == Key.Spacebar || !isSpecialKey(event.key)) &&
                event.utf16CodePoint == key[0].code
        } else {
            domKeyName(event.key) == key
        }
    }

    private companion object {
        const val CAPACITY = 32
    }
}

/** The DOM `KeyboardEvent.key` of a named [key], or null for a character key. */
private fun domKeyName(key: Key): String? = when (key) {
    Key.ShiftLeft, Key.ShiftRight -> "Shift"
    Key.CtrlLeft, Key.CtrlRight -> "Control"
    Key.AltLeft, Key.AltRight -> "Alt"
    Key.MetaLeft, Key.MetaRight -> "Meta"
    Key.CapsLock -> "CapsLock"
    else -> if (isSpecialKey(key)) keyName(key) else null
}

/**
 * Handle a tap/click at the given document-space [offset].
 *
 * Moves the cursor to the tapped position by dispatching a transaction that
 * sets the selection.
 */
internal fun handleTap(view: EditorSession, offset: Offset) {
    val pos = view.posAtCoords(offset.x, offset.y) ?: return
    view.dispatch(
        TransactionSpec(
            selection = SelectionSpec.CursorSpec(DocPos(pos))
        )
    )
}

/**
 * Handle a drag gesture for click-and-drag selection.
 *
 * @param view   The editor view.
 * @param start  The document-space coordinate where the drag started.
 * @param current The current drag position.
 * @param posAt  Resolves a viewport coordinate to a document offset. Callers
 *   pass the LIVE-layout resolver (`posFromVisibleItems`-backed) so drag
 *   selection tracks scrolling instead of using the stale-after-scroll cache
 *   (#165).
 */
internal fun handleDrag(
    view: EditorSession,
    start: Offset,
    current: Offset,
    posAt: (Offset) -> Int?
) {
    val anchor = posAt(start) ?: return
    val head = posAt(current) ?: return
    view.dispatch(
        TransactionSpec(
            selection = SelectionSpec.EditorSelectionSpec(
                EditorSelection.single(DocPos(anchor), DocPos(head))
            )
        )
    )
}

/**
 * Handle a rectangular (column-mode) drag selection.
 *
 * Creates one selection range per line between [start] and [current],
 * spanning the same column range on each line.
 *
 * @param view    The editor view.
 * @param start   The document-space coordinate where the drag started.
 * @param current The current drag position.
 * @param posAt   Resolves a coordinate to a document offset, clamped into its line.
 * @param columnAt The column under a coordinate, counted in default character widths from
 *   the start of the content, or -1 when there is no layout to count from. Upstream's
 *   `absoluteColumn`.
 */
internal fun handleRectangularDrag(
    view: EditorSession,
    start: Offset,
    current: Offset,
    posAt: (Offset) -> Int?,
    columnAt: (Offset) -> Int
) {
    val doc = view.state.doc
    val startPos = posAt(start) ?: return
    val currentPos = posAt(current) ?: return

    val startDocPos = DocPos(startPos)
    val currentDocPos = DocPos(currentPos)

    val startLine = doc.lineAt(startDocPos)
    val currentLine = doc.lineAt(currentDocPos)

    // Upstream (`rectangular-selection.ts`, `getPos`/`rectangleFor`) works in
    // visual columns, not character offsets, so a tab counts as up to
    // `tabSize` columns (#509).
    // Upstream also falls back to raw offsets once an endpoint is past `MaxOff` (2000) into its
    // line. That branch is broken in the pinned 6.39.16 (unchanged in 6.44.2): it only emits ranges
    // for lines no longer than `endOff`, each ending at `line.to + endOff`. A rectangle that
    // includes such a line throws `RangeError: Selection points outside of document` (or, when a
    // long line follows, selects across the line break), and one whose lines are all longer selects
    // nothing. It is deliberately not ported; columns are measured at any offset.
    val tabSize = view.state.tabSize

    // A point at the end of its line may be anywhere to the right of it, so `getPos` takes the
    // column under the pointer there instead, and a drag that starts or ends past the end of a
    // short line still spans the columns it was dragged over (#512). Where upstream finds no
    // column (-1) it takes the offset branch above; this falls back to the line's end column.
    fun columnOf(point: Offset, pos: DocPos, line: Line): Int {
        val off = pos - line.from
        val virtual = if (off == line.length) columnAt(point) else -1
        return if (virtual >= 0) virtual else countColumn(line.text, tabSize, off)
    }
    val startCol = columnOf(start, startDocPos, startLine)
    val currentCol = columnOf(current, currentDocPos, currentLine)

    val minLineNum = minOf(startLine.number, currentLine.number)
    val maxLineNum = maxOf(startLine.number, currentLine.number)
    val minCol = minOf(startCol, currentCol)
    val maxCol = maxOf(startCol, currentCol)

    val ranges = mutableListOf<SelectionRange>()
    for (lineNum in minLineNum.value..maxLineNum.value) {
        val line = doc.line(LineNumber(lineNum))
        val from = findColumn(line.text, minCol, tabSize, strict = true)
        if (from < 0) {
            // The line ends before the rectangle starts.
            ranges.add(EditorSelection.cursor(line.to))
        } else {
            val to = findColumn(line.text, maxCol, tabSize)
            ranges.add(EditorSelection.range(line.from + from, line.from + to))
        }
    }

    if (ranges.isEmpty()) return

    view.dispatch(
        TransactionSpec(
            selection = SelectionSpec.EditorSelectionSpec(
                EditorSelection.create(ranges)
            )
        )
    )
}

/**
 * What a press did while the editor waited to see whether it was a long press.
 *
 * @see awaitTouchLongPress
 */
internal enum class TouchHoldOutcome {
    /** Held in place past the long-press timeout — the editor claims the drag. */
    LongPress,

    /** Travelled past the touch slop first — the gesture belongs to whoever else wants it. */
    Moved,

    /** Lifted before the timeout — an ordinary tap. */
    Released
}

/**
 * Wait out the long-press timeout on [pointerId], reporting what the pointer did.
 *
 * Observes in [PointerEventPass.Initial] — ahead of the children — but consumes
 * nothing, so a press that turns into a drag before the timeout is still the
 * enclosing scroll containers' to claim. That is the whole point of the wait:
 * a touch drag over the editor scrolls the line list (vertically) or the line
 * content (horizontally), and only a drag that begins from a long press is a
 * text selection, as CodeMirror 6 behaves on mobile (#311).
 *
 * Returns [TouchHoldOutcome.Released] rather than leaving the caller to
 * discover the lift for itself: after this returns the pointer may already be
 * up, and a caller that then awaited another event for it would hang instead
 * of handling the tap.
 */
internal suspend fun AwaitPointerEventScope.awaitTouchLongPress(
    pointerId: PointerId,
    downPosition: Offset,
    slop: Float,
    timeoutMillis: Long
): TouchHoldOutcome = withTimeoutOrNull(timeoutMillis) {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == pointerId }
            ?: return@withTimeoutOrNull TouchHoldOutcome.Released
        if (change.changedToUpIgnoreConsumed()) {
            return@withTimeoutOrNull TouchHoldOutcome.Released
        }
        if ((change.position - downPosition).getDistance() > slop) {
            return@withTimeoutOrNull TouchHoldOutcome.Moved
        }
    }
    @Suppress("UNREACHABLE_CODE")
    TouchHoldOutcome.Moved
} ?: TouchHoldOutcome.LongPress
