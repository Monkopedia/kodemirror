/*
 * Copyright 2025 Jason Monk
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
package com.monkopedia.kodemirror.lezer.common

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `@lezer/common` 1.5.1's `Tree.cursorAt(pos, side, mode)` never reads `mode` (#487). The expected
 * paths come from upstream on the same tree: `a0,2 < T0,4` for both mode 0 and IncludeAnonymous,
 * while `cursor(IncludeAnonymous).moveTo(1, 1)` gives `a0,2 < anon0,4 < T0,4`.
 */
class CursorAtModeTest {
    private val top = NodeType.define(NodeTypeSpec(name = "T", id = 0, top = true))
    private val a = NodeType.define(NodeTypeSpec(name = "a", id = 1))
    private val tree = Tree(
        top,
        listOf(
            Tree(
                NodeType.none,
                listOf(Tree(a, emptyList(), emptyList(), 2), Tree(a, emptyList(), emptyList(), 2)),
                listOf(0, 2),
                4
            )
        ),
        listOf(0),
        4
    )

    private fun path(cursor: TreeCursor): String {
        val out = mutableListOf<String>()
        do {
            val name = cursor.name.ifEmpty { "anon" }
            out.add("$name${cursor.from},${cursor.to}")
        } while (cursor.parent())
        return out.joinToString(" < ")
    }

    @Test
    fun cursorAtIgnoresTheModeArgument() {
        assertEquals("a0,2 < T0,4", path(tree.cursorAt(1, 1)))
        assertEquals("a0,2 < T0,4", path(tree.cursorAt(1, 1, IterMode.INCLUDE_ANONYMOUS)))
    }

    @Test
    fun aModedCursorStillSeesAnonymousNodes() = assertEquals(
        "a0,2 < anon0,4 < T0,4",
        path(tree.cursor(IterMode.INCLUDE_ANONYMOUS).moveTo(1, 1))
    )
}
