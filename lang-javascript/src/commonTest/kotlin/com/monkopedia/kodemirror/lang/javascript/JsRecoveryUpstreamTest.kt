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
package com.monkopedia.kodemirror.lang.javascript

import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.Tree
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Fresh-parse error recovery must build the tree @lezer/lr 1.4.13 builds (#529). Upstream's
 * runRecovery only reports a finished stack from the force-reduce path at the end of the input;
 * the port also returned any recovered stack that had reached the end, cutting recovery short.
 * Expected dumps are from @lezer/javascript 1.5.4 on the same input
 * (every node including anonymous ones, as name+from,to).
 */
class JsRecoveryUpstreamTest {
    private fun dump(tree: Tree): String {
        val out = mutableListOf<String>()
        val c = tree.cursor(IterMode.INCLUDE_ANONYMOUS)
        while (true) {
            out.add(c.name + c.from + "," + c.to)
            if (!c.next()) break
        }
        return out.joinToString(" ")
    }

    @Test
    fun recoversLikeUpstream() = assertEquals(
        "Script0,9 ⚠0,1 ,0,1 ExpressionStatement1,3 UnaryExpression1,2 ArithOp1,2 ⚠2,2 ;2,3 ExpressionStatement3,9 BinaryExpression3,9 ParenthesizedExpression3,8 (3,4 SequenceExpression4,8 CallExpression4,6 ObjectExpression4,5 {4,5 ⚠5,5 ArgList5,6 (5,6 ⚠6,6 ,6,7 ⚠7,8 ;7,8 ⚠8,8 ArithOp8,9 ⚠9,9",
        dump(jsParser.parse(",+;({(,;*"))
    )
}
