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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.RangeSet
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.StateEffect
import com.monkopedia.kodemirror.state.StateEffectType
import com.monkopedia.kodemirror.state.StateField
import com.monkopedia.kodemirror.state.StateFieldSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.LocalEditorTheme
import com.monkopedia.kodemirror.view.rememberField

internal val openPanelEffect: StateEffectType<Boolean> = StateEffect.define()
internal val closePanelEffect: StateEffectType<Boolean> = StateEffect.define()

/**
 * State field tracking whether the lint panel is open. With [LintConfig.autoPanel], setting
 * diagnostics opens it when there are any and closes it when there are none, and an edit that
 * removes the last diagnostic closes it, as upstream's `lintState` does.
 */
internal val lintPanelOpen: StateField<Boolean> = StateField.define(
    StateFieldSpec(
        create = { false },
        update = { value, tr ->
            val autoPanel = tr.state.facet(lintConfig).autoPanel
            var result = value
            if (result &&
                autoPanel &&
                tr.docChanged &&
                tr.startState.field(lintState, require = false)?.pieceSet?.isEmpty == false &&
                tr.state.field(lintState, require = false)?.pieceSet?.isEmpty == true
            ) {
                result = false
            }
            for (effect in tr.effects) {
                val diagnostics = effect.asType(setDiagnosticsEffect)
                if (diagnostics != null && autoPanel) result = diagnostics.value.isNotEmpty()
                if (effect.asType(openPanelEffect) != null) result = true
                if (effect.asType(closePanelEffect) != null) result = false
            }
            result
        }
    )
)

/**
 * The diagnostics the panel lists, as upstream `LintPanel.update` collects them: those carried by
 * the pieces, in piece order, each once (by identity).
 */
internal fun panelDiagnostics(pieces: RangeSet<LintPiece>): List<Diagnostic> {
    val listed = mutableListOf<Diagnostic>()
    pieces.between(DocPos.ZERO, DocPos(1_000_000_000)) { _, _, piece ->
        for (diagnostic in piece.diagnostics) {
            if (listed.none { it === diagnostic }) listed += diagnostic
        }
        null
    }
    return listed
}

/**
 * Select [diagnostic]'s current range, as upstream `LintPanel.moveSelection` does: anchor and
 * head from `findDiagnostic`, so the range is the one edits have mapped.
 */
internal fun selectPanelDiagnostic(view: EditorSession, diagnostic: Diagnostic) {
    val pieces = view.state.field(lintState, require = false)?.pieceSet ?: return
    val (from, to) = findDiagnostic(pieces, DocPos.ZERO, diagnostic) ?: return
    view.dispatch(
        TransactionSpec(
            selection = SelectionSpec.EditorSelectionSpec(EditorSelection.single(from, to)),
            scrollIntoView = true
        )
    )
}

/** Composable diagnostics panel content. */
@Composable
internal fun LintPanelContent(view: EditorSession) {
    val theme = LocalEditorTheme.current
    val lintStateValue by view.rememberField(lintState)
    val diagnostics = panelDiagnostics(lintStateValue.pieceSet)
    val textStyle = TextStyle(color = theme.foreground)

    Column(modifier = Modifier.padding(4.dp)) {
        Row(modifier = Modifier.padding(bottom = 4.dp)) {
            BasicText("Diagnostics (${diagnostics.size})", style = textStyle)
            BasicText(
                " [Close]",
                modifier = Modifier.clickable { closeLintPanel(view) },
                style = textStyle
            )
        }
        if (diagnostics.isEmpty()) {
            BasicText("No diagnostics", style = textStyle)
        } else {
            LazyColumn {
                items(diagnostics) { diag ->
                    DiagnosticRow(diag, view)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(diag: Diagnostic, view: EditorSession) {
    val theme = LocalEditorTheme.current
    val severityColor = theme.lintColor(diag.severity)
    val severityLabel = when (diag.severity) {
        Severity.HINT -> "hint"
        Severity.INFO -> "info"
        Severity.WARNING -> "warn"
        Severity.ERROR -> "error"
    }

    Row(
        modifier = Modifier
            .padding(vertical = 1.dp)
            .clickable { selectPanelDiagnostic(view, diag) }
    ) {
        BasicText(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = severityColor)) {
                    append("[$severityLabel]")
                }
                append(" ")
                if (diag.source != null) {
                    withStyle(SpanStyle(color = theme[lintSourceColor])) {
                        append("${diag.source}: ")
                    }
                }
                append(diag.message)
            },
            style = TextStyle(color = theme.foreground)
        )
    }
}
