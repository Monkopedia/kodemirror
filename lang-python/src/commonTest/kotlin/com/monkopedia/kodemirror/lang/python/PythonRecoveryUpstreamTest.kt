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
package com.monkopedia.kodemirror.lang.python

import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.Tree
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Fresh-parse error recovery must build the tree @lezer/lr 1.4.13 builds (#529). Upstream's
 * runRecovery only reports a finished stack from the force-reduce path at the end of the input;
 * the port also returned any recovered stack that had reached the end, cutting recovery short.
 * Expected dumps are from @lezer/python 1.1.19 on the same input
 * (every node including anonymous ones, as name+from,to).
 */
class PythonRecoveryUpstreamTest {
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
        "Script0,9 ExpressionStatement0,3 VariableName0,1 ⚠1,2 ]1,2 ⚠3,3 AssignStatement3,9 VariableName3,4 ⚠4,6 ]4,5 TypeDef6,9 :6,7 TupleExpression7,9 ⚠7,7 )8,9",
        dump(pythonParser.parse("a]\tf]+:\n)"))
    )
}
