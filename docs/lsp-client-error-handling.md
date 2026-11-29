# lsp-client: how failed server calls surface

Decided for 0.4.0 (#238). Jason's ruling, 2026-11-25: "we should at least log and maybe think
about a way for callers to observe them".

## Before

Six request sites wrapped their server call in `try { … } catch (e: CancellationException)
{ throw e }`, a guard with no broad catch after it, so it did nothing. A failed format, definition,
references or rename request threw out of `LSPClient.scope`. That scope has no exception handler,
so the failure reached the platform's uncaught-exception handler, which crashes the app on Android.
The user saw nothing. The plugin's own `didOpen`/`didChange`/`didClose` launches had the same gap.

## Upstream (`@codemirror/lsp-client` 6.3.1)

- The commands the user runs (definition and its siblings, references, rename, format, and
  signature help when invoked explicitly) pass a rejected request to `LSPPlugin.reportError`, which
  shows a dialog in the editor.
- Hover, completion and automatic signature help leave the rejection to the console, through
  `logException` in `@codemirror/view` or as an unhandled rejection.

## The port

Two channels, matching upstream's split.

1. **`LSPClientConfig.onRequestError: ((LSPRequestException) -> Unit)?`** gets the failures that
   upstream sends to `reportError`. `LSPRequestException` carries upstream's message (for example
   "Rename request failed"), the file's `uri`, and the server's exception as its `cause`. A caller
   that wants to show the user something (a snackbar, a status line, a dialog like upstream's) sets
   this.
2. **`logException` on the requesting editor** is the default. When `onRequestError` is null, the
   failures above are logged this way. Background failures (hover, completion, automatic signature
   help, and the plugin's lifecycle notifications) are always logged this way. A caller observes
   them with the existing `exceptionSink` facet. With no sink installed they go to stderr.

The request sites share one internal helper, `LSPClient.reportingErrors(session, uri, failure)
{ … }`. It rethrows cancellation, reports any other `Exception`, and returns null in its place.
Each site already treats a null response as "nothing to do", so a failure leaves the editor as it
was. Upstream also leaves the editor unchanged on failure.

### Why a callback and not a `Flow`

The callback is the smallest thing that covers the ask, and it fits the rest of `LSPClientConfig`,
which is plain values and lambdas. A caller that wants a `Flow` can bridge one in a single line
(`MutableSharedFlow.tryEmit`). Going the other way, a `Flow` on the client would need a scope and
buffer policy chosen for every caller.

### Deviation

Upstream renders the error itself, in a dialog. The port doesn't. There is no DOM dialog to port,
and a Compose prompt is the caller's call to make, so the default is to log.
