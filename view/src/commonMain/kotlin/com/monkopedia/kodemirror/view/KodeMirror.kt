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
package com.monkopedia.kodemirror.view

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.monkopedia.kodemirror.state.ChangeSpec
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.Extension
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.Transaction
import com.monkopedia.kodemirror.state.TransactionSpec
import com.monkopedia.kodemirror.state.asDoc
import com.monkopedia.kodemirror.state.asInsert
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The main editor composable.
 *
 * Wires up the [EditorSession] with plugin hosting, layout caching, and
 * input handling, then renders the editor content.
 *
 * ## Height contract
 *
 * The editor fills the height it is given. Callers should place it under a
 * **bounded** vertical constraint — e.g. a parent that constrains height, or
 * `Modifier.height(...)` / `Modifier.heightIn(max = ...)`. Under a bounded
 * height the inner line list scrolls and caret reveal (scroll-into-view) keeps
 * the caret on screen, matching CodeMirror 6, where the editor scroller is
 * given a height (often a `max-height`).
 *
 * If the editor is placed under an **unbounded** vertical constraint — e.g. a
 * parent with `Modifier.verticalScroll(...)`, `wrapContentHeight()`, or inside
 * another vertically scrolling container — there is no bounded height to fill.
 * In that case the editor grows to its full content height (the whole document
 * is laid out and the outer container scrolls). It will NOT collapse to zero
 * height. Note that under unbounded constraints the editor's own
 * scroll-into-view cannot keep the caret visible (there is nothing to scroll
 * within the editor); the surrounding scroll container governs visibility.
 *
 * @param session  The [EditorSession] to display.
 * @param modifier Modifier applied to the outermost container.
 */
