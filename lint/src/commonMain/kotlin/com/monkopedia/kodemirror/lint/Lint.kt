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

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.Slot
import com.monkopedia.kodemirror.view.LocalEditorSession
import com.monkopedia.kodemirror.view.LocalEditorTheme
import com.monkopedia.kodemirror.view.Panel
import com.monkopedia.kodemirror.view.Tooltip
import com.monkopedia.kodemirror.view.hoverTooltip
import com.monkopedia.kodemirror.view.keymap
import com.monkopedia.kodemirror.view.showPanels

/**
 * The piece a lint tooltip shows, with its diagnostics after [LintConfig.tooltipFilter]. [above]
 * is upstream's: the piece runs past the end of the line it starts on.
 */
internal class LintTooltipTarget(
    val from: DocPos,
    val to: DocPos,
    val diagnostics: List<Diagnostic>,
    val above: Boolean
)

/**
 * Upstream `lintTooltip`'s lookup: the first piece covering [pos] from [side] (a point piece
 * covers it from either side), with its diagnostics passed through [LintConfig.tooltipFilter].
 *
 * The port's hover source gets no side, so the hover tooltip passes 1, the character after [pos].
 */
internal fun lintTooltipAt(state: EditorState, pos: Int, side: Int): LintTooltipTarget? {
    val pieces = state.field(lintState, require = false)?.pieceSet ?: return null
    var found: LintTooltipTarget? = null
    pieces.between(
        DocPos(pos - if (side < 0) 1 else 0),
        DocPos(pos + if (side > 0) 1 else 0)
    ) { from, to, piece ->
        if (pos in from..to &&
            (from == to || ((pos > from || side > 0) && (pos < to || side < 0)))
        ) {
            val above = state.doc.lineAt(DocPos(from)).to < DocPos(to)
            found = LintTooltipTarget(DocPos(from), DocPos(to), piece.diagnostics, above)
            false
        } else {
            null
        }
    }
    val target = found ?: return null
    val filter = state.facet(lintConfig).tooltipFilter ?: return target
    return LintTooltipTarget(target.from, target.to, filter(target.diagnostics), target.above)
}

/**
 * Create a linter extension with a suspend source.
 *
 * The source is invoked in a coroutine scope tied to the linter's lifecycle once the document has
 * been idle for [LintConfig.delay], and cancelled when the document changes or the editor is
 * destroyed. All linters in an editor run together, and their diagnostics are shown as one list.
 *
 * @param source Suspend function that produces diagnostics.
 * @param config Linter configuration.
 */
fun linter(source: SuspendLintSource, config: LintConfig = LintConfig()): Extension = ExtensionList(
    listOf(lintConfig.of(LintConfigInput(source, config)), lintPluginExtension, lintExtensions)
)

/**
 * Create a linter extension.
 *
 * The source runs once the document has been idle for [LintConfig.delay]. All linters in an
 * editor run together, and their diagnostics are shown as one list.
 *
 * @param source Function that produces diagnostics for the current view.
 * @param config Linter configuration.
 */
fun linter(source: LintSource, config: LintConfig = LintConfig()): Extension {
    val suspendSource: SuspendLintSource = { view -> source(view) }
    return linter(suspendSource, config)
}

private val lintPluginExtension: Extension = lintPlugin.asExtension()

/**
 * The diagnostic-display half of the linter, without any lint source.
 *
 * Installs the diagnostic state field (underline decorations + hover tooltip),
 * the lint panel, and the lint keymap, so that diagnostics pushed via
 * [setDiagnostics] are rendered. Use this when diagnostics come from somewhere
 * other than a local [LintSource] — for example a language server feeding
 * diagnostics in directly. The plain [linter] functions build on top of this.
 *
 * @param config Linter configuration. It is combined with the configs of any [linter]s in the
 *   editor, as upstream's `linter(null, config)` is: its filters and [LintConfig.autoPanel] apply
 *   to the display, and a [LintConfig.delay] it sets takes part in choosing every linter's delay.
 */
fun lintDisplay(config: LintConfig = LintConfig()): Extension =
    ExtensionList(listOf(lintConfig.of(LintConfigInput(null, config)), lintExtensions))

/** The display extensions shared by every [linter] and [lintDisplay], installed once. */
private val lintExtensions: Extension = run {
    val panelProvider = showPanels.compute(
        listOf(Slot.FieldSlot(lintPanelOpen))
    ) { state ->
        val open = state.field(lintPanelOpen, require = false) ?: false
        if (open) {
            listOf(
                Panel(top = false) {
                    val view = LocalEditorSession.current
                    LintPanelContent(view)
                }
            )
        } else {
            emptyList()
        }
    }

    val diagnosticHover = hoverTooltip(hideOn = ::hideLintTooltip) { view, pos ->
        val found = lintTooltipAt(view.state, pos, side = 1) ?: return@hoverTooltip null
        val filtered = found.diagnostics
        if (filtered.isEmpty()) {
            null
        } else {
            Tooltip(pos = found.from.value, above = found.above, end = found.to.value) {
                val theme = LocalEditorTheme.current
                BasicText(
                    text = filtered.joinToString("\n") { diag ->
                        "[${diag.severity.name.lowercase()}] ${diag.message}"
                    },
                    style = TextStyle(color = theme.foreground)
                )
            }
        }
    }

    ExtensionList(
        listOf(
            lintState,
            lintPanelOpen,
            panelProvider,
            diagnosticHover,
            keymap.of(lintKeymap)
        )
    )
}
