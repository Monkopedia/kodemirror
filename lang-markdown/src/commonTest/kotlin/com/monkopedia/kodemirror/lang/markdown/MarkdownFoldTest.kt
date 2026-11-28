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
package com.monkopedia.kodemirror.lang.markdown

import com.monkopedia.kodemirror.language.FoldRange
import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.language.foldable
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Heading folds from `headerIndent`, which upstream computes from the line block's END: the fold
 * starts after the heading text, so the heading stays visible (#469). Expected values from
 * @codemirror/lang-markdown 6.5.0 / @codemirror/language 6.12.2
 * (`/home/jmonk/km-040/langcore-npm/probe469.mjs`).
 */
class MarkdownFoldTest {
    private fun mdState(doc: String): EditorState {
        val state = EditorState.create(
            EditorStateConfig(doc = doc.asDoc(), extensions = markdown().extension)
        )
        ensureSyntaxTree(state, state.doc.length, 5000)
        return state
    }

    private fun headingFold(doc: String): FoldRange? {
        val state = mdState(doc)
        val line = state.doc.line(LineNumber(1))
        return foldable(state, line.from, line.to)
    }

    @Test
    fun headingFoldStartsAfterTheHeadingText() {
        assertEquals(FoldRange(DocPos(3), DocPos(8)), headingFold("# A\ntext\n# B\nmore"))
        assertEquals(
            FoldRange(DocPos(7), DocPos(19)),
            headingFold("## Head\npara\n\npara2\n# Top")
        )
    }

    /**
     * A section that does not extend past the line block's end is not foldable (`upto > end`).
     * npm: `foldable(s, 0, 25)` over the whole doc is null (`probe537.mjs`).
     */
    @Test
    fun sectionEndingAtTheBlockEndIsNotFoldable() {
        val state = mdState("## Head\npara\n\npara2\n# Top")
        assertNull(foldable(state, DocPos(0), DocPos(25)))
    }

    /**
     * Only headings starting inside the line block count: the walk up from the block's end
     * stops at the first node starting before `lineStart`. npm: in the setext doc,
     * `foldable(s, 6, 11)` (the underline) and `foldable(s, 25, 28)` (`---`) are null.
     */
    @Test
    fun headingStartingBeforeTheBlockIsIgnored() {
        val state = mdState("Title\n=====\nbody\n\nSub\n---\nmore\n")
        assertNull(foldable(state, DocPos(6), DocPos(11)))
        assertNull(foldable(state, DocPos(25), DocPos(28)))
    }
}