@Composable
fun KodeMirror(session: EditorSession, modifier: Modifier = Modifier) {
    val impl = session as EditorSessionImpl
    val state by session::state

    // Attach the coroutine scope to the session BEFORE constructing the plugin
    // host. syncToState() builds the view plugins, and some plugins (e.g.
    // HoverTooltipPlugin) read session.coroutineScope eagerly in their
    // initializer; if the scope isn't attached yet that read throws
    // "EditorSession is not attached to a KodeMirror composable" (#92).
    val compositionScope = rememberCoroutineScope()
    impl.backingCoroutineScope = compositionScope

    // The view plugins are built during composition, so the first frame already
    // has their decorations. A composition can be abandoned, though, and then no
    // effect runs, so PluginHostOwner destroys them in that case (#288).
    val pluginHost = remember(session) { PluginHostOwner(impl) }.host
    val lineLayoutCache = remember(session) { LineLayoutCache() }
    // Deferred layouts: onGloballyPositioned fires bottom-up (children before
    // parent), so editorCoordinates is null on the first layout pass. We store
    // the child coordinates here and populate the cache once the parent fires.
    val pendingLineLayouts = remember(session) {
        mutableMapOf<Int, PendingLineLayout>()
    }
    // TextLayoutResult per line, populated from onTextLayout (always reliable).
    // Used as a fallback for tap positioning when lineLayoutCache is incomplete.
    val textLayoutResults = remember(session) {
        mutableMapOf<Int, TextLayoutResult>()
    }

    val clipboardManager = LocalClipboardManager.current

    // Wire up session internals eagerly (during composition, not in a side
    // effect) so that TooltipLayer and the hover pointerInput block can access
    // pluginHost on the very first frame.  DisposableEffect still handles
    // cleanup on dispose; the repeated assignments on recomposition are
    // harmless because remember() always returns the same instances.
    impl.pluginHost = pluginHost
    impl.lineLayoutCache = lineLayoutCache
    impl.clipboardManager = clipboardManager

    DisposableEffect(session) {
        onDispose {
            // Plugins go first, while the session is still attached: a plugin's
            // destroy() may use session.coroutineScope, and upstream's
            // EditorView.destroy() likewise destroys plugins before anything else.
            // PluginHostOwner covers the abandoned composition, where this never runs.
            pluginHost.destroy()
            if (impl.pluginHost === pluginHost) impl.pluginHost = null
            lineLayoutCache.clear()
            impl.lineLayoutCache = null
            impl.backingCoroutineScope = null
            impl.clipboardManager = null
        }
    }

    // Derive rendering data from current state
    val theme = state.facet(editorTheme)
    // Upstream's base direction is the content element's CSS `direction`; here it is the
    // composition's layout direction, which lines are also laid out in (#605). With
    // perLineTextDirection each line is laid out in the direction of its own text instead, as
    // textDirectionAt reports it.
    val layoutDirection = LocalLayoutDirection.current
    SideEffect {
        impl.layoutDirection =
            if (layoutDirection == LayoutDirection.Rtl) Direction.RTL else Direction.LTR
    }
    val perLineDirection = state.facet(perLineTextDirection)
    val contentStyle = state.facet(editorContentStyle).let { style ->
        val colored =
            if (style.color == Color.Unspecified) style.copy(color = theme.foreground) else style
        if (perLineDirection && colored.textDirection == TextDirection.Unspecified) {
            colored.copy(textDirection = TextDirection.Content)
        } else {
            colored
        }
    }
    val allPanels = buildList {
        state.facet(showPanel)?.let { add(it) }
        addAll(state.facet(showPanels))
    }
    val topPanels = allPanels.filter { it.top }
    val bottomPanels = allPanels.filter { !it.top }
    val hasGutters = state.facet(gutters).isNotEmpty()
    // Line-wrapping mode. Default (false) matches CodeMirror 6: long lines do
    // not wrap and the content scrolls horizontally. When the `lineWrapping`
    // extension is present, lines soft-wrap onto multiple visual rows instead.
    val wrapLines = state.facet(lineWrappingFacet)
    val viewport = Viewport(0, state.doc.length)
    // Compute columnItems when state changes. Decorations (both from
    // facets and plugins) are derived from state, so `state` is a
    // sufficient remember key. Avoid using list concatenation results
    // as keys — the `+` operator creates a new reference every
    // composition, defeating memoization.
    val columnItems = remember(state) {
        val extensionDecos = state.facet(decorations)
        val pluginDecos = pluginHost.collectDecorations()
        buildColumnItems(state, viewport, extensionDecos + pluginDecos)
    }

    // Key the scroll states to `session` like every sibling per-session state
    // above (pluginHost/lineLayoutCache/pendingLineLayouts/textLayoutResults).
    // If they used rememberLazyListState()/rememberScrollState() they would
    // survive a session swap, carrying the previous document's
    // firstVisibleItemIndex/offset and scroll range into the new document and
    // wedging scrolling across swaps between different-length docs (#166).
    val lazyState = remember(session) { LazyListState() }
    // Shared horizontal scroll state for the content area. In the default
    // no-wrap mode this lets long lines extend past the viewport and remain
    // reachable; all lines share one state so they scroll together while the
    // gutter (rendered outside the scroll region) stays fixed.
    val horizontalScrollState = remember(session) { ScrollState(0) }

    val currentColumnItems = rememberUpdatedState(columnItems)

    // Track Alt key state for rectangular selection
    var altPressed by remember { mutableStateOf(false) }

    // Track editor layout coordinates for position mapping
    var editorCoordinates: LayoutCoordinates? by remember { mutableStateOf(null) }

    // Focus management
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Requesting Compose focus is not enough to raise a soft keyboard once the
    // hidden field already holds focus: with no focus *change* there is no new
    // startInput, so the platform is never asked to show the IME. Compose's own
    // BasicTextField calls show() explicitly for that case
    // (CoreTextField.requestFocusAndShowKeyboardIfNeeded); the editor's tap
    // handler below does the same (#303).
    val keyboardController = LocalSoftwareKeyboardController.current

    // Auto-focus the hidden text field when the editor first appears
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // The keydowns the platform callback already ran, so that onPreviewKeyEvent skips
    // them when Compose delivers them too. The document-level listener fires in capture
    // phase BEFORE Compose processes the event, which may be a frame later.
    val rawKeys = remember { RawKeyLog() }

    // The text a key-event path (document-level handler / onPreviewKeyEvent)
    // already entered for the keystroke in flight, whose echo through the hidden
    // text field must therefore be dropped. Declared here, rather than inside
    // EditorContent, so the document-level key handler below can update it.
    //
    // It holds the *text* rather than a bare flag so its lifetime is bounded by
    // the keystroke that armed it on every target. A boolean armed by the key
    // paths and cleared only by the wasmJs-only document handler latched on for
    // good on JVM/Android/native, where that handler is a no-op — one Backspace
    // and the editor never accepted text again (#294).
    val pendingEcho = remember { arrayOfNulls<String>(1) }

    // Register a platform-level key handler that receives ALL keydown events.
    // This is the primary input path on wasmJs because Playwright (and some
    // headless environments) dispatch key events to BODY rather than the
    // canvas in the shadow DOM, so Skiko never generates Compose KeyEvents.
    // For real users, both this callback AND onPreviewKeyEvent may see a
    // keydown — rawKeys prevents double-handling.
    DisposableEffect(session) {
        val token = platformRegisterKeyHandler handler@{ key, ctrl, alt, meta, shift ->
            // The handler sees every keydown on the page, but only the focused editor's
            // are this editor's, as upstream only listens on its own content element.
            // Otherwise the first editor registered took every key, wherever the focus
            // was (#557).
            if (!impl.hasFocus) return@handler false
            // A browser Tab in tab-focus mode never reaches Compose: when focus has
            // somewhere else to go in the composition it moves there and the Tab is
            // prevented; otherwise the editor lets go of focus and the browser's own
            // traversal takes it out of the canvas, which is upstream's behaviour
            // (#620). Left to Compose instead, the hidden text field would consume the
            // Tab and trap the keyboard, and an editor that kept Compose focus would
            // pull DOM focus straight back to its textarea.
            if (key == "Tab" && impl.tabFocusKeydown(key)) {
                platformStopKeyPropagation()
                if (focusManager.tabOutOf(impl, back = shift)) return@handler true
                focusManager.clearFocus()
                return@handler false
            }
            pendingEcho[0] = null
            val handled = handleRawKeyEvent(session, key, ctrl, alt, meta, shift)
            rawKeys.record(key, ctrl, alt, meta, shift, handled)
            if (handled) {
                // A plain printable char entered here still triggers an
                // onValueChange echo on the hidden field even when onPreviewKeyEvent
                // does NOT fire on the live wasmJs build — so arm echo suppression
                // directly rather than relying on onPreviewKeyEvent to bridge it (#109).
                if (key.length == 1 && !ctrl && !alt && !meta && !key[0].isISOControl()) {
                    pendingEcho[0] = key
                }
            }
            handled
        }
        onDispose {
            platformUnregisterKeyHandler(token)
        }
    }

    val density = LocalDensity.current
    val lineHeightDp = with(density) { contentStyle.lineHeight.toDp() }

    // Compute gutter width based on digit count + padding (5dp + 3dp)
    val configs = state.facet(gutters)
    val gutterWidthDp = if (hasGutters) {
        val maxDigits = state.doc.lines.toString().length
        val charWidthDp = with(density) {
            (contentStyle.fontSize.toPx() * 0.65f).toDp()
        }
        val lineNumberWidth = charWidthDp * maxDigits +
            theme.layout.gutterStartPadding + theme.layout.gutterEndPadding
        val extraGutterWidth =
            theme.layout.customGutterWidth *
                configs.count { it.type != GutterType.LineNumbers && it.lineMarker != null }
        lineNumberWidth + extraGutterWidth
    } else {
        0.dp
    }

    // Content height in px (top padding + items + bottom padding)
    val contentHeightPx = with(density) {
        (
            theme.layout.contentTopPadding + lineHeightDp * columnItems.size +
                theme.layout.contentBottomPadding
            ).toPx()
    }

    // Honor transaction.scrollIntoView: when a dispatched transaction requests
    // it, scroll the line list so the primary selection head becomes visible.
    // This drives caret-reveal on cursor moves (#33) and the search-jump reveal
    // for vim `n`/`N` and similar selection jumps (#58). Without this, an
    // off-screen target lands invisibly because the LazyColumn never scrolls.
    //
    // In no-wrap mode this also scrolls HORIZONTALLY so the caret stays in view
    // when it moves past the right or left content edge (#69), the horizontal
    // analog of the vertical reveal above.
    //
    // Observe via snapshotFlow (outside composition) rather than keying a
    // LaunchedEffect directly on the request value: running a scroll while the
    // LazyColumn is still mid-(sub)composition can trip the Compose runtime.
    val contentStartPaddingPx = with(density) { 6.dp.toPx() }
    val gutterWidthPx = with(density) { gutterWidthDp.toPx() }
    val contentTopPaddingPx = with(density) {
        theme.layout.contentTopPadding.toPx()
    }
    LaunchedEffect(session) {
        snapshotFlow { impl.scrollRequest }
            .collect { request ->
                if (request == null) return@collect
                try {
                    val items = currentColumnItems.value
                    val targetIndex = items.indexOfFirst { item ->
                        when (item) {
                            is ColumnItem.TextLine ->
                                request.target >= item.from.value &&
                                    request.target <= item.to.value
                            is ColumnItem.BlockWidgetItem -> false
                        }
                    }
                    if (targetIndex >= 0) {
                        scrollItemIntoView(lazyState, targetIndex)

                        // Horizontal reveal (no-wrap mode only). Wrapped lines
                        // never overflow horizontally, so there is nothing to
                        // scroll.
                        if (!wrapLines) {
                            val line = items[targetIndex] as? ColumnItem.TextLine
                            val layout = line?.let {
                                textLayoutResults[it.lineNumber.value]
                            }
                            val coordsWidth = editorCoordinates?.size?.width
                            if (line != null &&
                                layout != null &&
                                coordsWidth != null
                            ) {
                                // Map the document offset within the line to the
                                // rendered-text offset (tab expansion, inline
                                // widgets), exactly as the cursor is drawn, then
                                // read its x in line-local pixels (0 = line
                                // start, before the 6.dp padding).
                                val offsetInLine =
                                    (request.target - line.from.value)
                                        .coerceIn(
                                            0,
                                            line.to.value - line.from.value
                                        )
                                val mappedOffset = toRenderedOffset(
                                    offsetInLine,
                                    line.offsetMap
                                )
                                // Clamp to the LAYOUT's text length, not the doc
                                // line length: `layout` is a cached
                                // TextLayoutResult that lags the doc by a frame
                                // during typing and the offset map can expand the
                                // offset, so mappedOffset can exceed the
                                // layout's text — getCursorRect would throw
                                // "offset out of bounds" (#152).
                                val layoutLen = layout.layoutInput.text.length
                                val cursorX = layout
                                    .getCursorRect(
                                        mappedOffset.coerceIn(0, layoutLen)
                                    )
                                    .left

                                // Content viewport width = editor width minus
                                // the gutter and the 6.dp content start padding.
                                // This mirrors posFromVisibleItems'
                                // contentStartPx so the forward (offset->x) and
                                // inverse (x->offset) maps agree.
                                val gutter =
                                    if (hasGutters) gutterWidthPx else 0f
                                val viewportPx =
                                    coordsWidth - gutter - contentStartPaddingPx
                                if (viewportPx > 0f) {
                                    val scroll =
                                        horizontalScrollState.value.toFloat()
                                    val marginPx = 24f
                                    val target = when {
                                        cursorX < scroll + marginPx ->
                                            cursorX - marginPx
                                        cursorX > scroll + viewportPx - marginPx ->
                                            cursorX - viewportPx + marginPx
                                        else -> null
                                    }
                                    if (target != null) {
                                        val clamped = target.coerceIn(
                                            0f,
                                            horizontalScrollState.maxValue
                                                .toFloat()
                                        )
                                        horizontalScrollState.scrollTo(
                                            clamped.roundToInt()
                                        )
                                    }
                                }
                            }
                        }
                    }
                    impl.consumeScrollRequest(request)
                } catch (t: Throwable) {
                    // A single failed reveal must never permanently kill the
                    // collector. If the body throws, the LaunchedEffect would
                    // complete exceptionally and is not relaunched (key
                    // `session` is unchanged), leaving scroll-into-view dead for
                    // the rest of the session (#155). Swallow the failure, still
                    // consume the request so a persistently-bad one isn't
                    // retried forever, and keep collecting — failing one UI
                    // reveal for a frame is correct; dying permanently is not.
                    // Rethrow CancellationException so structured cancellation
                    // (effect disposal) still tears the coroutine down.
                    if (t is CancellationException) throw t
                    impl.consumeScrollRequest(request)
                }
            }
    }

    // Mirror the horizontal scroll offset into the session for test
    // observability (parallels lastFirstVisibleItem / lastVisibleItemCount).
    LaunchedEffect(session) {
        snapshotFlow { horizontalScrollState.value }
            .collect { impl.lastHorizontalScrollPx = it }
    }

    // The single hit-test entry point for all pointer interactions (tap, drag,
    // hover, drop-cursor). It resolves a document position from the LIVE
    // LazyColumn layout (posFromVisibleItems) so it tracks scrolling, and only
    // falls back to the cache-based posAtCoords when there are no visible text
    // lines at all (empty doc / first frame). This is the #165 fix: the cache's
    // line positions go stale after a scroll-without-recomposition, so routing
    // every hit-test through the live layout keeps clicks/drags/hover on the
    // glyph under the pointer instead of its pre-scroll position.
    val resolvePos: (Offset) -> Int? = { offset ->
        val pos = posFromVisibleItems(
            offset,
            lazyState,
            columnItems,
            textLayoutResults,
            hasGutters,
            gutterWidthDp,
            density,
            if (wrapLines) 0 else horizontalScrollState.value,
            contentTopPaddingPx
        ) ?: session.posAtCoords(offset.x, offset.y)
        // Drop — never clamp — a result the current document cannot contain.
        // Pointer events are delivered before the frame's composition, so a
        // document swapped in from outside a gesture (setDoc, an LSP edit) can
        // land between the event and the recomposition that re-derives the
        // layout from it. Everything above is then self-consistent but
        // describes the PREVIOUS document, and there is no honest mapping from
        // such a position into the new one. Coercing it into range would place
        // the caret somewhere the user did not click and say nothing about it;
        // returning null makes the gesture a no-op, so the click is simply lost
        // and the next one — against a settled layout — lands correctly.
        pos?.takeIf { it in 0..session.state.doc.length }
    }

    // The two gesture coroutines below are keyed on `session`, and a session
    // keeps its identity when its document changes — so their key never fires
    // and the handler lambda they were started with is the one they keep. Held
    // directly, `resolvePos` would be whichever composition's copy happened to
    // be current when the first pointer event started them, closed over that
    // composition's `columnItems` — the OLD document's line spans. Clicking
    // after the document was replaced with a shorter one then resolved through
    // a line start past the new document's end and the dispatch threw
    // "Selection points outside of document" (#313). Reading the latest
    // resolver keeps the gesture coroutines stable and their hit-testing
    // current, the same treatment `currentColumnItems` gets above.
    val currentResolvePos by rememberUpdatedState(resolvePos)

    // Upstream's `defaultCharacterWidth`: the width of a sample line divided by its length.
    // (Upstream measures a short drawn line when there is one; for a monospace font, the
    // default, the two agree.)
    val textMeasurer = rememberTextMeasurer()
    val defaultCharWidthPx = remember(textMeasurer, contentStyle) {
        textMeasurer.measure(CHAR_WIDTH_SAMPLE, contentStyle).size.width /
            CHAR_WIDTH_SAMPLE.length.toFloat()
    }
    SideEffect { impl.defaultCharacterWidth = defaultCharWidthPx }
    // Upstream's `absoluteColumn`: the column under a pointer, counted in default character
    // widths from the start of the content, whatever line it is on (#512).
    val columnAt: (Offset) -> Int = { offset ->
        val scroll = if (wrapLines) 0 else horizontalScrollState.value
        val contentStart = (if (hasGutters) gutterWidthPx else 0f) + contentStartPaddingPx
        val charWidth = impl.defaultCharacterWidth
        if (charWidth > 0f) {
            (abs(offset.x + scroll - contentStart) / charWidth).roundToInt()
        } else {
            -1
        }
    }
    val currentColumnAt by rememberUpdatedState(columnAt)

    CompositionLocalProvider(
        LocalEditorTheme provides theme,
        LocalContentTextStyle provides contentStyle,
        LocalEditorSession provides session
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .boundUnconstrainedHeight(contentHeightPx)
        ) {
            for (panel in topPanels) {
                Box(Modifier.fillMaxWidth().background(theme.panelBackground)) {
                    panel.content(this)
                }
                Box(
                    Modifier.fillMaxWidth().height(theme.layout.panelBorderWidth)
                        .background(theme.panelBorderColor)
                )
            }
            Box(
                modifier = Modifier
                    .testTag("KodeMirror")
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        editorCoordinates = coords
                        // Process pending line layouts synchronously.
                        // onGloballyPositioned fires bottom-up: children
                        // stored their data in pendingLineLayouts because
                        // editorCoordinates was null when they fired. Now
                        // that the parent has coordinates, drain the map.
                        if (pendingLineLayouts.isNotEmpty()) {
                            val pending = pendingLineLayouts.toMap()
                            pendingLineLayouts.clear()
                            for ((_, p) in pending) {
                                if (p.coords.isAttached) {
                                    val pos = coords.localPositionOf(
                                        p.coords,
                                        Offset.Zero
                                    )
                                    lineLayoutCache.store(
                                        p.lineNumber,
                                        p.lineFrom,
                                        pos.y,
                                        pos.x,
                                        p.result,
                                        p.offsetMap
                                    )
                                }
                            }
                        }
                    }
                    .drawEditorBackground(
                        theme = theme,
                        hasGutters = hasGutters,
                        gutterWidthDp = gutterWidthDp,
                        contentHeightPx = contentHeightPx
                    )
                    .onPreviewKeyEvent { event ->
                        altPressed = event.isAltPressed
                        false
                    }
                    .pointerInput(session) {
                        // Unified tap/drag handler: always request focus on
                        // pointer down BEFORE deciding if it's a tap or drag.
                        // This fixes the race condition (issue #2) where
                        // separate tap/drag coroutines competed for the DOWN
                        // event and focus could be skipped.
                        awaitEachGesture {
                            // Consume the down, as detectTapAndPress does for a
                            // text field. On wasmJs that is what makes Compose
                            // call preventDefault() on the browser event;
                            // without it the default action moves DOM focus to
                            // the tabindex=0 <canvas> and blurs the backing
                            // <textarea>, the only element a soft keyboard is
                            // raised for (#303). Children (line-list scroll,
                            // gutter clicks) see the Main pass first, so this
                            // does not take the gesture away from them.
                            val down = awaitFirstDown().also { it.consume() }
                            // Focus immediately on any pointer down, and ask for
                            // the keyboard even when focus does not change —
                            // otherwise one the user dismissed never comes back.
                            focusRequester.requestFocus()
                            keyboardController?.show()

                            val downPosition = down.position
                            var isDrag = false
                            var dragStart = downPosition
                            var dragCurrent = downPosition

                            // A touch drag is not ours to take. The line list
                            // (LazyColumn) and the line content
                            // (horizontalScroll) are children of this node, so
                            // they see the Main pass first and `scrollable`
                            // claims any drag whose pointer is not a mouse —
                            // which is exactly why a mouse drag selects here and
                            // a finger drag did not (#311). Scrolling with a
                            // finger must keep working, so instead of taking the
                            // drag back, wait: a press held in place past the
                            // long-press timeout starts a selection and the
                            // moves after it are consumed in the Initial pass,
                            // ahead of the scroll containers. That is CodeMirror
                            // 6's mobile behaviour too — a plain drag scrolls,
                            // a long press begins a selection.
                            val hold = if (down.type != PointerType.Mouse) {
                                awaitTouchLongPress(
                                    down.id,
                                    downPosition,
                                    viewConfiguration.touchSlop,
                                    viewConfiguration.longPressTimeoutMillis
                                )
                            } else {
                                // A mouse never waits: `scrollable` ignores
                                // mouse drags, so this one was always ours.
                                TouchHoldOutcome.Moved
                            }

                            if (hold == TouchHoldOutcome.LongPress) {
                                // Anchor the selection where the finger has been
                                // resting, then extend it for as long as the
                                // finger moves.
                                handleDrag(
                                    session,
                                    downPosition,
                                    downPosition,
                                    currentResolvePos
                                )
                                session.plugin(dropCursorViewPlugin)
                                    ?.moveTo(currentResolvePos(downPosition))
                                while (true) {
                                    val event = awaitPointerEvent(
                                        PointerEventPass.Initial
                                    )
                                    val change = event.changes.firstOrNull {
                                        it.id == down.id
                                    } ?: break
                                    // Consuming in the Initial pass is what
                                    // keeps the scroll containers out: they read
                                    // the Main pass and skip a change that is
                                    // already consumed.
                                    change.consume()
                                    if (change.changedToUpIgnoreConsumed()) break
                                    dragCurrent = change.position
                                    handleDrag(
                                        session,
                                        downPosition,
                                        dragCurrent,
                                        currentResolvePos
                                    )
                                    session.plugin(dropCursorViewPlugin)
                                        ?.moveTo(currentResolvePos(dragCurrent))
                                }
                                session.plugin(dropCursorViewPlugin)
                                    ?.moveTo(null)
                                return@awaitEachGesture
                            }

                            if (hold == TouchHoldOutcome.Released) {
                                // Lifted before the timeout: the pointer is
                                // already up, so there is no slop to wait for.
                                val pos = currentResolvePos(downPosition)
                                    ?: return@awaitEachGesture
                                session.dispatch(
                                    TransactionSpec(
                                        selection = SelectionSpec
                                            .CursorSpec(DocPos(pos))
                                    )
                                )
                                return@awaitEachGesture
                            }

                            // Try to detect if this becomes a drag
                            val slopChange = awaitTouchSlopOrCancellation(
                                down.id
                            ) { change, overSlop ->
                                change.consume()
                                isDrag = true
                                dragCurrent = change.position
                            }

                            if (slopChange != null && isDrag) {
                                // It's a drag — handle drag selection
                                dragStart = downPosition
                                if (altPressed) {
                                    handleRectangularDrag(
                                        session,
                                        dragStart,
                                        dragCurrent,
                                        currentResolvePos,
                                        currentColumnAt
                                    )
                                } else {
                                    handleDrag(
                                        session,
                                        dragStart,
                                        dragCurrent,
                                        currentResolvePos
                                    )
                                }
                                session.plugin(dropCursorViewPlugin)
                                    ?.moveTo(currentResolvePos(dragCurrent))

                                drag(slopChange.id) { change ->
                                    change.consume()
                                    dragCurrent = change.position
                                    if (altPressed) {
                                        handleRectangularDrag(
                                            session,
                                            dragStart,
                                            dragCurrent,
                                            currentResolvePos,
                                            currentColumnAt
                                        )
                                    } else {
                                        handleDrag(
                                            session,
                                            dragStart,
                                            dragCurrent,
                                            currentResolvePos
                                        )
                                    }
                                    session.plugin(dropCursorViewPlugin)
                                        ?.moveTo(currentResolvePos(dragCurrent))
                                }
                                // Drag ended
                                session.plugin(dropCursorViewPlugin)
                                    ?.moveTo(null)
                            } else if (!isDrag) {
                                // Pointer released without exceeding slop —
                                // treat as a tap for cursor positioning.
                                val pos = currentResolvePos(downPosition)
                                    ?: return@awaitEachGesture
                                session.dispatch(
                                    TransactionSpec(
                                        selection = SelectionSpec
                                            .CursorSpec(DocPos(pos))
                                    )
                                )
                            } else {
                                // Drag cancelled
                                session.plugin(dropCursorViewPlugin)
                                    ?.moveTo(null)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        // Hold the editor's focus for the length of a press.
                        //
                        // Compose on Android takes focus away on a mouse or
                        // touchpad press: `AndroidComposeView.dispatchTouchEvent`
                        // applies `AutoClearFocusBehavior.CursorBased` — the
                        // platform default — AFTER the gesture handlers above
                        // have run, clearing focus whenever a cursor press lands
                        // outside the bounds of the focused node. The editor's
                        // focused node is the 1-dp hidden input, so no press in
                        // the editor ever lands inside it and every mouse click
                        // blanked the focus the gesture had just requested. The
                        // click still placed the caret correctly; it was the key
                        // after it that went nowhere (#259). A finger press is
                        // not a cursor press and never tripped this, which is the
                        // whole of the mouse/touch split the two suites saw.
                        //
                        // That clear is not forced, and a captured focus target
                        // refuses a non-forced clear, so capturing across the
                        // press vetoes it. Taken on the Final pass, which runs
                        // after every Main-pass handler in the tree and therefore
                        // after the gesture above has requested focus, and
                        // released as soon as the last pointer lifts so nothing
                        // else is ever kept from taking focus.
                        var focusCaptured = false
                        try {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(
                                        PointerEventPass.Final
                                    )
                                    val pressed = event.changes.any { it.pressed }
                                    if (pressed) {
                                        if (!focusCaptured) {
                                            focusCaptured =
                                                focusRequester.captureFocus()
                                        }
                                    } else if (focusCaptured) {
                                        focusRequester.freeFocus()
                                        focusCaptured = false
                                    }
                                }
                            }
                        } finally {
                            // Only reached when this node detaches. Compose
                            // cancels the press first, as a pressed=false event,
                            // so the loop above has normally released the
                            // capture already (#359 measured this on JVM and
                            // Android); this is a guard against that changing.
                            // Freeing through a requester whose node has gone
                            // throws, hence runCatching.
                            if (focusCaptured) {
                                runCatching { focusRequester.freeFocus() }
                            }
                        }
                    }
                    .pointerInput(session) {
                        awaitPointerEventScope {
                            var lastHoverDocPos: Int? = -1
                            while (true) {
                                val event = awaitPointerEvent(
                                    PointerEventPass.Main
                                )
                                val pos = event.changes
                                    .firstOrNull()?.position
                                if (pos != null) {
                                    val docPos = currentResolvePos(pos)
                                    if (docPos != lastHoverDocPos) {
                                        lastHoverDocPos = docPos
                                        val hoverTooltips =
                                            impl.pluginHost
                                                ?.collectHoverPlugins()
                                                ?: emptyList()
                                        for (plugin in hoverTooltips) {
                                            plugin.updateHoverAtPos(docPos)
                                        }
                                    }
                                }
                            }
                        }
                    }
            ) {
                EditorContent(
                    lazyState = lazyState,
                    focusRequester = focusRequester,
                    columnItems = columnItems,
                    hasGutters = hasGutters,
                    gutterWidthDp = gutterWidthDp,
                    lineHeightDp = lineHeightDp,
                    wrapLines = wrapLines,
                    horizontalScrollState = horizontalScrollState,
                    lineLayoutCache = lineLayoutCache,
                    pendingLineLayouts = pendingLineLayouts,
                    editorCoordinates = editorCoordinates,
                    textLayoutResults = textLayoutResults,
                    rawKeys = rawKeys,
                    pendingEcho = pendingEcho
                )
                // Visible horizontal scrollbar for no-wrap mode (#65). Only
                // shown when there is actual horizontal overflow and line
                // wrapping is off — otherwise the long-line content clips at the
                // right edge with no affordance on the Skiko canvas.
                if (!wrapLines && horizontalScrollState.maxValue > 0) {
                    HorizontalScrollbar(
                        scrollState = horizontalScrollState,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = if (hasGutters) gutterWidthDp else 0.dp)
                    )
                }
            }
            for (panel in bottomPanels) {
                Box(
                    Modifier.fillMaxWidth().height(theme.layout.panelBorderWidth)
                        .background(theme.panelBorderColor)
                )
                Box(Modifier.fillMaxWidth().background(theme.panelBackground)) {
                    panel.content(this)
                }
            }
        }
    }
}

