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
package com.monkopedia.kodemirror.lint

import androidx.compose.ui.graphics.Color
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.EditorTheme
import com.monkopedia.kodemirror.view.ThemeKey
import com.monkopedia.kodemirror.view.ViewUpdate
import kotlin.jvm.JvmName

/** Theme color for hint-level diagnostics. */
val lintHintColor = ThemeKey(default = Color(0xFF2196F3))

/** Theme color for info-level diagnostics. */
val lintInfoColor = ThemeKey(default = Color(0xFF4CAF50))

/** Theme color for warning-level diagnostics. */
val lintWarningColor = ThemeKey(default = Color(0xFFFF9800))

/** Theme color for error-level diagnostics. */
val lintErrorColor = ThemeKey(default = Color(0xFFF44336))

/** Theme color for the diagnostic source label in the lint panel. */
val lintSourceColor = ThemeKey(default = Color.Gray)

/** Severity levels for diagnostics. */
enum class Severity { HINT, INFO, WARNING, ERROR }

/** This theme's color for diagnostics of [severity]. */
internal fun EditorTheme.lintColor(severity: Severity): Color = when (severity) {
    Severity.HINT -> this[lintHintColor]
    Severity.INFO -> this[lintInfoColor]
    Severity.WARNING -> this[lintWarningColor]
    Severity.ERROR -> this[lintErrorColor]
}

/**
 * A diagnostic message attached to a range in the document.
 *
 * @param from Start of the problematic range.
 * @param to End of the problematic range.
 * @param severity The severity level.
 * @param message Human-readable description of the issue.
 * @param source Optional name of the lint source (e.g. "eslint").
 * @param actions Optional quick-fix actions.
 */
data class Diagnostic(
    val from: DocPos,
    val to: DocPos,
    val severity: Severity,
    val message: String,
    val source: String? = null,
    val actions: List<Action> = emptyList()
)

/** A quick-fix action that can be applied to resolve a diagnostic. */
data class Action(val name: String, val apply: (EditorSession) -> Unit)

/**
 * Configuration for the linter.
 *
 * @param delay Milliseconds the document must be idle before the sources run. Every linter in an
 *   editor shares one delay: the largest of the delays the configs set, or 750 when none sets one.
 *   Leaving it `null` keeps this config out of that choice, as omitting upstream's `delay` does.
 * @param needsRefresh Called for each view update that does not change the document; returning
 *   true schedules a new lint run, for a source that depends on something other than the
 *   document. The functions of every config are combined, so any of them can ask.
 * @param hideOn Decides whether a transaction hides the diagnostic hover tooltip covering
 *   `from..to`: true hides it, false keeps it, null leaves it to the default (hide when
 *   diagnostics are set or an edit touches the tooltip's line). Every config's function is
 *   combined, the first non-false answer winning, as upstream's `hideOn`.
 */
data class LintConfig(
    val delay: Long? = null,
    val markerFilter: ((diagnostics: List<Diagnostic>) -> List<Diagnostic>)? = null,
    val tooltipFilter: ((diagnostics: List<Diagnostic>) -> List<Diagnostic>)? = null,
    val autoPanel: Boolean = false,
    val needsRefresh: ((update: ViewUpdate) -> Boolean)? = null,
    val hideOn: ((tr: Transaction, from: Int, to: Int) -> Boolean?)? = null
) {
    /**
     * The 0.3.x constructor, kept for binary compatibility. A 0.3.x caller that omitted `delay`
     * passes 750, which 0.3.x treated as unset, so 750 maps to `null` here.
     */
    @Deprecated("Binary compatibility with 0.3.x", level = DeprecationLevel.HIDDEN)
    constructor(
        delay: Long = DEFAULT_DELAY_MS,
        markerFilter: ((diagnostics: List<Diagnostic>) -> List<Diagnostic>)? = null,
        tooltipFilter: ((diagnostics: List<Diagnostic>) -> List<Diagnostic>)? = null,
        autoPanel: Boolean = false
    ) : this(delay.takeIf { it != DEFAULT_DELAY_MS }, markerFilter, tooltipFilter, autoPanel)

    /** The 0.3.x `getDelay(): Long`, kept for binary compatibility. */
    @Deprecated("Binary compatibility with 0.3.x", level = DeprecationLevel.HIDDEN)
    @get:JvmName("getDelay")
    val delayCompat: Long
        get() = delay ?: DEFAULT_DELAY_MS
}

/** The delay linters use when no [LintConfig] sets one. */
internal const val DEFAULT_DELAY_MS = 750L

/** Configuration for the lint gutter. */
data class LintGutterConfig(
    val hoverTime: Long = 300,
    val markerFilter: ((diagnostics: List<Diagnostic>) -> List<Diagnostic>)? = null,
    val tooltipFilter: ((diagnostics: List<Diagnostic>) -> List<Diagnostic>)? = null
)

/** A lint source function that produces diagnostics for the current editor state. */
typealias LintSource = (EditorSession) -> List<Diagnostic>

/**
 * A suspend lint source function for asynchronous linting.
 *
 * Use with [linter] to run linting in a coroutine. The function is
 * automatically debounced and cancelled when the document changes.
 */
typealias SuspendLintSource = suspend (EditorSession) -> List<Diagnostic>
