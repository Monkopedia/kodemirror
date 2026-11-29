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

/** Text direction. */
enum class Direction { LTR, RTL }

/**
 * A bidi span records a range of text with a uniform bidi level.
 * Even levels are LTR, odd levels are RTL.
 */
data class BidiSpan(val from: Int, val to: Int, val level: Int) {
    val dir: Direction get() = if ((level % 2) == 0) Direction.LTR else Direction.RTL
}

/**
 * An isolate: a range laid out in its own [direction], independently of the text around it.
 * [inner] holds the isolates nested inside it.
 */
internal data class Isolate(
    val from: Int,
    val to: Int,
    val direction: Direction,
    val inner: List<Isolate> = emptyList()
)

// A port of `@codemirror/view`'s bidi.ts (6.39.16): the subset of the Unicode Bidirectional
// Algorithm CodeMirror implements, with its character tables, bracket pairing, neutral
// resolution and visual-order span output, so that spans and directions match upstream (#605).

// Character types, as bit flags.
private const val T_L = 1 // Left-to-Right
private const val T_R = 2 // Right-to-Left
private const val T_AL = 4 // Right-to-Left Arabic
private const val T_EN = 8 // European Number
private const val T_AN = 16 // Arabic Number
private const val T_ET = 64 // European Number Terminator
private const val T_CS = 128 // Common Number Separator
private const val T_NI = 256 // Neutral or Isolate (BN, N, WS)
private const val T_NSM = 512 // Non-spacing Mark
private const val T_STRONG = T_L or T_R or T_AL
private const val T_NUM = T_EN or T_AN

private const val BRACKETED_OPPOSITE_BEFORE = 1
private const val BRACKETED_EMBED_INSIDE = 2
private const val BRACKETED_OPPOSITE_INSIDE = 4
private const val BRACKETED_MAX_DEPTH = 3 * 63

// Decode a string with each type encoded as log2(type).
private fun dec(str: String): IntArray = IntArray(str.length) { 1 shl (str[it] - '0') }

// Character types for codepoints 0 to 0xf8.
private val LowTypes = dec(
    "88888888888888888888888888888888888666888888787833333333337888888000000000000000" +
        "00000000000888888000000000000000000000000008888888888888888888888888888888888888" +
        "78666688880888886633808883088888000000000000000000000008000000000000000000000000" +
        "00000008"
)

// Character types for codepoints 0x600 to 0x6f9.
private val ArabicTypes = dec(
    "44444488266272889999999999922222222222222222222222222222222222222222222222299999" +
        "99999999999999994444444444644222822222222222222222222222222222222222222222222222" +
        "22222222222222222222222222222222222222222222222222222299999994999999922998999922" +
        "3333333333"
)

// Opening bracket -> its closing one, closing -> -(its opening one). Only (), [] and {}, as
// upstream keeps the table small.
private val Brackets: Map<Int, Int> = buildMap {
    for (pair in listOf("()", "[]", "{}")) {
        val l = pair[0].code
        val r = pair[1].code
        put(l, r)
        put(r, -l)
    }
}

private fun charType(ch: Int): Int = when {
    ch <= 0xf7 -> LowTypes[ch]
    ch in 0x590..0x5f4 -> T_R
    ch in 0x600..0x6f9 -> ArabicTypes[ch - 0x600]
    ch in 0x6ee..0x8ac -> T_AL
    ch in 0x2000..0x200c -> T_NI
    ch in 0xfb50..0xfdff -> T_AL
    else -> T_L
}

private val BidiRE = Regex("[֐-״؀-ۿ܀-ࢬﭐ-﷿]")

/** One computation's working state: the character types, and the bracket stack. */
private class BidiState(length: Int) {
    val types = IntArray(length) { T_NI }
    val bracketStack = IntArray(BRACKETED_MAX_DEPTH)
}