/**
 * Builds the view plugins of one [KodeMirror] composition, and destroys them if that composition
 * is abandoned (#288). An abandoned composition runs no effects, so the `DisposableEffect` that
 * destroys them on an ordinary dispose never does. [onForgotten] is only a backstop: by then the
 * effect has already destroyed them, and destroying twice is a no-op.
 */
private class PluginHostOwner(private val session: EditorSessionImpl) : RememberObserver {
    // Publish the host on the session before its plugins are built. Bringing a plugin up can
    // dispatch a transaction (the parse worker resuming a parse parked while the view was
    // detached does, and the linter dispatches its first diagnostics from its constructor), and
    // EditorSessionImpl.dispatchTransaction reaches plugins through session.pluginHost.
    // Assigning it only after the plugins were built meant such a transaction updated no plugins
    // at all: the tree got re-parsed and the highlighter was never told (#284).
    val host = ViewPluginHost(session).also {
        session.pluginHost = it
        it.syncToState(session.state, null)
    }

    override fun onRemembered() {}

    override fun onForgotten() = release()

    override fun onAbandoned() = release()

    private fun release() {
        host.destroy()
        if (session.pluginHost === host) session.pluginHost = null
    }
}

/**
 * The text [event] enters as ordinary typing, or null when it enters none.
 *
 * Modified presses (Ctrl+A, Alt+X, ...) are shortcuts rather than text, and
 * control and special keys (Backspace, Enter, arrows) carry no insertable
 * character. Used both to insert a character the keymap left alone and to
 * recognise that same character coming back as an input echo.
 */
