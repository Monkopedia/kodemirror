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
package com.monkopedia.kodemirror.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * [jsRegex] gives `\s`/`\S` JavaScript's Unicode whitespace semantics on every platform
 * (#483). Expected values from node (`/home/jmonk/km-040/langcore-npm/probe483.mjs` / `.out`).
 */
class JsRegexTest {
    private data class Row(
        val ch: String,
        val ioi: Boolean,
        val nonSpace: Boolean,
        val any: Boolean,
        val notSpaceOrGt: Boolean
    )

    // ch, /^\s*(?:case .*?:|default:|\{|\})$/ on ch + "}", /^\S+$/, /^[\s\S]$/, /^[^\s>]$/
    private val rows = listOf(
        Row("\u00a0", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\u2028", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\u2029", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\ufeff", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\u0085", ioi = false, nonSpace = true, any = true, notSpaceOrGt = true),
        Row("\u180e", ioi = false, nonSpace = true, any = true, notSpaceOrGt = true),
        Row("\u2000", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\u200a", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\u200b", ioi = false, nonSpace = true, any = true, notSpaceOrGt = true),
        Row("\u3000", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\u000b", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("\t", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row(" ", ioi = true, nonSpace = false, any = true, notSpaceOrGt = false),
        Row("x", ioi = false, nonSpace = true, any = true, notSpaceOrGt = true)
    )

    @Test
    fun matchesLikeJavaScript() {
        val ioi = jsRegex("^\\s*(?:case .*?:|default:|\\{|\\})$")
        val nonSpace = jsRegex("^\\S+$")
        val any = jsRegex("^[\\s\\S]$")
        val notSpaceOrGt = jsRegex("^[^\\s>]$")
        val wrong = rows.filter { r ->
            ioi.containsMatchIn(r.ch + "}") != r.ioi ||
                nonSpace.containsMatchIn(r.ch) != r.nonSpace ||
                any.containsMatchIn(r.ch) != r.any ||
                notSpaceOrGt.containsMatchIn(r.ch) != r.notSpaceOrGt
        }.map { it.ch.first().code.toString(16) }
        assertEquals(emptyList(), wrong)
    }

    @Test
    fun rewritesOnlyRealEscapes() {
        // An escaped backslash followed by `s` is a literal backslash and `s`.
        assertEquals("^\\\\s$", jsRegexPattern("^\\\\s$"))
        assertEquals(true, jsRegex("^\\\\s$").matches("\\s"))
        // Patterns without \s or \S are returned unchanged.
        assertEquals("^a[b-c]+$", jsRegexPattern("^a[b-c]+$"))
        // Other escapes inside and outside classes survive.
        assertEquals(true, jsRegex("^[\\s\\]]\\d$").matches("]1"))
        assertEquals(true, jsRegex("^[\\s\\]]\\d$").matches("\u00a01"))
    }

    @Test
    fun optionsArePassedThrough() {
        assertEquals(true, jsRegex("^A\\sB$", RegexOption.IGNORE_CASE).matches("a\u2028b"))
        assertEquals(true, jsRegex("^A\\sB$", setOf(RegexOption.IGNORE_CASE)).matches("a\u3000b"))
    }

    @Test
    fun nonSpaceInsideAClassWithoutSpaceIsRejected() {
        assertFailsWith<IllegalArgumentException> { jsRegexPattern("[\\S-]") }
    }
}
