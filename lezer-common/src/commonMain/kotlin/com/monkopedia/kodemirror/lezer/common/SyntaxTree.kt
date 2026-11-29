/*
 * Copyright 2025 Jason Monk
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
package com.monkopedia.kodemirror.lezer.common

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A range with from/to positions.
 */
data class TextRange(val from: Int, val to: Int)

/**
 * Type for a function that wraps a [PartialParse] in additional logic.
 */
typealias ParseWrapper = (
    parse: PartialParse,
    input: Input,
    fragments: List<TreeFragment>,
    ranges: List<TextRange>
) -> PartialParse

/**
 * Linked list of syntax nodes returned by [Tree.resolveStack].
 */
data class NodeIterator(val node: SyntaxNode, val next: NodeIterator?)

/**
 * Input interface for parsers.
 */
interface Input {
    val length: Int
    fun chunk(pos: Int): String
    fun read(from: Int, to: Int): String
    val lineChunks: Boolean get() = false
}

/**
 * A simple string-based Input implementation.
 */
class StringInput(private val string: String) : Input {
    override val length: Int get() = string.length
    override fun chunk(pos: Int): String = string.substring(pos)
    override fun read(from: Int, to: Int): String = string.substring(from, to)
}

/**
 * Interface for incremental parsing.
 */
interface PartialParse {
    fun advance(): Tree?
    val parsedPos: Int
    val stoppedAt: Int?
    fun stopAt(pos: Int)
}

/**
 * Abstract base class for parsers.
 */
abstract class Parser {
    abstract fun createParse(
        input: Input,
        fragments: List<TreeFragment>,
        ranges: List<TextRange>
    ): PartialParse

    fun startParse(
        input: Input,
        fragments: List<TreeFragment> = emptyList(),
        ranges: List<TextRange>? = null
    ): PartialParse {
        val effectiveRanges = ranges ?: listOf(TextRange(0, input.length))
        return createParse(input, fragments, effectiveRanges)
    }

    fun startParse(
        input: String,
        fragments: List<TreeFragment> = emptyList(),
        ranges: List<TextRange>? = null
    ): PartialParse = startParse(StringInput(input), fragments, ranges)

    fun parse(
        input: Input,
        fragments: List<TreeFragment> = emptyList(),
        ranges: List<TextRange>? = null
    ): Tree {
        val parse = startParse(input, fragments, ranges)
        while (true) {
            val done = parse.advance()
            if (done != null) return done
        }
    }

    fun parse(
        input: String,
        fragments: List<TreeFragment> = emptyList(),
        ranges: List<TextRange>? = null
    ): Tree = parse(StringInput(input), fragments, ranges)
}

/**
 * Tree fragments for incremental parsing.
 */
class TreeFragment(
    val from: Int,
    val to: Int,
    val tree: Tree,
    val offset: Int,
    val openStart: Boolean = false,
    val openEnd: Boolean = false
) {
    companion object {
        /**
         * Create a set of fragments from a freshly parsed tree, or update an
         * existing set by replacing the ones that overlap with [tree]. When
         * [partial] is true the parse is treated as incomplete, and the
         * resulting fragment has [openEnd] set.
         */
        fun addTree(
            tree: Tree,
            fragments: List<TreeFragment> = emptyList(),
            partial: Boolean = false
        ): List<TreeFragment> {
            val result = mutableListOf(TreeFragment(0, tree.length, tree, 0, false, partial))
            for (f in fragments) {
                if (f.to > tree.length) result.add(f)
            }
            return result
        }

        /**
         * Apply a set of edits to an array of fragments, removing or splitting
         * fragments as necessary to remove edited ranges, and adjusting offsets
         * for fragments that moved. Unchanged stretches shorter than [minGap]
         * between changes are dropped rather than kept as fragments.
         */
        fun applyChanges(
            fragments: List<TreeFragment>,
            changes: List<ChangedRange>,
            minGap: Int = 128
        ): List<TreeFragment> {
            if (changes.isEmpty()) return fragments
            val result = mutableListOf<TreeFragment>()
            var fI = 1
            var nextF = if (fragments.isNotEmpty()) fragments[0] else null
            var cI = 0
            var pos = 0
            var off = 0
            while (true) {
                val nextC = if (cI < changes.size) changes[cI] else null
                val nextPos = nextC?.fromA ?: 1_000_000_000
                if (nextPos - pos >= minGap) {
                    while (nextF != null && nextF.from < nextPos) {
                        var cut: TreeFragment? = nextF
                        if (pos >= nextF.from || nextPos <= nextF.to || off != 0) {
                            val fFrom = max(nextF.from, pos) - off
                            val fTo = min(nextF.to, nextPos) - off
                            cut = if (fFrom >= fTo) {
                                null
                            } else {
                                TreeFragment(
                                    fFrom,
                                    fTo,
                                    nextF.tree,
                                    nextF.offset + off,
                                    cI > 0,
                                    nextC != null
                                )
                            }
                        }
                        if (cut != null) result.add(cut)
                        if (nextF.to > nextPos) break
                        nextF = if (fI < fragments.size) fragments[fI++] else null
                    }
                }
                if (nextC == null) break
                pos = nextC.toA
                off = nextC.toA - nextC.toB
                cI++
            }
            return result
        }
    }
}

/**
 * Represents a changed range for incremental parsing.
 */
data class ChangedRange(val fromA: Int, val toA: Int, val fromB: Int, val toB: Int)

/**
 * Iteration mode flags.
 */
object IterMode {
    const val EXCLUDE_BUFFERS = 1
    const val INCLUDE_ANONYMOUS = 2
    const val IGNORE_MOUNTS = 4
    const val IGNORE_OVERLAYS = 8
    const val ENTER_BRACKETED = 16
}

/**
 * Interface for a reference to a syntax node in a tree.
 */
interface SyntaxNodeRef {
    val from: Int
    val to: Int
    val type: NodeType
    val name: String get() = type.name

    /** Match this node against a list of parent names (innermost last). */
    fun matchContext(context: List<String>): Boolean
}

/**
 * A syntax node that provides navigation to parent and siblings.
 */
interface SyntaxNode : SyntaxNodeRef {
    val parent: SyntaxNode?
    val firstChild: SyntaxNode?
    val lastChild: SyntaxNode?
    val nextSibling: SyntaxNode?
    val prevSibling: SyntaxNode?

    /** Get the tree backing this node, if any. */
    val tree: Tree?

    /** Convert this node to a standalone Tree. */
    fun toTree(): Tree

    /** Get a child by name (optionally between before/after). */
    fun getChild(type: String, before: String? = null, after: String? = null): SyntaxNode?

    /** Get all children matching a type. */
    fun getChildren(type: String, before: String? = null, after: String? = null): List<SyntaxNode>

    /** Enter the node from a position. */
    fun enter(pos: Int, side: Int, mode: Int = 0): SyntaxNode?

    /** Navigate to a child after a position. */
    fun childAfter(pos: Int): SyntaxNode?

    /** Navigate to a child before a position. */
    fun childBefore(pos: Int): SyntaxNode?

    /**
     * Resolve to the innermost node at [pos], moving up out of this node
     * first when it does not cover [pos]. Does not enter
     * [overlays][MountedTree.overlay].
     *
     * [pos] is an absolute document position, not an offset into this node.
     */
    fun resolve(pos: Int, side: Int = 0): SyntaxNode

    /**
     * Like [resolve], but enters [overlaid][MountedTree.overlay] nodes to
     * find the innermost node, and climbs back out of overlays that do not
     * cover [pos].
     *
     * [pos] is an absolute document position, not an offset into this node.
     */
    fun resolveInner(pos: Int, side: Int = 0): SyntaxNode