private fun typedText(event: KeyEvent): String? {
    if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return null
    val char = keyEventLayoutKey(event) ?: keyEventCharacter(event)?.toString() ?: return null
    return char.takeIf { it.length == 1 && !it[0].isISOControl() }
}

/** Inner content of the editor: hidden text field, line list, and tooltip layer. */
@Composable
private fun EditorContent(
    lazyState: LazyListState,
    focusRequester: FocusRequester,
    columnItems: List<ColumnItem>,
    hasGutters: Boolean,
    gutterWidthDp: Dp,
    lineHeightDp: Dp,
    wrapLines: Boolean,
    horizontalScrollState: ScrollState,
    lineLayoutCache: LineLayoutCache,
    pendingLineLayouts: MutableMap<Int, PendingLineLayout>,
    editorCoordinates: LayoutCoordinates?,
    textLayoutResults: MutableMap<Int, TextLayoutResult>,
    rawKeys: RawKeyLog,
    pendingEcho: Array<String?>
) {
    val session = LocalEditorSession.current
    val impl = session as EditorSessionImpl
    val focusManager = LocalFocusManager.current
    val state by session::state
    val theme = LocalEditorTheme.current
    val contentStyle = LocalContentTextStyle.current
    // Shared widest-line width: every no-wrap line is measured to this min so
    // all per-line horizontalScroll modifiers share one consistent scroll
    // range. Without it, short lines (laid out last) clobber the shared
    // ScrollState.maxValue to 0, breaking scrolling and the scrollbar (#67).
    val maxLineWidthPx = remember { mutableStateOf(0) }
    // Laid-out width of the per-line viewport (the weight(1f) box). In no-wrap
    // mode the content box scrolls horizontally, so it is measured with an
    // infinite max width and cannot learn the viewport width itself. We capture
    // the viewport's actual width here so a short line's content (and thus its
    // line-decoration background highlight) can fill the full viewport width
    // rather than stopping at the text width (#85). The viewport width is
    // weight-determined (independent of content width), so feeding it back into
    // the content min-width is loop-safe.
    val viewportWidthPx = remember { mutableStateOf(0) }
    val density = LocalDensity.current

    // Hidden text field for receiving IME/text input and key events
    var hiddenTextValue by remember {
        mutableStateOf(TextFieldValue(""))
    }
    // pendingEcho (hoisted to the caller) holds the text a key path already
    // entered for the keystroke in flight. On wasmJs, returning true from
    // onPreviewKeyEvent does NOT call preventDefault() on the DOM event, so the
    // browser still generates an input event that triggers onValueChange with
    // that same text; dropping it is what keeps the character from doubling.
    BasicTextField(
        value = hiddenTextValue,
        cursorBrush = SolidColor(Color.Transparent),
        onValueChange = { newValue ->
            if (newValue.text == pendingEcho[0]) {
                // Matching echoes stay suppressed for as long as they keep
                // arriving: one keystroke can produce more than one on wasmJs —
                // the browser input event, plus a re-fire when a completion popup
                // recomposes — and both must be dropped, otherwise the trigger
                // character is re-inserted (doubled) and the spurious doc-change
                // closes the just-opened completion popup (#109).
                hiddenTextValue = TextFieldValue("")
                return@BasicTextField
            }
            // Any other text is genuine input, so the keystroke's echo is over.
            // An empty value inserts nothing either way, and disarming on one
            // would let a second echo of the same keystroke through (#109).
            if (newValue.text.isNotEmpty()) {
                pendingEcho[0] = null
            }
            // Block text input when editor is read-only
            if (!session.editable) {
                hiddenTextValue = TextFieldValue("")
                return@BasicTextField
            }
            // Check if a vim-like extension wants to suppress text input.
            val shouldSuppress = session.state.facet(inputSuppressor)
                .any { it.invoke() }
            if (shouldSuppress) {
                hiddenTextValue = TextFieldValue("")
                return@BasicTextField
            }
            // Filter control characters (Tab, etc.) that leak through
            // when their key events aren't consumed by the keymap.
            // Preserve newlines — they are valid input (e.g. paste).
            val inserted = newValue.text.filter {
                it == '\n' || !it.isISOControl()
            }
            if (inserted.isNotEmpty()) {
                val sel = session.state.selection.main
                val from = sel.from
                val to = sel.to
                val newCursor = DocPos(from.value + inserted.length)
                session.dispatch(
                    TransactionSpec(
                        changes = ChangeSpec.Single(
                            from = from,
                            to = to,
                            insert = inserted.asInsert()
                        ),
                        selection = SelectionSpec.CursorSpec(newCursor),
                        userEvent = "input.type"
                    )
                )
            }
            // Reset to empty for next input
            hiddenTextValue = TextFieldValue("")
        },
        modifier = Modifier
            .testTag("KodeMirror_input")
            .size(1.dp)
            .alpha(0f)
            .focusRequester(focusRequester)
            .onFocusChanged { focusState ->
                impl.hasFocus = focusState.isFocused
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    // The document-level callback already ran this keydown (keymap and
                    // typing both) and recorded its echo; running it again would repeat
                    // it, so answer with the callback's verdict.
                    val claimed = rawKeys.claim(event)
                    // Tab-focus mode leaves Tab to focus traversal, as the browser's
                    // default action does for upstream. (A browser keydown never gets
                    // here; the document-level handler above deals with it.)
                    if (event.key == Key.Tab && impl.tabFocusKeydown("Tab")) {
                        return@onPreviewKeyEvent focusManager.tabOutOf(
                            impl,
                            back = event.isShiftPressed
                        )
                    }
                    claimed?.let { return@onPreviewKeyEvent it }
                    // Every keydown starts a fresh keystroke, so nothing is left to
                    // echo from the previous one. This runs on every target, which is
                    // what stops the suppression outliving its keystroke (#294).
                    pendingEcho[0] = null
                }
                val consumed = handleKeyEvent(session, event)
                if (consumed) {
                    // The keymap took the key, so any text the platform would
                    // still enter for it is a duplicate.
                    pendingEcho[0] = typedText(event)
                } else if (event.type == KeyEventType.KeyDown && session.editable) {
                    // When the keymap doesn't consume a printable character,
                    // insert it directly. On wasmJs with canvas focus, the
                    // browser doesn't generate a text input event on the
                    // BasicTextField's backing element, so onValueChange
                    // won't fire. This bridges the gap.
                    // Don't insert for modified keys (Ctrl+A, Alt+X, etc.)
                    // — those are shortcuts, not text input.
                    val char = typedText(event)
                    if (char != null) {
                        val sel = session.state.selection.main
                        val newCursor = DocPos(sel.from.value + char.length)
                        session.dispatch(
                            TransactionSpec(
                                changes = ChangeSpec.Single(
                                    from = sel.from,
                                    to = sel.to,
                                    insert = char.asInsert()
                                ),
                                selection = SelectionSpec.CursorSpec(newCursor),
                                userEvent = "input.type"
                            )
                        )
                        pendingEcho[0] = char
                        return@onPreviewKeyEvent true
                    }
                }
                consumed
            }
    )

    LazyColumn(
        state = lazyState,
        contentPadding = PaddingValues(
            top = theme.layout.contentTopPadding,
            bottom = theme.layout.contentBottomPadding
        )
    ) {
        items(
            items = columnItems,
            key = { item ->
                when (item) {
                    is ColumnItem.TextLine -> "line-${item.lineNumber}"
                    is ColumnItem.BlockWidgetItem -> "widget-${item.from}-${item.type}"
                }
            }
        ) { item ->
            when (item) {
                is ColumnItem.TextLine -> {
                    val capturedLineNum = item.lineNumber
                    val capturedFrom = item.from
                    var textLayout by remember {
                        mutableStateOf<TextLayoutResult?>(null)
                    }

                    // In no-wrap mode (CM6 default) each line occupies a single
                    // visual row of fixed height. In wrap mode the line may grow
                    // to multiple rows, so only pin a minimum height.
                    val lineModifier: Modifier = if (wrapLines) {
                        Modifier.fillMaxWidth().heightIn(min = lineHeightDp)
                    } else {
                        Modifier.fillMaxWidth().height(lineHeightDp)
                    }
                    var contentExtraModifier: Modifier = Modifier
                        .padding(start = 6.dp, end = 2.dp)
                    var hasLineBackground = false
                    for (deco in item.lineDecorations) {
                        val bg = deco.spec.style?.background
                        if (bg != null && bg != Color.Unspecified) {
                            contentExtraModifier = contentExtraModifier.background(bg)
                            hasLineBackground = true
                        }
                    }
                    // Test hook (#85): record the laid-out width of a
                    // background-highlighted line's content box so the
                    // regression test can assert the highlight fills the
                    // viewport in no-wrap mode rather than stopping at the text.
                    if (hasLineBackground && !wrapLines) {
                        contentExtraModifier = contentExtraModifier.onSizeChanged {
                            impl.lastActiveLineContentWidthPx = it.width
                        }
                    }
                    Row(
                        modifier = lineModifier,
                        // On a wrapped (multi-row) line, top-align so the gutter
                        // line number sits beside the first visual row rather
                        // than being centered across all rows.
                        verticalAlignment = if (wrapLines) {
                            Alignment.Top
                        } else {
                            Alignment.CenterVertically
                        }
                    ) {
                        if (hasGutters) {
                            GutterView(
                                session = session,
                                lineNumber = item.lineNumber.value,
                                modifier = Modifier.width(gutterWidthDp)
                            )
                        }
                        // Viewport box: fills the remaining width and clips to
                        // it. In no-wrap mode it scrolls horizontally so long
                        // lines stay reachable; the gutter (outside this box)
                        // stays fixed. In wrap mode there is no horizontal
                        // scroll — lines wrap to fit the width instead.
                        var viewportModifier: Modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                        if (!wrapLines) {
                            // Capture the viewport's actual visible width from
                            // the weight(1f) box (before the horizontalScroll,
                            // which would otherwise measure the child with an
                            // infinite max width). Used as an additional content
                            // min-width so highlights fill the viewport (#85).
                            viewportModifier = viewportModifier
                                .onSizeChanged { viewportWidthPx.value = it.width }
                                .horizontalScroll(horizontalScrollState)
                        }
                        Box(modifier = viewportModifier) {
                            // Content box holds the actual text at its natural
                            // width (no-wrap) or constrained to the viewport
                            // width (wrap). Selection overlay and layout capture
                            // live here so the recorded left offset already
                            // accounts for the horizontal scroll position,
                            // letting click->offset resolve across the full line.
                            var contentModifier: Modifier = Modifier
                                .fillMaxHeight()
                            contentModifier = if (wrapLines) {
                                contentModifier.fillMaxWidth()
                            } else {
                                // Min width = the wider of the widest line and
                                // the viewport. The first keeps long lines at
                                // their full natural width (uniform scroll range,
                                // #68); the second makes a short line's content
                                // (and its line-decoration background) fill the
                                // viewport instead of stopping at the text (#85).
                                val minW = with(density) {
                                    maxOf(
                                        maxLineWidthPx.value,
                                        viewportWidthPx.value
                                    ).toDp()
                                }
                                contentModifier
                                    .wrapContentWidth(
                                        align = Alignment.Start,
                                        unbounded = true
                                    )
                                    .widthIn(min = minW)
                            }
                            Box(
                                modifier = contentModifier
                                    .then(contentExtraModifier)
                                    .drawSelectionOverlay(
                                        state,
                                        item.from.value,
                                        item.to.value,
                                        theme,
                                        textLayout,
                                        item.offsetMap?.toRendered
                                    )
                                    .onGloballyPositioned { contentCoords ->
                                        val layout = textLayout
                                            ?: return@onGloballyPositioned
                                        val editorCoords = editorCoordinates
                                        if (editorCoords != null &&
                                            editorCoords.isAttached
                                        ) {
                                            val pos = editorCoords.localPositionOf(
                                                contentCoords,
                                                Offset.Zero
                                            )
                                            lineLayoutCache.store(
                                                capturedLineNum.value,
                                                capturedFrom.value,
                                                pos.y,
                                                pos.x,
                                                layout,
                                                item.offsetMap
                                            )
                                            pendingLineLayouts
                                                .remove(capturedLineNum.value)
                                        } else {
                                            pendingLineLayouts[capturedLineNum.value] =
                                                PendingLineLayout(
                                                    capturedLineNum.value,
                                                    capturedFrom.value,
                                                    contentCoords,
                                                    layout,
                                                    item.offsetMap
                                                )
                                        }
                                    }
                            ) {
                                LineText(
                                    text = item.content,
                                    inlineWidgets = item.inlineWidgets,
                                    style = contentStyle,
                                    softWrap = wrapLines,
                                    onTextLayout = { result: TextLayoutResult ->
                                        textLayout = result
                                        textLayoutResults[capturedLineNum.value] =
                                            result
                                        if (!wrapLines &&
                                            result.size.width > maxLineWidthPx.value
                                        ) {
                                            maxLineWidthPx.value = result.size.width
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                is ColumnItem.BlockWidgetItem -> {
                    item.widget.spec.widget.Content()
                }
            }
        }
    }

    // Sync viewport/height tracking for ViewUpdate flags.
    // Evict stale cache entries for scrolled-off lines.
    // IMPORTANT: lazyState.layoutInfo must NOT be read during
    // composition — it produces a new object every layout pass,
    // creating an infinite recomposition/layout cycle. Use
    // snapshotFlow to observe it outside of composition.
    val firstVisible = lazyState.firstVisibleItemIndex
    LaunchedEffect(firstVisible) {
        impl.lastFirstVisibleItem = firstVisible
    }
    LaunchedEffect(session) {
        snapshotFlow {
            lazyState.layoutInfo.visibleItemsInfo.let { items ->
                items.firstOrNull()?.index to items.size
            }
        }.collect { (startIdx, count) ->
            try {
                val startIndex = startIdx ?: 0
                impl.lastFirstVisibleItem = startIndex
                impl.lastVisibleItemCount = count
                val visibleLineNumbers = columnItems
                    .drop(startIndex)
                    .take(count.coerceAtLeast(1))
                    .filterIsInstance<ColumnItem.TextLine>()
                    .map { it.lineNumber.value }
                    .toSet()
                if (visibleLineNumbers.isNotEmpty()) {
                    lineLayoutCache.evict(visibleLineNumbers)
                }
            } catch (t: Throwable) {
                // Defense-in-depth (#155): this session-scoped collector drives
                // viewport tracking + stale-line cache eviction. A throw here
                // would complete the LaunchedEffect exceptionally and it would
                // not relaunch (key `session`), permanently breaking viewport
                // reporting and cache eviction for the session. Rethrow
                // CancellationException so disposal still cancels the coroutine.
                if (t is CancellationException) throw t
            }
        }
    }

    // Tooltip layer
    TooltipLayer(session = session)
}

/**
 * A custom horizontal scrollbar built entirely from commonMain Compose
 * primitives so it compiles on every target (jvm, android, wasmJs, native).
 *
 * The desktop/skiko `HorizontalScrollbar` is NOT usable here because the
 * androidMain source set depends on jvmMain, and that API does not exist on
 * Android. This draws a thin track with a draggable thumb instead.
 *
 * Thumb sizing: the visible fraction of the content is
 * `viewportPx / (viewportPx + scrollState.maxValue)`, so the thumb width is
 * `trackWidth * viewportFraction`. The thumb offset maps the scroll position
 * onto the remaining track travel: `(value / maxValue) * (trackWidth - thumb)`.
 *
 * Dragging maps thumb-track pixels back to content pixels by the inverse ratio
 * `(trackWidth - thumb)` of travel ↔ `maxValue` of scroll, so a full thumb
 * sweep scrolls the full content.
 */
@Composable
private fun HorizontalScrollbar(scrollState: ScrollState, modifier: Modifier = Modifier) {
    val theme = LocalEditorTheme.current
    val scope = rememberCoroutineScope()
    val thumbColor = theme.foreground.copy(alpha = 0.35f)
    val trackColor = theme.foreground.copy(alpha = 0.08f)

    var trackWidthPx by remember { mutableStateOf(0) }

    Box(
        modifier = modifier
            .testTag("KodeMirror_hscroll")
            .height(10.dp)
            .background(trackColor)
            .onSizeChanged { trackWidthPx = it.width }
    ) {
        val maxValue = scrollState.maxValue
        val trackWidth = trackWidthPx.toFloat()
        if (trackWidth > 0f && maxValue > 0) {
            // Visible fraction of the content -> thumb length as a fraction of
            // the track. The total content width in px is viewport + maxValue.
            val viewportFraction = trackWidth / (trackWidth + maxValue)
            val minThumbPx = with(LocalDensity.current) { 24.dp.toPx() }
            val thumbWidthPx = (trackWidth * viewportFraction)
                .coerceIn(minThumbPx.coerceAtMost(trackWidth), trackWidth)
            val travel = trackWidth - thumbWidthPx
            val thumbOffsetPx = if (maxValue > 0 && travel > 0f) {
                (scrollState.value.toFloat() / maxValue) * travel
            } else {
                0f
            }
            val density = LocalDensity.current
            val thumbWidthDp = with(density) { thumbWidthPx.toDp() }

            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetPx.roundToInt(), 0) }
                    .width(thumbWidthDp)
                    .height(8.dp)
                    .padding(vertical = 1.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(thumbColor)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { deltaPx ->
                            if (travel > 0f) {
                                // Map thumb-track pixels back to content
                                // pixels: full travel == full maxValue scroll.
                                val scrollDelta = deltaPx * (maxValue / travel)
                                scope.launch {
                                    scrollState.scrollBy(scrollDelta)
                                }
                            }
                        }
                    )
            )
        }
    }
}

/**
 * Guard the editor [Column] against an unbounded (`Infinity`) incoming
 * `maxHeight` (#33).
 *
 * The editor fills the height it is given. Under a bounded height this is a
 * no-op — the original constraints pass through unchanged and the inner line
 * list scrolls. But under an unbounded vertical constraint (a parent with
 * `Modifier.verticalScroll(...)`, `wrapContentHeight()`, or another scrolling
 * container) two things break:
 *  - `Column` `weight(1f)` distributes the *remaining* (infinite) space, which
 *    collapses the content Box — and the editor — to zero height; and
 *  - the inner `LazyColumn` throws, because a vertically-scrollable component
 *    may not be measured with an infinite `maxHeight`.
 *
 * To degrade gracefully we replace an infinite `maxHeight` with the document's
 * natural content height ([contentHeightPx], top/bottom padding + all lines).
 * The editor then grows to fit the whole document and the surrounding scroll
 * container scrolls it, instead of collapsing or crashing.
 */
private fun Modifier.boundUnconstrainedHeight(contentHeightPx: Float): Modifier =
    layout { measurable, constraints ->
        val effective = if (constraints.maxHeight == Constraints.Infinity) {
            constraints.copy(
                maxHeight = contentHeightPx.roundToInt().coerceAtLeast(0)
            )
        } else {
            constraints
        }
        val placeable = measurable.measure(effective)
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, 0)
        }
    }

/** Draw editor and gutter backgrounds behind content. */
private fun Modifier.drawEditorBackground(
    theme: EditorTheme,
    hasGutters: Boolean,
    gutterWidthDp: Dp,
    contentHeightPx: Float
): Modifier = drawWithContent {
    drawRect(theme.background)
    if (hasGutters) {
        val w = gutterWidthDp.toPx()
        val contentH = contentHeightPx.coerceAtMost(size.height)
        drawRect(
            color = theme.gutterBackground,
            topLeft = Offset.Zero,
            size = Size(w, contentH)
        )
        val bc = theme.gutterBorderColor
        if (bc != Color.Transparent) {
            drawLine(
                color = bc,
                start = Offset(w - 0.5f, 0f),
                end = Offset(w - 0.5f, contentH),
                strokeWidth = 1f
            )
        }
    }
    drawContent()
}

/**
 * Create and remember an [EditorSession] with the given document text and extensions.
 *
 * **Initial-value-only parameters:** [doc] and [extensions] are used only when the session
 * is first created. Subsequent recompositions with different values have no effect — the
 * session retains the state from its initial creation, including cursor position, selection,
 * and undo history.
 *
 * This matches CodeMirror 6's model, where an [EditorState] (and the view that owns it) is
 * created once and then mutated exclusively through transactions. To update the document or
 * reconfigure extensions after creation, dispatch a transaction via [EditorSession.dispatch]:
 *
 * ```kotlin
 * // Update document content
 * session.dispatch(TransactionSpec(changes = ChangeSpec.Single(0, session.state.doc.length, newDoc.asInsert())))
 *
 * // Reconfigure extensions
 * session.dispatch(TransactionSpec(effects = listOf(StateEffect.reconfigure(newExtensions))))
 * ```
 *
 * @param doc        Initial document text. Ignored after first composition.
 * @param extensions Initial set of extensions. Ignored after first composition.
 * @param onUpdate   Callback invoked for every transaction dispatched to the session.
 */
@Composable
fun rememberEditorSession(
    doc: String = "",
    extensions: Extension? = null,
    onUpdate: (Transaction) -> Unit = {}
): EditorSession = remember {
    val config = EditorStateConfig(
        doc = doc.asDoc(),
        extensions = extensions
    )
    EditorSession(EditorState.create(config), onUpdate)
}

/**
 * Create and remember an [EditorSession] from an [EditorStateConfig].
 *
 * **Initial-value-only parameter:** [config] is used only when the session is first created.
 * Subsequent recompositions with a different [config] have no effect — the session retains
 * the state from its initial creation, including cursor position, selection, and undo history.
 *
 * This matches CodeMirror 6's model, where an [EditorState] (and the view that owns it) is
 * created once and then mutated exclusively through transactions. To update the document or
 * reconfigure extensions after creation, dispatch a transaction via [EditorSession.dispatch].
 *
 * @param config   Initial editor state configuration. Ignored after first composition.
 * @param onUpdate Callback invoked for every transaction dispatched to the session.
 */
@Composable
fun rememberEditorSession(
    config: EditorStateConfig,
    onUpdate: (Transaction) -> Unit = {}
): EditorSession = remember { EditorSession(EditorState.create(config), onUpdate) }

/**
 * Scroll [lazyState] the minimal amount needed to bring [targetIndex] fully
 * into the visible viewport.
 *
 * Mirrors CodeMirror 6's `scrollIntoView` "nearest" behavior: if the item is
 * already fully visible, do nothing; if it is above the viewport, align it to
 * the top; if it is below the viewport, align it to the bottom. Items larger
 * than the viewport are aligned to the top so their start is visible.
 */
internal suspend fun scrollItemIntoView(lazyState: LazyListState, targetIndex: Int) {
    val layoutInfo = lazyState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) {
        // Nothing laid out yet (e.g. first frame). Best-effort: jump to the item.
        lazyState.scrollToItem(targetIndex)
        return
    }
    // Bounds of the usable viewport (inside content padding).
    val viewportStart = layoutInfo.viewportStartOffset
    val viewportEnd = layoutInfo.viewportEndOffset
    val viewportHeight = viewportEnd - viewportStart

    val existing = visible.firstOrNull { it.index == targetIndex }
    val firstVisibleIndex = visible.first().index

    // Decide whether the target is above the viewport, below it, or already
    // visible. For an item that is laid out, use its measured bounds; for one
    // scrolled off-screen, infer direction from its index.
    val above: Boolean
    val below: Boolean
    if (existing != null) {
        above = existing.offset < viewportStart
        below = existing.offset + existing.size > viewportEnd
    } else {
        above = targetIndex < firstVisibleIndex
        below = !above
    }

    when {
        // Above the viewport (or fully off-screen above): align top edge to
        // the viewport top.
        above -> lazyState.scrollToItem(targetIndex)
        // Below the viewport (or off-screen below): bring the item to the top
        // first (guarantees it is laid out and visible), then, if it fits with
        // room to spare, scroll backward so it sits at the viewport bottom and
        // the preceding context above the caret stays on screen — matching
        // CM6's "nearest" alignment.
        below -> {
            lazyState.scrollToItem(targetIndex)
            val now = lazyState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == targetIndex }
            if (now != null) {
                val slack = (viewportHeight - now.size).toFloat()
                if (slack > 0f) {
                    // scrollBy(negative) moves content down, revealing earlier
                    // items above and pushing the target toward the bottom.
                    lazyState.scrollBy(-slack)
                }
            }
        }
        // else: already fully visible, nothing to do.
    }
}

