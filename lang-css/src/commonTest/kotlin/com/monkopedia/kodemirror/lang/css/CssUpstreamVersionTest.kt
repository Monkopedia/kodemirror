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
package com.monkopedia.kodemirror.lang.css

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The parser tables are `@lezer/css` 1.3.9's (#556). Each expectation is `Tree.toString()` of
 * `@lezer/css` 1.3.9's parse of the same input; the 1.3.1 tables gave different trees for all of
 * them.
 */
class CssUpstreamVersionTest {
    private fun parse(doc: String) = cssParser.parse(doc).toString()

    @Test
    fun idSelectorIsOneToken() = assertEquals(
        "StyleSheet(RuleSet(IdSelector(IdName),Block(\"{\",\"}\")))",
        parse("#id {}")
    )

    @Test
    fun hexColorStillTokenizes() = assertEquals(
        "StyleSheet(RuleSet(TagSelector(TagName),Block(\"{\",Declaration(PropertyName,\":\"," +
            "ColorLiteral),\";\",\"}\")))",
        parse("a { color: #fff; }")
    )

    @Test
    fun threeDashesMakeAVariableName() = assertEquals(
        "StyleSheet(RuleSet(TagSelector(TagName),Block(\"{\",Declaration(VariableName,\":\"," +
            "NumberLiteral),\";\",\"}\")))",
        parse("a { ---x: 1; }")
    )

    @Test
    fun fontFeatureValues() = assertEquals(
        "StyleSheet(FontFeatureStatement(\"font-feature-values\",FontName,Block(\"{\",AtRule(" +
            "AtKeyword,Block(\"{\",Declaration(PropertyName,\":\",NumberLiteral),\";\",\"}\")),\"}\")))",
        parse("@font-feature-values Font One { @styleset { nice-style: 12; } }")
    )

    @Test
    fun styleQuery() = assertEquals(
        "StyleSheet(AtRule(AtKeyword,StyleQuery(style,\"(\",StyleFeature(PropertyName,\":\"," +
            "NumberLiteral),\")\"),Block(\"{\",\"}\")))",
        parse("@container style(--a: 1) {}")
    )

    // #595: the 1.3.1 tables recovered with the error nodes outside TagName.
    @Test
    fun errorRecoveryKeepsErrorsInsideTagName() = assertEquals(
        "StyleSheet(RuleSet(TagSelector(TagName(⚠,⚠)),⚠))",
        parse("a = 1")
    )
}
