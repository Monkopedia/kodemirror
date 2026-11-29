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
package com.monkopedia.kodemirror.lang.vue

import com.monkopedia.kodemirror.language.ensureSyntaxTree
import com.monkopedia.kodemirror.lezer.common.IterMode
import com.monkopedia.kodemirror.lezer.common.IterateSpec
import com.monkopedia.kodemirror.lezer.common.NodeProp
import com.monkopedia.kodemirror.lezer.common.Tree
import com.monkopedia.kodemirror.lezer.common.TreeCursor
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A `<script lang="ts">` in a Vue file is TypeScript, through `htmlLanguage`'s default script
 * nesting (#549, fixed with #456). Expected is `@codemirror/lang-vue` 0.1.3's full tree, mounts
 * included (`km-health-20261015-npm/nested-trees/vue549.mjs`).
 */
class VueScriptLangTest {
    @Test
    fun tsScriptIsParsedAsTypeScript() {
        val text = "<script setup lang=\"ts\">const a = ref<boolean>(false)</script>"
        val state = EditorState.create(
            EditorStateConfig(doc = text.asDoc(), extensions = vue().extension)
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
        assertEquals(
            """
            Document:0-62
            :0-62
            Element:0-62
            OpenTag:0-24
            StartTag:0-1
            TagName:1-7
            Attribute:8-13
            AttributeName:8-13
            Attribute:14-23
            AttributeName:14-18
            Is:18-19
            AttributeValue:19-23
            EndTag:23-24
            ScriptText:24-53
              MOUNT plain Script
                Script:0-29
                VariableDeclaration:0-29
                const:0-5
                VariableDefinition:6-7
                Equals:8-9
                CallExpression:10-29
                InstantiationExpression:10-22
                VariableName:10-13
                TypeArgList:13-22
                <:13-14
                TypeName:14-21
                >:21-22
                ArgList:22-29
                (:22-23
                BooleanLiteral:23-28
                ):28-29
            CloseTag:53-62
            StartCloseTag:53-55
            TagName:55-61
            EndTag:61-62
            """.trimIndent(),
            out.joinToString("\n")
        )
    }
}
