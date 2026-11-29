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

import java.lang.reflect.Method

/**
 * Android's platform ICU word iterator (`android.icu.text.BreakIterator.getWordInstance()`,
 * API 24+), reached by reflection because this source set is shared with the desktop JVM.
 *
 * The desktop JVM has no segmenter: the JDK's `java.text.BreakIterator` does not split Chinese
 * (`中文分词测试` is one word, where V8 gives 0,2,4), and ICU4J was ruled out (#615). Subword
 * motion therefore takes upstream's no-`Intl.Segmenter` path there.
 */
private class IcuWordIterator(cls: Class<*>) {
    private val factory: Method = cls.getMethod("getWordInstance")
    private val setText: Method = cls.getMethod("setText", String::class.java)
    private val first: Method = cls.getMethod("first")
    private val next: Method = cls.getMethod("next")

    fun starts(text: String): List<Int> {
        val iterator = factory.invoke(null)
        setText.invoke(iterator, text)
        // The boundaries are the segment starts followed by the end; BreakIterator.DONE is -1.
        val starts = mutableListOf<Int>()
        var b = first.invoke(iterator) as Int
        while (b != -1 && b < text.length) {
            starts.add(b)
            b = next.invoke(iterator) as Int
        }
        return starts
    }
}

/**
 * The ICU iterator, if this runtime has a working one. On Android's unit-test classpath the class
 * resolves to the android.jar stub, whose methods throw "Stub!" (wrapped in an
 * InvocationTargetException), so the iterator is probed once here and dropped if it fails.
 */
private val icuWordIterator: IcuWordIterator? by lazy {
    try {
        IcuWordIterator(Class.forName("android.icu.text.BreakIterator")).also { it.starts("a b") }
    } catch (_: ReflectiveOperationException) {
        null
    } catch (_: RuntimeException) {
        null
    } catch (_: LinkageError) {
        null
    }
}

internal actual fun segmentWords(text: String): List<Int>? = icuWordIterator?.starts(text)
