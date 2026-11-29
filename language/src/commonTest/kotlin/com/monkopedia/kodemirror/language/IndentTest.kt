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
package com.monkopedia.kodemirror.language

import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IndentTest {

    private fun createState(
        doc: String,
        vararg extensions: com.monkopedia.kodemirror.state.Extension
    ): EditorState = EditorState.create(
        EditorStateConfig(
            doc = doc.asDoc(),
            extensions = if (extensions.isEmpty()) {
                null
            } else if (extensions.size == 1) {
                extensions[0]
            } else {
                ExtensionList(extensions.toList())
            }
        )
    )

    @Test
    fun getIndentUnitDefaultsTo2() {
        val state = createState("hello")
        assertEquals(2, getIndentUnit(state))
    }

    @Test
    fun getIndentUnitReturnsCustomValue() {
        val state = createState("hello", indentUnit.of("  "))
        assertEquals(2, getIndentUnit(state))
    }

    @Test
    fun indentStringReturnsCorrectSpaces() {
        val state = createState("hello")
        assertEquals("    ", indentString(state, 4))
        assertEquals("  ", indentString(state, 2))
        assertEquals("", indentString(state, 0))
    }

    @Test
    fun indentStringNegativeReturnsEmpty() {
        val state = createState("hello")
        assertEquals("", indentString(state, -1))
    }

    @Test
    fun getIndentationWithIndentServiceReturnsServiceResult() {
        val service: (IndentContext, DocPos) -> Int? = { _, _ -> 8 }
        val state = createState("hello", indentService.of(service))
        val result = getIndentation(state, DocPos.ZERO)
        assertEquals(8, result)
    }

    @Test
    fun getIndentationWithoutServiceOrLanguageOnlyAnswersWithinTheTree() {
        // Upstream: the empty tree (length 0) still reaches pos 0, which indents to 0;
        // positions past the tree get null.
        val state = createState("hello")
        assertEquals(0, getIndentation(state, DocPos.ZERO))
        assertNull(getIndentation(state, DocPos(3)))
    }

    @Test
    fun indentContextLineIndentComputesCorrectColumnCount() {
        val state = createState("    hello\n  world")
        val ctx = IndentContext(state)
        assertEquals(4, ctx.lineIndent(DocPos.ZERO))
        assertEquals(2, ctx.lineIndent(DocPos(10)))
    }

    @Test
    fun countIndentSpaces() {
        assertEquals(0, countIndent("hello", 4))
        assertEquals(4, countIndent("    hello", 4))
        assertEquals(8, countIndent("        hello", 4))
    }

    @Test
    fun countIndentTabs() {
        assertEquals(4, countIndent("\thello", 4))
        assertEquals(8, countIndent("\t\thello", 4))
    }

    @Test
    fun countIndentMixed() {
        // 2 spaces + tab (tabSize=4) => 2 + (4 - 2%4) = 2 + 2 = 4
        assertEquals(4, countIndent("  \thello", 4))
        // 1 space + tab => 1 + (4 - 1%4) = 1 + 3 = 4
        assertEquals(4, countIndent(" \thello", 4))
    }

    @Test
    fun getIndentationFirstServiceWins() {
        val service1: (IndentContext, DocPos) -> Int? = { _, _ -> 2 }
        val service2: (IndentContext, DocPos) -> Int? = { _, _ -> 8 }
        val state = createState(
            "hello",
            ExtensionList(
                listOf(indentService.of(service1), indentService.of(service2))
            )
        )
        assertEquals(2, getIndentation(state, DocPos.ZERO))
    }

    @Test
    fun textAfterPosBasicSlice() {
        val state = createState("    hello world")
        val ctx = IndentContext(state)
        assertEquals("hello world", ctx.textAfterPos(DocPos(4)))
        assertEquals("world", ctx.textAfterPos(DocPos(10)))
        assertEquals("    hello world", ctx.textAfterPos(DocPos.ZERO))
    }

    @Test
    fun textAfterPosCapsAt100Chars() {
        val longLine = "x".repeat(250)
        val state = createState(longLine)
        val ctx = IndentContext(state)
        // From pos 0, capped at 100 characters.
        assertEquals(100, ctx.textAfterPos(DocPos.ZERO).length)
        // From pos 10, still 100 characters (min(len, pos+100) - pos).
        assertEquals(100, ctx.textAfterPos(DocPos(10)).length)
        // Near the end, capped by the line length instead.
        assertEquals(30, ctx.textAfterPos(DocPos(220)).length)
    }

    @Test
    fun textAfterPosDoubleBreakReturnsEmpty() {
        val state = createState("    hello")
        val ctx = IndentContext(
            state,
            simulateBreak = DocPos(4),
            simulateDoubleBreak = true
        )
        // At the break position with a simulated double break => "".
        assertEquals("", ctx.textAfterPos(DocPos(4)))
    }

    @Test
    fun textAfterPosSimulateBreakSplitsLine() {
        // Single line "foobar"; simulate a break at pos 3.
        val state = createState("foobar")
        val ctx = IndentContext(state, simulateBreak = DocPos(3))
        // bias >= 0 and break <= pos => content after the break.
        assertEquals("bar", ctx.textAfterPos(DocPos(3), 1))
        // A pos before the break sees the content before the break
        // ("foo"), sliced from pos 1 => "oo".
        assertEquals("oo", ctx.textAfterPos(DocPos(1), 1))
    }

    @Test
    fun lineIndentHonorsSimulateBreak() {
        // "  ab  cd" — simulate a break at pos 4 (right before the second
        // group of spaces). The "line after the break" is "  cd" whose
        // indentation is 2 columns.
        val state = createState("  ab  cd")
        val ctx = IndentContext(state, simulateBreak = DocPos(4))
        // pos after the break: indentation of the after-break content.
        assertEquals(2, ctx.lineIndent(DocPos(4), 1))
        // Without a simulated break the whole line's indent is 2 as well,
        // but here we prove the before-break side (bias sees text before).
        val ctxBefore = IndentContext(state, simulateBreak = DocPos(6))
        // pos 6 is after break 6 (bias>=0, break<=pos) => after content "cd".
        assertEquals(0, ctxBefore.lineIndent(DocPos(6), 1))
    }

    @Test
    fun columnHonorsSimulateBreakAndTabs() {
        val state = createState("ab\tcd")
        val tree = TreeIndentContext(state, DocPos.ZERO)
        // Column of pos 3 (after the tab): "ab" = 2 cols, tab to next stop.
        // tabSize default 4 => 2 -> 4, so column at index 3 is 4.
        assertEquals(4, tree.column(3))
    }

    @Test
    fun columnSplitLineBySimulateBreak() {
        val state = createState("foobar")
        val tree = TreeIndentContext(
            state,
            DocPos.ZERO,
            simulateBreak = DocPos(3)
        )
        // With a break at 3 and bias>=0, pos 5 sits in the after-break
        // content "bar"; its column relative to that content is 2.
        assertEquals(2, tree.column(5, 1))
    }

    @Test
    fun getIndentationServiceReturningNullFallsThrough() {
        val service1: (IndentContext, DocPos) -> Int? = { _, _ -> null }
        val service2: (IndentContext, DocPos) -> Int? = { _, _ -> 6 }
        val state = createState(
            "hello",
            ExtensionList(
                listOf(indentService.of(service1), indentService.of(service2))
            )
        )
        assertEquals(6, getIndentation(state, DocPos.ZERO))
    }

    private fun reindentAll(state: EditorState): String {
        val changes = indentRange(state, DocPos.ZERO, DocPos(state.doc.length))
        return state.update(TransactionSpec(changes = changes)).state.doc.toString()
    }

    /**
     * An indent service reading the previous line's indentation sees the indentation
     * `indentRange` just gave it (#468). npm @codemirror/language 6.12.2 yields
     * `"a\n b\n  c\n   d"` (`/home/jmonk/km-040/langcore-npm/probe468.mjs`).
     */
    @Test
    fun indentRangeServiceSeesEarlierReindents() {
        val service: (IndentContext, DocPos) -> Int? = { cx, pos ->
            val line = cx.state.doc.lineAt(pos)
            if (line.number.value == 1) {
                null
            } else {
                cx.lineIndent(cx.state.doc.line(line.number - 1).from) + 1
            }
        }
        assertEquals(
            "a\n b\n  c\n   d",
            reindentAll(createState("a\nb\nc\nd", indentService.of(service)))
        )
    }

    private data class PrevIndentState(var prev: Int = 0, var open: Boolean = false)

    /** Indents one unit past the previous line's `stream.indentation()` after a `{`. */
    private val prevIndentParser = object : StreamParser<PrevIndentState> {
        override fun startState(indentUnit: Int) = PrevIndentState()
        override fun copyState(state: PrevIndentState) = state.copy()
        override fun token(stream: StringStream, state: PrevIndentState): String? {
            if (stream.sol()) {
                state.prev = stream.indentation()
                state.open = false
            }
            if (stream.eatSpace()) return null
            if (stream.next() == "{") state.open = true
            return null
        }
        override fun indent(
            state: PrevIndentState,
            textAfter: String,
            context: IndentContext
        ): Int? = state.prev + if (state.open) context.unit else 0
    }

    /**
     * A stream parser's `stream.indentation()` reports the indentation lines were given earlier
     * in the same `indentRange` pass (#468). npm 6.12.2: `"a{\n  b{\n    c{\n      d"`.
     */
    @Test
    fun indentRangeStreamParserSeesEarlierReindents() {
        val lang = StreamLanguage.define(prevIndentParser)
        val state = createState("a{\nb{\nc{\nd", lang.extension, indentUnit.of("  "))
        assertEquals("a{\n  b{\n    c{\n      d", reindentAll(state))
    }

    /**
     * Past the first re-indented line, states cached in the tree describe the old indentation,
     * so a stream parser must not resume from them (upstream's `IndentedFrom`, #468). The doc
     * spans several 512-char parse chunks. npm 6.12.2 re-indents every `b`/`c` line to 2.
     */
    @Test
    fun indentRangeStreamParserIgnoresStaleCachedStates() {
        val lang = StreamLanguage.define(prevIndentParser)
        val doc = "a{\n" + "b\n".repeat(300) + "c"
        val state = createState(doc, lang.extension, indentUnit.of("  "))
        ensureSyntaxTree(state, state.doc.length, 5000)
        assertEquals("a{\n" + "  b\n".repeat(300) + "  c", reindentAll(state))
    }

    /**
     * The resume anchor is dropped once it lies more than 10,000 characters back
     * (`MAX_INDENT_SCAN_DIST`), so far lines are scanned from a nearer cached state instead of
     * giving up. npm 6.12.2 re-indents every line to `"  b"`
     * (`/home/jmonk/km-040/langcore-npm/probe531.mjs`); without the reset the far lines are
     * left unchanged.
     */
    @Test
    fun indentRangeStreamParserDropsAFarResumeAnchor() {
        val lang = StreamLanguage.define(prevIndentParser)
        val doc = "a{\n" + List(2500) { if (it % 2 == 1) "      b" else "    b" }.joinToString("\n")
        val state = createState(doc, lang.extension, indentUnit.of("  "))
        ensureSyntaxTree(state, state.doc.length, 5000)
        val lines = reindentAll(state).split("\n")
        assertEquals("  b", lines.last())
        assertEquals(listOf("  b"), lines.drop(1).distinct())
    }

    private data class AnchorState(var anchor: Int = 0)

    /**
     * Remembers the indentation of the latest line starting with `a`; `a` lines indent to 0 and
     * every other line one unit past the anchor. Its state depends on lines arbitrarily far back.
     */
    private val anchorParser = object : StreamParser<AnchorState> {
        override fun startState(indentUnit: Int) = AnchorState()
        override fun copyState(state: AnchorState) = state.copy()
        override fun token(stream: StringStream, state: AnchorState): String? {
            if (stream.sol() && stream.string.trimStart().startsWith("a")) {
                state.anchor = stream.indentation()
            }
            stream.skipToEnd()
            return null
        }
        override fun indent(state: AnchorState, textAfter: String, context: IndentContext): Int? =
            if (textAfter.startsWith("a")) 0 else state.anchor + context.unit
    }

    /**
     * The resume anchor is the FIRST line of the pass (upstream sets `IndentedFrom` only while
     * it is unset). Re-anchoring on every line would let later lines resume from a cached
     * parse-chunk state recorded before the re-indented `a` line was moved, reading its old
     * indentation. npm 6.12.2 gives `"  b"` for every `b` line; with the guard removed from
     * the npm package it gives `"      b"` past the first 512-character chunk
     * (`probe531-mut.out`).
     */
    @Test
    fun indentRangeStreamParserKeepsTheFirstResumeAnchor() {
        val lang = StreamLanguage.define(anchorParser)
        val state =
            createState("    a\n" + "b\n".repeat(300) + "b", lang.extension, indentUnit.of("  "))
        ensureSyntaxTree(state, state.doc.length, 5000)
        assertEquals(listOf("a", "  b"), reindentAll(state).split("\n").distinct())
    }
}
