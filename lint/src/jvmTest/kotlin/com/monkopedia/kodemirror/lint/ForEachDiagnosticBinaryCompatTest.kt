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
package com.monkopedia.kodemirror.lint

import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The 0.3.x `forEachDiagnostic(state, (Diagnostic) -> Unit)` a binary compiled against 0.3.x links
 * to (#428). It is hidden from source, so only reflection can call it.
 */
class ForEachDiagnosticBinaryCompatTest {
    @Test
    fun oldCallbackGetsTheDiagnosticAtItsCurrentRange() {
        val set = EditorState.create(
            EditorStateConfig(doc = "hello world".asDoc(), extensions = lintState)
        ).update(
            TransactionSpec(
                effects = listOf(
                    setDiagnosticsEffect.of(
                        listOf(Diagnostic(DocPos(6), DocPos(8), Severity.ERROR, "kept"))
                    )
                )
            )
        ).state
        val changed = set.update(
            TransactionSpec(
                changes = ChangeSpec.Single(
                    DocPos(0),
                    insert = InsertContent.StringContent("xx")
                )
            )
        ).state
        val method = Class.forName("com.monkopedia.kodemirror.lint.LintStateKt").getMethod(
            "forEachDiagnostic",
            EditorState::class.java,
            Function1::class.java
        )
        val reported = mutableListOf<String>()
        val callback: (Diagnostic) -> Unit = {
            reported += "${it.message}@${it.from.value}-${it.to.value}"
        }
        method.invoke(null, changed, callback)
        assertEquals(listOf("kept@8-10"), reported)
    }
}
