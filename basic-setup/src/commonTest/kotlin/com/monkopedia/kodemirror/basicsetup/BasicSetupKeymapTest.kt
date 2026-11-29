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
package com.monkopedia.kodemirror.basicsetup

import com.monkopedia.kodemirror.lang.javascript.javascript
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.test.pressKey
import com.monkopedia.kodemirror.test.testEditorSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/**
 * basicSetup's keymap order (#577). With upstream's order, closeBracketsKeymap before
 * defaultKeymap, Backspace between a bracket pair deletes both: `"()"` at 1 gives `""` at 0 on
 * `@codemirror/view` 6.39.16 + `@codemirror/commands` 6.10.2 (probe577-brackets.mjs in the PR).
 */
class BasicSetupKeymapTest {
    @Test
    fun backspaceBetweenABracketPairDeletesBoth() = runTest {
        val session = testEditorSession(
            "()",
            DocPos(1),
            ExtensionList(listOf(basicSetup, javascript().extension)),
            backgroundScope
        )
        session.pressKey("Backspace")
        assertEquals(
            "\"\" 0",
            "\"${session.state.doc}\" ${session.state.selection.main.head.value}"
        )
    }
}
