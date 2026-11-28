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

import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.logException
import com.monkopedia.lsp.ClientCapabilities
import com.monkopedia.lsp.InitializeParams
import com.monkopedia.lsp.InitializeParamsClientInfo
import com.monkopedia.lsp.InitializeResult
import com.monkopedia.lsp.InitializedParams
import com.monkopedia.lsp.LanguageClient
import com.monkopedia.lsp.LanguageServer
import com.monkopedia.lsp.ServerCapabilities
import com.monkopedia.lsp.WorkspaceFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Configuration for an [LSPClient].
 *
 * Mirrors the shape of upstream `@codemirror/lsp-client`'s `LSPClientConfig`,
 * but omits the transport-level options (the JSON-RPC connection is replaced by
 * a directly-provided [LanguageServer], see [LSPClient]).
 *
 * @param rootUri The root URI of the workspace, sent during `initialize`.
 * @param workspaceFolders The workspace folders to advertise to the server.
 * @param clientInfo Optional client name/version reported to the server.
 * @param capabilities The [ClientCapabilities] advertised during `initialize`.
 * @param initializationOptions Optional server-specific initialization options.
 * @param createWorkspace Factory used to build the [Workspace] managed by the
 *   client. Defaults to a single-file workspace.
 * @param onRequestError Called when a request the user asked for fails: go to
 *   definition (and its siblings), find references, rename, format, or signature
 *   help invoked explicitly. These are the failures upstream reports with
 *   `LSPPlugin.reportError`, which shows them in the editor. When null, the
 *   default, they are logged with
 *   [logException][com.monkopedia.kodemirror.view.logException] on the requesting
 *   editor, so its [exceptionSink][com.monkopedia.kodemirror.view.exceptionSink]
 *   sees them. Failures of requests made in the background (hover, completion,
 *   automatic signature help) are always logged that way, as upstream leaves
 *   them to the console. Called on whichever thread the request ran on.
 */
data class LSPClientConfig(
    val rootUri: String? = null,
    val workspaceFolders: List<WorkspaceFolder>? = null,
    val clientInfo: InitializeParamsClientInfo? = DEFAULT_CLIENT_INFO,
    val capabilities: ClientCapabilities = ClientCapabilities(),
    val initializationOptions: com.monkopedia.lsp.LSPAny? = null,
    val createWorkspace: (LSPClient) -> Workspace = { client -> Workspace(client) },
    val onRequestError: ((LSPRequestException) -> Unit)? = null
) {
    companion object {
        /** Default client info reported to language servers. */
        val DEFAULT_CLIENT_INFO: InitializeParamsClientInfo =
            InitializeParamsClientInfo(name = "kodemirror-lsp-client")
    }
}

/**
 * A client that connects a kodemirror editor to a language server.
 *
 * **Deviation from upstream:** upstream `@codemirror/lsp-client` owns the
 * JSON-RPC `Transport` and serializes/deserializes LSP messages itself. In
 * kodemirror the consumer instead *provides* a [LanguageServer] — the typed
 * suspend interface from `com.monkopedia.lsp` — and this client simply wraps it.
 * That means transport, framing and JSON-RPC concerns live entirely in the
 * provided [LanguageServer] implementation (e.g. backed by `lsp-ksrpc`), and
 * this class focuses on lifecycle (`initialize`/`initialized`/`shutdown`) and
 * exposing typed suspend calls plus [serverCapabilities].
 *
 * @param server The language server implementation supplied by the consumer.
 * @param config Client configuration. See [LSPClientConfig].
 */
class LSPClient(val server: LanguageServer, val config: LSPClientConfig = LSPClientConfig()) {
    private val initMutex = Mutex()
    private val syncMutex = Mutex()

