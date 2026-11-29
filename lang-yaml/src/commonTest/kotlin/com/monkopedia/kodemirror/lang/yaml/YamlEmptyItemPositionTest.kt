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
package com.monkopedia.kodemirror.lang.yaml

import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.Tree
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An empty sequence item (`-` with nothing after it) is placed after the whitespace that follows
 * the dash (#363). That comes from `@lezer/lr` 1.4.9's `Stack.reduce`, which moves a zero-length
 * or content-less reduction past skipped tokens. Expectations are `@lezer/yaml` 1.0.4 on
 * `@lezer/lr` 1.4.13: every named node as name+from,to.
 */
class YamlEmptyItemPositionTest {
    private fun dump(tree: Tree): String {
        val out = mutableListOf<String>()
        val c = tree.cursor()
        do out.add(c.name + c.from + "," + c.to) while (c.next())
        return out.joinToString(" ")
    }

    @Test
    fun emptyItemsSitAfterTheDash() = assertEquals(
        "Stream0,6 Document0,5 BlockSequence0,5 -0,1 Item2,2 -2,3 Item4,5 Literal4,5",
        dump(yamlParser.parse("-\n- x\n"))
    )

    @Test
    fun loneEmptyItemExtendsTheDocument() = assertEquals(
        "Stream0,2 Document0,2 BlockSequence0,2 -0,1 Item2,2",
        dump(yamlParser.parse("-\n"))
    )

    @Test
    fun issueDocument() {
        val doc = "a:\nb:\n  c:\n  d:\n    e:\n  f: 1\ng:\n  -\n  - x\n  -\nh:\ni:\n  j:\nk: 2\n"
        val g = dump(yamlParser.parse(doc)).split(" ").dropWhile { it != "Pair30,47" }.take(12)
        assertEquals(
            "Pair30,47 Key30,31 Literal30,31 :31,32 BlockSequence35,47 -35,36 Item39,39 -39,40 " +
                "Item41,42 Literal41,42 -45,46 Item47,47",
            g.joinToString(" ")
        )
    }

    // Since 1.4.13 a context change is recorded at the reduce position, so the Comment before it
    // is no longer pulled into the Document.
    @Test
    fun contextChangeRecordedAtReducePosition() {
        val out = mutableListOf<String>()
        val c = yamlParser.parse("],#{]1[:- |\n : a ").cursor(IterMode.INCLUDE_ANONYMOUS)
        do out.add(c.name + c.from + "," + c.to) while (c.next())
        assertEquals(
            "Stream0,17 \u26A00,1 ]0,1 \u26A01,2 ,1,2 Document2,16 BlockMapping2,16 Comment2,11 " +
                "Pair13,16 :13,14 Literal15,16",
            out.joinToString(" ")
        )
    }
}
