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
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.StateEffect
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.Tooltip
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * When a transaction hides a lint hover tooltip at 6-8 in "hello world\nsecond line" (#576,
 * #548). Each expected value is upstream `@codemirror/lint` 6.9.5's `hideTooltip` on the same
 * configs and transaction (probe576-lint.mjs in the PR).
 */
class LintTooltipHideTest {
    private val ping = StateEffect.define<Unit>()
    private val tooltip = Tooltip(pos = 6, end = 8) {}

    private fun hides(spec: (EditorState) -> TransactionSpec, vararg configs: LintConfig): Boolean =
        hides(tooltip, spec, *configs)

    private fun hides(
        tooltip: Tooltip,
        spec: (EditorState) -> TransactionSpec,
        vararg configs: LintConfig
    ): Boolean {
        val state = EditorState.create(
            EditorStateConfig(
                doc = "hello world\nsecond line".asDoc(),
                extensions = ExtensionList(configs.map { lintDisplay(it) })
            )
        )
        return hideLintTooltip(state.update(spec(state)), tooltip)
    }

    private val select: (EditorState) -> TransactionSpec =
        { TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(1))) }

    private fun insert(at: Int): (EditorState) -> TransactionSpec = {
        TransactionSpec(
            changes = ChangeSpec.Single(DocPos(at), insert = InsertContent.StringContent("x"))
        )
    }

    private fun hideOn(answer: Boolean?) = LintConfig(hideOn = { _, _, _ -> answer })

    @Test
    fun byDefaultEditsOnTheTooltipsLineAndNewDiagnosticsHideIt() {
        assertEquals(false, hides(select, LintConfig()))
        assertEquals(true, hides(insert(0), LintConfig()))
        assertEquals(false, hides(insert(15), LintConfig()))
        assertEquals(
            true,
            hides({
                TransactionSpec(effects = listOf(setDiagnosticsEffect.of(emptyList())))
            }, LintConfig())
        )
    }

    @Test
    fun hideOnDecidesWhenItAnswers() {
        assertEquals(false, hides(insert(0), hideOn(false)))
        assertEquals(true, hides(select, hideOn(true)))
        assertEquals(
            true,
            hides(select, LintConfig(hideOn = { _: Transaction, from, to -> from == 6 && to == 8 }))
        )
        assertEquals(
            true,
            hides(
                { TransactionSpec(effects = listOf(ping.of(Unit))) },
                LintConfig(hideOn = { tr, _, _ ->
                    if (tr.effects.any { it.asType(ping) != null }) true else null
                })
            )
        )
    }

    @Test
    fun hideOnFunctionsCombineWithOr() {
        assertEquals(true, hides(select, hideOn(null), hideOn(true)))
        assertEquals(true, hides(insert(0), hideOn(false), hideOn(null)))
        assertEquals(false, hides(insert(0), hideOn(null), hideOn(false)))
    }

    @Test
    fun aTooltipReachingPastItsLineHidesOnEditsUpToItsEnd() {
        val multiLine = Tooltip(pos = 6, end = 15) {}
        assertEquals(true, hides(multiLine, insert(14), LintConfig()))
        assertEquals(false, hides(multiLine, insert(20), LintConfig()))
    }
}
