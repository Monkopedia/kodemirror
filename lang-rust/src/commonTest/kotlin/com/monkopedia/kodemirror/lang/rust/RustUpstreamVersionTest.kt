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
package com.monkopedia.kodemirror.lang.rust

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The parser tables are from `@lezer/rust 1.0.3`, the version npm resolves for the pinned
 * `@codemirror/lang-*` package (#556). Each expectation is `Tree.toString()` of that npm
 * release's parse of the same input; the previous tables parsed it differently.
 */
class RustUpstreamVersionTest {
    @Test
    fun labeledBlock() = assertEquals(
        "SourceFile(FunctionItem(fn,BoundIdentifier,ParamList(\"(\",\")\"),Block(\"{\"" +
            ",ExpressionStatement(LabeledBlock(LoopLabel,\":\",Block(\"{\"" +
            ",ExpressionStatement(BreakExpression(break,LoopLabel),\";\"),\"}\"))),\"}\")))",
        rustParser.parse("fn f() { 'a: { break 'a; } }").toString()
    )

    @Test
    fun logicAndAndLessEqual() = assertEquals(
        "SourceFile(FunctionItem(fn,BoundIdentifier,ParamList(\"(\",\")\"),Block(\"{\"" +
            ",ExpressionStatement(IfExpression(if,BinaryExpression(Identifier,LogicOp,Identifier)" +
            ",Block(\"{\",ExpressionStatement(BinaryExpression(Identifier,CompareOp,Identifier)" +
            ",\";\"),\"}\"))),\"}\")))",
        rustParser.parse("fn f() { if a && b { x <= y; } }").toString()
    )

    // `<=` after `::` does not open a type-parameter list: 1.0.3's tpDelim checks the next char.
    @Test
    fun lessEqualAfterPathSeparator() = assertEquals(
        "SourceFile(FunctionItem(fn,BoundIdentifier,ParamList(\"(\",\")\"),Block(\"{\"" +
            ",ExpressionStatement(BinaryExpression(GenericFunction(Identifier,\"::\",⚠),CompareOp" +
            ",Identifier),\";\"),\"}\")))",
        rustParser.parse("fn f() { f::<=b; }").toString()
    )
}
