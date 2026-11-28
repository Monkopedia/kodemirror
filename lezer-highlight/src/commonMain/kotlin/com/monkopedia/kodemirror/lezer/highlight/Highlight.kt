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
package com.monkopedia.kodemirror.lezer.highlight

import com.monkopedia.kodemirror.lezer.common.MountedTree
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.NodePropSource
import com.monkopedia.kodemirror.lezer.common.NodeType
import com.monkopedia.kodemirror.lezer.common.SyntaxNodeRef
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.lezer.common.TreeCursor

/**
 * A highlighter defines a mapping from highlighting tags to style strings.
 */
interface Highlighter {
    /** Get the style string for the given set of tags, or null. */
    fun style(tags: List<Tag>): String?

    /** When given, the highlighter will only apply to trees whose top
     * node type passes this predicate. */
    fun scope(node: NodeType): Boolean = true
}

// ---- Rule and styleTags ----

internal enum class Mode { Opaque, Inherit, Normal }

class Rule internal constructor(
    val tags: List<Tag>,
    internal val mode: Mode,
    val context: List<String>?,
    next: Rule? = null
) {
    /** The next rule in the chain, or null if this is the last rule. */
    var next: Rule? = next
        internal set

    val opaque: Boolean get() = mode == Mode.Opaque
    val inherit: Boolean get() = mode == Mode.Inherit
    val depth: Int get() = context?.size ?: 0

    internal fun sort(other: Rule?): Rule {
        if (other == null || other.depth < this.depth) {
            this.next = other
            return this
        }
        other.next = this.sort(other.next)
        return other
    }

    companion object {
        val empty = Rule(emptyList(), Mode.Normal, null)
    }
}

/** The NodeProp that stores highlight rules on node types. */
val ruleNodeProp = NodeProp<Rule>(
    combine = { a, b ->
        var curA: Rule? = a
        var curB: Rule? = b
        var cur: Rule? = null
        var root: Rule? = null
        while (curA != null || curB != null) {
            val take: Rule
            if (curA == null || (curB != null && curA.depth >= curB.depth)) {
                take = curB!!
                curB = curB.next
            } else {
                take = curA
                curA = curA.next
            }
            if (cur != null &&
                cur.mode == take.mode &&
                take.context == null &&
                cur.context == null
            ) {
                continue
            }
            val copy = Rule(take.tags, take.mode, take.context)
            if (cur != null) {
                cur.next = copy
            } else {
                root = copy
            }
            cur = copy
        }
        root ?: Rule.empty
    }
)

/**
 * Associates highlighting [Tag]s with node types via a selector spec.
 *
 * The spec maps node selectors (space-separated names, with optional
 * `/` path syntax) to [Tag]s.
 */
fun styleTags(spec: Map<String, Tag>): NodePropSource<Rule> =
    styleTagsImpl(spec.mapValues { (_, v) -> listOf(v) })

/**
 * Associates highlighting [Tag]s with node types via a selector spec, where each entry maps a
 * node selector to a list of [Tag]s.
 *
 * Prefer the single-tag overload [styleTags] when each selector maps to exactly one tag.
 */
fun styleTagsList(spec: Map<String, List<Tag>>): NodePropSource<Rule> = styleTagsImpl(spec)

private fun styleTagsImpl(spec: Map<String, List<Tag>>): NodePropSource<Rule> {
    val byName = mutableMapOf<String, Rule>()
    for ((prop, tagList) in spec) {
        for (part in prop.split(" ")) {
            if (part.isEmpty()) continue
            val pieces = mutableListOf<String>()
            var mode = Mode.Normal
            var rest = part
            var pos = 0
            while (true) {
                if (rest == "..." && pos > 0 && pos + 3 == part.length) {
                    mode = Mode.Inherit
                    break
                }
                val m = Regex("""^"(?:[^"\\]|\\.)*?"|[^/!]+""").find(rest)
                    ?: throw IllegalArgumentException("Invalid path: $part")
                val matched = m.value
                pieces.add(
                    when {
                        matched == "*" -> ""
                        matched.startsWith("\"") -> parseJsonString(matched)
                        else -> matched
                    }
                )
                pos += matched.length
                if (pos == part.length) break
                val next = part[pos++]
                if (pos == part.length && next == '!') {
                    mode = Mode.Opaque
                    break
                }
                if (next != '/') {
                    throw IllegalArgumentException("Invalid path: $part")
                }
                rest = part.substring(pos)
            }
            val last = pieces.lastIndex
            val inner = pieces[last]
            require(inner.isNotEmpty()) { "Invalid path: $part" }
            val rule = Rule(
                tagList,
                mode,
                if (last > 0) pieces.subList(0, last) else null
            )
            byName[inner] = rule.sort(byName[inner])
        }
    }
    return ruleNodeProp.add(byName)
}