/** Layout info saved when [onGloballyPositioned] fires before the parent. */
private class PendingLineLayout(
    val lineNumber: Int,
    val lineFrom: Int,
    val coords: LayoutCoordinates,
    val result: TextLayoutResult,
    val offsetMap: LineOffsetMap?
)

/**
 * Pick the index of the visible text line a hit at vertical position [y]
 * resolves to. [tops] and [sizes] are the parallel arrays of each visible
 * line's top and height (live LazyColumn layout, in layout order).
 *
 * Returns the line whose `tops[i]..tops[i] + sizes[i]` range contains [y]; if
 * [y] falls in an inter-line gap or outside the rendered range, it clamps to
 * the nearest line — preferring the line BELOW (first whose top is past [y]) so
 * downward gaps resolve consistently with [LineLayoutCache.posAtCoords], then
 * the last visible line for a [y] below everything. Returns null ONLY when
 * there are no visible lines.
 *
 * Extracted from [posFromVisibleItems] so this never-null clamping — the #165
 * fix that stops a click falling back to the stale absolute-position cache — is
 * unit-testable without a live LazyColumn.
 */
internal fun chooseHitLineIndex(tops: FloatArray, sizes: FloatArray, y: Float): Int? {
    if (tops.isEmpty()) return null
    for (i in tops.indices) {
        val top = tops[i]
        if (y >= top && y < top + sizes[i]) return i
    }
    for (i in tops.indices) {
        if (tops[i] > y) return i
    }
    return tops.size - 1
}