    /**
     * Walk the tree back from a position, finding the innermost
     * unfinished node (an error node) before the position.
     */
    fun enterUnfinishedNodesBefore(pos: Int): SyntaxNode

    /** Create a cursor positioned on this node. */
    fun cursor(): TreeCursor
}

/**
 * Type-safe representation of a tree buffer source — either a flat [List] of
 * ints or a [BufferCursor] for streaming construction.
 */
sealed interface TreeBuildBuffer {
    data class ListBuffer(val data: List<Int>) : TreeBuildBuffer
    data class CursorBuffer(val cursor: BufferCursor) : TreeBuildBuffer
}

/**
 * Build specification for tree construction from a buffer cursor or flat buffer.
 */
data class TreeBuildSpec(
    val buffer: TreeBuildBuffer,
    val nodeSet: NodeSet,
    val topID: Int,
    val start: Int = 0,
    val bufferStart: Int = 0,
    val length: Int? = null,
    val maxBufferLength: Int = DEFAULT_BUFFER_LENGTH,
    val reused: List<Tree> = emptyList(),
    val minRepeatType: Int = -1
)

/**
 * Configuration for [Tree.balance].
 *
 * [makeTree] builds the inner grouping nodes. It defaults to a factory
 * producing anonymous ([NodeType.none]) trees; the tree it returns is used
 * as-is, so a caller can attach props of its own. It is never used for the
 * top node, which always keeps the balanced tree's own type and props.
 */
data class BalanceConfig(
    val makeTree: ((children: List<Any>, positions: List<Int>, length: Int) -> Tree)? = null
)

/**
 * Special marker values in the buffer for reuse, context change, and lookahead.
 */
internal object SpecialRecord {
    const val REUSE = -1
    const val CONTEXT_CHANGE = -3
    const val LOOK_AHEAD = -4
}

private const val BALANCE_BRANCH_FACTOR = 8

/** Upstream's `CutOff.Depth`: below this many levels, [buildTree] stores nodes flat (#495). */
private const val CUT_OFF_DEPTH = 2500

/**
 * A syntax tree. Immutable, constructed by parsers.
 * Children may be [Tree] or [TreeBuffer] instances.
 */
class Tree(
    val type: NodeType,
    // Tree | TreeBuffer
    children: List<Any>,
    val positions: List<Int>,
    val length: Int,
    propValues: Map<Int, Any?> = emptyMap()
) {
    // Mutable copies so parseMixed can mount inner trees and materialize
    // can replace buffer children. Mirrors JS mutation patterns.
    val children: MutableList<Any> = ArrayList(children)
    private val propValues: MutableMap<Int, Any?> = HashMap(propValues)

    /** Look up a per-node prop value. */
    @Suppress("UNCHECKED_CAST")
    fun <T> prop(prop: NodeProp<T>): T? {
        if (prop.perNode) {
            return propValues[prop.id] as T?
        }
        return type.prop(prop)
    }

    /** Set a per-node prop value. Used internally by [parseMixed]. */
    internal fun setProp(propId: Int, value: Any?) {
        propValues[propId] = value
    }

    // Upstream's `CachedNode`/`CachedInnerNode`: the last node resolved in this tree, so that a
    // nearby query climbs a short way from it instead of descending from the top (#330). Like
    // upstream, this can change the answer (see ResolveCacheTest). Upstream assumes one thread; a
    // racing caller here may start from another thread's node. Nodes are immutable and reference
    // writes atomic, so that is never a crash or a foreign-tree node, only the answer of some
    // serial order of the racing calls, which in overlay-heavy trees may differ between orders.
    private var cachedNode: SyntaxNode? = null
    private var cachedInnerNode: SyntaxNode? = null

    /** The top node of this tree (wraps the tree as a SyntaxNode). */
    val topNode: SyntaxNode get() = TreeNode(this, 0, null, 0)

    /** Create a cursor that starts at the top of the tree. */
    fun cursor(mode: Int = 0): TreeCursor = TreeCursor(this, mode)

    /**
     * Create a cursor positioned at a given position.
     *
     * [mode] is accepted but ignored, as in `@lezer/common`, whose `cursorAt` never reads it: the
     * cursor always uses the default mode (#487). Use [cursor] with a mode and
     * [TreeCursor.moveTo] for a positioned cursor in another mode.
     */
    @Suppress("UNUSED_PARAMETER")
    fun cursorAt(pos: Int, side: Int = 0, mode: Int = 0): TreeCursor {
        // Upstream starts from and updates `CachedNode` here. Deliberately not done: the cursor
        // never enters overlays, so the result is the same either way, and skipping it is cheaper.
        val cursor = TreeCursor(this)
        cursor.moveTo(pos, side)
        return cursor
    }

    /**
     * Resolve to the innermost node at position [pos].
     *
     * This does not enter [overlays][MountedTree.overlay]; use
     * [resolveInner] when you want the innermost overlaid node.
     */
    fun resolve(pos: Int, side: Int = 0): SyntaxNode =
        resolveNode(cachedNode ?: topNode, pos, side, false).also { cachedNode = it }

    /**
     * Like [resolve], but enters [overlaid][MountedTree.overlay] nodes,
     * producing a syntax node pointing into the innermost overlaid tree at
     * [pos], with parent links going through all parent structure, including
     * the host trees.
     */
    fun resolveInner(pos: Int, side: Int = 0): SyntaxNode =
        resolveNode(cachedInnerNode ?: topNode, pos, side, true).also { cachedInnerNode = it }

    /**
     * Returns a [NodeIterator] over all nodes around [pos], from small to big, including those
     * in overlays that don't directly cover the position.
     */
    fun resolveStack(pos: Int, side: Int = 0): NodeIterator = stackIterator(this, pos, side)

    /**
     * Balance a tree, making sure no children arrays grow
     * too large for optimal performance. Returns a copy whose children may
     * be grouped into subtrees of type [NodeType.none].
     */
    fun balance(config: BalanceConfig = BalanceConfig()): Tree {
        if (children.size <= BALANCE_BRANCH_FACTOR) return this
        return balanceRange(
            NodeType.none,
            children,
            positions,
            0,
            children.size,
            0,
            length,
            { ch, pos, len -> Tree(type, ch, pos, len, propValues) },
            config.makeTree ?: { ch, pos, len -> Tree(NodeType.none, ch, pos, len) }
        )
    }

    /** Iterate over all nodes in the tree within a range. */
    fun iterate(spec: IterateSpec) {
        val from = spec.from ?: 0
        val to = spec.to ?: this.length
        val mode = spec.mode ?: 0
        val anon = (mode and IterMode.INCLUDE_ANONYMOUS) != 0
        val c = this.cursor(mode or IterMode.INCLUDE_ANONYMOUS)
        loop@ while (true) {
            var entered = false
            if (c.from <= to &&
                c.to >= from &&
                (!anon && c.type.isAnonymous || spec.enter(c) != false)
            ) {
                if (c.firstChild()) continue@loop
                entered = true
            }
            while (true) {
                if (entered &&
                    spec.leave != null &&
                    (anon || !c.type.isAnonymous)
                ) {
                    spec.leave.invoke(c)
                }
                if (c.nextSibling()) break
                if (!c.parent()) return
                entered = true
            }
        }
    }

    override fun toString(): String = buildString {
        appendTreeString(this@Tree, this)
    }

    companion object {
        /** An empty tree (zero-length, anonymous type). */
        val empty = Tree(NodeType.none, emptyList(), emptyList(), 0)

        /**
         * Build a tree from a flat buffer representation or BufferCursor.
         */
        fun build(spec: TreeBuildSpec): Tree = buildTree(spec)
    }
}

