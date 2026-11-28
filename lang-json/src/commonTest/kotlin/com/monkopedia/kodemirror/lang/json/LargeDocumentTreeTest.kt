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
package com.monkopedia.kodemirror.lang.json

import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.IterateSpec
import com.monkopedia.kodemirror.lezer.common.Tree
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A large ordinary document, whose top-level array is a repeat spanning many buffers, so building
 * its tree groups the repeated items into balanced repeat leaves (#495). Expected values are
 * `@lezer/json` 1.0.3 on `@lezer/common` 1.5.1 (`km-health-20261015-npm/issue-495/large495.mjs`):
 * the hash covers every node's name and extent in iteration order, including the anonymous repeat
 * nodes that hold the grouping.
 */
class LargeDocumentTreeTest {
    @Test
    fun largeArrayTreeMatchesUpstream() {
        val doc = (0 until 2000).joinToString(",\n", "[", "]") { i ->
            "{\"id\": $i, \"name\": \"item $i\", " +
                "\"tags\": [\"a\", \"b\", {\"x\": [1, 2, [3, 4]]}], \"ok\": true, \"v\": null}"
        }
        val tree = jsonParser.parse(doc)
        // Java's String.hashCode, spelled out so every platform computes the same value.
        var hash = 0
        fun add(s: String) {
            for (c in s) hash = 31 * hash + c.code
        }
        var nodes = 0
        tree.iterate(
            IterateSpec(
                enter = { node ->
                    add("${node.name}:${node.from}-${node.to}(")
                    nodes++
                    null
                },
                leave = { add(")") },
                mode = IterMode.INCLUDE_ANONYMOUS
            )
        )
        assertEquals(199780, doc.length)
        assertEquals(106140, nodes)
        assertEquals(261245932, hash)
        assertEquals(3, (tree.children.single() as Tree).children.size)
    }
}
