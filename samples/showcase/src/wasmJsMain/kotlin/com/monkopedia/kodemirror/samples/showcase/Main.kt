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
package com.monkopedia.kodemirror.samples.showcase

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlin.JsFun
import kotlinx.browser.document

@JsFun("() => new URLSearchParams(window.location.search).get('test') || ''")
private external fun getTestParam(): String

@JsFun("() => new URLSearchParams(window.location.search).get('demo') || ''")
private external fun getDemoParam(): String

@JsFun("() => new URLSearchParams(window.location.search).get('theme') || ''")
private external fun getThemeParam(): String

@JsFun("(cb) => document.fonts.ready.then(() => cb())")
private external fun onFontsReady(callback: () -> Unit)

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val themeParam = getThemeParam()
    onFontsReady {
        val body = document.body ?: return@onFontsReady
        ComposeViewport(body) {
            val colorScheme = remember {
                if (themeParam == "default" || themeParam == "solarizedlight") {
                    lightColorScheme()
                } else {
                    darkColorScheme()
                }
            }
            MaterialTheme(colorScheme = colorScheme) {
                val demoParam = getDemoParam()
                when {
                    getTestParam() == "true" -> TestEditorPage()
                    getTestParam() == "completion" -> CompletionTestEditorPage()
                    getTestParam() == "vim" -> VimTestEditorPage()
                    themeParam.isNotEmpty() -> ThemeTestPage(themeParam)
                    demoParam.isNotEmpty() -> EmbeddedDemo(demoParam)
                    else -> ShowcaseApp()
                }
            }
        }
    }
}
