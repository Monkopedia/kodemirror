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
package com.monkopedia.kodemirror.lang.python

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The parser tables are `@lezer/python` 1.1.20's (#556), whose one change is parsing `with`
 * statements with parenthesized resources. Expectations are `Tree.toString()` of 1.1.20's parse.
 */
class PythonUpstreamVersionTest {
    @Test
    fun parenthesizedWithResources() {
        val call = "CallExpression(VariableName,ArgList(\"(\",VariableName,\")\"))"
        assertEquals(
            "Script(WithStatement(with,\"(\",$call,as,VariableName,\",\",$call,as,VariableName," +
                "\")\",Body(\":\",PassStatement(pass))))",
            pythonParser.parse("with (open(a) as f, open(b) as g):\n    pass\n").toString()
        )
    }
}
