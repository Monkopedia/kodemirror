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
package com.monkopedia.kodemirror.view

import androidx.compose.ui.geometry.Offset
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.LineNumber
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.state.findColumn
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The ranges [handleRectangularDrag] builds, independent of fonts and layout (#312, #509).
 *
 * `posAt` is the identity on x, so a drag "from 2 to 24" means document offsets 2 and 24.
 * Every expected string comes from upstream `rectangleFor` in `@codemirror/view` 6.39.16, run
 * against real `@codemirror/state` with `getPos`'s `countColumn` (tabSize 4). Ranges are
 * `anchor-head`.
 */
class RectangularDragRangesTest {

    private fun rectangle(doc: String, from: Int, to: Int): String {
        val session = session(doc)
        handleRectangularDrag(
            session,
            Offset(from.toFloat(), 0f),
            Offset(to.toFloat(), 0f),
            posAt = { it.x.toInt() },
            // No layout to count from, as when upstream's `absoluteColumn` finds no coordinates.
            columnAt = { -1 }
        )
        return session.ranges()
    }

    /**
     * A drag over a monospace grid: x is the column under the pointer and y the line number,
     * and a pointer right of a line's end resolves to that end, as `posAtCoords` clamps it.
     */
    private fun gridRectangle(doc: String, from: Pair<Int, Int>, to: Pair<Int, Int>): String {
        val session = session(doc)
        val text = session.state.doc
        handleRectangularDrag(
            session,
            Offset(from.first.toFloat(), from.second.toFloat()),
            Offset(to.first.toFloat(), to.second.toFloat()),
            posAt = { point ->
                val line = text.line(LineNumber(point.y.toInt()))
                line.from.value + findColumn(line.text, point.x.toInt(), session.state.tabSize)
            },
            columnAt = { it.x.toInt() }
        )
        return session.ranges()
    }

    private fun session(doc: String) = EditorSession(
        EditorState.create(
            EditorStateConfig(
                doc = doc.asDoc(),
                extensions = ExtensionList(listOf(EditorState.allowMultipleSelections.of(true)))
            )
        )
    )

    private fun EditorSession.ranges() =
        state.selection.ranges.joinToString(" ") { "${it.anchor.value}-${it.head.value}" }

    private val square = "abcdefgh\nabcdefgh\nabcdefgh"

    @Test
    fun upLeft() = assertEquals("2-6 11-15 20-24", rectangle(square, 24, 2))

    @Test
    fun upRight() = assertEquals("2-6 11-15 20-24", rectangle(square, 20, 6))

    @Test
    fun downLeft() = assertEquals("2-6 11-15 20-24", rectangle(square, 6, 20))

    /** A line ending before the rectangle starts gets a cursor at its end. */
    @Test
    fun shorterMiddleLine() =
        assertEquals("4-6 11-11 16-18", rectangle("abcdefgh\nab\nabcdefgh", 4, 18))

    /** A line ending inside the rectangle is selected up to its end. */
    @Test
    fun partlyShorterLine() =
        assertEquals("3-6 12-14 18-21", rectangle("abcdefgh\nabcde\nabcdefgh", 3, 21))

    /** Columns, not offsets: the tab before `abc` spans columns 0 to 4 (#509). */
    @Test
    fun tabOnTheStartLine() = assertEquals("2-4 10-12", rectangle("\tabc\nabcdefgh", 2, 12))

    @Test
    fun tabOnTheEndLine() = assertEquals("5-6 11-12", rectangle("abcdefgh\n\tabc", 5, 12))

    // A point at the end of its line takes the column under the pointer, upstream's
    // `absoluteColumn` (#512). Expected values: upstream `getPos` + `rectangleFor` from
    // `@codemirror/view` 6.39.16 over a stub monospace layout (build/evidence-512/probe.mjs).

    /** Dragging from right of a short line keeps the columns dragged over. */
    @Test
    fun startPastTheEndOfAShortLine() =
        assertEquals("2-2 5-9", gridRectangle("ab\nabcdefgh", 6 to 1, 2 to 2))

    @Test
    fun endPastTheEndOfAShortLine() =
        assertEquals("2-6 11-11", gridRectangle("abcdefgh\nab", 2 to 1, 6 to 2))

    @Test
    fun bothEndsPastTheirLines() =
        assertEquals("2-2 6-6", gridRectangle("ab\nabc\nabcdefgh", 5 to 1, 7 to 2))

    /** An empty line's only offset is its end. */
    @Test
    fun startOnAnEmptyLine() = assertEquals("0-0 2-5", gridRectangle("\nabcdefgh", 4 to 1, 1 to 2))

    @Test
    fun pastTheEndOfALineWithATab() =
        assertEquals("1-3 5-13", gridRectangle("\tab\nabcdefghij", 9 to 1, 1 to 2))

    /** Exactly at a line's end, the pointer's column is the line's. */
    @Test
    fun atTheEndOfALine() =
        assertEquals("4-4 9-11", gridRectangle("abcd\nabcdefgh", 4 to 1, 6 to 2))

    /** Inside its line a point keeps its own column, whatever the pointer's. */
    @Test
    fun insideTheLines() = assertEquals(
        "2-5 11-14",
        gridRectangle(
            "abcdefgh\nabcdefgh",
            2 to 1,
            5 to 2
        )
    )

    /** Column 2 is inside the tab, which resolves to the offset after it, at column 4. */
    @Test
    fun insideATab() =
        assertEquals("1-3 14-16", gridRectangle("\tabcdefgh\nabcdefghij", 2 to 1, 6 to 2))

    /**
     * With no layout to count from, a point at its line's end keeps that end's column. Upstream
     * sends this case down its `MaxOff` offset branch, which is broken at the pinned version
     * and deliberately not ported (see [handleRectangularDrag]).
     */
    @Test
    fun noColumnUnderThePointerFallsBackToTheLineEnd() =
        assertEquals("2-2 5-9", rectangle("ab\nabcdefgh", 2, 9))
}