// Fill in the character types from `rFrom` to `rTo` and apply W normalization rules.
private fun BidiState.computeCharTypes(
    line: String,
    rFrom: Int,
    rTo: Int,
    isolates: List<Isolate>,
    outerType: Int
) {
    for (iI in 0..isolates.size) {
        val from = if (iI > 0) isolates[iI - 1].to else rFrom
        val to = if (iI < isolates.size) isolates[iI].from else rTo
        val prevType = if (iI > 0) T_NI else outerType

        // W1: a non-spacing mark takes the previous character's type. W2: a European number
        // after an Arabic letter is an Arabic number. W3: Arabic letters become R.
        var prev = prevType
        var prevStrong = prevType
        for (i in from until to) {
            var type = charType(line[i].code)
            if (type == T_NSM) {
                type = prev
            } else if (type == T_EN && prevStrong == T_AL) {
                type = T_AN
            }
            types[i] = if (type == T_AL) T_R else type
            if (type and T_STRONG != 0) prevStrong = type
            prev = type
        }

        // W5: terminators next to European numbers become numbers. W6: other separators and
        // terminators become neutral. W7: European numbers after L become L.
        prev = prevType
        prevStrong = prevType
        var i = from
        while (i < to) {
            val type = types[i]
            if (type == T_CS) {
                if (i < to - 1 && prev == types[i + 1] && (prev and T_NUM) != 0) {
                    types[i] = prev
                } else {
                    types[i] = T_NI
                }
            } else if (type == T_ET) {
                var end = i + 1
                while (end < to && types[end] == T_ET) end++
                val replace = if ((i > 0 && prev == T_EN) || (end < rTo && types[end] == T_EN)) {
                    if (prevStrong == T_L) T_L else T_EN
                } else {
                    T_NI
                }
                for (j in i until end) types[j] = replace
                i = end - 1
            } else if (type == T_EN && prevStrong == T_L) {
                types[i] = T_L
            }
            prev = type
            if (type and T_STRONG != 0) prevStrong = type
            i++
        }
    }
}

// N0: process bracket pairs throughout a run sequence.
private fun BidiState.processBracketPairs(
    line: String,
    rFrom: Int,
    rTo: Int,
    isolates: List<Isolate>,
    outerType: Int
) {
    val oppositeType = if (outerType == T_L) T_R else T_L
    var sI = 0
    var context = 0
    for (iI in 0..isolates.size) {
        val from = if (iI > 0) isolates[iI - 1].to else rFrom
        val to = if (iI < isolates.size) isolates[iI].from else rTo
        // Keeps [startIndex, type, strongSeen] triples for each open bracket on the stack.
        var i = from
        scan@ while (i < to) {
            val ch = line[i].code
            val br = Brackets[ch]
            if (br != null) {
                if (br < 0) { // Closing bracket
                    var sJ = sI - 3
                    while (sJ >= 0) {
                        if (bracketStack[sJ + 1] == -br) {
                            val flags = bracketStack[sJ + 2]
                            val type = when {
                                flags and BRACKETED_EMBED_INSIDE != 0 -> outerType
                                flags and BRACKETED_OPPOSITE_INSIDE == 0 -> 0
                                flags and BRACKETED_OPPOSITE_BEFORE != 0 -> oppositeType
                                else -> outerType
                            }
                            if (type != 0) {
                                types[i] = type
                                types[bracketStack[sJ]] = type
                            }
                            sI = sJ
                            break
                        }
                        sJ -= 3
                    }
                } else if (sI == BRACKETED_MAX_DEPTH) {
                    break@scan
                } else {
                    bracketStack[sI++] = i
                    bracketStack[sI++] = ch
                    bracketStack[sI++] = context
                }
            } else {
                val type = types[i]
                if (type == T_R || type == T_L) {
                    val embed = type == outerType
                    context = if (embed) 0 else BRACKETED_OPPOSITE_BEFORE
                    var sJ = sI - 3
                    while (sJ >= 0) {
                        val cur = bracketStack[sJ + 2]
                        if (cur and BRACKETED_EMBED_INSIDE != 0) break
                        if (embed) {
                            bracketStack[sJ + 2] = cur or BRACKETED_EMBED_INSIDE
                        } else {
                            if (cur and BRACKETED_OPPOSITE_INSIDE != 0) break
                            bracketStack[sJ + 2] = cur or BRACKETED_OPPOSITE_INSIDE
                        }
                        sJ -= 3
                    }
                }
            }
            i++
        }
    }
}

