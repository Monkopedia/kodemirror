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
package com.monkopedia.kodemirror.lang.vue

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `vueLanguage` parse trees, including the nested JavaScript, against
 * `@codemirror/lang-vue` 0.1.3 (with `@lezer/html` 1.3.13, `@lezer/javascript` 1.5.7 and
 * `@lezer/lr` 1.4.8, the port's pins) (#342). Every node is compared by name
 * AND position, and each case also runs shifted by a prefix, so a nested parse that lexes
 * the wrong characters onto the right range (#341) fails on its names. Expected trees from
 * `/home/jmonk/km-040/langcore-npm/vue-ng/probe-vn.mjs` (`probe-vn.out`).
 */
class VueParserTest {
    private val cases = listOf(
        "<p>hello</p>" to
            "Document[0,12](Element[0,12](OpenTag[0,3](StartTag[0,1],TagName[1,2],EndTag[2,3]),Content[3,8](Text[3,8]),CloseTag[8,12](StartCloseTag[8,10],TagName[10,11],EndTag[11,12])))",
        "<template><p>hi</p></template><script>export default {}</script>" to
            "Document[0,64](Element[0,30](OpenTag[0,10](StartTag[0,1],TagName[1,9],EndTag[9,10]),Element[10,19](OpenTag[10,13](StartTag[10,11],TagName[11,12],EndTag[12,13]),Content[13,15](Text[13,15]),CloseTag[15,19](StartCloseTag[15,17],TagName[17,18],EndTag[18,19])),CloseTag[19,30](StartCloseTag[19,21],TagName[21,29],EndTag[29,30])),Element[30,64](OpenTag[30,38](StartTag[30,31],TagName[31,37],EndTag[37,38]),Script[38,55](ExportDeclaration[38,55](export[38,44],default[45,52],ObjectExpression[53,55])),CloseTag[55,64](StartCloseTag[55,57],TagName[57,63],EndTag[63,64])))",
        "<p>{{ msg }}</p>" to
            "Document[0,16](Element[0,16](OpenTag[0,3](StartTag[0,1],TagName[1,2],EndTag[2,3]),Content[3,12](Interpolation[3,12](SingleExpression[5,10](VariableName[6,9]))),CloseTag[12,16](StartCloseTag[12,14],TagName[14,15],EndTag[15,16])))",
        "<p :class=\"foo\">x</p>" to
            "Document[0,21](Element[0,21](OpenTag[0,16](StartTag[0,1],TagName[1,2],Attribute[3,15](Identifier[4,9],Is[9,10],ScriptAttributeValue[10,15](SingleExpression[11,14](VariableName[11,14]))),EndTag[15,16]),Content[16,17](Text[16,17]),CloseTag[17,21](StartCloseTag[17,19],TagName[19,20],EndTag[20,21])))",
        "<button @click=\"go()\">x</button>" to
            "Document[0,32](Element[0,32](OpenTag[0,22](StartTag[0,1],TagName[1,7],Attribute[8,21](Identifier[9,14],Is[14,15],ScriptAttributeValue[15,21](SingleExpression[16,20](CallExpression[16,20](VariableName[16,18],ArgList[18,20])))),EndTag[21,22]),Content[22,23](Text[22,23]),CloseTag[23,32](StartCloseTag[23,25],TagName[25,31],EndTag[31,32])))",
        "<p v-if=\"ok\">x</p>" to
            "Document[0,18](Element[0,18](OpenTag[0,13](StartTag[0,1],TagName[1,2],Attribute[3,12](VueAttributeName[3,7],Is[7,8],ScriptAttributeValue[8,12](SingleExpression[9,11](VariableName[9,11]))),EndTag[12,13]),Content[13,14](Text[13,14]),CloseTag[14,18](StartCloseTag[14,16],TagName[16,17],EndTag[17,18])))",
        "<p foo=\"bar\">x</p>" to
            "Document[0,18](Element[0,18](OpenTag[0,13](StartTag[0,1],TagName[1,2],Attribute[3,12](AttributeName[3,6],Is[6,7],AttributeValue[7,12]),EndTag[12,13]),Content[13,14](Text[13,14]),CloseTag[14,18](StartCloseTag[14,16],TagName[16,17],EndTag[17,18])))",
        "" to
            "Document[0,0](⚠[0,0])",
        "hello" to
            "Document[0,5](Content[0,5](Text[0,5]))",
        "<p>{{ msg" to
            "Document[0,9](Element[0,9](OpenTag[0,3](StartTag[0,1],TagName[1,2],EndTag[2,3]),Content[3,9](Interpolation[3,9](SingleExpression[5,9](VariableName[6,9]),⚠[9,9]))))",
        "<pppppppp :class=\"foo\">x</pppppppp>" to
            "Document[0,35](Element[0,35](OpenTag[0,23](StartTag[0,1],TagName[1,9],Attribute[10,22](Identifier[11,16],Is[16,17],ScriptAttributeValue[17,22](SingleExpression[18,21](VariableName[18,21]))),EndTag[22,23]),Content[23,24](Text[23,24]),CloseTag[24,35](StartCloseTag[24,26],TagName[26,34],EndTag[34,35])))",
        "<div><p>{{ a + b }}</p></div>" to
            "Document[0,29](Element[0,29](OpenTag[0,5](StartTag[0,1],TagName[1,4],EndTag[4,5]),Element[5,23](OpenTag[5,8](StartTag[5,6],TagName[6,7],EndTag[7,8]),Content[8,19](Interpolation[8,19](SingleExpression[10,17](BinaryExpression[11,16](VariableName[11,12],ArithOp[13,14],VariableName[15,16])))),CloseTag[19,23](StartCloseTag[19,21],TagName[21,22],EndTag[22,23])),CloseTag[23,29](StartCloseTag[23,25],TagName[25,28],EndTag[28,29])))"
    )

    private fun parse(doc: String) =
        treeToString(vueLanguage.parser.parse(doc), withPositions = true)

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
