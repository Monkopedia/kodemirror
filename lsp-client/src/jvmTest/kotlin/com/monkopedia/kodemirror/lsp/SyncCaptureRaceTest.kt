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

import com.monkopedia.kodemirror.autocomplete.Completion
import com.monkopedia.kodemirror.autocomplete.CompletionApplyContext
import com.monkopedia.kodemirror.autocomplete.CompletionContext
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.Text
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.lsp.BooleanOr
import com.monkopedia.lsp.CompletionItem
import com.monkopedia.lsp.CompletionList
import com.monkopedia.lsp.CompletionOptions
import com.monkopedia.lsp.CompletionParams
import com.monkopedia.lsp.DefinitionParams
import com.monkopedia.lsp.DidChangeTextDocumentParams
import com.monkopedia.lsp.DocumentFormattingParams
import com.monkopedia.lsp.Hover
import com.monkopedia.lsp.HoverContents
import com.monkopedia.lsp.HoverParams
import com.monkopedia.lsp.LanguageServer
import com.monkopedia.lsp.Location
import com.monkopedia.lsp.Position
import com.monkopedia.lsp.Range
import com.monkopedia.lsp.ReferenceParams
import com.monkopedia.lsp.RenameParams
import com.monkopedia.lsp.ServerCapabilities
import com.monkopedia.lsp.SignatureHelp
import com.monkopedia.lsp.SignatureHelpContext
import com.monkopedia.lsp.SignatureHelpOptions
import com.monkopedia.lsp.SignatureHelpParams
import com.monkopedia.lsp.SignatureHelpTriggerKind
import com.monkopedia.lsp.SignatureInformation
import com.monkopedia.lsp.SingleOrArray
import com.monkopedia.lsp.TextDocumentCompletionResult
import com.monkopedia.lsp.TextDocumentContentChangeEventRange
import com.monkopedia.lsp.TextDocumentDefinitionResult
import com.monkopedia.lsp.TextDocumentSyncKind
import com.monkopedia.lsp.TextEdit
import com.monkopedia.lsp.WorkspaceEdit
import com.monkopedia.lsp.markdown
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * An edit made after a request reads the document, but before its changes reach
 * the server, is mapped through once (#443).
 *
 * Upstream `@codemirror/lsp-client` 6.3.1 syncs, reads the document and starts its
 * `WorkspaceMapping` in one synchronous step, so the server answers against the
 * text the mapping starts at. The port sends from a coroutine. These tests hold
 * the first `didChange` so a request has to wait to sync, make an edit meanwhile,
 * and check the response lands where upstream would put it.
 */
class SyncCaptureRaceTest {
    /** The text the server has been sent, which it answers against. */
    private var serverDoc: Text = Text.empty

    /** Where the last signature help request asked. */
    private var signaturePosition: Position? = null

    /** Holds the first `didChange` until released, so the sync lock stays taken. */
    private val heldChange = CompletableDeferred<Unit>()
    private val releaseChange = CompletableDeferred<Unit>()

    private fun text(text: String): Text = Text.of(text.split("\n"))

    private fun firstIndex(text: String): Int = serverDoc.toString().indexOf(text).also {
        check(it >= 0) { "\"$text\" not in \"$serverDoc\"" }
    }

    private fun rangeOf(text: String): Range {
        val from = firstIndex(text)
        return toRange(from, from + text.length, serverDoc)
    }

    private fun location(text: String) = Location(uri = URI, range = rangeOf(text))

    private fun client(): LSPClient {
        val fixture = TestLanguageServer(
            capabilities = ServerCapabilities(
                textDocumentSync = TextDocumentSyncKind.INCREMENTAL,
                documentFormattingProvider = BooleanOr.BooleanValue(true),
                definitionProvider = BooleanOr.BooleanValue(true),
                referencesProvider = BooleanOr.BooleanValue(true),
                renameProvider = BooleanOr.BooleanValue(true),
                hoverProvider = BooleanOr.BooleanValue(true),
                completionProvider = CompletionOptions(),
                signatureHelpProvider = SignatureHelpOptions()
            )
        )
        val server = object : LanguageServer by fixture.server {
            override suspend fun textDocumentDidChange(params: DidChangeTextDocumentParams) {
                if (!heldChange.isCompleted) {
                    heldChange.complete(Unit)
                    releaseChange.await()
                }
                for (change in params.contentChanges) {
                    val range = (change as TextDocumentContentChangeEventRange).range
                    val from = fromPosition(range.start, serverDoc)
                    val to = fromPosition(range.end, serverDoc)
                    serverDoc = serverDoc.replace(DocPos(from), DocPos(to), text(change.text))
                }
            }

            override suspend fun textDocumentRename(params: RenameParams): WorkspaceEdit {
                val text = serverDoc.toString()
                val edits = Regex("foo").findAll(text).map {
                    TextEdit(toRange(it.range.first, it.range.last + 1, serverDoc), params.newName)
                }
                return WorkspaceEdit(changes = mapOf(URI to edits.toList()))
            }

            override suspend fun textDocumentFormatting(
                params: DocumentFormattingParams
            ): List<TextEdit> = listOf(TextEdit(rangeOf("val   y=2"), "val y = 2"))

            override suspend fun textDocumentDefinition(
                params: DefinitionParams
            ): TextDocumentDefinitionResult = TextDocumentDefinitionResult.DefinitionValue(
                SingleOrArray.Single(location("a ="))
            )

            override suspend fun textDocumentReferences(params: ReferenceParams): List<Location> =
                listOf(location("a ="))

            override suspend fun textDocumentSignatureHelp(
                params: SignatureHelpParams
            ): SignatureHelp {
                signaturePosition = params.position
                // Says how long the server's text was when it answered.
                val label = "f(x) ${serverDoc.length}"
                return SignatureHelp(signatures = listOf(SignatureInformation(label = label)))
            }

            override suspend fun textDocumentHover(params: HoverParams): Hover =
                Hover(contents = HoverContents.markdown("foo"), range = rangeOf("foo"))

            override suspend fun textDocumentCompletion(
                params: CompletionParams
            ): TextDocumentCompletionResult {
                // An auto-import on the blank line after the package.
                val at = toPosition(firstIndex("\n\n") + 1, serverDoc)
                val item = CompletionItem(
                    label = "transform",
                    insertText = "transform",
                    additionalTextEdits = listOf(
                        TextEdit(Range(at, at), "import foo.transform\n")
                    )
                )
                return TextDocumentCompletionResult.CompletionListValue(
                    CompletionList(isIncomplete = false, items = listOf(item))
                )
            }
        }
        return LSPClient(server).also { runBlocking { it.initialize() } }
    }

    /** An editor on [text], opened in the workspace and known to the server. */
    private fun session(client: LSPClient, text: String, extension: Extension): EditorSession {
        serverDoc = text(text)
        val state = EditorState.create(
            EditorStateConfig(
                doc = text.asDoc(),
                extensions = ExtensionList(
                    listOf(
                        extension,
                        EditorSession.updateListener.of { update ->
                            client.workspace.updateFile(URI, update.changes)
                        }
                    )
                )
            )
        )
        return TestSession(state).also { client.workspace.openFile(URI, "kotlin", it) }
    }

    private class TestSession(state: EditorState) : EditorSession by EditorSession(state) {
        override val coroutineScope = CoroutineScope(Inline)
    }

    /**
     * Runs a coroutine in the call that dispatches it. Unlike
     * [Dispatchers.Unconfined], it doesn't defer a resumption nested in another
     * one, so while the editor's request runs, a sync that resumes when it frees
     * the lock runs then, as it can on a multi-threaded dispatcher.
     */
    private object Inline : CoroutineDispatcher() {
        override fun isDispatchNeeded(context: CoroutineContext): Boolean = true

        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }

    /** Holds dispatched coroutines until [runAll]. */
    private class QueuedDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            synchronized(queue) { queue += block }
        }

        fun runAll() {
            while (true) (synchronized(queue) { queue.removeFirstOrNull() } ?: return).run()
        }
    }

    private fun EditorSession.insert(at: Int, text: String) = dispatch(
        TransactionSpec(
            changes = ChangeSpec.Single(DocPos(at), DocPos(at), InsertContent.StringContent(text))
        )
    )

    private fun EditorSession.cursorAt(pos: Int) =
        dispatch(TransactionSpec(selection = SelectionSpec.CursorSpec(DocPos(pos))))

    /**
     * Type "// a" above everything and start sending it, held, so the sync lock is
     * taken. Then run [request], which must wait to sync, type [typed] above it, run
     * [afterEdit], and let everything finish.
     *
     * By default [afterEdit] queues a sync of [typed] behind the request, as the
     * plugin does after an edit. It is unconfined, so it sends as soon as the request
     * frees the lock, and the request must already be on its way by then (#526).
     */
    private fun whileASyncIsHeld(
        client: LSPClient,
        session: EditorSession,
        typed: String = "// c\n",
        afterEdit: () -> Unit = {
            CoroutineScope(Dispatchers.Unconfined)
                .launch(start = CoroutineStart.UNDISPATCHED) { client.sync() }
        },
        request: suspend CoroutineScope.() -> Unit
    ) = runBlocking {
        session.insert(0, "// a\n")
        client.scope.launch { client.sync() }
        withTimeout(5000) { heldChange.await() }
        val requested = launch(start = CoroutineStart.UNDISPATCHED) { request() }
        session.insert(0, typed)
        afterEdit()
        releaseChange.complete(Unit)
        withTimeout(5000) {
            requested.join()
            client.scope.coroutineContext.job.children.forEach { it.join() }
        }
    }

    @Test
    fun renameEditsAreShiftedOnceByAnEditMadeBeforeTheSync() {
        val client = client()
        val session =
            session(client, "val foo = 1\nfoo + foo", renameSymbolExtension(client, URI, false))
        whileASyncIsHeld(client, session) {
            confirmRename(session, RenameState(9, 12, "foo"), "bar")
        }

        assertEquals("// c\n// a\nval bar = 1\nbar + bar", session.state.doc.toString())
    }

    @Test
    fun aSyncOfTheLaterEditQueuedBehindTheRequestSendsItAfterward() {
        val client = client()
        val session =
            session(client, "val foo = 1\nfoo + foo", renameSymbolExtension(client, URI, false))
        val later = QueuedDispatcher()
        // As the plugin syncs after "// c": it takes it now, then waits for the lock.
        whileASyncIsHeld(client, session, afterEdit = {
            CoroutineScope(later).launch(start = CoroutineStart.UNDISPATCHED) { client.sync() }
        }) {
            confirmRename(session, RenameState(9, 12, "foo"), "bar")
        }
        later.runAll()

        assertEquals("// c\n// a\nval bar = 1\nbar + bar", session.state.doc.toString())
        assertEquals("// c\n// a\nval foo = 1\nfoo + foo", serverDoc.toString())
    }

    @Test
    fun hoverIsAnchoredOnceWhileASyncIsHeld() {
        val client = client()
        val session = session(client, "val foo = 1\nend", ExtensionList(emptyList()))
        var anchor = -1
        whileASyncIsHeld(client, session) {
            anchor = serverHoverSource(client, URI)(session, 10)!!.pos
        }

        // "foo" at 4, below both comments.
        assertEquals(14, anchor)
    }

    @Test
    fun aSyncOfTheLaterEditQueuedBehindAHoverSendsItAfterward() {
        val client = client()
        // A line below, so a twice-moved line number doesn't clamp back onto "foo".
        val session = session(client, "val foo = 1\nend", ExtensionList(emptyList()))
        val later = QueuedDispatcher()
        var anchor = -1
        whileASyncIsHeld(client, session, afterEdit = {
            CoroutineScope(later).launch(start = CoroutineStart.UNDISPATCHED) { client.sync() }
        }) {
            anchor = serverHoverSource(client, URI)(session, 10)!!.pos
        }
        later.runAll()

        // "foo" at 4, below both comments.
        assertEquals(14, anchor)
        assertEquals("// c\n// a\nval foo = 1\nend", serverDoc.toString())
    }

    @Test
    fun signatureHelpAsksAtThePositionInTheTextItsSyncSent() {
        val client = client()
        val session = session(client, "f(1)", signatureHelp(client, URI))
        val plugin = SignatureHelpPlugin(session)
        // Typed on the first line, so the cursor's offset falls on another line of the text.
        whileASyncIsHeld(client, session, typed = "xyz") {
            session.cursorAt(7)
            plugin.startRequest(
                SignatureHelpContext(
                    triggerKind = SignatureHelpTriggerKind.INVOKED,
                    isRetrigger = false
                )
            )
        }

        // After "f(" on the line below "// a".
        assertEquals(Position(1u, 2u), signaturePosition)
        // Answered against "// a\nf(1)", before "xyz" was sent.
        assertEquals("f(x) 9", session.state.field(signatureState)!!.data.signatures[0].label)
    }

    /** Type "// a", run [command] with no sync held, and check it sent "// a" before returning. */
    private fun sendsItsChangesBeforeReturning(
        text: String,
        extension: (LSPClient) -> Extension,
        command: (EditorSession) -> Unit
    ) {
        val client = client()
        val session = session(client, text, extension(client))
        session.insert(0, "// a\n")
        command(session)
        // Queued for the sync lock in this call, ahead of any sync started after it.
        val sentInline = heldChange.isCompleted
        releaseChange.complete(Unit)
        runBlocking {
            withTimeout(5000) { client.scope.coroutineContext.job.children.forEach { it.join() } }
        }
        assertTrue(sentInline)
    }

    @Test
    fun renameSendsItsChangesBeforeReturning() = sendsItsChangesBeforeReturning(
        "val foo = 1",
        { renameSymbolExtension(it, URI, false) }
    ) { confirmRename(it, RenameState(9, 12, "foo"), "bar") }

    @Test
    fun formatSendsItsChangesBeforeReturning() = sendsItsChangesBeforeReturning(
        "val x = 1\nval   y=2",
        { formatDocumentExtension(it, URI) }
    ) { formatDocument(it) }

    @Test
    fun definitionSendsItsChangesBeforeReturning() = sendsItsChangesBeforeReturning(
        "val a = 1\nval b = a",
        { definitionJumps(it, URI) }
    ) { jumpToDefinition(it) }

    @Test
    fun referencesSendsItsChangesBeforeReturning() = sendsItsChangesBeforeReturning(
        "val a = 1\nval b = a",
        { findReferencesExtension(it, URI) }
    ) { findReferences(it) }

    @Test
    fun formatEditsAreShiftedOnceByAnEditMadeBeforeTheSync() {
        val client = client()
        val text = "val x = 1\nval   y=2\nend"
        val session = session(client, text, formatDocumentExtension(client, URI))
        whileASyncIsHeld(client, session) { formatDocument(session) }

        assertEquals("// c\n// a\nval x = 1\nval y = 2\nend", session.state.doc.toString())
    }

    @Test
    fun definitionTargetIsShiftedOnceByAnEditMadeBeforeTheSync() {
        val client = client()
        val session = session(client, "val a = 1\nval b = a", definitionJumps(client, URI))
        session.cursorAt(18)
        whileASyncIsHeld(client, session) { jumpToDefinition(session) }

        // The "a" declared at 4, below both comments.
        assertEquals(14, session.state.selection.main.head.value)
    }

    @Test
    fun referenceIsShiftedOnceByAnEditMadeBeforeTheSync() {
        val client = client()
        val session = session(client, "val a = 1\nval b = a", findReferencesExtension(client, URI))
        session.cursorAt(18)
        whileASyncIsHeld(client, session) { findReferences(session) }
        val panel = session.state.field(referencePanel)!!
        val entry = buildReferenceEntries(panel.locations) { null }.single()
        showReference(session.state.facet(referenceServer)!!, entry, panel.requestFiles)

        assertEquals(14, session.state.selection.main.head.value)
    }

    @Test
    fun completionImportIsShiftedOnceByAnEditMadeBeforeTheSync() {
        val client = client()
        val session =
            session(client, "package p\n\nval x = 1\nval y = trans", ExtensionList(emptyList()))
        lateinit var completion: Completion
        whileASyncIsHeld(client, session) {
            // "trans" ends at 39 below "// a".
            val context = CompletionContext(session.state, DocPos(39), explicit = true)
            completion = serverCompletionSource(client, URI)(context)!!.options.single()
        }
        completion.applyFn!!(
            CompletionApplyContext(session, completion, DocPos(39), DocPos(44))
        )

        assertEquals(
            "// c\n// a\npackage p\nimport foo.transform\n\nval x = 1\nval y = transform",
            session.state.doc.toString()
        )
    }

    @Test
    fun hoverIsAnchoredAgainstTheTextItsOwnSyncSent() = runBlocking {
        val client = client()
        val session = session(client, "val foo = 1", ExtensionList(emptyList()))
        session.insert(0, "// a\n")
        var anchor = -1
        // The hover's own didChange is held, and "// c" typed while it is.
        val hover = launch(start = CoroutineStart.UNDISPATCHED) {
            anchor = serverHoverSource(client, URI)(session, 10)!!.pos
        }
        withTimeout(5000) { heldChange.await() }
        session.insert(0, "// c\n")
        releaseChange.complete(Unit)
        withTimeout(5000) { hover.join() }

        // "foo" at 4, below both comments.
        assertEquals(14, anchor)
    }

    private companion object {
        const val URI = "file:///a.kt"
    }
}
