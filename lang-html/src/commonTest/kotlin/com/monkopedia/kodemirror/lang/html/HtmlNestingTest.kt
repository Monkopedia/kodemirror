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
package com.monkopedia.kodemirror.lang.html

import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.MountedTree
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `<script>`/`<style>` bodies are mounted `bracketed`, as `@lezer/html` 1.3.13 `maybeNest`
 * declares (#475). Expected values from @codemirror/lang-html 6.4.11
 * (`/home/jmonk/km-040/langcore-npm/probe475.mjs`, `probe475b.mjs`).
 */
class HtmlNestingTest {
    /** The mount on the first [name] node, walking with mounts ignored. */
    private fun mountOn(doc: String, name: String): Triple<Int, Int, MountedTree?>? {
        val c = htmlLanguage.parser.parse(doc).cursor(IterMode.IGNORE_MOUNTS)
        do {
            if (c.name == name) return Triple(c.from, c.to, c.tree?.let { MountedTree.get(it) })
        } while (c.next())
        return null
    }

    @Test
    fun scriptAndStyleBodiesAreMountedBracketed() {
        val script = mountOn("<script>x</script>", "ScriptText")!!
        assertEquals(8 to 9, script.first to script.second)
        assertEquals(true, script.third?.bracketed)
        assertEquals(null, script.third?.overlay)
        assertEquals("Script", script.third?.tree?.type?.name)

        val style = mountOn("<style>a{}</style>", "StyleText")!!
        assertEquals(7 to 10, style.first to style.second)
        assertEquals(true, style.third?.bracketed)
        assertEquals(null, style.third?.overlay)
        assertEquals("StyleSheet", style.third?.tree?.type?.name)
    }

    /**
     * At the closing edge of the body, looking forward, ENTER_BRACKETED enters the nested
     * language where a plain `enter` lands on the close tag. npm: `9/+1` gives `Script` (plain:
     * `CloseTag`), `10/+1` in the style doc gives `StyleSheet`.
     */
    @Test
    fun enterBracketedEntersTheBodyAtItsClosingEdge() {
        fun enter(doc: String, pos: Int, mode: Int) =
            htmlLanguage.parser.parse(doc).topNode.firstChild!!.enter(pos, 1, mode)?.name
        assertEquals("Script", enter("<script>x</script>", 9, IterMode.ENTER_BRACKETED))
        assertEquals("CloseTag", enter("<script>x</script>", 9, 0))
        assertEquals("StyleSheet", enter("<style>a{}</style>", 10, IterMode.ENTER_BRACKETED))
        assertEquals("CloseTag", enter("<style>a{}</style>", 10, 0))
    }
}
