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
package com.monkopedia.kodemirror.language

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [LanguageDescription.matchLanguageName] against `@codemirror/language` 6.12.2 (#596): exact
 * name/alias matches first, then (fuzzy) a name or alias occurring in the string, where one
 * shorter than three characters must be surrounded by non-word characters. Expected values from
 * km-health-20261015-npm/issue-596/probe.mjs.
 */
class MatchLanguageName596Test {

    private val descs = listOf(
        LanguageDescription("JavaScript", alias = listOf("js", "ecmascript", "node")),
        LanguageDescription("CSS"),
        LanguageDescription("C", alias = listOf("h")),
        LanguageDescription("Go", alias = listOf("golang"))
    )

    @Test
    fun matchesUpstream() {
        // name -> fuzzy match | exact match
        val expected = listOf(
            Triple("js", "JavaScript", "JavaScript"),
            Triple("JS", "JavaScript", "JavaScript"),
            Triple("JavaScript", "JavaScript", "JavaScript"),
            Triple("css", "CSS", "CSS"),
            Triple("c", "C", "C"),
            Triple("C", "C", "C"),
            Triple("go", "Go", "Go"),
            Triple("golang", "Go", "Go"),
            Triple("jsx", null, null),
            Triple("javascript-x", "JavaScript", null),
            Triple("x-js", null, null),
            Triple("my js", null, null),
            Triple("js ", null, null),
            Triple("typescript", null, null),
            Triple("csss", "CSS", null),
            Triple("c++", null, null),
            Triple("objective-c", null, null),
            Triple("a.c", null, null),
            Triple("hgo", null, null),
            Triple("go-lang", null, null),
            Triple("node.js", "JavaScript", null),
            Triple("", null, null),
            Triple("x c y", "C", null),
            Triple("mygolang", "Go", null),
            Triple("h", "C", "C"),
            Triple("ch", null, null),
            Triple("ecmascript6", "JavaScript", null)
        )
        for ((name, fuzzy, exact) in expected) {
            assertEquals(
                fuzzy,
                LanguageDescription.matchLanguageName(descs, name)?.name,
                "fuzzy $name"
            )
            assertEquals(
                fuzzy,
                LanguageDescription.matchLanguageName(descs, name, fuzzy = true)?.name,
                "fuzzy $name"
            )
            assertEquals(
                exact,
                LanguageDescription.matchLanguageName(descs, name, fuzzy = false)?.name,
                "exact $name"
            )
        }
    }
}