/**
 * Compute a document position from a tap offset using the [LazyColumn]'s own
 * layout info (the LIVE line positions), not the [LineLayoutCache].
 *
 * This is the authoritative hit-test for click/drag/hover: it reads
 * `lazyState.layoutInfo` every call, so it tracks scrolling even when the
 * cache's `topPx`/`leftPx` (written in `onGloballyPositioned`) have gone stale
 * because the callback didn't re-fire after a scroll (#165). It returns null
 * ONLY when there are no visible text lines at all (e.g. an empty document or
 * the very first frame); for any in-viewport coordinate it resolves to a line,
 * clamping a y that falls in an inter-line gap or outside the rendered range to
 * the nearest visible line — so the caller never has to fall back to the
 * absolute-position cache, which is the stale source the click used to land on
 * (a pre-scroll, up-and-to-the-left position).
 */
private fun posFromVisibleItems(
    offset: Offset,
    lazyState: LazyListState,
    columnItems: List<ColumnItem>,
    textLayoutResults: Map<Int, TextLayoutResult>,
    hasGutters: Boolean,
    gutterWidthDp: Dp,
    density: Density,
    horizontalScrollPx: Int,
    contentTopPaddingPx: Float
): Int? {
    val contentStartPx = with(density) {
        (if (hasGutters) gutterWidthDp.toPx() else 0f) + 6.dp.toPx()
    }
    // Visible text-line items in layout order (skip block widgets / gutters).
    val textItems = lazyState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
        (columnItems.getOrNull(info.index) as? ColumnItem.TextLine)
            ?.let { item -> info to item }
    }
    if (textItems.isEmpty()) return null

    // LazyListItemInfo.offset starts at y=0, but the LazyColumn renders its
    // content shifted down by `contentTopPadding` (the content padding sits
    // above the first item). The pointer `offset.y` is in that padded space, so
    // the item tops must be shifted by the same amount or every click resolves
    // ~contentTopPadding px too low — biasing toward the next line down (#169).
    val tops = FloatArray(textItems.size) {
        textItems[it].first.offset.toFloat() + contentTopPaddingPx
    }
    val sizes = FloatArray(textItems.size) { textItems[it].first.size.toFloat() }
    val idx = chooseHitLineIndex(tops, sizes, offset.y) ?: return null
    val (info, item) = textItems[idx]

    val itemTop = info.offset.toFloat() + contentTopPaddingPx
    val layout = textLayoutResults[item.lineNumber.value]
        ?: return item.from.value // no layout yet, return line start
    val localY = (offset.y - itemTop).coerceIn(0f, info.size.toFloat())
    // Add the horizontal scroll offset: the click x is in viewport space, but
    // the text is shifted left by the scroll amount, so the true position
    // within the line is x - contentStart + scroll.
    val localX = (offset.x - contentStartPx + horizontalScrollPx)
        .coerceAtLeast(0f)
    val expandedOffset = layout.getOffsetForPosition(Offset(localX, localY))
    val charOffset = toDocOffset(expandedOffset, item.offsetMap)
    // Clamp to the LAYOUT's char length, not the ColumnItem's [from, to) span.
    // `charOffset` was resolved against `layout`, so the layout's own text
    // length is its natural domain. The `columnItems` snapshot can lag the
    // TextLayoutResult by a frame after a content change: BasicText recomposes
    // and writes its new layout (via onTextLayout) before this snapshot catches
    // up, leaving item.to-item.from stale — e.g. 0 on a just-populated line
    // while the layout already holds the full text. Clamping a correctly
    // resolved offset to that stale span collapses every hit to item.from,
    // teleporting the caret to the line start (#171). The layout, being the
    // source `charOffset` came from, is the consistent bound. When the snapshot
    // is fresh the two lengths agree, so this only changes behaviour in the
    // stale window.
    val layoutCharLen = toDocOffset(layout.layoutInput.text.length, item.offsetMap)
    return item.from.value + charOffset.coerceIn(0, layoutCharLen)
}

/** The sample upstream's `measureTextSize` lays out to find the default character width. */
private const val CHAR_WIDTH_SAMPLE = "abc def ghi jkl mno pqr stu"

/**
 * Move focus on from the editor for a Tab in tab-focus mode, backwards for Shift-Tab. Returns
 * whether focus left the editor, which is whether the Tab was used: when traversal finds nothing
 * else to focus it comes back to the editor, and the Tab is left to the platform.
 */
private fun FocusManager.tabOutOf(impl: EditorSessionImpl, back: Boolean): Boolean {
    moveFocus(if (back) FocusDirection.Previous else FocusDirection.Next)
    return !impl.hasFocus
}
