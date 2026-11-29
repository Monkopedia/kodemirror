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

import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.StateEffect
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/**
 * A shown hover tooltip is hidden or mapped by each transaction (#576). Each expected value is
 * the hover state `@codemirror/view` 6.39.16's `hoverTooltip` keeps for a tooltip at 3-6 in
 * "hello world" after the same transaction (probe576-view.mjs in the PR).
 */
class HoverTooltipTransactionTest {
    private val ping = StateEffect.define<Unit>()

    private fun after(
        spec: TransactionSpec,
        hideOn: ((Transaction, Tooltip) -> Boolean)? = null,
        hideOnChange: Boolean = false
    ): String {
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "hello world".asDoc(),
                    extensions = hoverTooltip(hideOn, hideOnChange) { _, pos ->
                        Tooltip(pos = pos, end = pos + 3) {}
                    }
                )
            )
        )
        hostViewPlugins(session, CoroutineScope(Job()))
        val plugin = (session as EditorSessionImpl).pluginHost!!.collectHoverPlugins().single()
        plugin.updateHoverAtPos(3)
        session.dispatch(spec)
        return plugin.currentTooltip?.let { "${it.pos}-${it.end}" } ?: "none"
    }

    private fun insert(at: Int, text: String) = TransactionSpec(
        changes = ChangeSpec.Single(DocPos(at), insert = InsertContent.StringContent(text))
    )

    private fun delete(from: Int, to: Int) =
        TransactionSpec(changes = ChangeSpec.Single(DocPos(from), DocPos(to)))

    private val pinged: (Transaction, Tooltip) -> Boolean = { tr, _ ->
        tr.effects.any { it.asType(ping) != null }
    }

    @Test
    fun editsMapTheTooltip() {
        assertEquals("5-8", after(insert(0, "xx")))
        assertEquals("3-7", after(insert(3, "z")))
        assertEquals("3-6", after(insert(6, "z")))
        assertEquals("none", after(delete(2, 4)))
        assertEquals("3-5", after(delete(3, 4)))
    }

    @Test
    fun hideOnChangeHidesOnADocOrSelectionChange() {
        val select = TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(1)))
        assertEquals("3-6", after(select))
        assertEquals("none", after(select, hideOnChange = true))
        assertEquals("none", after(insert(9, "z"), hideOnChange = true))
    }

    @Test
    fun hideOnHidesForTheTransactionsItAccepts() {
        assertEquals(
            "none",
            after(TransactionSpec(effects = listOf(ping.of(Unit))), hideOn = pinged)
        )
        assertEquals("3-6", after(insert(9, "z"), hideOn = pinged))
        assertEquals("none", after(insert(9, "z"), hideOn = { _, tooltip -> tooltip.end == 6 }))
    }
}