/** Get the length of a child (Tree or TreeBuffer). */
internal fun childLength(child: Any): Int = when (child) {
    is Tree -> child.length
    is TreeBuffer -> child.length
    else -> error("Unknown child type: $child")
}

/** Get the type of a child (Tree or TreeBuffer). */
internal fun childType(child: Any): NodeType = when (child) {
    is Tree -> child.type
    is TreeBuffer -> child.type
    else -> error("Unknown child type: $child")
}

/** Check if a child is anonymous. */
internal val NodeType.isAnonymous: Boolean
    get() = this == NodeType.none || this.name.isEmpty()

/**
 * Specification for [Tree.iterate].
 */
data class IterateSpec(
    val enter: (SyntaxNodeRef) -> Boolean?,
    val leave: ((SyntaxNodeRef) -> Unit)? = null,
    val from: Int? = null,
    val to: Int? = null,
    val mode: Int? = null
)

// ---- TreeNode: wraps Tree as a SyntaxNode ----

internal class TreeNode(
    internal val _tree: Tree,
    val treeFrom: Int,
    internal val _parent: TreeNode?,
    internal val index: Int
) : SyntaxNode {
    override val from: Int get() = treeFrom
    override val to: Int get() = treeFrom + _tree.length
    override val type: NodeType get() = _tree.type
    override val tree: Tree get() = _tree

    override val parent: SyntaxNode?
        get() = _parent?.nextSignificantParent()

    override fun matchContext(context: List<String>): Boolean = matchNodeContext(parent, context)

    override fun getChild(type: String, before: String?, after: String?): SyntaxNode? =
        getChildren(type, before, after).firstOrNull()

    override fun getChildren(type: String, before: String?, after: String?): List<SyntaxNode> {
        val cur = this.cursor()
        val result = mutableListOf<SyntaxNode>()
        if (!cur.firstChild()) return result
        if (before != null) {
            var found = false
            while (!found) {
                found = cur.type.`is`(before)
                if (!cur.nextSibling()) return result
            }
        }
        while (true) {
            if (after != null && cur.type.`is`(after)) return result
            if (cur.type.`is`(type)) result.add(cur.node)
            if (!cur.nextSibling()) return if (after == null) result else emptyList()
        }
    }

    override val firstChild: SyntaxNode?
        get() = nextChild(0, 1, 0, Side.DONT_CARE)

    override val lastChild: SyntaxNode?
        get() = nextChild(_tree.children.size - 1, -1, 0, Side.DONT_CARE)

    override val nextSibling: SyntaxNode?
        get() = if (_parent != null && index >= 0) {
            _parent.nextChild(index + 1, 1, 0, Side.DONT_CARE)
        } else {
            null
        }

    override val prevSibling: SyntaxNode?
        get() = if (_parent != null && index >= 0) {
            _parent.nextChild(index - 1, -1, 0, Side.DONT_CARE)
        } else {
            null
        }

    internal fun nextChild(i: Int, dir: Int, pos: Int, side: Int, mode: Int = 0): SyntaxNode? {
        var parent: TreeNode = this
        var idx = i
        while (true) {
            val children = parent._tree.children
            val positions = parent._tree.positions
            val e = if (dir > 0) children.size else -1
            while (idx != e) {
                val next = children[idx]
                val start = positions[idx] + parent.treeFrom
                if (!checkSide(side, pos, start, start + childLength(next)) &&
                    !enterBracketedMount(next, mode, pos, start)
                ) {
                    idx += dir
                    continue
                }
                if (next is TreeBuffer) {
                    if (mode and IterMode.EXCLUDE_BUFFERS != 0) {
                        idx += dir
                        continue
                    }
                    val bufIdx = next.findChild(
                        0,
                        next.buffer.size,
                        dir,
                        pos - start,
                        side
                    )
                    if (bufIdx > -1) {
                        return BufferNode(
                            BufferContext(parent, next, idx, start),
                            null,
                            bufIdx
                        )
                    }
                } else if (next is Tree) {
                    val mounted = if (mode and IterMode.IGNORE_MOUNTS == 0) {
                        MountedTree.get(next)
                    } else {
                        null
                    }
                    if (mounted != null && mounted.overlay == null) {
                        return TreeNode(mounted.tree, start, idx, parent)
                    }
                    if (mode and IterMode.INCLUDE_ANONYMOUS != 0 ||
                        !next.type.isAnonymous ||
                        hasChild(next)
                    ) {
                        val inner = TreeNode(next, start, idx, parent)
                        return if (mode and IterMode.INCLUDE_ANONYMOUS != 0 ||
                            !inner.type.isAnonymous
                        ) {
                            inner
                        } else {
                            inner.nextChild(
                                if (dir < 0) next.children.size - 1 else 0,
                                dir,
                                pos,
                                side,
                                mode
                            )
                        }
                    }
                }
                idx += dir
            }
            if (mode and IterMode.INCLUDE_ANONYMOUS != 0 ||
                !parent.type.isAnonymous
            ) {
                return null
            }
            if (parent.index >= 0) {
                idx = parent.index + dir
            } else {
                idx = if (dir < 0) -1 else parent._parent!!._tree.children.size
            }
            parent = parent._parent ?: return null
        }
    }

    /**
     * With [IterMode.ENTER_BRACKETED], a child holding a bracketed non-overlay mount is entered
     * whenever [pos] is inside it or on its edge, whatever the side.
     */
    private fun enterBracketedMount(next: Any, mode: Int, pos: Int, start: Int): Boolean {
        if (mode and IterMode.ENTER_BRACKETED == 0 || next !is Tree) return false
        val mounted = MountedTree.get(next) ?: return false
        return mounted.overlay == null &&
            mounted.bracketed &&
            pos >= start &&
            pos <= start + next.length
    }

    override fun enter(pos: Int, side: Int, mode: Int): SyntaxNode? {
        if (mode and IterMode.IGNORE_OVERLAYS == 0) {
            val mounted = MountedTree.get(_tree)
            if (mounted != null && mounted.overlay != null) {
                val rPos = pos - treeFrom
                val enterBracketed = mode and IterMode.ENTER_BRACKETED != 0 && mounted.bracketed
                for (r in mounted.overlay) {
                    val fromOk = if (side > 0 || enterBracketed) r.from <= rPos else r.from < rPos
                    val toOk = if (side < 0 || enterBracketed) r.to >= rPos else r.to > rPos
                    if (fromOk && toOk) {
                        return TreeNode(
                            mounted.tree,
                            mounted.overlay[0].from + treeFrom,
                            -1,
                            this
                        )
                    }
                }
            }
        }
        return nextChild(0, 1, pos, side, mode)
    }

    override fun childAfter(pos: Int): SyntaxNode? = nextChild(0, 1, pos, Side.AFTER)

    override fun childBefore(pos: Int): SyntaxNode? = nextChild(
        _tree.children.size - 1,
        -1,
        pos,
        Side.BEFORE
    )

    override fun resolve(pos: Int, side: Int): SyntaxNode = resolveNode(this, pos, side, false)

    override fun resolveInner(pos: Int, side: Int): SyntaxNode = resolveNode(this, pos, side, true)

    override fun enterUnfinishedNodesBefore(pos: Int): SyntaxNode =
        enterUnfinishedNodesBefore(this, pos)

    override fun cursor(): TreeCursor = TreeCursor(this)

    override fun toTree(): Tree = _tree

    override fun toString(): String = _tree.toString()

    internal fun nextSignificantParent(): TreeNode {
        var v: TreeNode = this
        while (v.type.isAnonymous && v._parent != null) v = v._parent!!
        return v
    }
}