// N1: a run of neutrals between text of one direction takes that direction (numbers count as
// R). N2: any other neutrals take the embedding direction.
private fun BidiState.processNeutrals(
    rFrom: Int,
    rTo: Int,
    isolates: List<Isolate>,
    outerType: Int
) {
    var prev = outerType
    var iI = 0
    while (iI <= isolates.size) {
        val from = if (iI > 0) isolates[iI - 1].to else rFrom
        var to = if (iI < isolates.size) isolates[iI].from else rTo
        var i = from
        while (i < to) {
            val type = types[i]
            if (type == T_NI) {
                var end = i + 1
                while (true) {
                    if (end == to) {
                        if (iI == isolates.size) break
                        end = isolates[iI++].to
                        to = if (iI < isolates.size) isolates[iI].from else rTo
                    } else if (types[end] == T_NI) {
                        end++
                    } else {
                        break
                    }
                }
                val beforeL = prev == T_L
                val afterL = (if (end < rTo) types[end] else outerType) == T_L
                val replace = if (beforeL == afterL) (if (beforeL) T_L else T_R) else outerType
                var j = end
                var jI = iI
                var fromJ = if (jI > 0) isolates[jI - 1].to else rFrom
                while (j > i) {
                    if (j == fromJ) {
                        j = isolates[--jI].from
                        fromJ = if (jI > 0) isolates[jI - 1].to else rFrom
                    }
                    types[--j] = replace
                }
                i = end
            } else {
                prev = type
                i++
            }
        }
        iI++
    }
}

// Find the contiguous ranges of character types in a range and emit spans for them, flipping
// their order where the level runs against the base direction, and computing the spans of
// isolates at their place.
private fun BidiState.emitSpans(
    line: String,
    from: Int,
    to: Int,
    level: Int,
    baseLevel: Int,
    isolates: List<Isolate>,
    order: MutableList<BidiSpan>
) {
    val ourType = if (level % 2 != 0) T_R else T_L
    if ((level % 2) == (baseLevel % 2)) { // Same direction as the base: don't flip
        var iCh = from
        var iI = 0
        while (iCh < to) {
            // Scan a section of characters in direction ourType, unless the next character is
            // of another type, in which case scan a section of those (which, for T_L, may hold
            // both T_R and T_AN characters).
            var sameDir = true
            var isNum = false
            if (iI == isolates.size || iCh < isolates[iI].from) {
                val next = types[iCh]
                if (next != ourType) {
                    sameDir = false
                    isNum = next == T_AN
                }
            }
            // Isolates to pass to a recursive call, when one is needed to tell T_AN apart
            // inside an RTL section of LTR text; null when the span can be emitted directly.
            val recurse: MutableList<Isolate>? = if (!sameDir &&
                ourType == T_L
            ) {
                mutableListOf()
            } else {
                null
            }
            val localLevel = if (sameDir) level else level + 1
            var iScan = iCh
            run@ while (true) {
                if (iI < isolates.size && iScan == isolates[iI].from) {
                    if (isNum) break@run
                    val iso = isolates[iI]
                    // Check there is another character in this direction after the isolate(s).
                    if (!sameDir) {
                        var upto = iso.to
                        var jI = iI + 1
                        while (true) {
                            if (upto == to) break@run
                            if (jI < isolates.size && isolates[jI].from == upto) {
                                upto = isolates[jI++].to
                            } else if (types[upto] == ourType) {
                                break@run
                            } else {
                                break
                            }
                        }
                    }
                    iI++
                    if (recurse != null) {
                        recurse.add(iso)
                    } else {
                        if (iso.from > iCh) order.add(BidiSpan(iCh, iso.from, localLevel))
                        val dirSwap = (iso.direction == Direction.LTR) != (localLevel % 2 == 0)
                        computeSectionOrder(
                            line,
                            if (dirSwap) level + 1 else level,
                            baseLevel,
                            iso.inner,
                            iso.from,
                            iso.to,
                            order
                        )
                        iCh = iso.to
                    }
                    iScan = iso.to
                } else if (iScan == to ||
                    (if (sameDir) types[iScan] != ourType else types[iScan] == ourType)
                ) {
                    break
                } else {
                    iScan++
                }
            }
            if (recurse != null) {
                emitSpans(line, iCh, iScan, level + 1, baseLevel, recurse, order)
            } else if (iCh < iScan) {
                order.add(BidiSpan(iCh, iScan, localLevel))
            }
            iCh = iScan
        }
    } else {
        // The same, iterating from the back of the section to flip the span order.
        var iCh = to
        var iI = isolates.size
        while (iCh > from) {
            var sameDir = true
            var isNum = false
            if (iI == 0 || iCh > isolates[iI - 1].to) {
                val next = types[iCh - 1]
                if (next != ourType) {
                    sameDir = false
                    isNum = next == T_AN
                }
            }
            val recurse: MutableList<Isolate>? = if (!sameDir &&
                ourType == T_L
            ) {
                mutableListOf()
            } else {
                null
            }
            val localLevel = if (sameDir) level else level + 1
            var iScan = iCh
            run@ while (true) {
                if (iI > 0 && iScan == isolates[iI - 1].to) {
                    if (isNum) break@run
                    val iso = isolates[--iI]
                    if (!sameDir) {
                        var upto = iso.from
                        var jI = iI
                        while (true) {
                            if (upto == from) break@run
                            if (jI > 0 && isolates[jI - 1].to == upto) {
                                upto = isolates[--jI].from
                            } else if (types[upto - 1] == ourType) {
                                break@run
                            } else {
                                break
                            }
                        }
                    }
                    if (recurse != null) {
                        recurse.add(iso)
                    } else {
                        if (iso.to < iCh) order.add(BidiSpan(iso.to, iCh, localLevel))
                        val dirSwap = (iso.direction == Direction.LTR) != (localLevel % 2 == 0)
                        computeSectionOrder(
                            line,
                            if (dirSwap) level + 1 else level,
                            baseLevel,
                            iso.inner,
                            iso.from,
                            iso.to,
                            order
                        )
                        iCh = iso.from
                    }
                    iScan = iso.from
                } else if (iScan == from ||
                    (if (sameDir) types[iScan - 1] != ourType else types[iScan - 1] == ourType)
                ) {
                    break
                } else {
                    iScan--
                }
            }
            if (recurse != null) {
                emitSpans(line, iScan, iCh, level + 1, baseLevel, recurse, order)
            } else if (iScan < iCh) {
                order.add(BidiSpan(iScan, iCh, localLevel))
            }
            iCh = iScan
        }
    }
}

