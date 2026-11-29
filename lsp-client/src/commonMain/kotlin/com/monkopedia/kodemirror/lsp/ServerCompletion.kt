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
import com.monkopedia.kodemirror.autocomplete.CompletionConfig
import com.monkopedia.kodemirror.autocomplete.CompletionContext
import com.monkopedia.kodemirror.autocomplete.CompletionResult
import com.monkopedia.kodemirror.autocomplete.SuspendCompletionSource
import com.monkopedia.kodemirror.autocomplete.autocompletion
import com.monkopedia.kodemirror.autocomplete.currentCompletions
import com.monkopedia.kodemirror.autocomplete.snippet
import com.monkopedia.kodemirror.autocomplete.snippets
import com.monkopedia.kodemirror.state.ChangeSet
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.InsertContent
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.Text
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.view.EditorSession
import com.monkopedia.kodemirror.view.logException
import com.monkopedia.lsp.CompletionContext as LspCompletionContext
import com.monkopedia.lsp.CompletionItem
import com.monkopedia.lsp.CompletionItemKind
import com.monkopedia.lsp.CompletionItemTextEdit
import com.monkopedia.lsp.CompletionList
import com.monkopedia.lsp.CompletionParams
import com.monkopedia.lsp.CompletionTriggerKind
import com.monkopedia.lsp.InsertReplaceEdit
import com.monkopedia.lsp.InsertTextFormat
import com.monkopedia.lsp.MarkupContent
import com.monkopedia.lsp.Range
import com.monkopedia.lsp.StringOr
import com.monkopedia.lsp.TextDocumentCompletionResult
import com.monkopedia.lsp.TextDocumentIdentifier
import com.monkopedia.lsp.TextEdit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * Configuration for [serverCompletion].
 *
 * Mirrors the shape of the options object upstream `@codemirror/lsp-client`'s
 * `serverCompletion` accepts.
 *
 * @param override When true, the language-server completion source *replaces*
 *   all other completion sources (upstream's `autocompletion({override: [...]})`
 *   path). When false (the default) it is installed as the editor's completion
 *   source — see the deviation note on [serverCompletion].
 * @param validFor A custom [Regex] used as the
 *   [CompletionResult.validFor][com.monkopedia.kodemirror.autocomplete.CompletionResult.validFor]
 *   for results, allowing the cached list to be reused as the user keeps typing.
 *   When null, a regex derived from the result items' prefixes is used (matching
 *   upstream's `prefixRegexp`).
 */
data class ServerCompletionConfig(val override: Boolean = false, val validFor: Regex? = null)

/**
 * The kind→type mapping upstream `@codemirror/lsp-client` uses to translate an
 * LSP [CompletionItemKind] into the `:autocomplete`
 * [type][Completion.type] string (which selects the completion icon).
 *
 * Kinds without an entry (e.g. `Unit` only maps to `keyword`, but `File`,
 * `Folder`, `Reference`, `Event`, `Operator`, `Snippet`) leave [Completion.type]
 * null — exactly as upstream's `kindToType` table, which is intentionally
 * partial.
 */
internal fun kindToType(kind: CompletionItemKind?): String? = when (kind) {
    CompletionItemKind.TEXT -> "text"
    CompletionItemKind.METHOD -> "method"
    CompletionItemKind.FUNCTION -> "function"
    CompletionItemKind.CONSTRUCTOR -> "class"
    CompletionItemKind.FIELD -> "property"
    CompletionItemKind.VARIABLE -> "variable"
    CompletionItemKind.CLASS -> "class"
    CompletionItemKind.INTERFACE -> "interface"
    CompletionItemKind.MODULE -> "namespace"
    CompletionItemKind.PROPERTY -> "property"
    CompletionItemKind.UNIT -> "keyword"
    CompletionItemKind.VALUE -> "constant"
    CompletionItemKind.ENUM -> "constant"
    CompletionItemKind.KEYWORD -> "keyword"
    CompletionItemKind.COLOR -> "constant"
    CompletionItemKind.ENUM_MEMBER -> "constant"
    CompletionItemKind.CONSTANT -> "constant"
    CompletionItemKind.STRUCT -> "class"
    CompletionItemKind.TYPE_PARAMETER -> "type"
    else -> null
}