/** Secondary constructor for TreeNode with swapped parent/index params. */
private fun TreeNode(tree: Tree, from: Int, index: Int, parent: TreeNode): TreeNode =
    TreeNode(tree, from, parent, index)

// ---- BufferContext and BufferNode ----

internal class BufferContext(
    val parent: TreeNode,
    val buffer: TreeBuffer,
    val index: Int,
    val start: Int
)

internal class BufferNode(val context: BufferContext, val _parent: BufferNode?, val index: Int) :
    SyntaxNode {
    override val type: NodeType =
        context.buffer.set.types[context.buffer.buffer[index]]

    override val name: String get() = type.name

    override val from: Int
        get() = context.start + context.buffer.buffer[index + 1]

    override val to: Int
        get() = context.start + context.buffer.buffer[index + 2]

    override val tree: Tree? get() = null

    private fun child(dir: Int, pos: Int, side: Int): BufferNode? {
        val buffer = context.buffer
        val childIdx = buffer.findChild(
            index + 4,
            buffer.buffer[index + 3],
            dir,
            pos - context.start,
            side
        )
        return if (childIdx < 0) {
            null
        } else {
            BufferNode(context, this, childIdx)
        }
    }

    override val firstChild: SyntaxNode?
        get() = child(1, 0, Side.DONT_CARE)
    override val lastChild: SyntaxNode?
        get() = child(-1, 0, Side.DONT_CARE)

    override fun childAfter(pos: Int): SyntaxNode? = child(1, pos, Side.AFTER)

    override fun childBefore(pos: Int): SyntaxNode? = child(-1, pos, Side.BEFORE)

    override fun enter(pos: Int, side: Int, mode: Int): SyntaxNode? {
        if (mode and IterMode.EXCLUDE_BUFFERS != 0) return null
        val buffer = context.buffer
        val childIdx = buffer.findChild(
            index + 4,
            buffer.buffer[index + 3],
            if (side > 0) 1 else -1,
            pos - context.start,
            side
        )
        return if (childIdx < 0) {
            null
        } else {
            BufferNode(context, this, childIdx)
        }
    }

    override val parent: SyntaxNode?
        get() = _parent ?: context.parent.nextSignificantParent()

    private fun externalSibling(dir: Int): SyntaxNode? = if (_parent != null) {
        null
    } else {
        context.parent.nextChild(
            context.index + dir,
            dir,
            0,
            Side.DONT_CARE
        )
    }

    override val nextSibling: SyntaxNode?
        get() {
            val buffer = context.buffer
            val after = buffer.buffer[index + 3]
            val limit = if (_parent != null) {
                buffer.buffer[_parent.index + 3]
            } else {
                buffer.buffer.size
            }
            return if (after < limit) {
                BufferNode(context, _parent, after)
            } else {
                externalSibling(1)
            }
        }

    override val prevSibling: SyntaxNode?
        get() {
            val buffer = context.buffer
            val parentStart = if (_parent != null) _parent.index + 4 else 0
            return if (index == parentStart) {
                externalSibling(-1)
            } else {
                BufferNode(
                    context,
                    _parent,
                    buffer.findChild(
                        parentStart,
                        index,
                        -1,
                        0,
                        Side.DONT_CARE
                    )
                )
            }
        }

    override fun getChild(type: String, before: String?, after: String?): SyntaxNode? =
        getChildren(type, before, after).firstOrNull()

    override fun getChildren(type: String, before: String?, after: String?): List<SyntaxNode> {
        val cur = this.cursor()
        val result = mutableListOf<SyntaxNode>()
        if (!cur.firstChild()) return result
        if (before != null) {
            var found = false
            while (!found) {
                found = cur.type.`is`(before)
                if (!cur.nextSibling()) return result
            }
        }
        while (true) {
            if (after != null && cur.type.`is`(after)) return result
            if (cur.type.`is`(type)) result.add(cur.node)
            if (!cur.nextSibling()) {
                return if (after == null) result else emptyList()
            }
        }
    }

    override fun resolve(pos: Int, side: Int): SyntaxNode = resolveNode(this, pos, side, false)

    override fun resolveInner(pos: Int, side: Int): SyntaxNode = resolveNode(this, pos, side, true)

    override fun enterUnfinishedNodesBefore(pos: Int): SyntaxNode =
        enterUnfinishedNodesBefore(this, pos)

    override fun cursor(): TreeCursor = TreeCursor(this)

    override fun toTree(): Tree {
        val children = mutableListOf<Any>()
        val positions = mutableListOf<Int>()
        val buffer = context.buffer
        val startI = index + 4
        val endI = buffer.buffer[index + 3]
        if (endI > startI) {
            val bufFrom = buffer.buffer[index + 1]
            children.add(buffer.slice(startI, endI, bufFrom))
            positions.add(0)
        }
        return Tree(type, children, positions, to - from)
    }

    override fun matchContext(context: List<String>): Boolean = matchNodeContext(parent, context)

    override fun toString(): String = this.context.buffer.childString(index)
}

// ---- TreeCursor ----

/**
 * Mutable tree walker. Walks a [Tree] depth-first, handling both
 * [Tree] and [TreeBuffer] children.
 */
class TreeCursor internal constructor(root: TreeNode, mode: Int = 0) : SyntaxNodeRef {
    // As upstream, ENTER_BRACKETED only applies to an explicit `enter` call, so a cursor never
    // carries it into its own navigation (#352).
    internal val mode: Int = mode and IterMode.ENTER_BRACKETED.inv()

    /**
     * Cursor over a whole tree, in that tree's own coordinates. A tree parsed over ranges is
     * built relative to `ranges[0].from` (see `MixedParse.startInner`), so a caller that needs
     * document coordinates must use the primary constructor with an offset [TreeNode] instead.
     */
    internal constructor(root: Tree, mode: Int = 0) : this(TreeNode(root, 0, null, 0), mode)

    /** Cursor positioned on [node] inside its buffer, with the buffer ancestors on the stack. */
    internal constructor(node: BufferNode, mode: Int = 0) : this(node.context.parent, mode) {
        buffer = node.context
        var n = node._parent
        while (n != null) {
            stack.add(0, n.index)
            n = n._parent
        }
        bufferNode = node
        yieldBuf(node.index)
    }

    @Suppress("ktlint:standard:property-naming", "ktlint:standard:backing-property-naming")
    internal var _tree: TreeNode = root
    internal var buffer: BufferContext? = null
    private val stack = mutableListOf<Int>()
    internal var index: Int = 0
    private var bufferNode: BufferNode? = null

    override var type: NodeType = root.type
        private set
    override var from: Int = root.from
        private set
    override var to: Int = root.to
        private set
    override val name: String get() = type.name

    internal fun yieldNode(node: TreeNode?): Boolean {
        if (node == null) return false
        _tree = node
        type = node.type
        from = node.from
        to = node.to
        return true
    }

    private fun yieldBuf(index: Int, nodeType: NodeType? = null): Boolean {
        this.index = index
        val buf = buffer!!
        type = nodeType
            ?: buf.buffer.set.types[buf.buffer.buffer[index]]
        from = buf.start + buf.buffer.buffer[index + 1]
        to = buf.start + buf.buffer.buffer[index + 2]
        return true
    }

