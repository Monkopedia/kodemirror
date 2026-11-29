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
package com.monkopedia.kodemirror.lezer.lr

import com.monkopedia.kodemirror.lezer.common.Input
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.PartialParse
import com.monkopedia.kodemirror.lezer.common.TextRange
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.lezer.common.TreeBuildBuffer
import com.monkopedia.kodemirror.lezer.common.TreeBuildSpec
import com.monkopedia.kodemirror.lezer.common.TreeFragment
import kotlin.math.max

/**
 * Cache for tokenizer results. Maintains one [CachedToken] per tokenizer
 * in the parser and provides the [getActions] method which determines the
 * set of parse actions available at the current position.
 */
internal class TokenCache(parser: LRParser, val stream: InputStream) {
    var tokens: List<CachedToken> = parser.tokenizers.map { CachedToken() }
    var mainToken: CachedToken? = null
    val actions: MutableList<Int> = mutableListOf()

    fun getActions(stack: Stack): List<Int> {
        var actionIndex = 0
        var main: CachedToken? = null
        val parser = stack.p.parser
        val tokenizers = parser.tokenizers
        val mask = parser.stateSlot(stack.state, ParseState.TOKENIZER_MASK)
        val context =
            if (stack.curContext != null) stack.curContext!!.hash else 0
        var lookAhead = 0
        for (i in tokenizers.indices) {
            if (((1 shl i) and mask) == 0) continue
            val tokenizer = tokenizers[i]
            val token = tokens[i]
            if (main != null && !tokenizer.fallback) continue
            if (tokenizer.contextual ||
                token.start != stack.pos ||
                token.mask != mask ||
                token.context != context
            ) {
                updateCachedToken(token, tokenizer, stack)
                token.mask = mask
                token.context = context
            }
            if (token.lookAhead > token.end + Lookahead.MARGIN) {
                lookAhead = max(token.lookAhead, lookAhead)
            }
            if (token.value != Term.ERR) {
                val startIndex = actionIndex
                if (token.extended > -1) {
                    actionIndex = addActions(
                        stack,
                        token.extended,
                        token.end,
                        actionIndex
                    )
                }
                actionIndex = addActions(
                    stack,
                    token.value,
                    token.end,
                    actionIndex
                )
                if (!tokenizer.extend) {
                    main = token
                    if (actionIndex > startIndex) break
                }
            }
        }
        while (actions.size > actionIndex) actions.removeAt(actions.size - 1)
        if (lookAhead > 0) stack.setLookAhead(lookAhead)
        if (main == null && stack.pos == stream.end) {
            main = CachedToken()
            main.value = stack.p.parser.eofTerm
            main.start = stack.pos
            main.end = stack.pos
            actionIndex = addActions(
                stack,
                main.value,
                main.end,
                actionIndex
            )
            while (actions.size > actionIndex) {
                actions.removeAt(actions.size - 1)
            }
        }
        mainToken = main
        return actions
    }

    fun getMainToken(stack: Stack): CachedToken {
        if (mainToken != null) return mainToken!!
        val token = CachedToken()
        token.start = stack.pos
        token.end = minOf(stack.pos + 1, stream.end)
        token.value = if (stack.pos == stream.end) {
            stack.p.parser.eofTerm
        } else {
            Term.ERR
        }
        mainToken = token
        return token
    }

    fun updateCachedToken(token: CachedToken, tokenizer: Tokenizer, stack: Stack) {
        val parser = stack.p.parser
        // On a multi-range parse a stack can sit in a gap between ranges;
        // tokenizing starts at the next position inside a range.
        val start = stream.clipPos(stack.pos)
        tokenizer.token(stream.reset(start, token), stack)
        if (token.value > -1) {
            val spec = parser.specialized
            for (i in spec.indices) {
                if (spec[i] == token.value) {
                    val result = parser.specializers[i](
                        stream.read(token.start, token.end),
                        stack
                    )
                    if (result >= 0 && parser.dialect.allows(result shr 1)) {
                        if ((result and 1) == Specialize.SPECIALIZE) {
                            token.value = result shr 1
                        } else {
                            token.extended = result shr 1
                        }
                        break
                    }
                }
            }
        } else {
            token.value = Term.ERR
            token.end = stream.clipPos(start + 1)
        }
    }