private fun BidiState.computeSectionOrder(
    line: String,
    level: Int,
    baseLevel: Int,
    isolates: List<Isolate>,
    from: Int,
    to: Int,
    order: MutableList<BidiSpan>
) {
    val outerType = if (level % 2 != 0) T_R else T_L
    computeCharTypes(line, from, to, isolates, outerType)
    processBracketPairs(line, from, to, isolates, outerType)
    processNeutrals(from, to, isolates, outerType)
    emitSpans(line, from, to, level, baseLevel, isolates, order)
}

/**
 * The bidi spans of [line] laid out in [direction], in **visual** order (left to right), as
 * upstream's `computeOrder` returns them.
 */
internal fun computeOrder(
    line: String,
    direction: Direction,
    isolates: List<Isolate> = emptyList()
): List<BidiSpan> {
    if (line.isEmpty()) return listOf(BidiSpan(0, 0, if (direction == Direction.RTL) 1 else 0))
    if (direction == Direction.LTR && isolates.isEmpty() && !BidiRE.containsMatchIn(line)) {
        return listOf(BidiSpan(0, line.length, 0))
    }
    val order = mutableListOf<BidiSpan>()
    val level = if (direction == Direction.LTR) 0 else 1
    BidiState(line.length).computeSectionOrder(line, level, level, isolates, 0, line.length, order)
    return order
}

/** The direction of the first strong character in [text] between [from] and [to], or LTR. */
internal fun autoDirection(text: String, from: Int, to: Int): Direction {
    for (i in from until to) {
        val type = charType(text[i].code)
        if (type == T_L) return Direction.LTR
        if (type == T_R || type == T_AL) return Direction.RTL
    }
    return Direction.LTR
}