    private fun yieldResult(node: SyntaxNode?): Boolean {
        if (node == null) return false
        if (node is TreeNode) {
            buffer = null
            return yieldNode(node)
        }
        if (node is BufferNode) {
            buffer = node.context
            return yieldBuf(node.index, node.type)
        }
        return false
    }

    /** The Tree object backing the current node, or null if in a buffer. */
    val tree: Tree? get() = if (buffer != null) null else _tree._tree

    /** Get the current position as a SyntaxNode. */
    val node: SyntaxNode
        get() {
            if (buffer == null) return _tree
            val cache = bufferNode
            var result: BufferNode? = null
            var depth = 0
            if (cache != null && cache.context == buffer) {
                scan@ for (d in stack.size downTo 0) {
                    val idx = if (d < stack.size) stack[d] else index
                    var c: BufferNode? = cache
                    while (c != null) {
                        if (c.index == idx) {
                            if (idx == index) return c
                            result = c
                            depth = d + 1
                            break@scan
                        }
                        c = c._parent
                    }
                }
            }
            for (i in depth until stack.size) {
                result = BufferNode(buffer!!, result, stack[i])
            }
            val final = BufferNode(buffer!!, result, index)
            bufferNode = final
            return final
        }

    override fun matchContext(context: List<String>): Boolean {
        if (buffer == null) return matchNodeContext(node.parent, context)
        val buf = buffer!!
        val types = buf.buffer.set.types
        var i = context.size - 1
        var d = stack.size - 1
        while (i >= 0) {
            if (d < 0) return matchNodeContext(_tree, context, i)
            val nodeType = types[buf.buffer.buffer[stack[d]]]
            if (!nodeType.isAnonymous) {
                if (context[i].isNotEmpty() && context[i] != nodeType.name) {
                    return false
                }
                i--
            }
            d--
        }
        return true
    }

    private fun enterChild(dir: Int, pos: Int, side: Int): Boolean {
        if (buffer == null) {
            return yieldResult(
                _tree.nextChild(
                    if (dir < 0) _tree._tree.children.size - 1 else 0,
                    dir,
                    pos,
                    side,
                    mode
                )
            )
        }
        val buf = buffer!!
        val bufIdx = buf.buffer.findChild(
            index + 4,
            buf.buffer.buffer[index + 3],
            dir,
            pos - buf.start,
            side
        )
        if (bufIdx < 0) return false
        stack.add(index)
        return yieldBuf(bufIdx)
    }

    /** Move to the first child. Returns true if successful. */
    fun firstChild(): Boolean = enterChild(1, 0, Side.DONT_CARE)

    /** Move to the last child. */
    fun lastChild(): Boolean = enterChild(-1, 0, Side.DONT_CARE)

    /** Move to the first child that ends after [pos]. */
    fun childAfter(pos: Int): Boolean = enterChild(1, pos, Side.AFTER)

    /** Move to the last child that starts before [pos]. */
    fun childBefore(pos: Int): Boolean = enterChild(-1, pos, Side.BEFORE)

    /** Enter child at position. */
    fun enter(pos: Int, side: Int, enterMode: Int = mode): Boolean {
        if (buffer == null) {
            return yieldResult(_tree.enter(pos, side, enterMode))
        }
        return if (enterMode and IterMode.EXCLUDE_BUFFERS != 0) {
            false
        } else {
            enterChild(1, pos, side)
        }
    }

    private fun sibling(dir: Int): Boolean {
        if (buffer == null) {
            if (_tree._parent == null) return false
            return if (_tree.index < 0) {
                false
            } else {
                yieldResult(
                    _tree._parent!!.nextChild(
                        _tree.index + dir,
                        dir,
                        0,
                        Side.DONT_CARE,
                        mode
                    )
                )
            }
        }
        val buf = buffer!!
        val d = stack.size - 1
        if (dir < 0) {
            val parentStart = if (d < 0) 0 else stack[d] + 4
            if (index != parentStart) {
                return yieldBuf(
                    buf.buffer.findChild(
                        parentStart,
                        index,
                        -1,
                        0,
                        Side.DONT_CARE
                    )
                )
            }
        } else {
            val after = buf.buffer.buffer[index + 3]
            val limit = if (d < 0) {
                buf.buffer.buffer.size
            } else {
                buf.buffer.buffer[stack[d] + 3]
            }
            if (after < limit) return yieldBuf(after)
        }
        return if (d < 0) {
            yieldResult(
                buf.parent.nextChild(
                    buf.index + dir,
                    dir,
                    0,
                    Side.DONT_CARE,
                    mode
                )
            )
        } else {
            false
        }
    }

    /** Move to the next sibling. Returns true if successful. */
    fun nextSibling(): Boolean = sibling(1)

    /** Move to the previous sibling. */
    fun prevSibling(): Boolean = sibling(-1)

    /** Move to the parent node. Returns true if successful. */
    fun parent(): Boolean {
        if (buffer == null) {
            return yieldNode(
                if (mode and IterMode.INCLUDE_ANONYMOUS != 0) {
                    _tree._parent
                } else {
                    _tree.parent as? TreeNode
                }
            )
        }
        if (stack.isNotEmpty()) return yieldBuf(stack.removeAt(stack.lastIndex))
        val parentNode = if (mode and IterMode.INCLUDE_ANONYMOUS != 0) {
            buffer!!.parent
        } else {
            buffer!!.parent.nextSignificantParent()
        }
        buffer = null
        return yieldNode(parentNode)
    }

    private fun atLastNode(dir: Int): Boolean {
        var idx: Int
        var parentNode: TreeNode?
        val buf = buffer
        if (buf != null) {
            if (dir > 0) {
                if (index < buf.buffer.buffer.size) return false
            } else {
                for (i in 0 until index) {
                    if (buf.buffer.buffer[i + 3] < index) return false
                }
            }
            idx = buf.index
            parentNode = buf.parent
        } else {
            idx = _tree.index
            parentNode = _tree._parent
        }
        while (parentNode != null) {
            if (idx > -1) {
                var i = idx + dir
                val e = if (dir < 0) -1 else parentNode._tree.children.size
                while (i != e) {
                    val child = parentNode!!._tree.children[i]
                    if (mode and IterMode.INCLUDE_ANONYMOUS != 0 ||
                        child is TreeBuffer ||
                        (child is Tree && !child.type.isAnonymous) ||
                        (child is Tree && hasChild(child))
                    ) {
                        return false
                    }
                    i += dir
                }
            }
            idx = parentNode.index
            parentNode = parentNode._parent
        }
        return true
    }

    private fun move(dir: Int, enter: Boolean): Boolean {
        if (enter && enterChild(dir, 0, Side.DONT_CARE)) return true
        while (true) {
            if (sibling(dir)) return true
            if (atLastNode(dir) || !parent()) return false
        }
    }

    /** Move depth-first to the next node. */
    fun next(enter: Boolean = true): Boolean = move(1, enter)

    /** Move depth-first backward. */
    fun prev(enter: Boolean = true): Boolean = move(-1, enter)

    /**
     * Move to the given position, finding the deepest node at that
     * point.
     */
    fun moveTo(pos: Int, side: Int = 0): TreeCursor {
        while (from == to ||
            (if (side < 1) from >= pos else from > pos) ||
            (if (side > -1) to <= pos else to < pos)
        ) {
            if (!parent()) break
        }
        while (enterChild(1, pos, side)) { /* descend */ }
        return this
    }
}

// ---- Helper functions ----

