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
package com.monkopedia.kodemirror.lsp

import com.monkopedia.kodemirror.state.ChangeSet
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.InsertContent
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [mapThrough] drops an edit whose range a later change touched, as upstream `formatting.ts`
 * does with `if (changed.touchesRange(from, to)) return`: any truthy result, `"cover"` included.
 * `touchesRange(3, 5)` values from `@codemirror/state` 6.5.4 are in the comments (#279).
 */
class EditMappingTest {
    private val edit = OffsetEdit(3, 5, "X")

    private fun mapped(change: ChangeSpec) = listOf(edit).mapThrough(ChangeSet.of(change, 10))

    private fun insert(at: Int, text: String) =
        ChangeSpec.Single(DocPos(at), insert = InsertContent.StringContent(text))

    @Test
    fun aChangeCoveringTheEditDropsIt() {
        // "cover"
        assertEquals(emptyList(), mapped(ChangeSpec.Single(DocPos(2), DocPos(7))))
    }

    @Test
    fun aChangeTouchingTheEditDropsIt() {
        // true
        assertEquals(emptyList(), mapped(insert(5, "z")))
    }

    @Test
    fun anUntouchedEditMoves() {
        // false, mapPos(3, 1) = 5 and 3
        assertEquals(listOf(OffsetEdit(5, 7, "X")), mapped(insert(0, "ab")))
        assertEquals(listOf(edit), mapped(ChangeSpec.Single(DocPos(7), DocPos(8))))
    }
}
