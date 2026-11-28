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
package com.monkopedia.kodemirror.lezer.lr

import com.monkopedia.kodemirror.lezer.common.IterateSpec
import com.monkopedia.kodemirror.lezer.common.Tree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/**
 * `@lezer/lr`'s `advanceStack` folds an over-deep stack before reading
 * actions (1.4.8 `dist/index.js`, unchanged through 1.4.10):
 *
 * ```js
 * if (stack.stack.length >= 8400 /* Rec.CutDepth */) {
 *     while (stack.stack.length > 6000 /* Rec.CutTo */ && stack.forceReduce()) { }
 * }
 * ```
 *
 * On [parenParser] each forced reduction closes an open `list` whose `)` is
 * missing, so the cut shows up as error nodes. Every expectation is the list
 * of error-node extents `@lezer/lr` 1.4.8, the version this port tracks,
 * produces for the same input.
 */
class StackDepthCutTest {

    private fun errorsWhenParsing(depth: Int): String =
        errorNodes(parenParser.parse("(".repeat(depth) + ")".repeat(depth))).joinToString(",")

    private fun errorNodes(tree: Tree): List<String> {
        val errors = mutableListOf<String>()
        tree.iterate(
            IterateSpec(enter = { node ->
                if (node.type.isError) errors.add("${node.from}-${node.to}")
                null
            })
        )
        return errors
    }

    @Test
    fun stackBelowTheCutDepthIsLeftAlone() = assertEquals("", errorsWhenParsing(2799))

    @Test
    fun stackReachingTheCutDepthIsFoldedBackToTheCutSize() =
        assertEquals("2800-2800,4799-5600,5599-5599", errorsWhenParsing(2800))

    @Test
    fun deeperStackIsFoldedTheSameWay() =
        assertEquals("2800-3000,4999-6000,5999-5999", errorsWhenParsing(3000))

    /**
     * Far past the cut depth the stack is folded repeatedly. Time-bounded so that a cut loop that
     * turns quadratic or stops terminating fails rather than hanging CI (the port takes ~80 ms).
     */
    @Test
    fun stackFoldedRepeatedlyStaysFast() {
        val (errors, elapsed) = TimeSource.Monotonic.measureTimedValue { errorsWhenParsing(20000) }
        assertEquals(
            "2800-4290,7090-8580,11380-12870,15670-17160,19960-20000,21999-40000,39999-39999",
            errors
        )
        assertTrue(elapsed < 10.seconds, "parse took $elapsed")
    }
}

/**
 * JSON nested 10,000 deep. Without the cut the stack and tree grow with the nesting, so building
 * the tree recurses once per level and runs out of stack: `StackOverflowError` on the JVM,
 * `RangeError: Maximum call stack size exceeded` on wasm. With the cut the tree is capped at about
 * 2,802 levels and the parse matches `@lezer/lr` 1.4.8: 16,581 error nodes, the first 801 at
 * `2800-2800`, then `2800-2801`, `2801-2802`, and so on to `19999-20000`.
 *
 * Run per platform: on the JVM even 2,802 levels overflow a default 1 MB thread stack in
 * `buildTree`'s `takeNode` (#495), so the JVM test gives the parse a larger stack.
 */
internal fun assertDeeplyNestedJsonParsesLikeUpstream() {
    val depth = 10000
    val tree = jsonParser.parse("[".repeat(depth) + "]".repeat(depth))
    val errors = mutableListOf<String>()
    tree.iterate(
        IterateSpec(enter = { node ->
            if (node.type.isError) errors.add("${node.from}-${node.to}")
            null
        })
    )
    assertEquals(16581, errors.size)
    assertEquals(List(801) { "2800-2800" }, errors.take(801))
    assertEquals(listOf("2800-2801", "2801-2802"), errors.subList(801, 803))
    assertEquals(listOf("19997-19998", "19998-19999", "19999-20000"), errors.takeLast(3))
}
