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
package com.monkopedia.kodemirror.lang.html
import com.monkopedia.kodemirror.lang.css.cssLanguage
import com.monkopedia.kodemirror.lang.javascript.javascriptLanguage
import com.monkopedia.kodemirror.language.LanguageSupport
import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.IterateSpec
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.SyntaxNode
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.lezer.common.TreeCursor
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `htmlLanguage` nests JavaScript and CSS as `@codemirror/lang-html` 6.4.11 does, through
 * `configureNesting` with its default languages and attributes (#456). Each expected value is
 * upstream's full tree, every node including anonymous ones and every mount with its overlay
 * ranges and mounted tree, from `km-health-20261015-npm/nested-trees/html456.mjs`.
 */
class HtmlDefaultNestingTest {

    private fun dumpTree(support: LanguageSupport, text: String): String {
        val state = EditorState.create(
            EditorStateConfig(doc = text.asDoc(), extensions = support.extension)
        )
        val out = mutableListOf<String>()
        fun dump(tree: Tree, indent: String) {
            tree.iterate(
                IterateSpec(
                    mode = IterMode.INCLUDE_ANONYMOUS or IterMode.IGNORE_MOUNTS,
                    enter = { node ->
                        out.add("$indent${node.name}:${node.from}-${node.to}")
                        val mounted = (node as TreeCursor).tree?.prop(NodeProp.mounted)
                        if (mounted != null) {
                            val ranges =
                                mounted.overlay?.joinToString(",") { "${it.from}-${it.to}" }
                                    ?: "plain"
                            out.add("$indent  MOUNT $ranges ${mounted.tree.type.name}")
                            dump(mounted.tree, "$indent    ")
                        }
                        null
                    }
                )
            )
        }
        dump(ensureSyntaxTree(state, text.length)!!, "")
        return out.joinToString("\n")
    }

    /**
     * `on<event>` attributes are JavaScript and `style` is CSS declarations. A value-less or
     * empty attribute, an unknown `on…` name and a differently-cased one are not nested.
     */
    @Test
    fun eventAndStyleAttributesAreParsedAsJavaScriptAndCss() = assertEquals(
        """
            Document:0-91
            :0-91
            Element:0-91
            OpenTag:0-86
            StartTag:0-1
            TagName:1-2
            Attribute:3-18
              MOUNT 9-14 Script
                Script:0-5
                ExpressionStatement:0-5
                CallExpression:0-5
                VariableName:0-2
                ArgList:2-5
                (:2-3
                Number:3-4
                ):4-5
            AttributeName:3-10
            Is:10-11
            AttributeValue:11-18
            :19-86
            Attribute:19-38
              MOUNT 7-18 Styles
                Styles:0-11
                Declaration:0-11
                PropertyName:0-5
                ::5-6
                ValueName:7-11
            AttributeName:19-24
            Is:24-25
            AttributeValue:25-38
            :39-86
            Attribute:39-50
              MOUNT 8-11 Script
                Script:0-3
                ExpressionStatement:0-3
                CallExpression:0-3
                VariableName:0-1
                ArgList:1-3
                (:1-2
                ):2-3
            AttributeName:39-46
            Is:46-47
            UnquotedAttributeValue:47-50
            Attribute:51-64
            AttributeName:51-58
            Is:58-59
            AttributeValue:59-64
            Attribute:65-76
            AttributeName:65-70
            Is:70-71
            AttributeValue:71-76
            Attribute:77-85
            AttributeName:77-82
            Is:82-83
            AttributeValue:83-85
            EndTag:85-86
            Text:86-87
            CloseTag:87-91
            StartCloseTag:87-89
            TagName:89-90
            EndTag:90-91
        """.trimIndent(),
        dumpTree(
            html(),
            "<b onclick=\"go(1)\" style=\"color: blue\" onkeyup=f() ONCLICK=\"x()\" onfoo=\"y()\" style=\"\">t</b>"
        )
    )

    /**
     * A `script` element's `type` picks TypeScript, JSX, TSX, JSON (`importmap`) or JavaScript;
     * an unknown type is left as text.
     */
    @Test
    fun scriptContentIsParsedByType() = assertEquals(
        """
            Document:0-249
            :0-249
            Element:0-48
            OpenTag:0-31
            StartTag:0-1
            TagName:1-7
            Attribute:8-30
            AttributeName:8-12
            Is:12-13
            AttributeValue:13-30
            EndTag:30-31
            ScriptText:31-39
              MOUNT plain Script
                Script:0-8
                VariableDeclaration:0-8
                let:0-3
                VariableDefinition:4-5
                TypeAnnotation:5-8
                ::5-6
                TypeName:7-8
            CloseTag:39-48
            StartCloseTag:39-41
            TagName:41-47
            EndTag:47-48
            :48-249
            Element:48-85
            OpenTag:48-72
            StartTag:48-49
            TagName:49-55
            Attribute:56-71
            AttributeName:56-60
            Is:60-61
            AttributeValue:61-71
            EndTag:71-72
            ScriptText:72-76
              MOUNT plain Script
                Script:0-4
                ExpressionStatement:0-4
                JSXElement:0-4
                JSXSelfClosingTag:0-4
                JSXStartTag:0-1
                JSXBuiltin:1-2
                JSXIdentifier:1-2
                JSXSelfCloseEndTag:2-4
            CloseTag:76-85
            StartCloseTag:76-78
            TagName:78-84
            EndTag:84-85
            :85-249
            Element:85-133
            OpenTag:85-120
            StartTag:85-86
            TagName:86-92
            Attribute:93-119
            AttributeName:93-97
            Is:97-98
            AttributeValue:98-119
            EndTag:119-120
            ScriptText:120-124
              MOUNT plain Script
                Script:0-4
                ExpressionStatement:0-4
                JSXElement:0-4
                JSXSelfClosingTag:0-4
                JSXStartTag:0-1
                JSXBuiltin:1-2
                JSXIdentifier:1-2
                JSXSelfCloseEndTag:2-4
            CloseTag:124-133
            StartCloseTag:124-126
            TagName:126-132
            EndTag:132-133
            :133-249
            Element:133-175
            OpenTag:133-158
            StartTag:133-134
            TagName:134-140
            Attribute:141-157
            AttributeName:141-145
            Is:145-146
            AttributeValue:146-157
            EndTag:157-158
            ScriptText:158-166
              MOUNT plain SingleExpression
                SingleExpression:0-8
                ObjectExpression:0-8
                {:0-1
                Property:1-7
                String:1-4
                ::4-5
                Number:6-7
                }:7-8
            CloseTag:166-175
            StartCloseTag:166-168
            TagName:168-174
            EndTag:174-175
            :175-249
            Element:175-209
            OpenTag:175-197
            StartTag:175-176
            TagName:176-182
            Attribute:183-196
            AttributeName:183-187
            Is:187-188
            AttributeValue:188-196
            EndTag:196-197
            ScriptText:197-200
              MOUNT plain Script
                Script:0-3
                ExpressionStatement:0-3
                CallExpression:0-3
                VariableName:0-1
                ArgList:1-3
                (:1-2
                ):2-3
            CloseTag:200-209
            StartCloseTag:200-202
            TagName:202-208
            EndTag:208-209
            Element:209-249
            OpenTag:209-238
            StartTag:209-210
            TagName:210-216
            Attribute:217-237
            AttributeName:217-221
            Is:221-222
            AttributeValue:222-237
            EndTag:237-238
            ScriptText:238-240
            CloseTag:240-249
            StartCloseTag:240-242
            TagName:242-248
            EndTag:248-249
        """.trimIndent(),
        dumpTree(
            html(),
            "<script type=\"text/typescript\">let a: T</script><script type=\"text/jsx\"><a/></script><script type=\"text/typescript-jsx\"><b/></script><script type=\"importmap\">{\"a\": 1}</script><script type=\"module\">m()</script><script type=\"text/template\">no</script>"
        )
    )

    /**
     * A `style` element is CSS only for a CSS `type` and no `lang` other than `css`.
     */
    @Test
    fun styleContentIsParsedOnlyWhenCss() = assertEquals(
        """
            Document:0-99
            :0-99
            Element:0-34
            OpenTag:0-23
            StartTag:0-1
            TagName:1-6
            Attribute:7-22
            AttributeName:7-11
            Is:11-12
            AttributeValue:12-22
            EndTag:22-23
            StyleText:23-26
              MOUNT plain StyleSheet
                StyleSheet:0-3
                RuleSet:0-3
                TagSelector:0-1
                TagName:0-1
                Block:1-3
                {:1-2
                }:2-3
            CloseTag:26-34
            StartCloseTag:26-28
            TagName:28-33
            EndTag:33-34
            Element:34-64
            OpenTag:34-53
            StartTag:34-35
            TagName:35-40
            Attribute:41-52
            AttributeName:41-45
            Is:45-46
            AttributeValue:46-52
            EndTag:52-53
            StyleText:53-56
            CloseTag:56-64
            StartCloseTag:56-58
            TagName:58-63
            EndTag:63-64
            Element:64-99
            OpenTag:64-88
            StartTag:64-65
            TagName:65-70
            Attribute:71-87
            AttributeName:71-75
            Is:75-76
            AttributeValue:76-87
            EndTag:87-88
            StyleText:88-91
            CloseTag:91-99
            StartCloseTag:91-93
            TagName:93-98
            EndTag:98-99
        """.trimIndent(),
        dumpTree(
            html(),
            "<style type=\"text/css\">a{}</style><style lang=\"scss\">b{}</style><style type=\"text/less\">c{}</style>"
        )
    )

    /**
     * `nestedLanguages` nests an overlay in any element with content, and `nestedAttributes` can be limited to
     * one tag name.
     */
    @Test
    fun configuredLanguagesAndAttributesAreNested() = assertEquals(
        """
            Document:0-79
            :0-79
            Element:0-16
              MOUNT 5-10 StyleSheet
                StyleSheet:0-5
                RuleSet:0-5
                TagSelector:0-1
                TagName:0-1
                Block:2-5
                {:2-3
                }:4-5
            OpenTag:0-5
            StartTag:0-1
            TagName:1-4
            EndTag:4-5
            Text:5-10
            CloseTag:10-16
            StartCloseTag:10-12
            TagName:12-15
            EndTag:15-16
            :16-79
            Element:16-27
            OpenTag:16-21
            StartTag:16-17
            TagName:17-20
            EndTag:20-21
            CloseTag:21-27
            StartCloseTag:21-23
            TagName:23-26
            EndTag:26-27
            Element:27-52
            OpenTag:27-46
            StartTag:27-28
            TagName:28-31
            Attribute:32-45
              MOUNT 9-12 Script
                Script:0-3
                ExpressionStatement:0-3
                CallExpression:0-3
                VariableName:0-1
                ArgList:1-3
                (:1-2
                ):2-3
            AttributeName:32-39
            Is:39-40
            AttributeValue:40-45
            EndTag:45-46
            CloseTag:46-52
            StartCloseTag:46-48
            TagName:48-51
            EndTag:51-52
            Element:52-79
            OpenTag:52-72
            StartTag:52-53
            TagName:53-57
            Attribute:58-71
            AttributeName:58-65
            Is:65-66
            AttributeValue:66-71
            EndTag:71-72
            CloseTag:72-79
            StartCloseTag:72-74
            TagName:74-78
            EndTag:78-79
        """.trimIndent(),
        dumpTree(
            html(
                nestedLanguages = listOf(NestedLanguage("pre", cssLanguage.parser)),
                nestedAttributes = listOf(
                    NestedAttribute("data-js", javascriptLanguage.parser, tagName = "div")
                )
            ),
            "<pre>a { }</pre><pre></pre><div data-js=\"f()\"></div><span data-js=\"g()\"></span>"
        )
    )

    private fun tree(support: LanguageSupport, text: String): Tree {
        val state = EditorState.create(
            EditorStateConfig(doc = text.asDoc(), extensions = support.extension)
        )
        return ensureSyntaxTree(state, text.length)!!
    }

    /** The nodes `enter(pos, side, mode)` steps through from the top, outermost first. */
    private fun enterPath(tree: Tree, pos: Int, side: Int, mode: Int): String {
        val path = mutableListOf<String>()
        var node: SyntaxNode = tree.topNode
        while (true) {
            node = node.enter(pos, side, mode) ?: break
            path.add("${node.name}:${node.from}-${node.to}")
        }
        return path.joinToString(" > ")
    }

    /** `resolveInner(pos, side)` and its ancestors, innermost first. */
    private fun innerPath(tree: Tree, pos: Int, side: Int): String {
        val path = mutableListOf<String>()
        var node: SyntaxNode? = tree.resolveInner(pos, side)
        while (node != null) {
            path.add("${node.name}:${node.from}-${node.to}")
            node = node.parent
        }
        return path.joinToString(" < ")
    }

    private val bracketed = IterMode.EXCLUDE_BUFFERS or IterMode.ENTER_BRACKETED

    // The cases below are from the review of #580; expected values are npm's
    // (`km-health-20261015-npm/nested-trees/html580.mjs`, `html580ev.mjs`).

    /** A quoted attribute value is mounted bracketed, so a bracketed enter at its edge reaches it. */
    @Test
    fun quotedAttributeValueIsBracketed() = assertEquals(
        "Element:0-53 > OpenTag:0-43 > Attribute:8-23 > Script:17-22",
        enterPath(
            tree(html(), "<button onclick=\"go(1)\" style=\"color: red\">b</button>"),
            17,
            -1,
            bracketed
        )
    )

    /** An unquoted value is not bracketed, so the same enter stops at the attribute. */
    @Test
    fun unquotedAttributeValueIsNotBracketed() = assertEquals(
        "Element:0-47 > OpenTag:0-40 > Attribute:23-39",
        enterPath(
            tree(html(), "<div onmouseover=foo() style=color:blue>x</div>"),
            29,
            -1,
            bracketed
        )
    )

    /** A script `type` is matched case-insensitively. */
    @Test
    fun scriptTypeIsMatchedIgnoringCase() = assertEquals(
        "VariableName:31-33 < CallExpression:31-35 < ExpressionStatement:31-35 < Script:31-35 < Element:0-44 < Document:0-44",
        innerPath(tree(html(), "<script type=\"TEXT/JAVASCRIPT\">ok()</script>"), 32, 1)
    )

    @Test
    fun onloadIsJavaScript() = assertEquals(
        "VariableName:14-18 < CallExpression:14-20 < ExpressionStatement:14-20 < Script:14-20 < Attribute:6-21 < OpenTag:0-22 < Element:0-30 < Document:0-30",
        innerPath(tree(html(), "<body onload=\"init()\">t</body>"), 14, 1)
    )

    /** Each of upstream's event-handler attributes, and none of a few others, is JavaScript. */
    @Test
    fun everyUpstreamEventAttributeIsJavaScript() {
        val expected = listOf(
            "onbeforeunload=Script oncopy=Script oncut=Script ondragstart=Script",
            "ondragover=Script ondragleave=Script ondragenter=Script ondragend=Script",
            "ondrag=Script onpaste=Script onfocus=Script onblur=Script onchange=Script",
            "onclick=Script onload=Script onmousedown=Script onmouseenter=Script",
            "onmouseleave=Script onmouseup=Script onkeydown=Script onkeyup=Script onresize=Script",
            "onscroll=Script onunload=Script onfoo=none onClick=none ondblclick=none oninput=none"
        ).joinToString(" ")
        val actual = expected.split(" ").map { it.substringBefore('=') }.joinToString(" ") { name ->
            val text = "<b $name=\"f()\">t</b>"
            var node: SyntaxNode? = tree(html(), text).resolveInner(name.length + 5, 1)
            var mounted = "none"
            while (node != null) {
                if (node.name == "Script") mounted = "Script"
                node = node.parent
            }
            "$name=$mounted"
        }
        assertEquals(expected, actual)
    }

    /** A configured `textarea` language parses the element's text. */
    @Test
    fun configuredTextareaLanguageIsNested() = assertEquals(
        "TagName:10-11 < TagSelector:10-11 < RuleSet:10-13 < StyleSheet:10-13 < Element:0-24 < Document:0-24",
        innerPath(
            tree(
                html(nestedLanguages = listOf(NestedLanguage("textarea", cssLanguage.parser))),
                "<textarea>a{}</textarea>"
            ),
            10,
            1
        )
    )

    /** A configured `script` language without `attrs` applies to every script, before the defaults. */
    @Test
    fun configuredScriptLanguageWithoutAttrsWins() = assertEquals(
        "TagName:8-9 < TagSelector:8-9 < RuleSet:8-11 < StyleSheet:8-11 < Element:0-20 < Document:0-20",
        innerPath(
            tree(
                html(nestedLanguages = listOf(NestedLanguage("script", cssLanguage.parser))),
                "<script>a{}</script>"
            ),
            8,
            1
        )
    )
}