/**
 * Translate an LSP snippet template (the `newText`/`insertText` of an item whose
 * [insertTextFormat][CompletionItem.insertTextFormat] is
 * [InsertTextFormat.SNIPPET]) into the `${name}` template the `:autocomplete`
 * [snippet] applicator understands.
 *
 * LSP snippet syntax (a subset of TextMate snippets) uses numbered tab stops:
 * `$1`, `$2`, …, the final cursor stop `$0`, and placeholder stops
 * `${1:label}`. `:autocomplete`'s [snippet] supports only `${name}` named stops
 * (no nested placeholders, no choices, no variables), navigated in document
 * order via Tab/Shift-Tab.
 *
 * **Deviation:** `:autocomplete` snippets cannot represent placeholder *text*
 * inside a tab stop, so `${1:foo}` is mapped to an empty `${1}` stop (the `foo`
 * default text is dropped) and the numeric ordering is preserved only insofar as
 * the stops appear in document order. `$0` becomes the named stop `${0}`. This
 * matches upstream's own lossy translation (`text.replace(/\$(\d+)/g, "${$1}")`)
 * for the bare-`$N` case; the placeholder-text and escape handling here is a
 * faithful superset. Backslash escapes (`\$`, `\}`, `\\`) are unescaped to their
 * literal characters.
 */