private fun parseJsonString(s: String): String {
    // Remove surrounding quotes and handle escapes
    val inner = s.substring(1, s.length - 1)
    return inner.replace("\\\"", "\"")
        .replace("\\\\", "\\")
        .replace("\\/", "/")
}

/**
 * Match a syntax node's highlight rules. If there's a match, return its
 * set of tags, and whether it is opaque or inheriting.
 */
fun getStyleTags(node: SyntaxNodeRef): Rule? {
    var rule = node.type.prop(ruleNodeProp)
    while (rule != null && rule.context != null && !node.matchContext(rule.context)) {
        rule = rule.next
    }
    return rule
}

// ---- tagHighlighter ----

data class TagStyleRule(val tags: List<Tag>, val `class`: String)

fun TagStyleRule(tag: Tag, `class`: String): TagStyleRule = TagStyleRule(listOf(tag), `class`)

/**
 * Define a [Highlighter] from an array of tag/class pairs.
 */
fun tagHighlighter(
    tagRules: List<TagStyleRule>,
    scope: ((NodeType) -> Boolean)? = null,
    all: String? = null
): Highlighter {
    val map = mutableMapOf<Int, String>()
    for (style in tagRules) {
        for (tag in style.tags) {
            map[tag.id] = style.`class`
        }
    }
    return object : Highlighter {
        override fun style(tags: List<Tag>): String? {
            var cls = all
            for (tag in tags) {
                for (sub in tag.set) {
                    val tagClass = map[sub.id]
                    if (tagClass != null) {
                        cls = if (cls != null) "$cls $tagClass" else tagClass
                        break
                    }
                }
            }
            return cls
        }

        override fun scope(node: NodeType): Boolean = scope?.invoke(node) ?: true
    }
}

// ---- highlightTree ----

/**
 * Highlight the given tree with the given highlighter(s), calling
 * [putStyle] for each styled range.
 */
fun highlightTree(
    tree: Tree,
    highlighter: Highlighter,
    putStyle: (from: Int, to: Int, classes: String) -> Unit,
    from: Int = 0,
    to: Int = tree.length
) {
    highlightTree(tree, listOf(highlighter), putStyle, from, to)
}

fun highlightTree(
    tree: Tree,
    highlighters: List<Highlighter>,
    putStyle: (from: Int, to: Int, classes: String) -> Unit,
    from: Int = 0,
    to: Int = tree.length
) {
    val builder = HighlightBuilder(from, highlighters, putStyle)
    builder.highlightRange(tree.cursor(), from, to, "", builder.highlighters)
    builder.flush(to)
}

private fun highlightTags(highlighters: List<Highlighter>, tags: List<Tag>): String? {
    var result: String? = null
    for (highlighter in highlighters) {
        val value = highlighter.style(tags)
        if (value != null) {
            result = if (result != null) "$result $value" else value
        }
    }
    return result
}

/**
 * Highlight the given [code] string using the provided [tree] and
 * [highlighter], calling [putText] for each piece of text with its
 * CSS classes, and [putBreak] at line breaks.
 */
fun highlightCode(
    code: String,
    tree: Tree,
    highlighter: Highlighter,
    putText: (text: String, classes: String) -> Unit,
    putBreak: () -> Unit,
    from: Int = 0,
    to: Int = code.length
) {
    var pos = from
    fun flush(flushTo: Int, classes: String) {
        if (flushTo <= pos) return
        var text = code.substring(pos, flushTo)
        if (text.isNotEmpty()) {
            val lines = text.split("\n")
            for (i in lines.indices) {
                if (i > 0) putBreak()
                if (lines[i].isNotEmpty()) putText(lines[i], classes)
            }
        }
        pos = flushTo
    }
    highlightTree(tree, highlighter, { styleFrom, styleTo, classes ->
        flush(styleFrom, "")
        flush(styleTo, classes)
    }, from, to)
    flush(to, "")
}

/**
 * A pre-built [Highlighter] that maps highlighting tags to `tok-*`
 * CSS class names.
 */
