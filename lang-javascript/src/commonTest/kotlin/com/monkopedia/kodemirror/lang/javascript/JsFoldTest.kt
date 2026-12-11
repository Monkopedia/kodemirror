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
package com.monkopedia.kodemirror.lang.javascript

import com.monkopedia.kodemirror.language.FoldRange
import com.monkopedia.kodemirror.language.codeFolding
import com.monkopedia.kodemirror.language.foldAll
import com.monkopedia.kodemirror.language.foldCode
import com.monkopedia.kodemirror.language.foldEffect
import com.monkopedia.kodemirror.language.foldable
import com.monkopedia.kodemirror.language.foldedRanges
import com.monkopedia.kodemirror.language.getIndentation
import com.monkopedia.kodemirror.language.indentRange
import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.language.matchBrackets
import com.monkopedia.kodemirror.language.syntaxTree
import com.monkopedia.kodemirror.language.toggleFold
import com.monkopedia.kodemirror.language.unfoldAll
import com.monkopedia.kodemirror.language.unfoldCode
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.allowMultipleSelections
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.state.asInsert
import com.monkopedia.kodemirror.view.EditorSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Folding and indentation helpers from `:language` exercised with the real JavaScript grammar.
 * Expected values come from @codemirror/language 6.12.2 + @codemirror/lang-javascript run on the
 * same input (#450).
 */
class JsFoldTest {
    private fun state(doc: String, vararg extra: Extension): EditorState = EditorState.create(
        EditorStateConfig(
            doc = doc.asDoc(),
            extensions = ExtensionList(
                listOf(javascriptLanguage.extension, indentUnit.of("  ")) + extra
            )
        )
    )

    private fun ranges(state: EditorState): List<Pair<Int, Int>> {
        val r = mutableListOf<Pair<Int, Int>>()
        foldedRanges(state).between(DocPos.ZERO, DocPos(state.doc.length)) { a, b, _ ->
            r += a to b
            null
        }
        return r
    }

    private val nested = "function f() {\n  if (x) {\n    y\n  }\n}\n"

    @Test
    fun foldableTakesTheOutermostRangeStartingOnTheLine() {
        assertEquals(
            FoldRange(DocPos(5), DocPos(15)),
            foldable(state("x = [{\n  a: 1\n}]\n"), DocPos.ZERO)
        )
    }

    @Test
    fun foldAllFoldsOnlyTopLevelRanges() {
        val view = EditorSession(state(nested, codeFolding()))
        assertTrue(foldAll(view))
        assertEquals(listOf(14 to 36), ranges(view.state))
    }

    @Test
    fun unfoldCodeUnfoldsAFoldStartingOnTheCursorLine() {
        val view = EditorSession(state(nested, codeFolding()))
        foldCode(view)
        assertEquals(listOf(14 to 36), ranges(view.state))
        view.dispatch(TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos.ZERO)))
        assertTrue(unfoldCode(view))
        assertEquals(emptyList(), ranges(view.state))
    }

    @Test
    fun foldCodeUsesEverySelectedLine() {
        val view = EditorSession(
            state("a\nfunction f() {\n  x\n}", codeFolding(), allowMultipleSelections.of(true))
        )
        val cursors = listOf(EditorSelection.cursor(DocPos(0)), EditorSelection.cursor(DocPos(3)))
        view.dispatch(
            TransactionSpec(
                selection = SelectionSpec.EditorSelectionSpec(EditorSelection.create(cursors, 0))
            )
        )
        assertTrue(foldCode(view))
        assertEquals(listOf(16 to 21), ranges(view.state))
    }

    @Test
    fun foldCodeEnablesCodeFoldingWhenMissing() {
        val view = EditorSession(state("function f() {\n  x\n}"))
        assertTrue(foldCode(view))
        assertEquals(listOf(14 to 19), ranges(view.state))
    }

    @Test
    fun toggleFoldOnAnInnerLineFoldsTheEnclosingBlock() {
        val view = EditorSession(state("function f() {\n  x\n  y\n}", codeFolding()))
        view.dispatch(TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(18))))
        assertTrue(toggleFold(view))
        assertEquals(listOf(14 to 23), ranges(view.state))
    }

    @Test
    fun indentRangeEmptiesWhitespaceOnlyLines() {
        val s = state("if (a) {\nfoo\n    \n\tbar\n}")
        val changes = indentRange(s, DocPos.ZERO, DocPos(s.doc.length))
        assertEquals(
            "if (a) {\n  foo\n\n  bar\n}",
            s.update(TransactionSpec(changes = changes)).state.doc.toString()
        )
    }

    private val twoBlocks =
        "function f() {\n  if (x) {\n    y()\n  }\n}\n" + "const o = {\n  p: {\n    q: 1\n  }\n}\n"

    @Test
    fun foldCodeOnAFoldedLineSeesTheWholeFoldedBlock() {
        val view = EditorSession(state(twoBlocks, codeFolding()))
        view.dispatch(TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(3))))
        assertTrue(foldCode(view))
        // The folded block runs to the end of line 5, where nothing new is foldable.
        assertFalse(foldCode(view))
        assertEquals(listOf(14 to 38), ranges(view.state))
    }

    @Test
    fun foldAllKeepsAnExistingInnerFold() {
        val view = EditorSession(state(twoBlocks, codeFolding()))
        view.dispatch(
            TransactionSpec(effects = listOf(foldEffect.of(FoldRange(DocPos(24), DocPos(34)))))
        )
        assertTrue(foldAll(view))
        assertEquals(listOf(14 to 38, 24 to 34, 51 to 72), ranges(view.state).sortedBy { it.first })
    }

    @Test
    fun unfoldAllReportsWhetherAnythingWasFolded() {
        val view = EditorSession(state(nested, codeFolding()))
        foldAll(view)
        assertTrue(unfoldAll(view))
        assertFalse(unfoldAll(view))
    }

    @Test
    fun foldInsideRunsToTheNodeEndWhenTheLastChildIsAnError() {
        assertEquals(
            FoldRange(DocPos(14), DocPos(22)),
            foldable(state("function f() {\n  x\n  )"), DocPos.ZERO)
        )
    }

    @Test
    fun unfinishedNodesAtTheEndOfAPartialTreeAreNotFolded() {
        // Appending without a view leaves the syntax tree covering only the old document, as
        // during an incremental parse. Upstream's isUnfinished check then skips the block whose
        // last child is an error; this can't be set up through the npm API, so the expectation
        // follows upstream's code.
        val s = state("function f() {\n  x\n  )")
        val partial = s.update(
            TransactionSpec(
                changes = ChangeSpec.Single(
                    DocPos(s.doc.length),
                    DocPos(s.doc.length),
                    "\n".asInsert()
                )
            )
        ).state
        assertEquals(22, syntaxTree(partial).length)
        assertNull(foldable(partial, DocPos.ZERO))
    }

    private fun reindentAll(doc: String): String {
        val s = state(doc)
        val changes = indentRange(s, DocPos.ZERO, DocPos(s.doc.length))
        return s.update(TransactionSpec(changes = changes)).state.doc.toString()
    }

    /**
     * Lines re-indented earlier in the same `indentRange` pass count with their new indentation,
     * so nested lines follow their re-indented parents (#468). Expected values from
     * @codemirror/language 6.12.2 (`/home/jmonk/km-040/langcore-npm/probe468.mjs`).
     */
    @Test
    fun indentRangeFeedsEarlierReindentsForward() {
        assertEquals(
            "if (a) {\n  if (b) {\n    foo\n  }\n}",
            reindentAll("if (a) {\nif (b) {\nfoo\n}\n}")
        )
        assertEquals("f(a,\n  b, [\n    c,\n    d])", reindentAll("f(a,\nb, [\nc,\nd])"))
    }

    /** Alignment to a bracket on a re-indented line uses that line's new column (#468). */
    @Test
    fun indentRangeAlignsToReindentedBracketLine() {
        assertEquals("if (a) {\n  f(b,\n    c)\n}", reindentAll("if (a) {\nf(b,\nc)\n}"))
    }

    private fun lineIndents(doc: String): List<Int?> {
        val s = state(doc)
        return (1..s.doc.lines).map { getIndentation(s, s.doc.line(LineNumber(it)).from) }
    }

    /**
     * On an empty last line, indentation starts from the innermost unfinished node before the
     * position, which upstream splices in front of `resolveStack` (#471). npm 6.12.2
     * (`/home/jmonk/km-040/langcore-npm/probe471b.mjs`).
     */
    @Test
    fun indentsInsideUnfinishedNodesAtTheEndOfTheDocument() {
        assertEquals(listOf<Int?>(0, 2), lineIndents("if (a) {\n"))
        assertEquals(listOf<Int?>(0, 4), lineIndents("foo(a,\n"))
        assertEquals(listOf<Int?>(0, 2, 4), lineIndents("function f() {\n  let x = [\n"))
        assertEquals(listOf<Int?>(0, 2, 2, 4), lineIndents("x = {\n  a: 1,\n  b: (\n"))
    }

    /**
     * `baseIndent` skips line starts covered by a node that is not a parent, so a block's
     * reference line is where the enclosing statement starts (#538). npm 6.12.2
     * (`/home/jmonk/km-040/langcore-npm/probe538.mjs`): the `}` closing `} else {` lines up
     * with the `if` at column 7, not with the `} else {` line.
     */
    @Test
    fun baseIndentSkipsLineStartsCoveredBySiblings() {
        assertEquals(
            listOf<Int?>(0, 9, 7, 9, 7),
            lineIndents("       if (a) {\n  x\n    } else {\n  y\n}")
        )
        assertEquals(listOf<Int?>(0, 2, 0, 2, 0), lineIndents("foo(a, [\n  1,\n], b, {\nc\n})"))
        assertEquals(listOf<Int?>(0, 5, 4, 2), lineIndents("x = [1,\n  2].map(a => {\nfoo\n})"))
    }

    @Test
    fun indentRangeLeavesCorrectIndentationAlone() {
        val s = state("if (a) {\n  foo\n}")
        assertNull(indentRange(s, DocPos.ZERO, DocPos(s.doc.length)))
    }

    private fun match(doc: String, pos: Int, dir: Int): String? =
        matchBrackets(state(doc), DocPos(pos), dir)?.let {
            "${it.start.from.value}-${it.start.to.value}>" +
                (it.end?.let { e -> "${e.from.value}-${e.to.value}" } ?: "none") + ":${it.matched}"
        }

    @Test
    fun markedBracketsCountNestedPairs() {
        assertEquals("1-2>16-17:true", match("f(a, [1, {b: 2}])", 1, 1))
        assertEquals("15-16>5-6:true", match("f(a, [1, {b: 2}])", 16, -1))
        assertEquals("4-5>none:false", match("a = (b]", 4, 1))
    }

    @Test
    fun plainBracketScanOnlyMatchesTheSameTokenType() {
        assertEquals("10-11>12-13:true", match("x = '(' + (y)", 10, 1))
        assertEquals("5-6>none:false", match("x = '(' + (y)", 5, 1))
        assertEquals("1-2>5-6:true", match("f(')')", 1, 1))
        // A bracket inside a string or comment skips brackets in other kinds of token.
        assertEquals("1-2>none:false", match("'(' + x)", 1, 1))
        assertEquals("3-4>none:false", match("/* ( */ x)", 3, 1))
    }
}