    fun putAction(action: Int, token: Int, end: Int, index: Int): Int {
        var i = 0
        while (i < index) {
            if (actions[i] == action) return index
            i += 3
        }
        while (actions.size <= index + 2) actions.add(0)
        actions[index] = action
        actions[index + 1] = token
        actions[index + 2] = end
        return index + 3
    }

    fun addActions(stack: Stack, token: Int, end: Int, index: Int): Int {
        var idx = index
        val state = stack.state
        val parser = stack.p.parser
        val data = parser.data
        for (set in 0 until 2) {
            var i = parser.stateSlot(
                state,
                if (set != 0) ParseState.SKIP else ParseState.ACTIONS
            )
            while (true) {
                if (data[i] == Seq.END) {
                    if (data[i + 1] == Seq.NEXT) {
                        i = pair(data, i + 2)
                    } else {
                        if (idx == 0 && data[i + 1] == Seq.OTHER) {
                            idx = putAction(
                                pair(data, i + 2),
                                token,
                                end,
                                idx
                            )
                        }
                        break
                    }
                }
                if (data[i] == token) {
                    idx = putAction(pair(data, i + 1), token, end, idx)
                }
                i += 3
            }
        }
        return idx
    }
}

/**
 * The core parse driver. Implements [PartialParse] and manages a set
 * of parallel [Stack]s that advance through the input.
 */
