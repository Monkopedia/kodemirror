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

import kotlin.test.Test
import kotlin.test.assertNull

/**
 * On the Android unit-test classpath `android.icu.text.BreakIterator` is the android.jar stub,
 * whose methods throw "Stub!". segmentWords must treat that as no segmenter (#615) and take
 * upstream's no-Intl.Segmenter path, not throw.
 */
class WordSegmenterAndroidUnitTest {
    @Test
    fun stubIcuMeansNoSegmenter() {
        assertNull(segmentWords("中文分词测试"))
    }
}