    /**
     * Client-lifetime coroutine scope, used for work that must outlive any
     * single editor session (e.g. sending `textDocument/didClose` as a plugin
     * tears down its own scope).
     */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob())

    /** The full result of the `initialize` request, or null until initialized. */
    var initializeResult: InitializeResult? = null
        private set

    /** The [Workspace] managed by this client. */
    val workspace: Workspace = config.createWorkspace(this)

    /**
     * The [LanguageClient] the consumer registers as the client side of their
     * transport (e.g. ksrpc's `connectAsLspClient`).
     *
     * **Deviation from upstream:** as with [server], the transport lives in the
     * consumer's code rather than in this module. By handing the consumer this
     * [LanguageClient], server→client notifications — most importantly
     * `textDocument/publishDiagnostics` — are routed back into the editor: the
     * handler resolves the file/session via the [workspace] and pushes
     * diagnostics into `:lint` (see [serverDiagnostics]). Other server→client
     * methods have spec-safe defaults until later feature issues fill them in.
     */
    val languageClient: LanguageClient = LSPLanguageClient(this)

    /**
     * The capabilities reported by the server during [initialize], or null if
     * the client has not been initialized yet.
     */
    val serverCapabilities: ServerCapabilities?
        get() = initializeResult?.capabilities

    /** Whether [initialize] has completed successfully. */
    val isInitialized: Boolean
        get() = initializeResult != null

    /**
     * Perform the LSP `initialize` / `initialized` handshake.
     *
     * Idempotent: if the client is already initialized this returns the cached
     * [InitializeResult] without contacting the server again.
     */
    suspend fun initialize(): InitializeResult = initMutex.withLock {
        initializeResult?.let { return it }
        val params = InitializeParams(
            processId = null,
            clientInfo = config.clientInfo,
            rootUri = config.rootUri,
            capabilities = config.capabilities,
            initializationOptions = config.initializationOptions,
            workspaceFolders = config.workspaceFolders
        )
        val result = server.initialize(params)
        initializeResult = result
        server.initialized(InitializedParams())
        result
    }

    /**
     * Changes [takeChanges] has taken from the [workspace] but not yet sent, oldest
     * first. A channel, so it can be filled on the thread that edits the documents
     * and drained by whichever coroutine sends.
     */
    private val unsentChanges = Channel<WorkspaceFileUpdate>(Channel.UNLIMITED)

    /** How many updates [takeChanges] has queued, ever. */
    private var takenChanges = 0L

    /** How many queued updates have been taken off to send. Guarded by [syncMutex]. */
    private var sentChanges = 0L

    /**
     * Flush any pending document changes to the server.
     *
     * Mirrors upstream `@codemirror/lsp-client`'s `LSPClient.sync()`: it asks the
     * [workspace] for the set of files with unsynced changes
     * ([Workspace.syncFiles]) and emits a `textDocument/didChange` notification
     * for each, honoring the negotiated [DocumentSyncMode]. Calls are serialized
     * so notifications go out in version order.
     *
     * The changes are taken when this is called, before it first suspends, so
     * what reaches the server is the text the caller sees at the call; edits made
     * while it waits to send go out with a later sync.
     *
     * No-op when the client has not been initialized yet.
     */
    suspend fun sync() {
        val ticket = takeChanges()
        syncMutex.withLock { sendQueued(ticket) }
    }

    /**
     * Take the [workspace]'s pending changes now, without suspending, and queue
     * them to be sent. Returns a ticket for [request].
     *
     * Upstream's `sync()` is synchronous, so a request that syncs, reads the
     * document and starts a [WorkspaceMapping] sees one moment. Here sending
     * suspends, so a request takes its changes in the same moment it reads the
     * document and starts its mappings, then sends them from its coroutine.
     * Otherwise an edit made in between would reach the server and also be in
     * the mapping, and move the response twice (#443).
     */
    internal fun takeChanges(): Long {
        if (isInitialized) {
            for (update in workspace.syncFiles()) {
                unsentChanges.trySend(update)
                takenChanges++
            }
        }
        return takenChanges
    }

    /**
     * Send the changes queued up to [ticket], then make [request], and return its
     * response.
     *
     * Upstream's `sync()` and `request()` queue their messages in one synchronous
     * step, so a request reaches the transport before any later `didChange`. Here
     * [request] is started while the sync lock is still held, and runs until it
     * first suspends, so a sync waiting for the lock can't send its `didChange`
     * first. Otherwise the server would answer against text that includes a later
     * edit, and the response would be mapped through that edit too and move twice
     * (#526). **Deviation:** the ordering holds for a [LanguageServer] whose call
     * writes or queues its message before it first suspends. One that suspends
     * before then can still be overtaken. Holding the lock until the response
     * arrives would avoid that, but every `didChange` and every other request would
     * then wait for the slowest request, which upstream never does.
     */
    internal suspend fun <T> request(ticket: Long, request: suspend () -> T): T = coroutineScope {
        syncMutex.withLock {
            sendQueued(ticket)
            async(start = CoroutineStart.UNDISPATCHED) { request() }
        }.await()
    }

    /**
     * Send the changes queued up to [ticket], from [takeChanges], in the order they
     * were taken. Changes taken later are left for their own sync. Call with
     * [syncMutex] held.
     */
    private suspend fun sendQueued(ticket: Long) {
        while (sentChanges < ticket) {
            val update = unsentChanges.tryReceive().getOrNull() ?: break
            sentChanges++
            workspace.sendChange(update)
        }
    }

    /**
     * Shut the server down via the LSP `shutdown` / `exit` sequence.
     *
     * Safe to call when not initialized — it simply returns.
     */
    suspend fun shutdown() {
        if (initializeResult == null) return
        server.shutdown()
        server.exit()
        initializeResult = null
    }
}

/**
 * A request to the language server for the file at [uri] failed with [cause].
 * [message] says which, in upstream's wording, such as "Rename request failed".
 *
 * Passed to [LSPClientConfig.onRequestError], or logged when that is null.
 */
class LSPRequestException(message: String, val uri: String, cause: Throwable) :
    Exception("$message: ${cause.message}", cause)

/** Report [error] as [LSPClientConfig.onRequestError] says, from the editor [session]. */
internal fun LSPClient.reportError(session: EditorSession, error: LSPRequestException) {
    val onRequestError = config.onRequestError
    if (onRequestError != null) onRequestError(error) else logException(session.state, error)
}

/**
 * Run the request [block] for [uri], reporting a failure other than cancellation
 * as [failure] ([reportError]) and returning null in its place, as upstream's
 * request sites pass a rejection to `reportError`.
 */
internal suspend inline fun <T> LSPClient.reportingErrors(
    session: EditorSession,
    uri: String,
    failure: String,
    block: () -> T
): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    reportError(session, LSPRequestException(failure, uri, e))
    null
}
