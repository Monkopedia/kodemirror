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
package com.monkopedia.kodemirror.lsp

import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.hasHoverTooltips
import com.monkopedia.kodemirror.view.hostViewPlugins
import com.monkopedia.lsp.BooleanOr
import com.monkopedia.lsp.Hover
import com.monkopedia.lsp.HoverContents
import com.monkopedia.lsp.HoverParams
import com.monkopedia.lsp.LanguageServer
import com.monkopedia.lsp.ServerCapabilities
import com.monkopedia.lsp.markdown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * [serverHover] end to end through `:view`'s hosted hover plugin: a shown LSP hover hides on
 * a document change and not on a selection change, as upstream's
 * `hideOn: tr => tr.docChanged` does (#603). Adapted from the #644 reviewer's probe.
 */
class ServerHoverPluginTest {
    private fun hoverAfter(spec: TransactionSpec): Boolean = runBlocking {
        val fixture = TestLanguageServer(
            capabilities = ServerCapabilities(hoverProvider = BooleanOr.BooleanValue(true))
        )
        val server = object : LanguageServer by fixture.server {
            override suspend fun textDocumentHover(params: HoverParams): Hover =
                Hover(contents = HoverContents.markdown("doc"))
        }
        val client = LSPClient(server).also { it.initialize() }
        val session = EditorSession(
            EditorState.create(
                EditorStateConfig(
                    doc = "val foo = 1".asDoc(),
                    extensions = serverHover(client, URI, hoverTime = 0)
                )
            )
        )
        hostViewPlugins(session, CoroutineScope(Dispatchers.Unconfined)).use {
            hoverAt(session, 5)
            withTimeout(5000) { while (!hasHoverTooltips(session)) delay(10) }
            session.dispatch(spec)
            hasHoverTooltips(session)
        }
    }

    /**
     * Rest the pointer at [pos]. The hover plugin and its host are internal to `:view`, so
     * this reaches them by reflection; their JVM names carry the `$view` suffix.
     */
    private fun hoverAt(session: EditorSession, pos: Int) {
        fun Any.call(prefix: String, vararg args: Any): Any? =
            javaClass.methods.first { it.name.startsWith(prefix) }.invoke(this, *args)
        val host = session.call("getPluginHost")!!
        val plugin = (host.call("collectHoverPlugins") as List<*>).single()!!
        plugin.call("updateHoverAtPos", pos)
    }

    @Test
    fun aDocChangeHidesTheHover() {
        val insert = ChangeSpec.Single(DocPos(0), insert = InsertContent.StringContent("x"))
        assertFalse(hoverAfter(TransactionSpec(changes = insert)))
    }

    @Test
    fun aSelectionChangeKeepsTheHover() {
        val select = TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(1)))
        assertEquals(true, hoverAfter(select))
    }

    private companion object {
        const val URI = "file:///a.kt"
    }
}