private fun matchNodeContext(
    node: SyntaxNode?,
    context: List<String>,
    startIndex: Int = context.size - 1
): Boolean {
    var p = node
    var i = startIndex
    while (i >= 0) {
        if (p == null) return false
        if (!p.type.isAnonymous) {
            if (context[i].isNotEmpty() && context[i] != p.name) return false
            i--
        }
        p = p.parent
    }
    return true
}

private fun hasChild(tree: Tree): Boolean = tree.children.any { ch ->
    ch is TreeBuffer ||
        (ch is Tree && (!ch.type.isAnonymous || hasChild(ch)))
}

/**
 * Writes [tree] the way the port's `toString` always has, without recursing per tree level, so
 * that printing a tree as deep as `@lezer/lr` allows cannot overflow a small thread stack (#535).
 * [work] holds what is still to be written, last first: trees, buffers, and punctuation.
 */
private fun appendTreeString(tree: Tree, sb: StringBuilder) {
    val work = mutableListOf<Any>(tree)
    while (work.isNotEmpty()) {
        when (val item = work.removeAt(work.lastIndex)) {
            is String -> sb.append(item)
            is TreeBuffer -> sb.append(item.toString())
            is Tree -> {
                val named = item.type != NodeType.none
                if (named) sb.append(item.type.name)
                val children = visibleChildren(item)
                if (children.isEmpty()) continue
                if (named) work.add(")")
                for (i in children.indices.reversed()) {
                    work.add(children[i])
                    if (i > 0) work.add(",")
                }
                if (named) work.add("(")
            }
        }
    }
}

/** [tree]'s children, with those of nested [NodeType.none] trees in their place. */
private fun visibleChildren(tree: Tree): List<Any> {
    val result = mutableListOf<Any>()
    // Children still to visit, last first.
    val pending = tree.children.asReversed().toMutableList()
    while (pending.isNotEmpty()) {
        val child = pending.removeAt(pending.lastIndex)
        if (child is Tree && child.type == NodeType.none) {
            pending.addAll(child.children.asReversed())
        } else if (child is Tree || child is TreeBuffer) {
            result.add(child)
        }
    }
    return result
}

// ---- resolveNode helper (handles overlay-mounted trees) ----

private fun resolveNode(startNode: SyntaxNode, pos: Int, side: Int, overlays: Boolean): SyntaxNode {
    var node: SyntaxNode = startNode
    // Move up to a node that actually holds the position, if possible.
    while (node.from == node.to ||
        (if (side < 1) node.from >= pos else node.from > pos) ||
        (if (side > -1) node.to <= pos else node.to < pos)
    ) {
        val parent = if (!overlays && node is TreeNode && node.index < 0) {
            // Without overlays, an overlay root is the end of the line.
            null
        } else {
            node.parent
        }
        if (parent == null) return node
        node = parent
    }
    val mode = if (overlays) 0 else IterMode.IGNORE_OVERLAYS
    // Must go up out of overlays when those do not overlap with pos.
    if (overlays) {
        var scan: SyntaxNode = node
        var parent = scan.parent
        while (parent != null) {
            if (scan is TreeNode &&
                scan.index < 0 &&
                parent.enter(pos, side, mode)?.from != scan.from
            ) {
                node = parent
            }
            scan = parent
            parent = scan.parent
        }
    }
    while (true) {
        val inner = node.enter(pos, side, mode) ?: return node
        node = inner
    }
}

// ---- stackIterator helper (resolveStack) ----

private fun stackIterator(tree: Tree, pos: Int, side: Int): NodeIterator {
    val inner = tree.resolveInner(pos, side)
    val layers = mutableListOf(inner)
    var scan: TreeNode? = inner as? TreeNode ?: (inner as BufferNode).context.parent
    while (scan != null) {
        if (scan.index < 0) {
            // An overlay root: the host language around it is a layer of its own.
            val parent = scan.parent as TreeNode
            layers.add(parent.resolve(pos, side))
            scan = parent
        } else {
            val mount = MountedTree.get(scan._tree)
            val overlay = mount?.overlay
            // Upstream compares the node-relative overlay ranges against the absolute `pos`
            // here; kept as is for parity.
            if (overlay != null && overlay[0].from <= pos && overlay.last().to >= pos) {
                val root = TreeNode(mount.tree, overlay[0].from + scan.from, -1, scan)
                layers.add(resolveNode(root, pos, side, false))
            }
        }
        scan = scan.parent as TreeNode?
    }
    return iterStack(layers)
}

/**
 * Interleaves the parent chains of [layers], innermost first: each step yields the head that
 * starts latest or ends earliest. A chain stops at its overlay root, where the host layer takes
 * over.
 */
private fun iterStack(layers: List<SyntaxNode>): NodeIterator {
    val heads = layers.toMutableList()
    val nodes = mutableListOf<SyntaxNode>()
    while (heads.isNotEmpty()) {
        var pick = 0
        for (i in 1 until heads.size) {
            if (heads[i].from > heads[pick].from || heads[i].to < heads[pick].to) pick = i
        }
        val picked = heads[pick]
        nodes.add(picked)
        val next = if (picked is TreeNode && picked.index < 0) null else picked.parent
        if (next != null) heads[pick] = next else heads.removeAt(pick)
    }
    var result = NodeIterator(nodes.last(), null)
    for (i in nodes.size - 2 downTo 0) result = NodeIterator(nodes[i], result)
    return result
}

// ---- enterUnfinishedNodesBefore helper ----

private fun enterUnfinishedNodesBefore(node: SyntaxNode, pos: Int): SyntaxNode {
    // `scan` walks down the right edge of the tree; `result` only advances when
    // that edge actually ends in an unfinished (zero-length error) node.
    var scan: SyntaxNode? = node.childBefore(pos)
    var result: SyntaxNode = node
    while (scan != null) {
        val last = scan.lastChild
        if (last == null || last.to != scan.to) break
        scan = if (last.type.isError && last.from == last.to) {
            result = scan
            last.prevSibling
        } else {
            last
        }
    }
    return result
}

// ---- Tree.build implementation ----

