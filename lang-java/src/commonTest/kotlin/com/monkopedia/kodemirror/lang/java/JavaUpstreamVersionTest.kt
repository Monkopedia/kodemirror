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
package com.monkopedia.kodemirror.lang.java

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The parser tables are from `@lezer/java 1.2.1`, the version npm resolves for the pinned
 * `@codemirror/lang-*` package (#556). Each expectation is `Tree.toString()` of that npm
 * release's parse of the same input; the previous tables parsed it differently.
 */
class JavaUpstreamVersionTest {
    @Test
    fun switchExpressionWithYield() = assertEquals(
        "Program(ClassDeclaration(class,Definition,ClassBody(\"{\"" +
            ",MethodDeclaration(PrimitiveType,Definition,FormalParameters(\"(\"" +
            ",FormalParameter(PrimitiveType,Definition),\")\"),Block(\"{\",ReturnStatement(return" +
            ",SwitchExpression(switch,ParenthesizedExpression(\"(\",Identifier,\")\")" +
            ",SwitchBlock(\"{\",SwitchRule(SwitchLabel(case,IntegerLiteral)" +
            ",ExpressionStatement(IntegerLiteral,\";\")),SwitchRule(SwitchLabel(default)" +
            ",Block(\"{\"" +
            ",YieldStatement(yield,IntegerLiteral,\";\"),\"}\")),\"}\")),\";\"),\"}\")),\"}\")))",
        javaParser.parse(
            "class A { int f(int x) { return switch (x) { " +
                "case 1 -> 2; default -> { yield 3; } }; } }"
        ).toString()
    )

    @Test
    fun record() = assertEquals(
        "Program(RecordDeclaration(record,Definition,RecordHeader(\"(\"" +
            ",RecordComponent(PrimitiveType,Definition),\",\",RecordComponent(PrimitiveType" +
            ",Definition),\")\"),RecordBody(\"{\",\"}\")))",
        javaParser.parse("record P(int x, int y) {}").toString()
    )
}
