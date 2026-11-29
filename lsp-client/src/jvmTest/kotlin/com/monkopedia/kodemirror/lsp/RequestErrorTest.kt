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

import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.exceptionSink
import com.monkopedia.lsp.BooleanOr
import com.monkopedia.lsp.InitializeParams
import com.monkopedia.lsp.InitializeResult
import com.monkopedia.lsp.LanguageServer
import com.monkopedia.lsp.RenameParams
import com.monkopedia.lsp.ServerCapabilities
import com.monkopedia.lsp.SignatureHelp
import com.monkopedia.lsp.SignatureHelpContext
import com.monkopedia.lsp.SignatureHelpOptions
import com.monkopedia.lsp.SignatureHelpParams
import com.monkopedia.lsp.SignatureHelpTriggerKind
import com.monkopedia.lsp.WorkspaceEdit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * A request that fails is reported, not dropped, and leaves the editor as it was
 * (#238). Upstream `@codemirror/lsp-client` 6.3.1 passes the failure of a command
 * the user ran to `LSPPlugin.reportError`; the port passes it to
 * [LSPClientConfig.onRequestError], or logs it when that is null.
 */
class RequestErrorTest {
    private val logged = mutableListOf<Throwable>()
    private val reported = mutableListOf<LSPRequestException>()

    private fun client(
        method: String,
        report: Boolean = false,
        initialize: Boolean = true,
        wrap: (LanguageServer) -> LanguageServer = { it }
    ): LSPClient {
        val fixture = TestLanguageServer(
            capabilities = ServerCapabilities(
                documentFormattingProvider = BooleanOr.BooleanValue(true),
                definitionProvider = BooleanOr.BooleanValue(true),
                referencesProvider = BooleanOr.BooleanValue(true),
                renameProvider = BooleanOr.BooleanValue(true),
                hoverProvider = BooleanOr.BooleanValue(true),
                signatureHelpProvider = SignatureHelpOptions()
            ),
            throwingMethods = setOf(method)
        )
        val config = LSPClientConfig(onRequestError = if (report) ({ reported += it }) else null)
        val client = LSPClient(wrap(fixture.server), config)
        if (initialize) runBlocking { client.initialize() }
        return client
    }

    private class TestSession(state: EditorState) : EditorSession by EditorSession(state) {
        override val coroutineScope = CoroutineScope(Dispatchers.Unconfined)
    }

    private fun session(client: LSPClient, extension: Extension): EditorSession {
        val state = EditorState.create(
            EditorStateConfig(
                doc = TEXT.asDoc(),
                extensions = ExtensionList(listOf(extension, exceptionSink.of { logged += it }))
            )
        )
        return TestSession(state).also { client.workspace.openFile(URI, "kotlin", it) }
    }

    private fun LSPClient.finish() = runBlocking {
        withTimeout(5000) { scope.coroutineContext.job.children.forEach { it.join() } }
    }

    /** Run [command] against a server whose [method] fails, and return what was logged. */
    private fun failing(
        method: String,
        extension: (LSPClient) -> Extension,
        report: Boolean = false,
        command: (EditorSession) -> Unit
    ): EditorSession {
        val client = client(method, report)
        val session = session(client, extension(client))
        command(session)
        client.finish()
        assertEquals(TEXT, session.state.doc.toString())
        return session
    }

    private fun assertLogged(message: String) {
        val error = logged.single() as LSPRequestException
        assertEquals("$message: Broken Pipe", error.message)
        assertEquals(URI, error.uri)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun aFailedFormatIsLogged() {
        failing("textDocumentFormatting", { formatDocumentExtension(it, URI) }) {
            formatDocument(it)
        }
        assertLogged("Formatting request failed")
    }

    @Test
    fun aFailedDefinitionIsLogged() {
        failing("textDocumentDefinition", { definitionJumps(it, URI) }) { jumpToDefinition(it) }
        assertLogged("Find definition failed")
    }

    @Test
    fun aFailedReferencesRequestIsLogged() {
        failing("textDocumentReferences", { findReferencesExtension(it, URI) }) {
            findReferences(it)
        }
        assertLogged("Finding references failed")
    }

    @Test
    fun aFailedRenameIsLogged() {
        failing("textDocumentRename", { renameSymbolExtension(it, URI, false) }) {
            confirmRename(it, RenameState(4, 7, "foo"), "bar")
        }
        assertLogged("Rename request failed")
    }

    @Test
    fun anInvokedSignatureHelpFailureIsLogged() {
        failing("textDocumentSignatureHelp", { signatureHelp(it, URI) }) {
            SignatureHelpPlugin(it).startRequest(context(SignatureHelpTriggerKind.INVOKED))
        }
        assertLogged("Signature request failed")
    }

    @Test
    fun aFailureGoesToOnRequestErrorWhenItIsSet() {
        failing("textDocumentRename", { renameSymbolExtension(it, URI, false) }, report = true) {
            confirmRename(it, RenameState(4, 7, "foo"), "bar")
        }

        assertEquals("Rename request failed: Broken Pipe", reported.single().message)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun anAutomaticSignatureHelpFailureIsOnlyLogged() {
        // Upstream reports only an invoked request's failure; others go to the console.
        failing("textDocumentSignatureHelp", { signatureHelp(it, URI) }, report = true) {
            SignatureHelpPlugin(
                it
            ).startRequest(context(SignatureHelpTriggerKind.TRIGGER_CHARACTER))
        }

        assertLogged("Signature request failed")
    }

    @Test
    fun aFailedHoverReachesTheHoverPlugin() {
        val client = client("textDocumentHover", report = true)
        val session = session(client, ExtensionList(emptyList()))
        // `:view`'s hover plugin logs what its source throws, as upstream's does.
        assertFailsWith<RuntimeException> {
            runBlocking { serverHoverSource(client, URI)(session, 5) }
        }
        assertTrue(reported.isEmpty())
    }

    @Test
    fun aCommandStillWorksAfterAFailure() {
        val client = client("textDocumentRename")
        val session = session(client, renameSymbolExtension(client, URI, false))
        repeat(2) {
            confirmRename(session, RenameState(4, 7, "foo"), "bar")
            client.finish()
        }

        assertEquals(2, logged.size)
    }

    @Test
    fun aFailedDidOpenIsLogged() {
        val client = client("textDocumentDidOpen", report = true)
        val session = session(client, ExtensionList(emptyList()))
        LSPPlugin(session, client, URI, "kotlin")

        // A notification, not a request: logged, never passed to onRequestError.
        assertEquals("Broken Pipe", logged.single().message)
        assertTrue(reported.isEmpty())
    }

    // --- cancellation is not a failure ---

    /** Never answers, so a request on it stays in flight until cancelled. */
    private val never = CompletableDeferred<Nothing>()

    @Test
    fun aCancelledRenameIsNeitherReportedNorLogged() {
        val client = client("none", report = true) { server ->
            object : LanguageServer by server {
                override suspend fun textDocumentRename(params: RenameParams): WorkspaceEdit =
                    never.await()
            }
        }
        val session = session(client, renameSymbolExtension(client, URI, false))
        confirmRename(session, RenameState(4, 7, "foo"), "bar")
        client.scope.coroutineContext.job.children.forEach { it.cancel() }
        client.finish()

        assertTrue(reported.isEmpty())
        assertTrue(logged.isEmpty())
    }

    @Test
    fun destroyingThePluginDuringTheHandshakeLogsNothing() {
        val client = client("none", initialize = false) { server ->
            object : LanguageServer by server {
                override suspend fun initialize(params: InitializeParams): InitializeResult =
                    never.await()
            }
        }
        val session = session(client, ExtensionList(emptyList()))
        val plugin = LSPPlugin(session, client, URI, "kotlin")
        plugin.destroy()
        client.finish()

        assertTrue(logged.isEmpty())
    }

    @Test
    fun aSupersededInvokedSignatureRequestIsNotReported() {
        var calls = 0
        val client = client("none", report = true) { server ->
            object : LanguageServer by server {
                override suspend fun textDocumentSignatureHelp(
                    params: SignatureHelpParams
                ): SignatureHelp? = if (calls++ == 0) never.await() else null
            }
        }
        val session = session(client, signatureHelp(client, URI))
        val plugin = SignatureHelpPlugin(session)
        plugin.startRequest(context(SignatureHelpTriggerKind.INVOKED))
        // The second request cancels the first, which is still waiting on the server.
        plugin.startRequest(context(SignatureHelpTriggerKind.INVOKED))

        assertEquals(2, calls)
        assertTrue(reported.isEmpty())
        assertTrue(logged.isEmpty())
    }

    private fun context(kind: SignatureHelpTriggerKind) =
        SignatureHelpContext(triggerKind = kind, isRetrigger = false, triggerCharacter = "(")

    private companion object {
        const val URI = "file:///a.kt"
        const val TEXT = "val foo = f(1)"
    }
}
