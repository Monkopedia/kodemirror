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
package com.monkopedia.kodemirror.view.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.view.EditorSessionImpl
import com.monkopedia.kodemirror.view.editorContentStyle
import com.monkopedia.kodemirror.view.rectangularSelection
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Alt+drag selects a rectangle: one range per line, all over the same columns (#312).
 *
 * #312 found the gesture working in a browser and producing a single range from a Compose UI
 * test, and suspected the harness never delivered Alt. It does: the test's editor had no
 * `EditorState.allowMultipleSelections`, so the state reduced the rectangle to its main range,
 * as it would for any multi-range selection. The browser page uses `basicSetup`, which enables
 * it together with [rectangularSelection]; these tests do the same.
 *
 * The rectangle is asserted by its shape rather than exact offsets, since where a pixel lands
 * depends on the platform's font: three ranges, on lines 1 to 3, each spanning the same columns.
 */
@OptIn(ExperimentalTestApi::class)
class RectangularDragTest {

    private val doc = "abcdefgh\nabcdefgh\nabcdefgh\nabcdefgh"
    private val extensions = ExtensionList(
        listOf(EditorState.allowMultipleSelections.of(true), rectangularSelection)
    )

    /** Drag from inside line 1 to further right on line 3, mouse held throughout. */
    private fun ComposeUiTest.dragDownAndRight() {
        onNodeWithTag("KodeMirror").performMouseInput {
            moveTo(Offset(20f, 15f))
            press()
            moveTo(Offset(40f, 15f))
            moveTo(Offset(60f, 30f))
            moveTo(Offset(60f, 45f))
            moveTo(Offset(60f, 55f))
            release()
        }
        waitForIdle()
    }

    @Test
    fun altDrag_selectsTheSameColumnsOnEachLine() = runEditorTest(
        doc = doc,
        extensions = extensions
    ) { holder ->
        onNodeWithTag("KodeMirror_input").performKeyInput { keyDown(Key.AltLeft) }
        waitForIdle()
        dragDownAndRight()
        onNodeWithTag("KodeMirror_input").performKeyInput { keyUp(Key.AltLeft) }
        waitForIdle()

        val state = holder.session.state
        val ranges = state.selection.ranges
        val shape = ranges.map { r ->
            val line = state.doc.lineAt(r.from)
            Triple(line.number.value, r.from - line.from, r.to - line.from)
        }
        assertEquals(listOf(1, 2, 3), shape.map { it.first }, "one range per line: $shape")
        assertEquals(1, shape.map { it.second to it.third }.distinct().size, "same columns: $shape")
        assertTrue(shape.first().second < shape.first().third, "a non-empty rectangle: $shape")
    }

    @Test
    fun dragWithoutAlt_selectsOneContinuousRange() = runEditorTest(
        doc = doc,
        extensions = extensions
    ) { holder ->
        dragDownAndRight()
        val ranges = holder.session.state.selection.ranges
        assertEquals(1, ranges.size, "a plain drag selects one range: $ranges")
        val line = holder.session.state.doc.lineAt(ranges.single().to)
        assertEquals(3, line.number.value, "the plain drag reaches line 3: $ranges")
    }

    /**
     * A drag that starts right of a short line's end spans the columns under the pointer, not
     * just the line's last column, as upstream's `absoluteColumn` measures them (#512): in
     * default character widths from the start of the content. The pointer starts six of those
     * right of the content start on line 1, whatever the platform's font.
     */
    @Test
    fun altDragFromPastAShortLinesEnd_keepsTheColumnsDraggedOver() = runEditorTest(
        doc = "ab\nabcdefgh",
        extensions = extensions
    ) { holder ->
        val session = holder.session
        val contentStart = session.coordsAtPos(0)!!
        val col6X = contentStart.left + 6 * (session as EditorSessionImpl).defaultCharacterWidth
        val col2 = session.coordsAtPos(3 + 2)!!
        val line1Y = (contentStart.top + contentStart.bottom) / 2
        val line2Y = (col2.top + col2.bottom) / 2
        onNodeWithTag("KodeMirror_input").performKeyInput { keyDown(Key.AltLeft) }
        waitForIdle()
        onNodeWithTag("KodeMirror").performMouseInput {
            moveTo(Offset(col6X, line1Y))
            press()
            moveTo(Offset(col6X, line2Y))
            moveTo(Offset(col2.left, line2Y))
            release()
        }
        waitForIdle()
        onNodeWithTag("KodeMirror_input").performKeyInput { keyUp(Key.AltLeft) }
        waitForIdle()

        val ranges = session.state.selection.ranges.joinToString(" ") {
            "${it.anchor.value}-${it.head.value}"
        }
        // Upstream getPos + rectangleFor: line 1 is a cursor at its end, line 2 columns 2 to 6.
        assertEquals("2-2 5-9", ranges)
    }

    /** Alt+drag from [from] to [to], in the editor's coordinates; returns the ranges. */
    private fun ComposeUiTest.altDrag(holder: SessionHolder, from: Offset, to: Offset): String {
        onNodeWithTag("KodeMirror_input").performKeyInput { keyDown(Key.AltLeft) }
        waitForIdle()
        onNodeWithTag("KodeMirror").performMouseInput {
            moveTo(from)
            press()
            moveTo(Offset(from.x, to.y))
            moveTo(to)
            release()
        }
        waitForIdle()
        onNodeWithTag("KodeMirror_input").performKeyInput { keyUp(Key.AltLeft) }
        waitForIdle()
        return holder.session.state.selection.ranges.joinToString(" ") {
            "${it.anchor.value}-${it.head.value}"
        }
    }

    /** The vertical middle of the line holding [pos]. */
    private fun SessionHolder.midY(pos: Int): Float =
        session.coordsAtPos(pos)!!.let { (it.top + it.bottom) / 2 }

    /**
     * Columns are counted from the start of the content, not of the editor: with line numbers
     * on, the pointer is right of the gutter, and the rectangle is the one the same drag makes
     * without a gutter (#512).
     */
    @Test
    fun altDragPastAShortLinesEnd_countsColumnsFromTheContentNotTheGutter() = runEditorTest(
        doc = "ab\nabcdefgh",
        extensions = extensions,
        withGutters = true
    ) { holder ->
        val contentStart = holder.session.coordsAtPos(0)!!.left
        val width = (holder.session as EditorSessionImpl).defaultCharacterWidth
        // Without the gutter the content starts at its 6dp padding; the gutter moves it by
        // more than a column, enough to change the rectangle if it were not subtracted.
        assertTrue(contentStart - 6f > width, "the gutter pushes the content right: $contentStart")
        val ranges = altDrag(
            holder,
            Offset(contentStart + 6 * width, holder.midY(0)),
            Offset(contentStart + 2 * width, holder.midY(3))
        )
        assertEquals("2-2 5-9", ranges)
    }

    /**
     * With the content scrolled right, the columns scrolled out of view still count: upstream
     * measures from the content's own left edge, which moves with the scroll (#512).
     */
    @Test
    fun altDragPastAShortLinesEnd_countsTheColumnsScrolledOutOfView() = runEditorTest(
        doc = "ab\n" + "x".repeat(300) + "\ncd",
        extensions = extensions,
        width = 400
    ) { holder ->
        val contentStart = holder.session.coordsAtPos(0)!!.left
        val line1Y = holder.midY(0)
        val line3Y = holder.midY(3 + 300 + 1)
        // Scrolled with a scrollIntoView transaction rather than the wheel, which the test
        // harness cannot deliver on macOS native (see view/build.gradle.kts).
        holder.session.dispatch(
            TransactionSpec(
                selection = SelectionSpec.CursorSpec(DocPos(3 + 300)),
                scrollIntoView = true
            )
        )
        waitForIdle()
        val scroll = holder.horizontalScrollPx()
        val width = (holder.session as EditorSessionImpl).defaultCharacterWidth
        assertTrue(scroll > 10 * width, "scrolled well past the short lines: $scroll")

        // From three columns right of the visible left edge on line 1 to six on line 3; both
        // are past their line's end, so the rectangle is what line 2 shows between them.
        val ranges = altDrag(
            holder,
            Offset(contentStart + 3 * width, line1Y),
            Offset(contentStart + 6 * width, line3Y)
        )
        val left = ((scroll + 3 * width) / width).roundToInt()
        val right = ((scroll + 6 * width) / width).roundToInt()
        assertEquals("2-2 ${3 + left}-${3 + right} 306-306", ranges)
    }

    /**
     * The width columns are counted in is the content font's, measured as upstream's
     * `measureTextSize` measures it (a line of its sample text, divided by its length), not
     * the 7px fallback (#512). Here the sample is a document line, measured by its layout.
     */
    @Test
    fun columnWidthIsTheContentFontsMeasuredWidth() = runEditorTest(
        doc = SAMPLE,
        // A large font, so its width is far from the 7px fallback whatever face it falls to.
        extensions = ExtensionList(
            listOf(extensions, editorContentStyle.of(TextStyle(fontSize = 24.sp)))
        )
    ) { holder ->
        val start = holder.session.coordsAtPos(0)!!.left
        val end = holder.session.coordsAtPos(SAMPLE.length)!!.left
        val measured = (end - start) / SAMPLE.length
        val used = (holder.session as EditorSessionImpl).defaultCharacterWidth
        assertTrue(abs(measured - 7f) > 3f, "this font is not 7px wide: $measured")
        assertEquals(measured, used, 0.05f, "the measured width is used")
    }

    private companion object {
        const val SAMPLE = "abc def ghi jkl mno pqr stu"
    }
}
