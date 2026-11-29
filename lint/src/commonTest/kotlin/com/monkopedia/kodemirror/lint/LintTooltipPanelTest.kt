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

import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The lint panel's list and the hover tooltip's lookup read the mapped pieces, as upstream's do
 * (#551). Each expected line is the output of probe551.mjs (in the PR), which runs
 * `@codemirror/lint` 6.9.5's own `lintTooltip` at every position from both sides, and
 * `LintPanel.update`'s collection loop over its mapped decoration set.
 */
class LintTooltipPanelTest {
    private class Case(
        val doc: String,
        val diagnostics: List<Diagnostic>,
        val change: ChangeSpec? = null
    )

    private fun d(from: Int, to: Int, message: String) =
        Diagnostic(DocPos(from), DocPos(to), Severity.ERROR, message)

    private fun insert(at: Int, text: String) =
        ChangeSpec.Single(DocPos(at), insert = InsertContent.StringContent(text))

    private fun delete(from: Int, to: Int) = ChangeSpec.Single(DocPos(from), DocPos(to))

    private val cases = listOf(
        Case("abcdef", listOf(d(6, 6, "pt"), d(3, 6, "rng"))),
        Case("abcdef", listOf(d(6, 6, "pt"), d(3, 6, "rng")), insert(0, "x")),
        Case("hello world", listOf(d(0, 5, "a"), d(3, 8, "b"))),
        Case("hello world", listOf(d(6, 8, "late"), d(0, 2, "early"), d(3, 3, "pt"))),
        Case("hello world", listOf(d(2, 4, "gone"), d(6, 8, "kept")), delete(1, 5)),
        Case("ab\ncd", listOf(d(1, 4, "multi"))),
        Case("hello world", listOf(d(3, 8, "rng"), d(3, 3, "pt"))),
        Case("hello world", listOf(d(0, 3, "l"), d(3, 6, "r"), d(3, 3, "p")))
    )

    private val expected = listOf(
        "panel=rng | 0-:null:- 0+:null:- 1-:null:- 1+:null:- 2-:null:- 2+:null:- 3-:null:- 3+:3-6:rng 4-:3-6:rng 4+:3-6:rng 5-:3-6:rng 5+:3-6:rng 6-:3-6:rng 6+:null:-",
        "panel=rng | 0-:null:- 0+:null:- 1-:null:- 1+:null:- 2-:null:- 2+:null:- 3-:null:- 3+:null:- 4-:null:- 4+:4-7:rng 5-:4-7:rng 5+:4-7:rng 6-:4-7:rng 6+:4-7:rng 7-:4-7:rng 7+:null:-",
        "panel=a,b | 0-:null:- 0+:0-3:a 1-:0-3:a 1+:0-3:a 2-:0-3:a 2+:0-3:a 3-:0-3:a 3+:3-5:a+b 4-:3-5:a+b 4+:3-5:a+b 5-:3-5:a+b 5+:5-8:b 6-:5-8:b 6+:5-8:b 7-:5-8:b 7+:5-8:b 8-:5-8:b 8+:null:- 9-:null:- 9+:null:- 10-:null:- 10+:null:- 11-:null:- 11+:null:-",
        "panel=early,pt,late | 0-:null:- 0+:0-2:early 1-:0-2:early 1+:0-2:early 2-:0-2:early 2+:null:- 3-:3-3:pt 3+:3-3:pt 4-:null:- 4+:null:- 5-:null:- 5+:null:- 6-:null:- 6+:6-8:late 7-:6-8:late 7+:6-8:late 8-:6-8:late 8+:null:- 9-:null:- 9+:null:- 10-:null:- 10+:null:- 11-:null:- 11+:null:-",
        "panel=kept | 0-:null:- 0+:null:- 1-:null:- 1+:null:- 2-:null:- 2+:2-4:kept 3-:2-4:kept 3+:2-4:kept 4-:2-4:kept 4+:null:- 5-:null:- 5+:null:- 6-:null:- 6+:null:- 7-:null:- 7+:null:-",
        "panel=multi | 0-:null:- 0+:null:- 1-:null:- 1+:1-4^:multi 2-:1-4^:multi 2+:1-4^:multi 3-:1-4^:multi 3+:1-4^:multi 4-:1-4^:multi 4+:null:- 5-:null:- 5+:null:-",
        "panel=pt,rng | 0-:null:- 0+:null:- 1-:null:- 1+:null:- 2-:null:- 2+:null:- 3-:3-3:pt+rng 3+:3-3:pt+rng 4-:3-8:rng 4+:3-8:rng 5-:3-8:rng 5+:3-8:rng 6-:3-8:rng 6+:3-8:rng 7-:3-8:rng 7+:3-8:rng 8-:3-8:rng 8+:null:- 9-:null:- 9+:null:- 10-:null:- 10+:null:- 11-:null:- 11+:null:-",
        "panel=l,p,r | 0-:null:- 0+:0-3:l 1-:0-3:l 1+:0-3:l 2-:0-3:l 2+:0-3:l 3-:0-3:l 3+:3-3:p+r 4-:3-6:r 4+:3-6:r 5-:3-6:r 5+:3-6:r 6-:3-6:r 6+:null:- 7-:null:- 7+:null:- 8-:null:- 8+:null:- 9-:null:- 9+:null:- 10-:null:- 10+:null:- 11-:null:- 11+:null:-"
    )

    private fun dump(case: Case): String {
        var state = EditorState.create(
            EditorStateConfig(doc = case.doc.asDoc(), extensions = lintState)
        ).update(TransactionSpec(effects = listOf(setDiagnosticsEffect.of(case.diagnostics)))).state
        case.change?.let { state = state.update(TransactionSpec(changes = it)).state }
        val panel = panelDiagnostics(state.field(lintState).pieceSet).joinToString(",") {
            it.message
        }
        val tips = (0..state.doc.length).flatMap { pos ->
            listOf(-1, 1).map { side ->
                val t = lintTooltipAt(state, pos, side)
                val shown = if (t == null) {
                    "null:-"
                } else {
                    "${t.from.value}-${t.to.value}${if (t.above) "^" else ""}:" +
                        t.diagnostics.joinToString("+") { it.message }
                }
                "$pos${if (side > 0) "+" else "-"}:$shown"
            }
        }
        return "panel=$panel | ${tips.joinToString(" ")}"
    }

    @Test
    fun panelAndTooltipMatchUpstream() {
        assertEquals(expected, cases.map { dump(it) })
    }

    // The range a panel click selects, upstream `findDiagnostic(set, diagnostic)`
    // (probe551-select.mjs): "a:0-5 b:3-8", and after deleting 1-5, "gone:none kept:2-4".
    private fun selectedBy(case: Case): String {
        var state = EditorState.create(
            EditorStateConfig(doc = case.doc.asDoc(), extensions = lintState)
        ).update(TransactionSpec(effects = listOf(setDiagnosticsEffect.of(case.diagnostics)))).state
        case.change?.let { state = state.update(TransactionSpec(changes = it)).state }
        val session = EditorSession(state)
        return case.diagnostics.joinToString(" ") { diagnostic ->
            val before = session.state.selection.main
            selectPanelDiagnostic(session, diagnostic)
            val sel = session.state.selection.main
            "${diagnostic.message}:" +
                if (sel == before) "none" else "${sel.anchor.value}-${sel.head.value}"
        }
    }

    @Test
    fun aPanelClickSelectsTheDiagnosticsMappedRange() {
        assertEquals("a:0-5 b:3-8", selectedBy(cases[2]))
        assertEquals("gone:none kept:2-4", selectedBy(cases[4]))
    }

    // Review asks on #586, against 6.9.5 (probe586.mjs in the PR).

    private fun stateWith(
        doc: String,
        diagnostics: List<Diagnostic>,
        vararg extensions: Extension
    ) = EditorState.create(
        EditorStateConfig(doc = doc.asDoc(), extensions = ExtensionList(extensions.toList()))
    ).update(TransactionSpec(effects = listOf(setDiagnosticsEffect.of(diagnostics)))).state

    @Test
    fun equalButDistinctDiagnosticsAreBothListed() {
        // Upstream's panel dedupes with a Set of objects, so by identity: "m0,m0".
        val state = stateWith("\n\nb ", listOf(d(1, 4, "m0"), d(1, 4, "m0")), lintState)
        assertEquals(
            "m0,m0",
            panelDiagnostics(state.field(lintState).pieceSet).joinToString(",") {
                it.message
            }
        )
    }

    @Test
    fun autoPanelClosesWhenAnEditLeavesNoDecoration() {
        // The EOF point has no piece, so deleting 3-6 leaves none: upstream "panel=false size=0".
        val set = stateWith(
            "abcdef",
            listOf(
                Diagnostic(DocPos(6), DocPos(6), Severity.WARNING, "w"),
                d(3, 6, "e")
            ),
            lintDisplay(LintConfig(autoPanel = true))
        )
        assertEquals(true, set.field(lintPanelOpen))
        val changed = set.update(TransactionSpec(changes = delete(3, 6))).state
        assertEquals(false, changed.field(lintPanelOpen))
    }

    @Test
    fun tooltipShowsTheFilteredDiagnostics() {
        // Upstream: tooltip at 4 from the right covers 3-5 and lists "a" once "b" is filtered out.
        val state = stateWith(
            "hello world",
            listOf(d(0, 5, "a"), d(3, 8, "b")),
            lintDisplay(LintConfig(tooltipFilter = { ds -> ds.filter { it.message != "b" } }))
        )
        val tip = lintTooltipAt(state, 4, side = 1)!!
        assertEquals(
            "3-5 a",
            "${tip.from.value}-${tip.to.value} " + tip.diagnostics.joinToString("+") { it.message }
        )
    }
}
