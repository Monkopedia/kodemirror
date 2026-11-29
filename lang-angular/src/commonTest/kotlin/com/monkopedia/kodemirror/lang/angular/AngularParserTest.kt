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
package com.monkopedia.kodemirror.lang.angular

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `angularLanguage` parse trees, including the nested JavaScript, against
 * `@codemirror/lang-angular` 0.1.4 (with `@lezer/html` 1.3.13, `@lezer/javascript` 1.5.7 and
 * `@lezer/lr` 1.4.8, the port's pins) (#343). Every node is compared by name
 * AND position, and each case also runs shifted by a prefix, so a nested parse that lexes
 * the wrong characters onto the right range (#341) fails on its names. Expected trees from
 * `/home/jmonk/km-040/langcore-npm/vue-ng/probe-vn.mjs` (`probe-vn.out`).
 */
class AngularParserTest {
    private val cases = listOf(
        "<p>hello</p>" to
            "Document[0,12](Element[0,12](OpenTag[0,3](StartTag[0,1],TagName[1,2],EndTag[2,3]),Content[3,8](Text[3,8]),CloseTag[8,12](StartCloseTag[8,10],TagName[10,11],EndTag[11,12])))",
        "<input #box>" to
            "Document[0,12](Element[0,12](SelfClosingTag[0,12](StartTag[0,1],TagName[1,6],Attribute[7,11](ReferenceName[7,11](Identifier[8,11])),EndTag[11,12])))",
        "<p>{{ msg }}</p>" to
            "Document[0,16](Element[0,16](OpenTag[0,3](StartTag[0,1],TagName[1,2],EndTag[2,3]),Content[3,12](Interpolation[3,12](SingleExpression[5,10](VariableName[6,9]))),CloseTag[12,16](StartCloseTag[12,14],TagName[14,15],EndTag[15,16])))",
        "<img [src]=\"url\">" to
            "Document[0,17](Element[0,17](SelfClosingTag[0,17](StartTag[0,1],TagName[1,4],Attribute[5,16](BoundAttributeName[5,10](Identifier[6,9]),Is[10,11],ExpressionAttributeValue[11,16](SingleExpression[12,15](VariableName[12,15]))),EndTag[16,17])))",
        "<button (click)=\"go()\">x</button>" to
            "Document[0,33](Element[0,33](OpenTag[0,23](StartTag[0,1],TagName[1,7],Attribute[8,22](EventName[8,15](Identifier[9,14]),Is[15,16],StatementAttributeValue[16,22](Script[17,21](ExpressionStatement[17,21](CallExpression[17,21](VariableName[17,19],ArgList[19,21]))))),EndTag[22,23]),Content[23,24](Text[23,24]),CloseTag[24,33](StartCloseTag[24,26],TagName[26,32],EndTag[32,33])))",
        "<div *ngIf=\"ok\"><p>{{ msg }}</p></div>" to
            "Document[0,38](Element[0,38](OpenTag[0,16](StartTag[0,1],TagName[1,4],Attribute[5,15](DirectiveName[5,10](Identifier[6,10]),Is[10,11],StatementAttributeValue[11,15](Script[12,14](ExpressionStatement[12,14](VariableName[12,14])))),EndTag[15,16]),Element[16,32](OpenTag[16,19](StartTag[16,17],TagName[17,18],EndTag[18,19]),Content[19,28](Interpolation[19,28](SingleExpression[21,26](VariableName[22,25]))),CloseTag[28,32](StartCloseTag[28,30],TagName[30,31],EndTag[31,32])),CloseTag[32,38](StartCloseTag[32,34],TagName[34,37],EndTag[37,38])))",
        "<p title=\"{{ t }}\">x</p>" to
            "Document[0,24](Element[0,24](OpenTag[0,19](StartTag[0,1],TagName[1,2],Attribute[3,18](AttributeName[3,8](Identifier[3,8]),Is[8,9],AttributeValue[9,18](Interpolation[10,17](SingleExpression[12,15](VariableName[13,14])))),EndTag[18,19]),Content[19,20](Text[19,20]),CloseTag[20,24](StartCloseTag[20,22],TagName[22,23],EndTag[23,24])))",
        "<p foo=\"bar\">x</p>" to
            "Document[0,18](Element[0,18](OpenTag[0,13](StartTag[0,1],TagName[1,2],Attribute[3,12](AttributeName[3,6],Is[6,7],AttributeValue[7,12]),EndTag[12,13]),Content[13,14](Text[13,14]),CloseTag[14,18](StartCloseTag[14,16],TagName[16,17],EndTag[17,18])))",
        "" to
            "Document[0,0](⚠[0,0])",
        "hello" to
            "Document[0,5](Content[0,5](Text[0,5]))",
        "<p>{{ msg" to
            "Document[0,9](Element[0,9](OpenTag[0,3](StartTag[0,1],TagName[1,2],EndTag[2,3]),Content[3,9](Interpolation[3,9](SingleExpression[5,9](VariableName[6,9]),⚠[9,9]))))",
        "<pppppppp [src]=\"url\">" to
            "Document[0,22](Element[0,22](OpenTag[0,22](StartTag[0,1],TagName[1,9],Attribute[10,21](BoundAttributeName[10,15](Identifier[11,14]),Is[15,16],ExpressionAttributeValue[16,21](SingleExpression[17,20](VariableName[17,20]))),EndTag[21,22])))",
        "<div><p>{{ a + b }}</p></div>" to
            "Document[0,29](Element[0,29](OpenTag[0,5](StartTag[0,1],TagName[1,4],EndTag[4,5]),Element[5,23](OpenTag[5,8](StartTag[5,6],TagName[6,7],EndTag[7,8]),Content[8,19](Interpolation[8,19](SingleExpression[10,17](BinaryExpression[11,16](VariableName[11,12],ArithOp[13,14],VariableName[15,16])))),CloseTag[19,23](StartCloseTag[19,21],TagName[21,22],EndTag[22,23])),CloseTag[23,29](StartCloseTag[23,25],TagName[25,28],EndTag[28,29])))"
    )

    private fun parse(doc: String) =
        treeToString(angularLanguage.parser.parse(doc), withPositions = true)

    @Test
    fun treesMatchUpstream() {
        val wrong = cases.filter { (doc, expected) -> parse(doc) != expected }
            .map { (doc, expected) -> "$doc\n  expected $expected\n  actual   ${parse(doc)}" }
        assertEquals(emptyList(), wrong, wrong.joinToString("\n"))
    }

    /** The same markup after a prefix parses to the same tree, shifted by the prefix length. */
    @Test
    fun treesAreOffsetInvariant() {
        val prefix = "<i>x</i>\n"
        val shiftedRe = Regex("""\[(\d+),(\d+)]""")
        val wrong = cases.filter { it.first.startsWith("<") }.mapNotNull { (doc, _) ->
            val base = parse(doc)
            val inner = parse(prefix + doc)
            val shifted = shiftedRe.replace(base) { m ->
                "[${m.groupValues[1].toInt() + prefix.length},${m.groupValues[2].toInt() + prefix.length}]"
            }
            // The prefixed tree holds the prefix element, then the shifted document content.
            val content = shifted.substringAfter("(", "").removeSuffix(")")
            if (content.isNotEmpty() &&
                !inner.contains(content)
            ) {
                "$doc\n  $inner\n  lacks $content"
            } else {
                null
            }
        }
        assertEquals(emptyList(), wrong, wrong.joinToString("\n"))
    }
}