val classHighlighter: Highlighter = tagHighlighter(
    listOf(
        TagStyleRule(Tags.link, "tok-link"),
        TagStyleRule(Tags.heading, "tok-heading"),
        TagStyleRule(Tags.emphasis, "tok-emphasis"),
        TagStyleRule(Tags.strong, "tok-strong"),
        TagStyleRule(Tags.keyword, "tok-keyword"),
        TagStyleRule(Tags.atom, "tok-atom"),
        TagStyleRule(Tags.bool, "tok-bool"),
        TagStyleRule(Tags.url, "tok-url"),
        TagStyleRule(Tags.labelName, "tok-labelName"),
        TagStyleRule(Tags.inserted, "tok-inserted"),
        TagStyleRule(Tags.deleted, "tok-deleted"),
        TagStyleRule(Tags.literal, "tok-literal"),
        TagStyleRule(Tags.string, "tok-string"),
        TagStyleRule(Tags.number, "tok-number"),
        TagStyleRule(
            listOf(Tags.regexp, Tags.escape, Tags.special(Tags.string)),
            "tok-string2"
        ),
        TagStyleRule(Tags.variableName, "tok-variableName"),
        TagStyleRule(Tags.local(Tags.variableName), "tok-variableName2"),
        TagStyleRule(Tags.definition(Tags.variableName), "tok-variableName tok-definition"),
        TagStyleRule(Tags.special(Tags.variableName), "tok-variableName2"),
        TagStyleRule(Tags.definition(Tags.propertyName), "tok-propertyName tok-definition"),
        TagStyleRule(Tags.typeName, "tok-typeName"),
        TagStyleRule(Tags.namespace, "tok-namespace"),
        TagStyleRule(Tags.className, "tok-className"),
        TagStyleRule(Tags.macroName, "tok-macroName"),
        TagStyleRule(Tags.propertyName, "tok-propertyName"),
        TagStyleRule(Tags.operator, "tok-operator"),
        TagStyleRule(Tags.comment, "tok-comment"),
        TagStyleRule(Tags.meta, "tok-meta"),
        TagStyleRule(Tags.invalid, "tok-invalid"),
        TagStyleRule(Tags.punctuation, "tok-punctuation")
    )
)