internal class Parse(
    val parser: LRParser,
    val input: Input,
    fragments: List<TreeFragment>,
    val ranges: List<TextRange>
) : PartialParse {

    var stacks: MutableList<Stack>
    var recovering: Int = 0
    internal var fragments: FragmentCursor?
    var nextStackID: Int = 0x2654
    var minStackPos: Int = 0
    val reused: MutableList<Tree> = mutableListOf()
    val stream: InputStream
    val tokens: TokenCache
    val topTerm: Int

    override var stoppedAt: Int? = null
        private set

    var lastBigReductionStart: Int = -1
    var lastBigReductionSize: Int = 0
    var bigReductionCount: Int = 0

    override val parsedPos: Int get() = minStackPos

    init {
        stream = InputStream(input, ranges)
        tokens = TokenCache(parser, stream)
        topTerm = parser.top[1]
        val startState = parser.top[0]
        val startPos = ranges[0].from
        stacks = mutableListOf(Stack.start(this, startState, startPos))
        minStackPos = startPos
        this.fragments =
            if (fragments.isNotEmpty() && stream.end - startPos > parser.bufferLength * 4) {
                FragmentCursor(fragments, parser.minRepeatTerm)
            } else {
                null
            }
    }

    override fun advance(): Tree? {
        val stacks = this.stacks
        val pos = this.minStackPos
        val newStacks: MutableList<Stack> = mutableListOf()
        this.stacks = newStacks
        var stopped: MutableList<Stack>? = null
        var stoppedTokens: MutableList<Int>? = null

        // Handle left-associative reduction explosion
        if (bigReductionCount > Rec.MAX_LEFT_ASSOCIATIVE_REDUCTION_COUNT &&
            stacks.size == 1
        ) {
            val s = stacks[0]
            while (s.forceReduce() &&
                s.stack.isNotEmpty() &&
                s.stack[s.stack.size - 2] >= lastBigReductionStart
            ) {
                // keep reducing
            }
            bigReductionCount = 0
            lastBigReductionSize = 0
        }

        // Process each stack
        var i = 0
        outer@ while (i < stacks.size) {
            val stack = stacks[i]
            inner@ while (true) {
                tokens.mainToken = null
                if (stack.pos > pos) {
                    newStacks.add(stack)
                } else if (advanceStack(stack, newStacks, stacks)) {
                    continue@inner
                } else {
                    if (stopped == null) {
                        stopped = mutableListOf()
                        stoppedTokens = mutableListOf()
                    }
                    stopped.add(stack)
                    val tok = tokens.getMainToken(stack)
                    stoppedTokens!!.add(tok.value)
                    stoppedTokens.add(tok.end)
                }
                break@inner
            }
            i++
        }

        if (newStacks.isEmpty()) {
            val finished =
                if (stopped != null) findFinished(stopped) else null
            if (finished != null) return stackToTree(finished)
            if (parser.strict) {
                throw IllegalStateException("No parse at $pos")
            }
            if (recovering == 0) recovering = Rec.DISTANCE
        }

        if (recovering > 0 && stopped != null) {
            val finished = if (stoppedAt != null &&
                stopped[0].pos > stoppedAt!!
            ) {
                stopped[0]
            } else {
                runRecovery(stopped, stoppedTokens!!, newStacks)
            }
            if (finished != null) {
                return stackToTree(finished.forceAll())
            }
        }

        if (recovering > 0) {
            val maxRemaining = if (recovering == 1) {
                1
            } else {
                recovering * Rec.MAX_REMAINING_PER_STEP
            }
            if (newStacks.size > maxRemaining) {
                newStacks.sortByDescending { it.score }
                while (newStacks.size > maxRemaining) {
                    newStacks.removeAt(newStacks.size - 1)
                }
            }
            if (newStacks.any { it.reducePos > pos }) recovering--
        } else if (newStacks.size > 1) {
            // Prune redundant stacks
            var idx = 0
            outer2@ while (idx < newStacks.size - 1) {
                val stack = newStacks[idx]
                var j = idx + 1
                while (j < newStacks.size) {
                    val other = newStacks[j]
                    if (stack.sameState(other) ||
                        (
                            stack.buffer.size > Rec.MIN_BUFFER_LENGTH_PRUNE &&
                                other.buffer.size > Rec.MIN_BUFFER_LENGTH_PRUNE
                            )
                    ) {
                        val cmp = (stack.score - other.score).let {
                            if (it != 0) {
                                it
                            } else {
                                stack.buffer.size - other.buffer.size
                            }
                        }
                        if (cmp > 0) {
                            newStacks.removeAt(j)
                        } else {
                            newStacks.removeAt(idx)
                            continue@outer2
                        }
                    } else {
                        j++
                    }
                }
                idx++
            }
            if (newStacks.size > Rec.MAX_STACK_COUNT) {
                newStacks.sortByDescending { it.score }
                while (newStacks.size > Rec.MAX_STACK_COUNT) {
                    newStacks.removeAt(newStacks.size - 1)
                }
            }
        }

        this.minStackPos = newStacks[0].pos
        for (k in 1 until newStacks.size) {
            if (newStacks[k].pos < this.minStackPos) {
                this.minStackPos = newStacks[k].pos
            }
        }

        return null
    }

    override fun stopAt(pos: Int) {
        if (stoppedAt != null && stoppedAt!! < pos) {
            throw IllegalArgumentException(
                "Can't move the braked parse ahead"
            )
        }
        stoppedAt = pos
    }

    /**
     * Try to advance a single stack. Returns true if the stack was
     * successfully advanced (shifted or reduced), meaning the caller
     * should continue processing this stack. Returns false if the
     * stack is stuck (no valid action found).
     */
    private fun advanceStack(
        stack: Stack,
        newStacks: MutableList<Stack>?,
        split: MutableList<Stack>?
    ): Boolean {
        val start = stack.pos
        val brake = stoppedAt
        if (brake != null && start > brake) {
            // The parse is braked past this point: wrap the stack up as far as
            // it will go rather than consuming more input.
            return stack.forceReduce()
        }

        // Try to use a cached tree fragment. Upstream gates this on nothing but
        // the presence of a fragment cursor -- it has not tokenised yet at this
        // point, which is why reuse is still attempted at a position where no
        // tokenizer produces a token. A parse wrapper sits around this parse
        // and does not stop it reusing fragments.
        if (useCachedResult(stack)) return true

        // Default reduce (no token needed). Upstream returns here without ever
        // calling `getActions`, so a default-reduce state does not tokenise --
        // and does not extend the recorded lookahead -- at this position.
        val defaultReduce =
            parser.stateSlot(stack.state, ParseState.DEFAULT_REDUCE)
        if (defaultReduce > 0) {
            stack.reduce(defaultReduce)
            return true
        }

        // Fold an over-deep stack back before reading actions, so pathological
        // nesting cannot grow it without bound.
        if (stack.stack.size >= Rec.CUT_DEPTH) {
            while (stack.stack.size > Rec.CUT_TO && stack.forceReduce()) {
                // forceReduce does the work
            }
        }

        val actions = tokens.getActions(stack)
        // Actions apply at the main token's start, which `getActions` clipped
        // into the parse's ranges; on a multi-range parse a stack sitting in
        // a gap between ranges is not at that position itself.
        val actionStart = tokens.mainToken?.start ?: start
        var i = 0
        while (i < actions.size) {
            val action = actions[i]
            val term = actions[i + 1]
            val end = actions[i + 2]
            i += 3
            if (i == actions.size || split == null || newStacks == null) {
                stack.apply(action, term, actionStart, end)
                return true
            }
            // An ambiguity: fork the stack and take this action on the copy.
            val localStack = stack.split()
            localStack.apply(action, term, actionStart, end)
            if (localStack.pos > start) {
                // Forked stacks that consumed input belong in the caller's
                // output list; only the ones still at `start` are re-examined
                // by the loop that is currently walking `split`.
                newStacks.add(localStack)
            } else {
                split.add(localStack)
            }
        }
        return false
    }

    /**
     * Try to reuse a cached tree node for [stack].
     *
     * Mirrors the fragment-reuse block of `@lezer/lr` 1.4.13's `advanceStack`. A repeat tree can
     * start before skipped content that is not really part of it, so the last repeat node the
     * cursor passed is offered at the stack's reduce position first; otherwise the node at the
     * stack's position is tried.
     */
    private fun useCachedResult(stack: Stack): Boolean {
        val frags = fragments ?: return false
        val start = stack.pos
        val buffer = stack.buffer
        if (stack.reducePos < start &&
            buffer.isNotEmpty() &&
            buffer[buffer.size - 2] <= stack.reducePos &&
            frags.lastRepeatPos == stack.reducePos &&
            tryReuse(stack, stack.reducePos, frags.lastRepeat, true)
        ) {
            return true
        }
        return tryReuse(stack, start, frags.nodeAt(start), false)
    }

    /**
     * Upstream's `tryReuse`: reuse [tree], or a descendant starting at its start, at [start]. A
     * node is only reusable when it belongs to this parser's node set, the current state has a
     * goto for its term, it covers some input, and, under a strict [ContextTracker], it was parsed
     * under the same context hash. With [repeatOnly] only repeat-node descendants are tried.
     */
    private fun tryReuse(stack: Stack, start: Int, tree: Tree?, repeatOnly: Boolean): Boolean {
        val context = stack.curContext
        val strictCx = context != null && context.tracker.strict
        val cxHash = if (strictCx) context.hash else 0
        var cached = tree
        while (cached != null) {
            val type = cached.type
            // The type object must be the very one this parser's node set
            // holds at that id; a same-id type from another node set (a
            // reconfigured parser, a mixed-language fragment) is not reusable.
            val match = if (parser.nodeSet.types.getOrNull(type.id) === type) {
                parser.getGoto(stack.state, type.id, false)
            } else {
                -1
            }
            if (match > -1 &&
                // A zero-length node would not move `stack.pos`, and every
                // caller loops while `advanceStack` returns true.
                cached.length > 0 &&
                (!strictCx || (cached.prop(NodeProp.contextHash) ?: 0) == cxHash)
            ) {
                stack.useNode(cached, match, start)
                return true
            }
            if (cached.children.isEmpty() || cached.positions[0] > 0) break
            val inner = cached.children[0]
            if (inner !is Tree || (repeatOnly && inner.type.id < parser.minRepeatTerm)) break
            cached = inner
        }
        return false
    }

    /**
     * Advance a given stack forward as far as it will go, handing it to
     * [pushStackDedup] once it moves past its starting position. Returns true
     * if it moved forward, false if it got stuck. Used during error recovery.
     */
    private fun advanceFully(stack: Stack, newStacks: MutableList<Stack>): Boolean {
        val pos = stack.pos
        while (true) {
            if (!advanceStack(stack, null, null)) return false
            if (stack.pos > pos) {
                pushStackDedup(stack, newStacks)
                return true
            }
        }
    }

    /**
     * Attempt error recovery on stopped stacks by trying insertions
     * and deletions. Returns a finished stack if one is found during
     * recovery.
     */
    private fun runRecovery(
        stacks: List<Stack>,
        tokens: List<Int>,
        newStacks: MutableList<Stack>
    ): Stack? {
        var finished: Stack? = null
        var restarted = false

        for (i in stacks.indices) {
            val stack = stacks[i]
            var tokenValue = tokens[i * 2]
            var tokenEnd = tokens[i * 2 + 1]

            // If dead-end, try restart (only once)
            if (stack.deadEnd) {
                if (restarted) continue
                restarted = true
                stack.restart()
                val done = advanceFully(stack, newStacks)
                if (done) continue
            }

            // Try force-reducing (up to ForceReduceLimit times) on a split
            val force = stack.split()
            var j = 0
            while (j < Rec.FORCE_REDUCE_LIMIT && force.forceReduce()) {
                val done = advanceFully(force, newStacks)
                if (done) break
                j++
            }

            // Try insert recovery
            for (inserted in stack.recoverByInsert(tokenValue)) {
                advanceFully(inserted, newStacks)
            }

            // Try delete recovery only if not at end of stream
            if (stream.end > stack.pos) {
                if (tokenEnd == stack.pos) {
                    tokenEnd++
                    tokenValue = Term.ERR
                }
                stack.recoverByDelete(tokenValue, tokenEnd)
                pushStackDedup(stack, newStacks)
            } else if (finished == null || finished.score < force.score) {
                finished = force
            }
        }

        return finished
    }

    /**
     * Build a [Tree] from a finished parse [Stack].
     */
    fun stackToTree(stack: Stack): Tree {
        stack.close()
        return Tree.build(
            TreeBuildSpec(
                buffer = TreeBuildBuffer.CursorBuffer(StackBufferCursor.create(stack)),
                nodeSet = parser.nodeSet,
                topID = topTerm,
                start = ranges[0].from,
                bufferStart = 0,
                length = stack.pos - ranges[0].from,
                maxBufferLength = parser.bufferLength,
                reused = reused,
                minRepeatType = parser.minRepeatTerm
            )
        )
    }

    /** Assign a unique ID string to a stack (for debugging). */
    fun stackID(stack: Stack): String {
        val id = (nextStackID++).toString(36)
        return id
    }
}

/**
 * Push a stack onto [newStacks], deduplicating against existing stacks
 * at the same position and state. If a duplicate is found, the one with
 * the higher score is kept.
 */
internal fun pushStackDedup(stack: Stack, newStacks: MutableList<Stack>) {
    for (i in newStacks.indices) {
        val other = newStacks[i]
        if (other.pos == stack.pos && other.sameState(stack)) {
            if (other.score < stack.score) {
                newStacks[i] = stack
            }
            return
        }
    }
    newStacks.add(stack)
}

/**
 * Search a list of stacks for one that has reached an accepting state.
 * Returns the best such stack (by score), or null if none are accepting.
 */
internal fun findFinished(stacks: List<Stack>): Stack? {
    var best: Stack? = null
    for (stack in stacks) {
        val stopped = stack.p.stoppedAt
        if ((
                stack.pos == stack.p.stream.end ||
                    stopped != null &&
                    stack.pos > stopped
                ) &&
            stack.p.parser.stateFlag(stack.state, StateFlag.ACCEPTING)
        ) {
            if (best == null || best.score < stack.score) {
                best = stack
            }
        }
    }
    return best
}
