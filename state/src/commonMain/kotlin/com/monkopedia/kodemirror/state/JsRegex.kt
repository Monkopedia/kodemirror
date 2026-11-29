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

/**
 * The characters JavaScript's `\s` matches, as the body of a character class: `\t`-`\r`,
 * space, U+00A0, U+1680, U+2000-U+200A, U+2028, U+2029, U+202F, U+205F, U+3000 and U+FEFF.
 * The Kotlin string escapes put the characters themselves into the pattern, so every platform's
 * regex engine reads them the same.
 */
private const val JS_SPACE_CLASS =
    "\\t-\\r \u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000\ufeff"

/**
 * Rewrite [pattern], written with JavaScript regex semantics for `\s` and `\S`, so Kotlin's
 * engine matches the same characters. Kotlin's `\s` is ASCII-only on every platform, while
 * JavaScript's also matches Unicode spaces such as U+00A0 and U+2028 (#483).
 *
 * `\s` becomes the JavaScript whitespace class and `\S` its complement. Inside a character class,
 * `\s` contributes the same characters. A class holding both `\s` and `\S` (the `[\s\S]` "any
 * character" idiom) matches everything on every engine and is kept as written. `\S` inside a
 * class without `\s` cannot be expressed portably and is rejected.
 *
 * An unescaped `.` outside a class becomes "anything but a JavaScript line terminator" (`\n`,
 * `\r`, U+2028, U+2029): Kotlin's `.` also excludes U+0085, which JavaScript's matches (#600).
 */
fun jsRegexPattern(pattern: String): String = jsRegexPattern(pattern, dotAll = false)

/** The JavaScript `.`: anything but a line terminator. */
private const val JS_DOT = "[^\\n\\r\u2028\u2029]"

private fun jsRegexPattern(pattern: String, dotAll: Boolean): String {
    if (!pattern.contains("\\s") &&
        !pattern.contains("\\S") &&
        (dotAll || !pattern.contains('.'))
    ) {
        return pattern
    }
    val out = StringBuilder(pattern.length + 32)
    var i = 0
    while (i < pattern.length) {
        val ch = pattern[i]
        when {
            ch == '\\' && i + 1 < pattern.length -> {
                when (pattern[i + 1]) {
                    's' -> out.append('[').append(JS_SPACE_CLASS).append(']')
                    'S' -> out.append("[^").append(JS_SPACE_CLASS).append(']')
                    else -> out.append(ch).append(pattern[i + 1])
                }
                i += 2
            }
            ch == '.' && !dotAll -> {
                out.append(JS_DOT)
                i++
            }
            ch == '[' -> {
                val end = classEnd(pattern, i)
                out.append(rewriteClass(pattern.substring(i, end)))
                i = end
            }
            else -> {
                out.append(ch)
                i++
            }
        }
    }
    return out.toString()
}

/** The index just past the character class starting at [start] (a `[`). */
private fun classEnd(pattern: String, start: Int): Int {
    var i = start + 1
    if (i < pattern.length && pattern[i] == '^') i++
    while (i < pattern.length) {
        when (pattern[i]) {
            '\\' -> i += 2
            ']' -> return i + 1
            else -> i++
        }
    }
    return pattern.length
}

private fun rewriteClass(cls: String): String {
    var hasSpace = false
    var hasNonSpace = false
    var i = 1
    while (i < cls.length) {
        if (cls[i] == '\\' && i + 1 < cls.length) {
            if (cls[i + 1] == 's') hasSpace = true
            if (cls[i + 1] == 'S') hasNonSpace = true
            i += 2
        } else {
            i++
        }
    }
    if (hasNonSpace) {
        require(hasSpace) { "\\S inside a character class is not supported: $cls" }
        return cls
    }
    if (!hasSpace) return cls
    val out = StringBuilder(cls.length + 24)
    i = 0
    while (i < cls.length) {
        if (cls[i] == '\\' && i + 1 < cls.length) {
            if (cls[i + 1] == 's') out.append(JS_SPACE_CLASS) else out.append(cls, i, i + 2)
            i += 2
        } else {
            out.append(cls[i])
            i++
        }
    }
    return out.toString()
}

/** A [Regex] for [pattern] with JavaScript's `\s`/`\S` semantics; see [jsRegexPattern]. */
fun jsRegex(pattern: String): Regex = Regex(jsRegexPattern(pattern))

/** A [Regex] for [pattern] with JavaScript's `\s`/`\S` semantics; see [jsRegexPattern]. */
fun jsRegex(pattern: String, option: RegexOption): Regex =
    Regex(jsRegexPattern(pattern, option.isDotMatchesAll()), option)

/** A [Regex] for [pattern] with JavaScript's `\s`/`\S` semantics; see [jsRegexPattern]. */
fun jsRegex(pattern: String, options: Set<RegexOption>): Regex =
    Regex(jsRegexPattern(pattern, options.any { it.isDotMatchesAll() }), options)

/**
 * `RegexOption.DOT_MATCHES_ALL` exists only on the JVM, so common code can't name it. A JVM
 * caller can still pass it, and then `.` keeps Kotlin's dot-all meaning (#600).
 */
private fun RegexOption.isDotMatchesAll(): Boolean = name == "DOT_MATCHES_ALL"