private fun buildTree(spec: TreeBuildSpec): Tree {
    val nodeSet = spec.nodeSet
    val maxBufferLength = spec.maxBufferLength
    val reused = spec.reused
    val minRepeatType = if (spec.minRepeatType == -1) {
        nodeSet.types.size
    } else {
        spec.minRepeatType
    }

    val cursor: BufferCursor = when (val buf = spec.buffer) {
        is TreeBuildBuffer.ListBuffer -> FlatBufferCursor(buf.data, buf.data.size)
        is TreeBuildBuffer.CursorBuffer -> buf.cursor
    }

    val types = nodeSet.types
    var contextHash = 0
    var lookAhead = 0

    fun makeTree(
        type: NodeType,
        children: List<Any>,
        positions: List<Int>,
        length: Int,
        lookAheadVal: Int,
        contextHashVal: Int
    ): Tree {
        val props = mutableMapOf<Int, Any?>()
        if (contextHashVal != 0) {
            props[NodeProp.contextHash.id] = contextHashVal
        }
        if (lookAheadVal > 25) {
            props[NodeProp.lookAhead.id] = lookAheadVal
        }
        return Tree(type, children, positions, length, props)
    }

    // Nodes [copyToBuffer] has opened and not yet written, five ints each: id, start, end, the
    // buffer index their children ended at, and the cursor position where their children end.
    var open = IntArray(5 * 16)

    /**
     * Upstream recurses once per nested node. A buffer's nodes can nest arbitrarily deep (empty
     * nodes take no room), so the open nodes are kept on [open] instead (#495).
     */
    fun copyToBuffer(bufferStart: Int, buffer: IntArray, indexIn: Int): Int {
        var index = indexIn
        var top = 0
        do {
            val id = cursor.id
            val start = cursor.start
            val end = cursor.end
            val size = cursor.size
            cursor.next()
            if (size >= 0 && id < minRepeatType) {
                if (size > 4) {
                    if (top == open.size) open = open.copyOf(open.size * 2)
                    open[top++] = id
                    open[top++] = start
                    open[top++] = end
                    open[top++] = index
                    open[top++] = cursor.pos - (size - 4)
                } else {
                    val startIndex = index
                    buffer[--index] = startIndex
                    buffer[--index] = end - bufferStart
                    buffer[--index] = start - bufferStart
                    buffer[--index] = id
                }
            } else if (size == SpecialRecord.CONTEXT_CHANGE) {
                contextHash = id
            } else if (size == SpecialRecord.LOOK_AHEAD) {
                lookAhead = id
            }
            while (top > 0 && cursor.pos <= open[top - 1]) {
                buffer[--index] = open[top - 2]
                buffer[--index] = open[top - 3] - bufferStart
                buffer[--index] = open[top - 4] - bufferStart
                buffer[--index] = open[top - 5]
                top -= 5
            }
        } while (top > 0)
        return index
    }

    fun findBufferSize(maxSize: Int, inRepeat: Int): BufferSizeResult? {
        val fork = cursor.fork()
        var size = 0
        var start = 0
        var skip = 0
        // The lowest cursor position the children of the nodes found so far extend to.
        var reach = fork.pos
        val minStart = fork.end - maxBufferLength
        val result = BufferSizeResult(0, 0, 0, 0)
        val minPos = fork.pos - maxSize
        scan@ while (fork.pos > minPos) {
            val nodeSize = fork.size
            if (fork.id == inRepeat && nodeSize >= 0) {
                result.size = size
                result.start = start
                result.skip = skip
                result.reach = reach
                skip += 4
                size += 4
                fork.next()
                continue
            }
            val startPos = fork.pos - nodeSize
            if (nodeSize < 0 || startPos < minPos || fork.start < minStart) break
            var localSkipped = if (fork.id >= minRepeatType) 4 else 0
            var localReach = reach
            val nodeStart = fork.start
            fork.next()
            while (fork.pos > startPos) {
                if (fork.size < 0) {
                    if (fork.size == SpecialRecord.CONTEXT_CHANGE ||
                        fork.size == SpecialRecord.LOOK_AHEAD
                    ) {
                        localSkipped += 4
                    } else {
                        // A reused node can't go in a buffer: stop scanning, keeping the
                        // siblings already found (upstream's `break scan`).
                        break@scan
                    }
                } else if (fork.id >= minRepeatType) {
                    localSkipped += 4
                } else {
                    localReach = minOf(localReach, fork.pos - fork.size)
                }
                fork.next()
            }
            start = nodeStart
            size += nodeSize
            skip += localSkipped
            reach = localReach
        }
        if (inRepeat < 0 || size == maxSize) {
            result.size = size
            result.start = start
            result.skip = skip
            result.reach = reach
        }
        // Deviation from upstream (#539). lezer-lr's `storeNode` can move only part of a skipped
        // node (say, a preprocessor directive) past a node it reduces, leaving a nested node
        // whose size runs past the records its parent covers. If that runs past this buffer's
        // end too, [copyToBuffer] copies more nodes than the buffer was sized for. Upstream's
        // Uint16Array drops those writes and wraps the negative offsets, giving a corrupt tree
        // with nodes past the document's end; here it threw. Build such nodes as trees instead.
        if (result.reach < cursor.pos - result.size) return null
        return if (result.size > 4) result else null
    }

    fun makeBalanced(type: NodeType, ctxHash: Int): (List<Any>, List<Int>, Int) -> Tree = {
            children,
            positions,
            length
        ->
        var la = 0
        val lastI = children.size - 1
        if (lastI >= 0) {
            val last = children[lastI]
            if (last is Tree) {
                if (lastI == 0 && last.type == type && last.length == length) {
                    last
                } else {
                    val laProp = last.prop(NodeProp.lookAhead)
                    if (laProp != null) {
                        la = positions[lastI] + last.length + laProp
                    }
                    makeTree(type, children, positions, length, la, ctxHash)
                }
            } else {
                makeTree(type, children, positions, length, la, ctxHash)
            }
        } else {
            makeTree(type, children, positions, length, la, ctxHash)
        }
    }

    fun makeRepeatLeaf(
        children: MutableList<Any>,
        positions: MutableList<Int>,
        base: Int,
        i: Int,
        from: Int,
        to: Int,
        typeId: Int,
        la: Int,
        ctxHash: Int
    ) {
        val localChildren = mutableListOf<Any>()
        val localPositions = mutableListOf<Int>()
        while (children.size > i) {
            localChildren.add(children.removeAt(children.lastIndex))
            localPositions.add(positions.removeAt(positions.lastIndex) + base - from)
        }
        children.add(
            makeTree(
                nodeSet.types[typeId],
                localChildren,
                localPositions,
                to - from,
                la - to,
                ctxHash
            )
        )
        positions.add(from - base)
    }

    /**
     * Upstream's `takeFlatNode`: below [CUT_OFF_DEPTH], take the leaves under the cursor (up to
     * one buffer's length) into a flat buffer, dropping the nodes that contain them.
     */
    fun takeFlatNode(
        parentStart: Int,
        minPos: Int,
        children: MutableList<Any>,
        positions: MutableList<Int>
    ) {
        // Leaves found, as id, start, end, last in the document first
        val nodes = mutableListOf<Int>()
        var stopAt = -1
        while (cursor.pos > minPos) {
            val size = cursor.size
            if (size > 4) {
                cursor.next()
            } else if (stopAt > -1 && cursor.start < stopAt) {
                break
            } else {
                if (stopAt < 0) stopAt = cursor.end - maxBufferLength
                nodes.add(cursor.id)
                nodes.add(cursor.start)
                nodes.add(cursor.end)
                cursor.next()
            }
        }
        if (nodes.isNotEmpty()) {
            val buffer = IntArray(nodes.size / 3 * 4)
            val start = nodes[nodes.size - 2]
            var j = 0
            var i = nodes.size - 3
            while (i >= 0) {
                buffer[j++] = nodes[i]
                buffer[j++] = nodes[i + 1] - start
                buffer[j++] = nodes[i + 2] - start
                buffer[j] = j + 1
                j++
                i -= 3
            }
            children.add(TreeBuffer(buffer, nodes[2] - start, nodeSet))
            positions.add(start - parentStart)
        }
    }

    // The nodes [takeNode] is inside, innermost last.
    val pending = ArrayList<PendingNode>()

    /**
     * Takes the record at the cursor into [children]: a reused node, a buffer, or a node whose
     * children [takeNode] goes on to take, which is pushed onto [pending].
     */
    fun startNode(
        parentStart: Int,
        minPos: Int,
        children: MutableList<Any>,
        positions: MutableList<Int>,
        inRepeat: Int,
        depth: Int
    ) {
        val id = cursor.id
        val start = cursor.start
        val end = cursor.end
        val size = cursor.size
        val lookAheadAtStart = lookAhead
        val contextAtStart = contextHash
        if (size < 0) {
            cursor.next()
            when (size) {
                SpecialRecord.REUSE -> {
                    children.add(reused[id])
                    positions.add(start - parentStart)
                }
                SpecialRecord.CONTEXT_CHANGE -> contextHash = id
                SpecialRecord.LOOK_AHEAD -> lookAhead = id
            }
            return
        }

        val bufResult = if (end - start <= maxBufferLength) {
            findBufferSize(cursor.pos - minPos, inRepeat)
        } else {
            null
        }

        if (bufResult != null) {
            val data = IntArray(bufResult.size - bufResult.skip)
            val endPos = cursor.pos - bufResult.size
            var bufIdx = data.size
            while (cursor.pos > endPos) {
                bufIdx = copyToBuffer(bufResult.start, data, bufIdx)
            }
            children.add(TreeBuffer(data, end - bufResult.start, nodeSet))
            positions.add(bufResult.start - parentStart)
        } else {
            val endPos = cursor.pos - size
            cursor.next()
            pending.add(
                PendingNode(
                    id, start, end, endPos, depth, if (id >= minRepeatType) id else -1,
                    lookAheadAtStart, contextAtStart, children, positions, start - parentStart
                )
            )
        }
    }

    /** Builds [node] once its children are taken, and adds it to its parent's children. */
    fun finishNode(node: PendingNode) {
        val localChildren = node.localChildren
        val localPositions = node.localPositions
        val localInRepeat = node.inRepeat
        if (localInRepeat >= 0 &&
            node.lastGroup > 0 &&
            node.lastGroup < localChildren.size
        ) {
            makeRepeatLeaf(
                localChildren, localPositions, node.start,
                node.lastGroup, node.start, node.lastEnd,
                localInRepeat, node.lookAheadAtStart, node.contextAtStart
            )
        }
        localChildren.reverse()
        localPositions.reverse()

        val type = types[node.id]
        val length = node.end - node.start
        val tree = if (localInRepeat > -1 && node.lastGroup > 0) {
            val make = makeBalanced(type, node.contextAtStart)
            balanceRange(
                type, localChildren, localPositions,
                0, localChildren.size, 0, length, make, make
            )
        } else {
            makeTree(
                type,
                localChildren,
                localPositions,
                length,
                node.lookAheadAtStart - node.end,
                node.contextAtStart
            )
        }
        node.children.add(tree)
        node.positions.add(node.startPos)
    }

    /**
     * Upstream's `takeNode`, which recurses once per tree level. That overflows a default JVM
     * thread stack well before [CUT_OFF_DEPTH] (#495), so the nodes it is inside are kept on
     * [pending] instead, and each loop step does what one upstream call level would do next.
     */
    fun takeNode(
        parentStart: Int,
        minPos: Int,
        children: MutableList<Any>,
        positions: MutableList<Int>
    ) {
        startNode(parentStart, minPos, children, positions, -1, 0)
        while (pending.isNotEmpty()) {
            val node = pending[pending.lastIndex]
            if (cursor.pos <= node.endPos) {
                pending.removeAt(pending.lastIndex)
                finishNode(node)
            } else if (node.inRepeat >= 0 &&
                cursor.id == node.inRepeat &&
                cursor.size >= 0
            ) {
                if (cursor.end <= node.lastEnd - maxBufferLength) {
                    makeRepeatLeaf(
                        node.localChildren, node.localPositions, node.start,
                        node.lastGroup, cursor.end, node.lastEnd,
                        node.inRepeat, node.lookAheadAtStart, node.contextAtStart
                    )
                    node.lastGroup = node.localChildren.size
                    node.lastEnd = cursor.end
                }
                cursor.next()
            } else if (node.depth > CUT_OFF_DEPTH) {
                takeFlatNode(node.start, node.endPos, node.localChildren, node.localPositions)
            } else {
                startNode(
                    node.start,
                    node.endPos,
                    node.localChildren,
                    node.localPositions,
                    node.inRepeat,
                    node.depth + 1
                )
            }
        }
    }

    val children = mutableListOf<Any>()
    val positions = mutableListOf<Int>()
    while (cursor.pos > 0) {
        takeNode(spec.start, spec.bufferStart, children, positions)
    }
    val length = spec.length ?: if (children.isNotEmpty()) {
        positions[0] + childLength(children[0])
    } else {
        0
    }
    return Tree(
        types[spec.topID],
        children.reversed(),
        positions.reversed(),
        length
    )
}

