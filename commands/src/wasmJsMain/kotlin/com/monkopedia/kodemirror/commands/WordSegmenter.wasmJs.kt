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
package com.monkopedia.kodemirror.commands

// Upstream's own segmenter: the browser's Intl.Segmenter with word granularity. The indices come
// back comma-joined; an empty string means the runtime has no Intl.Segmenter.
private fun intlSegmentIndices(text: String): String = js(
    """(typeof Intl != "undefined" && Intl.Segmenter)
        ? Array.from(new Intl.Segmenter(undefined, { granularity: "word" }).segment(text), s => s.index).join(",")
        : "" """
)

internal actual fun segmentWords(text: String): List<Int>? {
    val joined = intlSegmentIndices(text)
    if (joined.isEmpty()) return null
    return joined.split(",").map { it.toInt() }
}
