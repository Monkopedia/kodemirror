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
package com.monkopedia.kodemirror.lang.javascript

import com.monkopedia.kodemirror.lezer.lr.ParserConfig
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The parser tables are from `@lezer/javascript 1.5.7`, the version npm resolves for the pinned
 * `@codemirror/lang-*` package (#556). Each expectation is `Tree.toString()` of that npm
 * release's parse of the same input; the previous tables parsed it differently.
 */
class JsUpstreamVersionTest {
    private val tsParser = jsParser.configure(ParserConfig(dialect = "ts"))

    @Test
    fun stringModuleName() = assertEquals(
        "Script(AmbientDeclaration(declare,NamespaceDeclaration(module,String,Block(\"{\"" +
            ",ExportDeclaration(export,VariableDeclaration(const,VariableDefinition" +
            ",TypeAnnotation(\":\",TypeName),\";\")),\"}\"))))",
        tsParser.parse("declare module \"foo\" { export const x: number; }").toString()
    )

    // The vue and angular expression mounts parse with these tops; their state ids moved in 1.5.7.
    @Test
    fun singleExpressionTop() = assertEquals(
        "SingleExpression(BinaryExpression(VariableName,ArithOp,VariableName))",
        jsParser.configure(ParserConfig(top = "SingleExpression")).parse("a + b").toString()
    )

    @Test
    fun singleClassItemTop() = assertEquals(
        "SingleClassItem(PropertyDeclaration(PropertyDefinition,Equals,Number))",
        jsParser.configure(ParserConfig(top = "SingleClassItem")).parse("x = 1").toString()
    )
}