private class HighlightBuilder(
    var at: Int,
    val highlighters: List<Highlighter>,
    val span: (from: Int, to: Int, cls: String) -> Unit
) {
    var cls: String = ""

    fun startSpan(at: Int, cls: String) {
        if (cls != this.cls) {
            flush(at)
            if (at > this.at) this.at = at
            this.cls = cls
        }
    }

    fun flush(to: Int) {
        if (to > at && cls.isNotEmpty()) span(at, to, cls)
    }

    // The levels [highlightRange] is inside, innermost last: each one's class, the class its
    // children inherit, and its highlighters. Shared by nested calls, each above its own base.
    private var levelCls = arrayOfNulls<String>(32)
    private var levelInherited = arrayOfNulls<String>(32)
    private var levelHighlighters = arrayOfNulls<List<Highlighter>>(32)
    private var depth = 0

    /**
     * Upstream's `highlightRange` recurses once per tree level. That leaves too little margin on
     * small thread stacks (512 KB overflows at the ~2,800 levels `@lezer/lr`'s stack-depth cut
     * allows), so the levels being walked are kept in arrays instead (#535): each holds one
     * upstream call's `cls`, inherited class and highlighters, and the spans are started in the
     * same order.
     */
    fun highlightRange(
        cursor: TreeCursor,
        from: Int,
        to: Int,
        inheritedClass: String,
        highlighters: List<Highlighter>
    ) {
        if (cursor.from >= to || cursor.to <= from) return
        val base = depth
        if (!enter(cursor, from, to, inheritedClass, highlighters)) return
        // The innermost level, cached from the arrays.
        var cls = levelCls[depth - 1]!!
        var inherited = levelInherited[depth - 1]!!
        var active = levelHighlighters[depth - 1]!!
        while (true) {
            // The cursor is on a child of the innermost level.
            if (cursor.to > from) {
                if (cursor.from < to) {
                    if (enter(cursor, from, to, inherited, active)) {
                        cls = levelCls[depth - 1]!!
                        inherited = levelInherited[depth - 1]!!
                        active = levelHighlighters[depth - 1]!!
                        continue
                    }
                    startSpan(minOf(to, cursor.to), cls)
                    if (cursor.nextSibling()) continue
                }
                // A child past the range ends this level.
            } else if (cursor.nextSibling()) {
                // Before the range: skip it.
                continue
            }
            // This level is done: back out to the first enclosing level with a next sibling.
            while (true) {
                cursor.parent()
                depth--
                if (depth == base) return
                cls = levelCls[depth - 1]!!
                startSpan(minOf(to, cursor.to), cls)
                if (cursor.nextSibling()) break
            }
            inherited = levelInherited[depth - 1]!!
            active = levelHighlighters[depth - 1]!!
        }
    }

    /**
     * Styles the node at [cursor]. When it has children to walk, moves to the first one, adds its
     * level, and returns true. A node with an overlay mount is highlighted here in full, and
     * returns false.
     */
    private fun enter(
        cursor: TreeCursor,
        from: Int,
        to: Int,
        inheritedClass: String,
        highlighters: List<Highlighter>
    ): Boolean {
        var activeHighlighters = highlighters
        if (cursor.type.isTop) {
            activeHighlighters = this.highlighters.filter { h ->
                h.scope(cursor.type)
            }
        }

        var cls = inheritedClass
        var currentInherited = inheritedClass
        val rule = getStyleTags(cursor) ?: Rule.empty
        val tagCls = highlightTags(activeHighlighters, rule.tags)
        if (tagCls != null) {
            cls = if (cls.isNotEmpty()) "$cls $tagCls" else tagCls
            if (rule.mode == Mode.Inherit) {
                currentInherited += (if (currentInherited.isNotEmpty()) " " else "") + tagCls
            }
        }

        startSpan(maxOf(from, cursor.from), cls)
        if (rule.opaque) return false
        val mounted = cursor.tree?.prop(NodeProp.mounted)
        if (mounted?.overlay != null) {
            highlightOverlay(cursor, from, to, cls, currentInherited, activeHighlighters, mounted)
            return false
        }
        if (!cursor.firstChild()) return false
        // A mounted tree does not inherit its host's classes.
        if (mounted != null) currentInherited = ""
        if (depth == levelCls.size) {
            levelCls = levelCls.copyOf(depth * 2)
            levelInherited = levelInherited.copyOf(depth * 2)
            levelHighlighters = levelHighlighters.copyOf(depth * 2)
        }
        levelCls[depth] = cls
        levelInherited[depth] = currentInherited
        levelHighlighters[depth] = activeHighlighters
        depth++
        return true
    }

    /**
     * Upstream's overlay branch: the host node's own children are highlighted between the overlay
     * ranges, and each range from the mounted tree with the highlighters scoped to it. This calls
     * [highlightRange] once per range, so it nests once per overlay mount, not per tree level;
     * each nested call keeps its levels above the caller's.
     */
    private fun highlightOverlay(
        cursor: TreeCursor,
        from: Int,
        to: Int,
        cls: String,
        inheritedClass: String,
        highlighters: List<Highlighter>,
        mounted: MountedTree
    ) {
        val overlay = mounted.overlay ?: return
        val start = cursor.from
        val end = cursor.to
        val inner = cursor.node.enter(overlay[0].from + start, 1)
        val innerHighlighters = this.highlighters.filter { h -> h.scope(mounted.tree.type) }
        val hasChild = cursor.firstChild()
        var i = 0
        var pos = start
        while (true) {
            val next = if (i < overlay.size) overlay[i] else null
            val nextPos = if (next != null) next.from + start else end
            val rangeFrom = maxOf(from, pos)
            val rangeTo = minOf(to, nextPos)
            if (rangeFrom < rangeTo && hasChild) {
                while (cursor.from < rangeTo) {
                    highlightRange(cursor, rangeFrom, rangeTo, inheritedClass, highlighters)
                    startSpan(minOf(rangeTo, cursor.to), cls)
                    if (cursor.to >= nextPos || !cursor.nextSibling()) break
                }
            }
            if (next == null || nextPos > to) break
            pos = next.to + start
            // Upstream assumes the mounted tree is always found; skip the range if it is not.
            if (pos > from && inner != null) {
                highlightRange(
                    inner.cursor(),
                    maxOf(from, next.from + start),
                    minOf(to, pos),
                    "",
                    innerHighlighters
                )
                startSpan(minOf(to, pos), cls)
            }
            i++
        }
        if (hasChild) cursor.parent()
    }
}
