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
package com.monkopedia.kodemirror.state

// These are filled with ranges (rangeFrom[i] up to but not including
// rangeTo[i]) of code points that count as extending characters.
private val extendRanges: Pair<IntArray, IntArray> by lazy {
    // Compressed representation of the Grapheme_Cluster_Break=Extend
    // information from
    // http://www.unicode.org/Public/17.0.0/ucd/auxiliary/GraphemeBreakProperty.txt,
    // as @marijn/find-cluster-break 1.0.4 has it (#405).
    // Each pair of elements represents a range, as an offset from the
    // previous range and a length. Numbers are in base-36, with the
    // empty string being a shorthand for 1.
    //
    // Deliberate deviation: the final four numbers are not in 1.0.4. They are 1.0.2's plane-14
    // ranges, the tag characters U+E0020..E007F and the variation selectors U+E0100..E01EF.
    // 1.0.4's build script only scans code points below U+30000, so it lost them, which splits
    // subdivision flags such as England's (black flag + tags + cancel tag) into one cluster per
    // tag. Both ranges are Extend in Unicode 17.
    val data =
        "lc,34,7n,7,7b,19,,,,2,,2,,,20,b,1c,l,g,,2t,7,2,6,2,2,,4,z,,u,r" +
            ",2j,b,1m,9,9,,o,4,,9,,3,,5,17,3,1n,9,16,o,,x,1i,3,,i,,7,a,2,t," +
            "3,1k,,,7,2,2,2,3,9,,a,2,q,,2,3,1k,,,5,4,2,2,3,3,,u,2,3,,b,3,1k" +
            ",,,8,,3,,3,k,2,m,6,,3,1k,,,7,2,2,2,3,7,3,a,2,u,,1n,5,3,3,,4,9," +
            ",14,5,1j,,,7,,3,,4,7,2,b,2,t,3,1k,,,7,,3,,4,7,2,b,2,f,,c,4,1j," +
            "2,,7,,3,,4,9,,a,2,t,3,1y,,4,6,,,,8,i,2,1p,,,8,c,8,2q,,,a,b,7,2" +
            "1,2,r,,,,,,4,2,1d,k,,2,5,b,,10,9,,2u,b,,6,n,4,4,3,g,4,d,,,3,6," +
            ",f,,jj,3,qa,4,s,3,t,2,u,2,1s,w,9,,19,3,,,39,2,y,,3a,c,4,c,63,5" +
            ",1l,a,,,,,2,o,2,,1c,1a,2,c,k,5,1b,h,12,9,c,3,u,d,1k,e,1c,k,48," +
            "3,,l,4,,6,,2,3,5i,1s,ek,,5f,x,2da,3,3x,,2o,w,fe,6,2x,2,n9w,4,," +
            "a,w,2,28,2,7k,,3,,4,,n,5,4,,2b,2,1e,i,q,i,d,,12,8,p,d,18,4,1b," +
            "e,10,,1v,e,c,,8,2,1a,,1f,,,3,2,2,5,2,,,15,5,5,2,6k,8,,2,fn4,,k" +
            "h,g,g,g,a6,2,gt,,6a,,45,5,1ae,3,,2,5,4,14,3,4,,4l,2,fx,4,1t,5," +
            "8t,2,25,6,1y,b,1d,4,3e,3,1h,f,15,,2,2,a,4,19,b,7,,1p,3,10,e,g," +
            "2,18,,c,3,1c,e,8,4,,2,2k,c,6,,2,,4d,c,l,4,1j,2,,7,2,2,2,3,9,,a" +
            ",2,2,7,3,5,1v,9,,,2,,,4,,5,,,e,2,2a,i,n,,29,k,6j,7,2,9,r,2,2a," +
            "h,2y,d,2t,3,2,a,74,f,6t,6,,2,2,4,,,,2,3x,7,2,7,3,,s,a,14,7,,4," +
            "8,,9,b,1a,g,5i,8,5j,8,,8,2a,m,,e,3e,6,3,,,2,,7,,,1u,5,,2,,5,9n" +
            ",4,9,2,,,1c,7,3,5,n,,44l,,6,f,8ug,i,1xc,5,1n,7,t4,,,1j,7,4,29," +
            ",b,2,f57,2,3mp,1a,2,n,f2,5,3,6,8,8,2,7,u,4,44,3,1iz,1j,4,1e,8," +
            ",e,,m,5,,f,11s,7,,h,2,7,,2,,5,2s,,4g,7,af,,1p,4,e4,4,72,2,6r,," +
            "2,,7,2,5,,d6,7,31,7,240,5,gx7k,2o,3k,6o"
    val numbers = data.split(",").map { s ->
        if (s.isEmpty()) 1 else s.toInt(36)
    }
    val fromList = mutableListOf<Int>()
    val toList = mutableListOf<Int>()
    var n = 0
    for (i in numbers.indices) {
        n += numbers[i]
        if (i % 2 == 0) fromList.add(n) else toList.add(n)
    }
    fromList.toIntArray() to toList.toIntArray()
}

