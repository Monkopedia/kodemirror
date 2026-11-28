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
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Upstream's string tokenizer ends a content token at every newline, consuming the newline first
 * inside a triple-quoted string, so a long string is one token per line (#528). The port kept
 * going to the closing quotes, which built a different tree for every long string and gave
 * incremental reparses different reuse and lookahead boundaries from @lezer/python's.
 */
class PythonLongStringTokenTest {
    @Test
    fun longStringContentIsOneTokenPerLine() {
        // Long enough (over bufferLength) that the String is a Tree whose content repeat is visible.
        val doc = "\"\"\"" + "a line\n".repeat(300) + "\"\"\"\n"
        val out = mutableListOf<String>()
        val c = pythonParser.parse(doc).cursor(IterMode.INCLUDE_ANONYMOUS)
        while (true) {
            out.add(c.name.ifEmpty { "#" + c.type.id } + c.from + "," + c.to)
            if (!c.next()) break
        }
        // From @lezer/python 1.1.19 (the grammar these tables were generated from) on the same doc.
        assertEquals(
            "Script0,2107 ExpressionStatement0,2106 String0,2106 #1673,2103 #16745,1074 #1671074,2103",
            out.joinToString(" ")
        )
    }
}