internal fun lspSnippetToTemplate(snippet: String): String {
    val out = StringBuilder()
    var i = 0
    while (i < snippet.length) {
        val c = snippet[i]
        when {
            c == '\\' && i + 1 < snippet.length -> {
                // Escaped character: emit the next char literally.
                out.append(snippet[i + 1])
                i += 2
            }
            c == '$' && i + 1 < snippet.length && snippet[i + 1] == '{' -> {
                // ${ ... } placeholder. Find the matching closing brace.
                val end = snippet.indexOf('}', i + 2)
                if (end == -1) {
                    out.append(c)
                    i++
                } else {
                    val body = snippet.substring(i + 2, end)
                    // Body is "name", "name:default", or "name|a,b,c|" (choice).
                    val name = body.substringBefore(':').substringBefore('|')
                    out.append("\${").append(name).append('}')
                    i = end + 1
                }
            }
            c == '$' && i + 1 < snippet.length && snippet[i + 1].isDigit() -> {
                // $N tab stop.
                var j = i + 1
                while (j < snippet.length && snippet[j].isDigit()) j++
                val name = snippet.substring(i + 1, j)
                out.append("\${").append(name).append('}')
                i = j
            }
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}

/** Extract the documentation string from an LSP `string | MarkupContent`. */
internal fun documentationText(documentation: StringOr<MarkupContent>?): String? =
    when (documentation) {
        null -> null
        is StringOr.StringValue -> documentation.value.takeIf { it.isNotEmpty() }
        is StringOr.Value -> documentation.value.value.takeIf { it.isNotEmpty() }
    }

/** The LSP [Range] of a [CompletionItemTextEdit], whichever variant it is. */
internal fun CompletionItemTextEdit.range(): Range = when (this) {
    is TextEdit -> range
    is InsertReplaceEdit -> replace
}

/** The `newText` of a [CompletionItemTextEdit], whichever variant it is. */
internal fun CompletionItemTextEdit.newText(): String = when (this) {
    is TextEdit -> newText
    is InsertReplaceEdit -> newText
}

/**
 * Decide the text a [CompletionItem] should insert, following upstream's
 * precedence: `textEdit.newText` then `textEditText` then `insertText` then
 * `label`.
 */
internal fun CompletionItem.insertionText(): String =
    // Treat an EMPTY newText/insertText as absent and fall through to `label`.
    // Servers that use lazy completion (e.g. kotlin-lsp) send items with an
    // empty `textEdit.newText` and resolve the real insertion via
    // `completionItem/resolve`; the empty string would otherwise short-circuit
    // this chain and leave both the displayed and inserted text blank (#109).
    textEdit?.newText()?.ifEmpty { null }
        ?: textEditText?.ifEmpty { null }
        ?: insertText?.ifEmpty { null }
        ?: label

/**
 * Map a single LSP [CompletionItem] to an `:autocomplete` [Completion].
 *
 * Mirrors upstream `@codemirror/lsp-client`'s per-item mapping in
 * `serverCompletionSource`:
 * - `label`, which `:autocomplete` filters on, is the item's
 *   [filterText][CompletionItem.filterText] or else its
 *   [label][CompletionItem.label], and `displayLabel` is its label. When the
 *   label isn't the insertion text (`textEdit.newText`/`textEditText`/
 *   `insertText`/`label`), the insertion text is the [apply][Completion.apply].
 * - `type` is derived from [kind][CompletionItem.kind] via [kindToType].
 * - `detail`/`sortText` are carried through.
 * - `documentation` (string or markdown) becomes the [info][Completion.info].
 * - When [insertTextFormat][CompletionItem.insertTextFormat], or else
 *   [defaultInsertTextFormat] (the list's `itemDefaults`), is
 *   [Snippet][InsertTextFormat.SNIPPET], an [applyFn][Completion.applyFn] is
 *   installed that expands the LSP snippet template (see [lspSnippetToTemplate]).
 * - [additionalTextEdits][CompletionItem.additionalTextEdits] are applied in
 *   the same transaction as the primary insertion via a custom [applyFn], mapped
 *   through the edits made since the query as upstream's `applyEdits` does.
 *
 * **Deviations:** `:autocomplete`'s [Completion] has no slot for
 * `commitCharacters`, so [commitCharacters][CompletionItem.commitCharacters] /
 * [command][CompletionItem.command] are dropped (and noted) here. The
 * `documentation` markup kind is also flattened to its raw `value` string
 * because [Completion.info] is a plain string.
 *
 * **Lazy completion (`completionItem/resolve`):** when the server advertises
 * `completionProvider.resolveProvider == true` and the [item] still
 * [needs resolution][CompletionItem.needsResolve] (e.g. kotlin-lsp sends an empty
 * `textEdit.newText` plus a `data` field and delivers the real insertion and
 * auto-import `additionalTextEdits` only on resolve, #112), the installed
 * [applyFn][Completion.applyFn] first issues `completionItem/resolve` and then
 * applies the *resolved* item's insertion **and** its `additionalTextEdits`
 * (the auto-imports) as the apply transaction. Items that need no resolution, or
 * a [client] without [resolve support][resolveProvider], keep the eager behavior.
 *
 * @param item The LSP completion item to map.
 * @param doc The document the completion applies to, used to resolve any
 *   [additionalTextEdits][CompletionItem.additionalTextEdits] ranges.
 * @param client The LSP client, used to issue `completionItem/resolve` on apply
 *   for lazy items. When null no resolution is attempted.
 * @param resolveProvider Whether the server advertises completion-item resolve
 *   support (`completionProvider.resolveProvider`).
 * @param uri The document URI, used to map the apply through the edits made
 *   while a resolve is in flight. When null, such a resolve is dropped if the
 *   document changed.
 * @param defaultInsertTextFormat The result's `itemDefaults.insertTextFormat`,
 *   used when the item has none.
 * @param queryMapping A [WorkspaceMapping] captured when the completion was
 *   requested. Eager `additionalTextEdits` are read against [doc] and mapped
 *   through it on accept, as upstream's `resultMapper` does (see [mapThrough]).
 *   When null they are dropped if the document changed.
 */
internal fun mapCompletionItem(
    item: CompletionItem,
    doc: Text,
    client: LSPClient? = null,
    resolveProvider: Boolean = false,
    uri: String? = null,
    queryMapping: WorkspaceMapping? = null,
    defaultInsertTextFormat: InsertTextFormat? = null
): Completion {
    val text = item.insertionText()
    val label = item.filterText?.ifEmpty { null } ?: item.label
    val isSnippet =
        (item.insertTextFormat ?: defaultInsertTextFormat) == InsertTextFormat.SNIPPET
    val extraEdits = item.additionalTextEdits.orEmpty()
    val resolvable = client != null && resolveProvider && item.needsResolve()

    val type = kindToType(item.kind)
    val info = documentationText(item.documentation)
    fun eagerEdits(ctx: CompletionApplyContext): List<OffsetEdit> = when {
        queryMapping != null -> extraEdits.toCheckedOffsetEdits(
            doc
        ).mapThrough(queryMapping.changes)
        ctx.session.state.doc == doc -> extraEdits.toCheckedOffsetEdits(doc)
        else -> emptyList()
    }

    if (isSnippet) {
        // Snippet: display the item's own label, expand the template on apply.
        val template = lspSnippetToTemplate(text)
        val applyFn: (CompletionApplyContext) -> Unit = when {
            resolvable -> { ctx ->
                resolveThenApply(ctx, client, uri, item) { at, resolved, edits ->
                    // Re-expand from the resolved item in case resolve filled the snippet.
                    val resolvedTemplate = lspSnippetToTemplate(resolved.insertionText())
                    applyEditsThenSnippet(at, edits, resolvedTemplate)
                }
            }
            extraEdits.isEmpty() -> snippet(template)
            else -> { ctx -> applyEditsThenSnippet(ctx, eagerEdits(ctx), template) }
        }
        return Completion(
            label = label,
            displayLabel = item.label,
            detail = item.detail,
            info = info,
            type = type,
            applyFn = applyFn,
            sortText = item.sortText
        )
    }

    // Plain-text completion.
    val applyFn: ((CompletionApplyContext) -> Unit)? = when {
        resolvable -> { ctx ->
            resolveThenApply(ctx, client, uri, item) { at, resolved, edits ->
                // Insertion + auto-import additionalTextEdits in ONE transaction so
                // the cursor-anchored insertion and the (typically earlier) import
                // edit don't invalidate each other's positions (#112).
                insertWithAdditionalTextEdits(at, resolved.insertionText(), edits)
            }
        }
        extraEdits.isEmpty() -> null
        else -> { ctx -> insertWithAdditionalTextEdits(ctx, text, eagerEdits(ctx)) }
    }
    return Completion(
        // displayLabel is what the popup shows, the human-readable item.label,
        // which can differ from the filter and inserted text (#109).
        label = label,
        displayLabel = item.label,
        detail = item.detail,
        info = info,
        type = type,
        apply = text.takeIf { applyFn == null && it != label },
        applyFn = applyFn,
        sortText = item.sortText
    )
}

/**
 * Whether [completionItem/resolve][com.monkopedia.lsp.LanguageServer.completionItemResolve]
 * could still add information to this item, following upstream
 * `@codemirror/lsp-client`'s "resolve when the item carries [data] or has not yet
 * delivered its insertion/auto-imports" heuristic.
 *
 * An item is considered to need resolution when it carries a server-private
 * [data][CompletionItem.data] payload (the canonical LSP signal that the server
 * deferred work to resolve — kotlin-lsp always sets this for lazy items, #112),
 * or when it has no concrete insertion text yet (every `textEdit`/`textEditText`/
 * `insertText` is absent or empty, so [insertionText] falls back to [label]) and
 * no `additionalTextEdits`. A fully-formed item (real insertion text, edits
 * already present, and no `data`) needs no resolve and keeps the eager path.
 */
internal fun CompletionItem.needsResolve(): Boolean {
    if (`data` != null) return true
    val hasInsertion = !textEdit?.newText().isNullOrEmpty() ||
        !textEditText.isNullOrEmpty() ||
        !insertText.isNullOrEmpty()
    val hasExtraEdits = !additionalTextEdits.isNullOrEmpty()
    return !hasInsertion && !hasExtraEdits
}

/**
 * Issue `completionItem/resolve` for [item] on the session's coroutine scope and
 * then run [apply] with the resolved item.
 *
 * [Completion.applyFn] is synchronous while
 * [completionItemResolve][com.monkopedia.lsp.LanguageServer.completionItemResolve]
 * is a suspend call, so the resolve-then-apply is launched on
 * [ctx.session.coroutineScope][com.monkopedia.kodemirror.view.EditorSession.coroutineScope].
 * If resolve fails, the failure is logged and the apply falls back to the
 * unresolved [item] so a basic insertion still lands.
 *
 * The user can keep editing during the round-trip (#434). Upstream has no
 * resolve step, but where it applies server positions after a request
 * (`applyEdits` for `additionalTextEdits`, `formatDocument`) it maps them through
 * the edits made in the meantime and drops an edit whose range those edits
 * touched. This does the same with a [WorkspaceMapping] for [uri]: [apply] gets
 * the context's `from`/`to` mapped as `:autocomplete` maps a late result
 * (`from` left, `to` right) and the resolved `additionalTextEdits`, read against
 * the document at accept time and mapped. When [uri] isn't open in the workspace
 * the edits can't be mapped, so a resolve that lands on a changed document is
 * dropped.
 *
 * Disposing the editor cancels the resolve and nothing is applied. A failing
 * [apply] is logged and can't cancel the session's scope.
 */
private fun resolveThenApply(
    ctx: CompletionApplyContext,
    client: LSPClient,
    uri: String?,
    item: CompletionItem,
    apply: (at: CompletionApplyContext, resolved: CompletionItem, edits: List<OffsetEdit>) -> Unit
) {
    val session = ctx.session
    val startDoc = session.state.doc
    val mapping = uri?.let { client.workspace.getMapping(it) }
    session.coroutineScope.launch {
        try {
            val resolved = session.runLogged { client.server.completionItemResolve(item) } ?: item
            session.runLogged {
                val doc = session.state.doc
                val changes = mapping?.changes
                if (mapping == null && doc != startDoc) return@runLogged
                fun map(pos: DocPos, assoc: Int): DocPos =
                    DocPos((changes?.mapPos(pos, assoc) ?: pos).value.coerceIn(0, doc.length))
                val from = map(ctx.from, -1)
                val at = ctx.copy(from = from, to = maxOf(from, map(ctx.to, 1)))
                val edits = resolved.additionalTextEdits.orEmpty().toCheckedOffsetEdits(startDoc)
                    .mapThrough(changes)
                apply(at, resolved, edits)
            }
        } finally {
            mapping?.let { client.workspace.releaseMapping(it) }
        }
    }
}

/**
 * Run [block], logging any failure other than cancellation through
 * [logException] and returning null in its place, so a failure on the session's
 * scope can't cancel it. Mirrors `:view`'s internal `runLogged` (#431).
 */
private inline fun <T> EditorSession.runLogged(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    logException(state, e)
    null
}

/** Insert [text] over the completion's replace range (plain, non-snippet path). */
private fun insertPlainText(ctx: CompletionApplyContext, text: String) {
    ctx.session.dispatch(
        TransactionSpec(
            changes = ChangeSpec.Single(ctx.from, ctx.to, InsertContent.StringContent(text)),
            selection = SelectionSpec.CursorSpec(ctx.from + text.length),
            userEvent = "input.complete"
        )
    )
}

/**
 * Insert [text] over the completion's replace range AND apply [extraEdits] (the
 * resolved item's auto-import `additionalTextEdits`) in a single transaction.
 *
 * Combining them matters for lazy completion: the auto-import edit is typically
 * inserted near the top of the file, *before* the cursor-anchored insertion. Two
 * separate transactions would let the first shift the second's positions; one
 * [ChangeSpec.Multi] keeps every change anchored to the original document. The
 * cursor is placed after the primary insertion, mapped through the change set so
 * an earlier import edit shifts it correctly.
 */
private fun insertWithAdditionalTextEdits(
    ctx: CompletionApplyContext,
    text: String,
    extraEdits: List<OffsetEdit>
) {
    if (extraEdits.isEmpty()) {
        insertPlainText(ctx, text)
        return
    }
    // Specs sorted ascending by start so the change set builds in a single batch.
    val primary = OffsetEdit(ctx.from.value, ctx.to.value, text)
    val specs = (extraEdits + primary).sortedBy { it.from }.map { it.toChangeSpec() }
    // Net length change from edits ending at or before the primary insertion start
    // shifts the post-insertion cursor.
    val shiftBefore = extraEdits
        .filter { it.to <= ctx.from.value }
        .sumOf { it.text.length - (it.to - it.from) }
    ctx.session.dispatch(
        TransactionSpec(
            changes = ChangeSpec.Multi(specs),
            selection = SelectionSpec.CursorSpec(ctx.from + text.length + shiftBefore),
            userEvent = "input.complete"
        )
    )
}

/**
 * Apply an item's additional [edits] (e.g. an auto-import), then expand
 * [template] over the completion range in [ctx] moved through them.
 *
 * Upstream's snippet branch applies no `additionalTextEdits`. This port keeps
 * the imports, and the snippet expands in a transaction of its own, so its range
 * is mapped through the imports: `from` with assoc 1, so an edit inserted at it
 * stays before the snippet, and `to` with assoc -1, so one inserted at it stays
 * after.
 */
private fun applyEditsThenSnippet(
    ctx: CompletionApplyContext,
    edits: List<OffsetEdit>,
    template: String
) {
    var at = ctx
    if (edits.isNotEmpty()) {
        val changes = ChangeSet.of(
            ChangeSpec.Multi(edits.map { it.toChangeSpec() }),
            ctx.session.state.doc.length
        )
        ctx.session.dispatch(
            TransactionSpec(changes = ChangeSpec.Set(changes), userEvent = "input.complete")
        )
        val from = changes.mapPos(ctx.from, 1)
        at = ctx.copy(from = from, to = maxOf(from, changes.mapPos(ctx.to, -1)))
    }
    snippet(template)(at)
}

/**
 * Build a [Regex] that matches word characters optionally prefixed by any
 * non-word prefixes found in [items], for use as a result's
 * [validFor][CompletionResult.validFor].
 *
 * Ports upstream `prefixRegexp`: it samples up to ~50 items, collects the
 * leading non-word run of each sampled insertion text, and produces
 * `^(?:prefixA|prefixB)?\w*$`. When no non-word prefixes are found it returns
 * `^\w*$`.
 */
internal fun prefixRegexp(items: List<CompletionItem>): Regex {
    if (items.isEmpty()) return Regex("^\\w*$")
    val step = ((items.size + 49) / 50).coerceAtLeast(1)
    val prefixes = mutableListOf<String>()
    var i = 0
    while (i < items.size) {
        val text = items[i].insertionText()
        val first = text.firstOrNull()
        if (first != null && !isWordChar(first)) {
            val prefix = text.takeWhile { !isWordChar(it) }
            if (prefix !in prefixes) prefixes.add(prefix)
        }
        i += step
    }
    if (prefixes.isEmpty()) return Regex("^\\w*$")
    val alts = prefixes.joinToString("|") { escapeRegexLiteral(it) }
    return Regex("^(?:$alts)?\\w*$")
}

private fun isWordChar(c: Char): Boolean = c == '_' || c.isLetterOrDigit()

private fun escapeRegexLiteral(s: String): String = buildString {
    for (c in s) {
        if (!c.isWhitespace() && !isWordChar(c)) append('\\')
        append(c)
    }
}

/**
 * Resolve the `[from, to)` range a completion result applies to, following
 * upstream's `completionResultRange`.
 *
 * Preference order: the first item's [textEdit][CompletionItem.textEdit] range,
 * else the word at the cursor, else an empty range at the cursor. LSP edit
 * ranges are single-line and contain the cursor, so the range is resolved on the
 * cursor's line via the start/end `character` offsets (mirroring upstream's
 * `line.from + range.start.character`).
 */
internal fun completionResultRange(
    context: CompletionContext,
    items: List<CompletionItem>
): Pair<DocPos, DocPos> {
    val pos = context.pos
    if (items.isEmpty()) return pos to pos
    val range: Range? = items.firstOrNull()?.textEdit?.range()
    if (range == null) {
        val word = context.state.wordAt(pos)
        return if (word != null) word.from to word.to else pos to pos
    }
    val line = context.state.doc.lineAt(pos)
    val from = line.from + range.start.character.toInt()
    val to = line.from + range.end.character.toInt()
    return from to to
}

/**
 * Normalize the typed `textDocument/completion` result into a [CompletionList].
 *
 * Since the RC4 lsp bump the typed
 * [LanguageServer][com.monkopedia.lsp.LanguageServer] returns the strict sealed
 * [TextDocumentCompletionResult] (was a raw `JsonElement`). The LSP result union
 * is still `CompletionItem[] | CompletionList | null`:
 * - [CompletionListValue][TextDocumentCompletionResult.CompletionListValue]
 *   carries the [CompletionList] verbatim (preserving its `isIncomplete`),
 * - [CompletionItemArray][TextDocumentCompletionResult.CompletionItemArray] is
 *   wrapped into a list with `isIncomplete = false`,
 * - a `null` result (the server returning nothing) becomes null here.
 */
internal fun parseCompletionResult(result: TextDocumentCompletionResult?): CompletionList? =
    when (result) {
        null -> null
        is TextDocumentCompletionResult.CompletionListValue -> result.value
        is TextDocumentCompletionResult.CompletionItemArray ->
            CompletionList(isIncomplete = false, items = result.value)
    }

/**
 * The suspend completion source that requests completions from the language
 * server wrapped by [client] for the file at [uri].
 *
 * Ports upstream `@codemirror/lsp-client`'s `serverCompletionSource`:
 * - If the server has no `completionProvider` capability, returns null.
 * - Asks only when [completionContext] gives a context to send: for an explicit
 *   query, or an implicit one after an identifier character (`[A-Za-z_]`) or one
 *   of the server's `triggerCharacters`. The context goes with the request.
 * - Flushes pending document changes ([LSPClient.sync]) before requesting.
 * - Requests `textDocument/completion` at the cursor, maps the result via
 *   [mapCompletionItem], and resolves the apply range via
 *   [completionResultRange].
 * - Uses [config]'s `validFor` or, failing that, [prefixRegexp].
 *
 * **Cancellation:** there is no explicit `$/cancelRequest`. The autocomplete
 * machinery cancels the coroutine running this source when the user types
 * again (the agreed design); the in-flight `textDocumentCompletion` call is
 * cancelled cooperatively through structured concurrency. (Upstream instead
 * sends an explicit cancel notification.)
 *
 * **`isIncomplete`:** the result always carries a `validFor` prefix regex
 * (from [config] or [prefixRegexp]), even when the server marks the list
 * incomplete, so `:autocomplete` narrows the already-returned items by the
 * typed prefix as the user types. Many servers mark every member list
 * `isIncomplete = true`; gating `validFor` on that flag left such lists
 * unfiltered (and the accept range stale), so it is set unconditionally (#114).
 */
fun serverCompletionSource(
    client: LSPClient,
    uri: String,
    config: ServerCompletionConfig = ServerCompletionConfig()
): SuspendCompletionSource {
    val queryMappings = QueryMappings(client.workspace, uri)
    return source@{ context ->
        if (client.serverCapabilities?.completionProvider == null) return@source null

        val doc = context.state.doc
        val completionContext = completionContext(context, client) ?: return@source null

        // Track the edits made from here on. Upstream's source starts its mapping
        // synchronously; this one runs after a launch, so an edit made since the
        // trigger can't be mapped, and then there is no mapping.
        val mapping = client.workspace.getMapping(uri)?.let {
            if (client.workspace.getFile(uri)?.session?.state?.doc == doc) {
                it
            } else {
                client.workspace.releaseMapping(it)
                null
            }
        }

        // Take pending edits, in the same step as the mapping starts, so the server
        // completes against the text it starts from.
        val changes = client.takeChanges()

        val params = CompletionParams(
            textDocument = TextDocumentIdentifier(uri = uri),
            position = toPosition(context.pos.value, doc),
            context = completionContext
        )
        val result = try {
            parseCompletionResult(
                client.request(changes) { client.server.textDocumentCompletion(params) }
            )
        } catch (e: Throwable) {
            mapping?.let { client.workspace.releaseMapping(it) }
            throw e
        }
        if (result == null) {
            queryMappings.returned(mapping, emptyList(), needed = false)
            return@source null
        }

        val items = result.items
        val (from, to) = completionResultRange(context, items)
        // kotlin-lsp and friends ship lazy items (empty insertion + `data`) and deliver
        // the real textEdit/insertText AND auto-import additionalTextEdits only via
        // `completionItem/resolve`; honour resolve on apply when the server advertises
        // it (#112).
        val resolveProvider = client.serverCapabilities?.completionProvider?.resolveProvider == true
        val defaultFormat = result.itemDefaults?.insertTextFormat
        val options = items.map {
            mapCompletionItem(it, doc, client, resolveProvider, uri, mapping, defaultFormat)
        }
        val needed = items.any { !it.additionalTextEdits.isNullOrEmpty() }
        queryMappings.returned(mapping, options, needed)
        // Always provide a validFor prefix regex, even for isIncomplete results, so the
        // client filters the already-returned items by the typed prefix as the user types
        // (#114). Many servers (e.g. kotlin-lsp) mark EVERY member list isIncomplete=true;
        // gating validFor on that left the list unfiltered (and the accept-range stale →
        // "`.xplus`"). Servers that return a genuinely partial list still get client-side
        // narrowing of what they sent, which is the right behaviour for a full member list.
        val validFor = config.validFor ?: prefixRegexp(items)

        CompletionResult(
            from = from,
            to = to,
            options = options,
            validFor = validFor
        )
    }
}

/**
 * The `CompletionContext` to send for [context], or null when an implicit query
 * shouldn't ask the server at all. Ports upstream's `shouldTriggerCompletion` and
 * the context it sends: an explicit query, or one after an identifier character
 * (`[A-Za-z_]`), is `Invoked`; one after one of the server's trigger characters,
 * checked first, is `TriggerCharacter` with that character.
 */
internal fun completionContext(
    context: CompletionContext,
    client: LSPClient
): LspCompletionContext? {
    val pos = context.pos.value
    val char = if (pos > 0) context.state.doc.sliceString(DocPos(pos - 1), DocPos(pos)) else ""
    if (context.explicit) return LspCompletionContext(triggerKind = CompletionTriggerKind.INVOKED)
    val triggers = client.serverCapabilities?.completionProvider?.triggerCharacters
    if (triggers != null && char in triggers) {
        return LspCompletionContext(
            triggerKind = CompletionTriggerKind.TRIGGER_CHARACTER,
            triggerCharacter = char
        )
    }
    val identifier =
        char.length == 1 && (char[0] == '_' || char[0] in 'a'..'z' || char[0] in 'A'..'Z')
    return if (identifier) {
        LspCompletionContext(
            triggerKind = CompletionTriggerKind.INVOKED
        )
    } else {
        null
    }
}

/**
 * The query-time [WorkspaceMapping]s behind results whose items have eager
 * `additionalTextEdits`, kept while the result may be on screen so the edits can
 * be mapped on accept (upstream's `resultMapper`).
 *
 * `:autocomplete` runs async queries concurrently and drops a late result after
 * the source has returned it, so the last result returned isn't necessarily the
 * one on screen. Instead, each return releases the kept mappings none of whose
 * options are shown now. By then every earlier result has been shown or dropped,
 * so this holds at most the result on screen plus the new one.
 */
private class QueryMappings(private val workspace: Workspace, private val uri: String) {
    private val kept = mutableListOf<Pair<WorkspaceMapping, List<Completion>>>()

    /** A query returned [options]; keep its [mapping] if [needed]. */
    fun returned(mapping: WorkspaceMapping?, options: List<Completion>, needed: Boolean) {
        val shown = workspace.getFile(uri)?.session?.state?.let(::currentCompletions).orEmpty()
        kept.removeAll { (keptMapping, keptOptions) ->
            val gone = keptOptions.none { option -> shown.any { it === option } }
            if (gone) workspace.releaseMapping(keptMapping)
            gone
        }
        if (mapping == null) return
        if (needed) kept += mapping to options else workspace.releaseMapping(mapping)
    }
}

/**
 * Register the language-server [completion source][serverCompletionSource] as
 * the editor's autocompletion source.
 *
 * Ports upstream `@codemirror/lsp-client`'s `serverCompletion`. The returned
 * [Extension] installs `:autocomplete`'s [autocompletion] (configured with the
 * server source as the [override][CompletionConfig.override] source) plus
 * [snippets] support so snippet completions can be tab-navigated.
 *
 * **Deviation from upstream:** kodemirror's `CompletionContext` does not expose
 * the editor view/session, so the source cannot look the [LSPPlugin] up from the
 * context the way upstream does. Instead [client]/[uri] are captured here. As a
 * consequence the non-`override` upstream path (registering the source as
 * editor *language data* alongside other sources) is not available — kodemirror
 * `:autocomplete` only consults [CompletionConfig.override], so this always
 * installs the source there. [ServerCompletionConfig.override] is accepted for
 * API parity but does not change behavior; see the follow-up note below.
 *
 * @param client The LSP client wrapping the language server.
 * @param uri The document URI for this editor's file.
 * @param config Completion configuration. See [ServerCompletionConfig].
 */
fun serverCompletion(
    client: LSPClient,
    uri: String,
    config: ServerCompletionConfig = ServerCompletionConfig()
): Extension {
    // Register the LSP source as an ASYNC override. The framework launches it on
    // the editor's coroutine scope and dispatches the result when it resolves —
    // the previous `asyncCompletionSource` (blocking) bridge is unsupported on
    // wasmJs (it throws), so completion never opened on web (#109). The suspend
    // source works uniformly on jvm/wasmJs/native this way.
    val source: SuspendCompletionSource = serverCompletionSource(client, uri, config)
    return ExtensionList(
        listOf(
            autocompletion(CompletionConfig(asyncOverride = listOf(source))),
            snippets()
        )
    )
}