/**
 * Query whether the given character has a Grapheme_Cluster_Break
 * value of Extend in Unicode.
 */
fun isExtendingChar(code: Int): Boolean {
    if (code < 768) return false
    val (rangeFrom, rangeTo) = extendRanges
    var from = 0
    var to = rangeFrom.size
    while (true) {
        val mid = (from + to) ushr 1
        if (code < rangeFrom[mid]) {
            to = mid
        } else if (code >= rangeTo[mid]) {
            from = mid + 1
        } else {
            return true
        }
        if (from == to) return false
    }
}

private fun isRegionalIndicator(code: Int): Boolean = code in 0x1F1E6..0x1F1FF

private const val ZWJ = 0x200D

/**
 * Returns a next grapheme cluster break _after_ (not equal to)
 * [pos], if [forward] is true, or before otherwise. Returns [pos]
 * itself if no further cluster break is available in the string.
 * Moves across surrogate pairs, extending characters (when
 * [includeExtending] is true), characters joined with zero-width
 * joiners, and flag emoji.
 */
fun findClusterBreak(
    str: String,
    pos: Int,
    forward: Boolean = true,
    includeExtending: Boolean = true
): Int = if (forward) {
    nextClusterBreak(str, pos, includeExtending)
} else {
    prevClusterBreak(str, pos, includeExtending)
}

private fun nextClusterBreak(str: String, pos: Int, includeExtending: Boolean): Int {
    if (pos == str.length) return pos
    // If pos is in the middle of a surrogate pair, move to its start
    @Suppress("NAME_SHADOWING")
    var pos = pos
    if (pos > 0 &&
        isSurrogateLow(str[pos].code) &&
        isSurrogateHigh(str[pos - 1].code)
    ) {
        pos--
    }
    var prev = codePointAt(str, pos)
    pos += codePointSize(prev)
    while (pos < str.length) {
        val next = codePointAt(str, pos)
        if (prev == ZWJ ||
            next == ZWJ ||
            (includeExtending && isExtendingChar(next))
        ) {
            pos += codePointSize(next)
            prev = next
        } else if (isRegionalIndicator(next)) {
            var countBefore = 0
            var i = pos - 2
            while (i >= 0 && isRegionalIndicator(codePointAt(str, i))) {
                countBefore++
                i -= 2
            }
            if (countBefore % 2 == 0) {
                break
            } else {
                pos += 2
            }
        } else {
            break
        }
    }
    return pos
}

private fun prevClusterBreak(str: String, pos: Int, includeExtending: Boolean): Int {
    // Port of upstream: each probe scans forward only to the first break after pos - 2, so
    // this costs O(1) for ordinary text and grows only with the length of the cluster at pos.
    // A fixed lookback window (#10) returned a mid-cluster position for clusters longer than
    // the window (#384).
    var p = pos
    while (p > 1) {
        val found = nextClusterBreak(str, p - 2, includeExtending)
        if (found < p) return found
        p--
    }
    return 0
}

internal fun isSurrogateLow(ch: Int): Boolean = ch in 0xDC00..0xDFFF

internal fun isSurrogateHigh(ch: Int): Boolean = ch in 0xD800..0xDBFF

/**
 * Find the code point at the given position in a string (like the
 * [codePointAt](https://developer.mozilla.org/en-US/docs/Web/JavaScript/
 * Reference/Global_Objects/String/codePointAt)
 * string method).
 */
fun codePointAt(str: String, pos: Int): Int {
    val code0 = str[pos].code
    if (!isSurrogateHigh(code0) || pos + 1 == str.length) return code0
    val code1 = str[pos + 1].code
    if (!isSurrogateLow(code1)) return code0
    return ((code0 - 0xD800) shl 10) + (code1 - 0xDC00) + 0x10000
}

/**
 * Given a Unicode codepoint, return the Kotlin string that
 * represents it (like
 * [String.fromCodePoint](https://developer.mozilla.org/en-US/docs/
 * Web/JavaScript/Reference/Global_Objects/String/fromCodePoint)).
 */
fun fromCodePoint(code: Int): String {
    if (code <= 0xFFFF) return code.toChar().toString()
    val adjusted = code - 0x10000
    return buildString {
        append(((adjusted shr 10) + 0xD800).toChar())
        append(((adjusted and 1023) + 0xDC00).toChar())
    }
}

/**
 * The amount of positions a character takes up in a Kotlin string.
 */
fun codePointSize(code: Int): Int = if (code < 0x10000) 1 else 2
