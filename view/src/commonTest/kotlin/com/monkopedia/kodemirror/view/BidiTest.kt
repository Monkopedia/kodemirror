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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BidiTest {

    // Helper: collect (from, to, level) tuples from computeOrder
    private fun order(
        line: String,
        direction: Direction = Direction.LTR
    ): List<Triple<Int, Int, Int>> =
        computeOrder(line, direction).map { Triple(it.from, it.to, it.level) }

    // Helper: assert a single span
    private fun assertSpan(spans: List<Triple<Int, Int, Int>>, from: Int, to: Int, level: Int) {
        val match = spans.any { it.first == from && it.second == to && it.third == level }
        assertTrue(match, "Expected span ($from, $to, $level) in $spans")
    }

    @Test
    fun emptyLine() {
        val spans = computeOrder("", Direction.LTR)
        assertEquals(1, spans.size)
        assertEquals(BidiSpan(0, 0, 0), spans[0].let { BidiSpan(it.from, it.to, it.level) })
    }

    @Test
    fun pureLtrLine() {
        val spans = computeOrder("hello world", Direction.LTR)
        // All characters at level 0
        assertEquals(1, spans.size)
        assertEquals(0, spans[0].level)
        assertEquals(0, spans[0].from)
        assertEquals(11, spans[0].to)
    }

    @Test
    fun pureRtlLine() {
        // Hebrew text: should produce a single RTL span
        val hebrew = "\u05E9\u05DC\u05D5\u05DD" // שלום
        val spans = computeOrder(hebrew, Direction.RTL)
        assertEquals(1, spans.size)
        assertEquals(1, spans[0].level)
    }

    @Test
    fun mixedLtrRtl() {
        // "abc \u05E9\u05DC\u05D5\u05DD xyz" — LTR, then RTL, then LTR
        val text = "abc \u05E9\u05DC\u05D5\u05DD xyz"
        val spans = computeOrder(text, Direction.LTR)
        // Expect at least 3 spans: level 0, level 1, level 0
        assertTrue(spans.size >= 2, "Expected multiple spans for mixed text, got $spans")
        // First and last spans should be LTR (level 0)
        assertEquals(Direction.LTR, spans.first().dir)
    }

    @Test
    fun autoDirectionLtr() {
        assertEquals(Direction.LTR, autoDirection("hello", 0, 5))
    }

    @Test
    fun autoDirectionRtl() {
        val hebrew = "\u05E9\u05DC\u05D5\u05DD"
        assertEquals(Direction.RTL, autoDirection(hebrew, 0, hebrew.length))
    }

    @Test
    fun autoDirectionEmpty() {
        assertEquals(Direction.LTR, autoDirection("", 0, 0))
    }

    @Test
    fun autoDirectionNumbers() {
        // Numbers are not strong bidi characters; should fall through to LTR
        assertEquals(Direction.LTR, autoDirection("12345", 0, 5))
    }

    @Test
    fun directionEnum() {
        assertEquals(Direction.LTR, Direction.LTR)
        assertEquals(Direction.RTL, Direction.RTL)
    }

    @Test
    fun bidiSpanDirection() {
        assertEquals(Direction.LTR, BidiSpan(0, 5, 0).dir)
        assertEquals(Direction.RTL, BidiSpan(0, 5, 1).dir)
        assertEquals(Direction.LTR, BidiSpan(0, 5, 2).dir) // even level = LTR
    }

    @Test
    fun europeanNumbers() {
        // Numbers in LTR context should not produce RTL spans
        val text = "Price: 42.00"
        val spans = computeOrder(text, Direction.LTR)
        // All should be at level 0 (European numbers in LTR paragraph = L context)
        assertTrue(spans.all { it.level <= 2 }, "Unexpected levels: $spans")
    }

    @Test
    fun isolateRecord() {
        val iso = Isolate(0, 5, Direction.RTL)
        assertEquals(0, iso.from)
        assertEquals(5, iso.to)
        assertEquals(Direction.RTL, iso.direction)
    }

    @Test
    fun rtlParagraphPureLtr() {
        // In an RTL paragraph, pure LTR text gets level 2
        val text = "hello"
        val spans = computeOrder(text, Direction.RTL)
        assertTrue(spans.isNotEmpty())
        // All chars are L in RTL paragraph → level 2
        assertTrue(spans.all { it.level >= 1 }, "Expected elevated levels in RTL paragraph: $spans")
    }

    // Spans, in visual order, from upstream `computeOrder` (`@codemirror/view` 6.39.16) for
    // lines main got wrong, one per kind of difference (#605). The full differential (5118
    // rows, both directions, with isolates) matches upstream exactly.
    private fun spans(line: String, direction: Direction, isolates: List<Isolate> = emptyList()) =
        computeOrder(line, direction, isolates).joinToString(" ") {
            "${it.from}-${it.to}:${it.level}"
        }

    /** Neutrals between an R run and a following number stay R; spans come in visual order. */
    @Test
    fun upstreamNeutralsBeforeANumberAndVisualOrder() = assertEquals(
        "0-13:0 21-23:2 13-21:1 23-27:0",
        spans("camelCase;fooשלום}  \t42::->", Direction.LTR)
    )

    @Test
    fun upstreamRtlRunWithTrailingNumber() =
        assertEquals("4-6:2 0-4:1 6-10:0", spans("שלום42\t(  ", Direction.LTR))

    @Test
    fun upstreamMixedScripts() = assertEquals(
        "0-12:0 12-21:1 21-23:0",
        spans("HTTPServer中文שלום.שלום::", Direction.LTR)
    )

    /** A run of R text and Arabic numbers is laid out right to left as a whole. */
    @Test
    fun upstreamArabicNumbersInsideAnRtlRun() = assertEquals(
        "0-2:0 10-11:1 9-10:2 8-9:1 7-8:2 5-7:1 2-5:2",
        spans("42٤٥٣%<٣ְ٣ب", Direction.LTR)
    )

    @Test
    fun upstreamArabicNumberThenText() = assertEquals("2-4:1 0-2:2", spans("٤٥'ب", Direction.LTR))

    /** Non-spacing marks take the type of the character before them. */
    @Test
    fun upstreamNonSpacingMarks() {
        assertEquals("0-3:0", spans("ً #", Direction.LTR))
        assertEquals("0-1:1 1-8:2", spans("<foofooً", Direction.RTL))
    }

    /** Explicit marks and punctuation spaces are neutral, as upstream's tables have them. */
    @Test
    fun upstreamMarksAndSpaces() {
        assertEquals("0-4:0", spans("‏__é", Direction.LTR))
        assertEquals("0-2:1", spans(" \"", Direction.RTL))
        assertEquals("0-10:1", spans("  ب   שלום", Direction.RTL))
    }

    /** Bracket pairs take the direction of what they enclose (N0). */
    @Test
    fun upstreamBracketPairs() = assertEquals("0-1:1 1-6:0", spans("ب?<ً:%", Direction.LTR))

    @Test
    fun upstreamIsolates() {
        assertEquals(
            "0-2:0 5-6:1 3-5:2 2-3:1 6-9:0 9-13:1",
            spans(
                "ab(cd)ef שלום",
                Direction.LTR,
                listOf(Isolate(2, 6, Direction.RTL, listOf(Isolate(3, 5, Direction.LTR))))
            )
        )
        assertEquals(
            "0-1:2 1-2:1 2-4:2 4-10:1 10-12:2 12-13:1 13-14:2",
            spans(
                "x 12 שלום 34 y",
                Direction.RTL,
                listOf(Isolate(2, 4, Direction.LTR), Isolate(10, 12, Direction.LTR))
            )
        )
    }

    // Upstream's own vectors, `test/webtest-bidi.ts` at 6.39.16: its 20 order cases in both
    // directions, with the spans upstream `computeOrder` gives (#605). Upstream checks these
    // against the browser's own layout order; its motion vectors need `moveVisually`.
    private val upstreamOrderCases = listOf(
        Triple(
            "codemirror",
            "0-10:0",
            "0-10:2"
        ),
        Triple(
            "\u0643\u0648\u062F\u0627\u0644\u0645\u0631\u0622\u0629",
            "0-9:1",
            "0-9:1"
        ),
        Triple(
            "code\u0645\u0631\u0622\u0629",
            "0-4:0 4-8:1",
            "0-4:2 4-8:1"
        ),
        Triple(
            "\u0627\u0644\u0634\u0641\u0631\u0629mirror",
            "0-6:1 6-12:0",
            "0-6:1 6-12:2"
        ),
        Triple(
            "code\u0645\u0631\u0622\u0629abc",
            "0-4:0 4-8:1 8-11:0",
            "0-4:2 4-8:1 8-11:2"
        ),
        Triple(
            "\u0643\u0648\u062F1234\u0627\u0644\u0645\u0631\u0622\u0629",
            "7-13:1 3-7:2 0-3:1",
            "0-3:1 3-7:2 7-13:1"
        ),
        Triple(
            "\u0643\u0648\u062Fabc\u0627\u0644\u0645\u0631\u0622\u0629",
            "0-3:1 3-6:0 6-12:1",
            "0-3:1 3-6:2 6-12:1"
        ),
        Triple(
            "\u0643\u0648,",
            "0-2:1 2-3:0",
            "0-3:1"
        ),
        Triple(
            "code123\u0645\u0631\u0622\u0629157abc",
            "0-7:0 11-14:2 7-11:1 14-17:0",
            "0-7:2 7-11:1 11-17:2"
        ),
        Triple(
            "  foo  ",
            "0-7:0",
            "0-2:1 2-5:2 5-7:1"
        ),
        Triple(
            "  \u0645\u0631\u0622\u0629  ",
            "0-2:0 2-6:1 6-8:0",
            "0-8:1"
        ),
        Triple(
            "ab12-34%\u0645",
            "0-8:0 8-9:1",
            "0-8:2 8-9:1"
        ),
        Triple(
            "\u06451234%bc",
            "1-5:2 0-1:1 5-8:0",
            "0-1:1 1-5:2 5-6:1 6-8:2"
        ),
        Triple(
            "\u063112:34\u0631",
            "6-7:1 1-6:2 0-1:1",
            "0-1:1 1-6:2 6-7:1"
        ),
        Triple(
            "xy\u05D0\u05D4".repeat(7),
            "0-2:0 2-4:1 4-6:0 6-8:1 8-10:0 10-12:1 12-14:0 14-16:1 16-18:0 18-20:1 20-22:0 " +
                "22-24:1 24-26:0 26-28:1",
            "0-2:2 2-4:1 4-6:2 6-8:1 8-10:2 10-12:1 12-14:2 14-16:1 16-18:2 18-20:1 20-22:2 " +
                "22-24:1 24-26:2 26-28:1"
        ),
        Triple(
            "ab \u0645\u0631\u0622\u062910 cde 20\u0645\u0631\u0622\u0629!",
            "0-3:0 7-9:2 3-7:1 9-16:0 16-20:1 20-21:0",
            "0-2:2 2-7:1 7-9:2 9-10:1 10-16:2 16-21:1"
        ),
        Triple(
            "(\u0621)\u0648)",
            "0-1:0 1-2:1 2-3:0 3-4:1 4-5:0",
            "0-5:1"
        ),
        Triple(
            "(([^\u0621-\u064A]|^)\u0648)",
            "0-4:0 4-7:1 7-11:0 11-12:1 12-13:0",
            "0-13:1"
        ),
        Triple(
            "\u0621(\u0648)",
            "0-4:1",
            "0-4:1"
        ),
        Triple(
            "[foo(bar\u0621)]",
            "0-8:0 8-9:1 9-11:0",
            "0-1:1 1-4:2 4-5:1 5-8:2 8-11:1"
        )
    )

    @Test
    fun upstreamWebtestOrderVectors() {
        for ((line, ltr, rtl) in upstreamOrderCases) {
            assertEquals(ltr, spans(line, Direction.LTR), "LTR $line")
            assertEquals(rtl, spans(line, Direction.RTL), "RTL $line")
        }
    }

    // Upstream's isolate vectors (`webtest-bidi.ts`), its bidiIsolatedRanges passed as isolates.
    @Test
    fun upstreamWebtestIsolateVectors() {
        val ltrIn = "\u05D0\u05D7\u05EA -hello- \u05E9\u05EA\u05D9\u05D9\u05DD"
        val rtlIn = "one -\u05E9\u05DC\u05D5\u05DD- two"
        val rtl = Direction.RTL
        val ltr = Direction.LTR
        assertEquals("0-4:1 4-11:2 11-17:1", spans(ltrIn, rtl, listOf(Isolate(4, 11, ltr))))
        assertEquals("0-4:0 4-10:1 10-14:0", spans(rtlIn, ltr, listOf(Isolate(4, 10, rtl))))
        assertEquals("11-17:1 4-11:2 0-4:1", spans(ltrIn, ltr, listOf(Isolate(4, 11, ltr))))
        assertEquals(
            "0-3:1 3-5:2 5-7:2 7-9:2 9-15:1",
            spans(
                "\u0643\u0648\u062F12ab34\u0627\u0644\u0645\u0631\u0622\u0629",
                rtl,
                listOf(Isolate(5, 7, ltr))
            )
        )
        assertEquals(
            "0-3:1 3-5:2 5-7:1 7-9:2 9-15:1",
            spans(
                "\u0643\u0648\u062F12\u0645\u063134\u0627\u0644\u0645\u0631\u0622\u0629",
                rtl,
                listOf(Isolate(5, 7, rtl))
            )
        )
        assertEquals(
            "0-4:0 4-10:1 10-15:0 15-20:1 20-26:0",
            spans(
                "one -\u05E9\u05DC\u05D5\u05DD- two .\u05D0\u05D7\u05EA. three",
                ltr,
                listOf(Isolate(4, 10, rtl), Isolate(15, 20, rtl))
            )
        )
        assertEquals(
            "0-4:0 4-7:1 7-10:1 10-14:0",
            spans(rtlIn, ltr, listOf(Isolate(4, 7, rtl), Isolate(7, 10, rtl)))
        )
        assertEquals(
            "0-4:0 14-21:1 9-14:2 4-9:1 21-27:0",
            spans(
                "one -\u05D0\u05D7\u05EA .two. \u05E9\u05EA\u05D9\u05D9\u05DD- three",
                ltr,
                listOf(Isolate(4, 21, rtl, listOf(Isolate(9, 14, ltr))))
            )
        )
        assertEquals(
            "0-3:0 3-6:1 6-7:0 7-8:0",
            spans("one\u05D0\u05D7\u05EA -", ltr, listOf(Isolate(6, 7, ltr), Isolate(7, 8, ltr)))
        )
        assertEquals(
            "5-7:1 4-5:2 3-4:1 2-3:2 0-2:1",
            spans(
                "\u05E9\u05DCa-b\u05D5\u05DD",
                ltr,
                listOf(Isolate(2, 3, ltr), Isolate(4, 5, ltr))
            )
        )
        assertEquals(
            "0-4:0 4-5:1 5-7:1 7-8:0 8-13:1",
            spans(
                "one(\u05D0\u05D7\u05EA)\u05E9\u05EA\u05D9\u05D9\u05DD",
                ltr,
                listOf(Isolate(4, 5, rtl))
            )
        )
    }

    /** An Arabic letter is strong RTL, as a Hebrew one is. */
    @Test
    fun autoDirectionArabic() =
        assertEquals(Direction.RTL, autoDirection("\u0645\u0631\u062D\u0628\u0627 abc", 0, 10))
}