private class BufferSizeResult(var size: Int, var start: Int, var skip: Int, var reach: Int)

/** A node [buildTree]'s `takeNode` is inside: upstream's locals for one `takeNode` call level. */
private class PendingNode(
    val id: Int,
    val start: Int,
    val end: Int,
    /** The cursor position where this node's children end. */
    val endPos: Int,
    val depth: Int,
    /** This node's type id if it is a repeat type, else -1. */
    val inRepeat: Int,
    val lookAheadAtStart: Int,
    val contextAtStart: Int,
    /** The parent's children, which this node is added to when finished, at [startPos]. */
    val children: MutableList<Any>,
    val positions: MutableList<Int>,
    val startPos: Int
) {
    val localChildren = mutableListOf<Any>()
    val localPositions = mutableListOf<Int>()
    var lastGroup = 0
    var lastEnd = end
}

/**
 * Upstream memoises this in a module-level `WeakMap`. Without weak maps on every target, [sizes]
 * is scoped to one top-level [balanceRange] call instead, which already covers the re-walks of
 * its nested groups (#280).
 */
private fun nodeSize(balanceType: NodeType, node: Any, sizes: MutableMap<Tree, Int>): Int {
    if (!balanceType.isAnonymous || node is TreeBuffer) return 1
    if (node !is Tree || node.type != balanceType) return 1
    return sizes.getOrPut(node) {
        var size = 1
        for (child in node.children) {
            if (child !is Tree || child.type != balanceType) {
                size = 1
                break
            }
            size += nodeSize(balanceType, child, sizes)
        }
        size
    }
}

private fun balanceRange(
    balanceType: NodeType,
    children: List<Any>,
    positions: List<Int>,
    from: Int,
    to: Int,
    start: Int,
    length: Int,
    mkTop: ((List<Any>, List<Int>, Int) -> Tree)?,
    mkTree: (List<Any>, List<Int>, Int) -> Tree,
    sizes: MutableMap<Tree, Int> = HashMap()
): Tree {
    var total = 0
    for (i in from until to) total += nodeSize(balanceType, children[i], sizes)

    val maxChild = ceil((total * 1.5) / BALANCE_BRANCH_FACTOR).toInt()
    val localChildren = mutableListOf<Any>()
    val localPositions = mutableListOf<Int>()

    fun divide(ch: List<Any>, pos: List<Int>, divFrom: Int, divTo: Int, offset: Int) {
        var i = divFrom
        while (i < divTo) {
            val groupFrom = i
            val groupStart = pos[i]
            var groupSize = nodeSize(balanceType, ch[i], sizes)
            i++
            while (i < divTo) {
                val nextSize = nodeSize(balanceType, ch[i], sizes)
                if (groupSize + nextSize >= maxChild) break
                groupSize += nextSize
                i++
            }
            if (i == groupFrom + 1) {
                if (groupSize > maxChild) {
                    val only = ch[groupFrom] as Tree
                    divide(
                        only.children,
                        only.positions,
                        0,
                        only.children.size,
                        pos[groupFrom] + offset
                    )
                    continue
                }
                localChildren.add(ch[groupFrom])
            } else {
                val len = pos[i - 1] + childLength(ch[i - 1]) - groupStart
                localChildren.add(
                    balanceRange(
                        balanceType, ch, pos, groupFrom, i,
                        groupStart, len, null, mkTree, sizes
                    )
                )
            }
            localPositions.add(groupStart + offset - start)
        }
    }
    divide(children, positions, from, to, 0)
    return (mkTop ?: mkTree)(localChildren, localPositions, length)
}
