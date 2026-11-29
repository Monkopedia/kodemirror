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
@file:Suppress("ktlint:standard:max-line-length")

package com.monkopedia.kodemirror.lang.cpp

import com.monkopedia.kodemirror.lezer.common.IterMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * #539: a 1,025-character header, minimised from abseil's `dynamic_annotations.h`, threw
 * ArrayIndexOutOfBoundsException from `Tree.build`. lezer-lr leaves a `TypeIdentifier` whose
 * size runs past the `PreprocDirective` it was stored in, and past the buffer being built.
 */
class CppBufferOverrunTest {
    private val text = listOf(
        "C E_RWLOCK_CREATE_STATIC(lock)                     // empty",
        "#defineBSL_ANNOTATE_RWLOCK_DESTROY(lock)                           // empty",
        "#define ABSL_ANNOTATE_RWLOCK_ACQUIRED(lock, is_w)                    // empty",
        "#define ABSL_ANNOTATE_RWLOCK_RELEASED(lock, is_w)                    // empty",
        "#define ABSL_ANNOTATE_BENIGN_RACE(address, description)              // empty",
        "#define ABSL_ANNOTATE_BENIGN_RACE_SIZED(address, size, description)  // empty",
        "#define ABSL_ANNOTATE_THREAD_NAME(name)                              // empty",
        "#define ABSL_ANNOTATE_ENABLE_RACE_DETECTION(enable)                  // empty",
        "// -------------------------------------------------------------------------",
        "// Define memory annotations.",
        "#define ABSL_INTERNAL_IGNORE_READS_BEGIN_ATTRIBUTE  // empty",
        "#define ABSL_INTERNAL_IGNORE_READS_END_ATTRIBUTE    // empty",
        "  ABSL_INTERNAL_GLOBAL_SCOPED(AnnotateIgnoreReadsBegin) \\",
        "  (__FILE__, __LINE__)",
        "#define ABSL_ANNOTATE_IGNORE_READS_END()              \\",
        "  ABSL_INTERNAL_GLOBAL_SCOPED(AnnotateIgnoreReadsEnd) \\"
    ).joinToString("\n")

    @Test
    fun parsesNestedNodeRunningPastBufferEnd() {
        val tree = cppParser.parse(text)
        assertEquals(1025, tree.length)
        // npm @lezer/cpp 1.1.6 (this module's tables) with @lezer/common 1.5.1 and @lezer/lr
        // 1.4.8, parsed with `bufferLength: 4096` so the document fits one buffer. At the
        // default 1024 upstream builds a corrupt tree (nodes from 65565), see buildTree.
        assertEquals(
            "Program(Declaration(PreprocDirective(TypeIdentifier(Macro(MacroName,ArgumentList(\"(\",Identifier,\")\")),LineComment,PreprocDirective(\"#define\",Identifier,\"(\",Identifier,\")\",PreprocArg,LineComment),PreprocDirective(\"#define\",Identifier,\"(\",Identifier,\",\",Identifier,\")\",PreprocArg,LineComment),PreprocDirective(\"#define\",Identifier,\"(\",Identifier,\",\",Identifier,\")\",PreprocArg,LineComment),PreprocDirective(\"#define\",Identifier,\"(\",Identifier,\",\",Identifier,\")\",PreprocArg,LineComment),PreprocDirective(\"#define\",Identifier,\"(\",Identifier,\",\",Identifier,\",\",Identifier,\")\",PreprocArg,LineComment),PreprocDirective(\"#define\",Identifier,\"(\",Identifier,\")\",PreprocArg,LineComment),PreprocDirective(\"#define\",Identifier,\"(\",Identifier,\")\",PreprocArg,LineComment),LineComment,LineComment,PreprocDirective(\"#define\",Identifier,PreprocArg,LineComment),\"#define\",Identifier),PreprocArg,LineComment),InitDeclarator(FunctionDeclarator(Identifier,ParameterList(\"(\",ParameterDeclaration(TypeIdentifier),\")\")),ArgumentList(\"(\",Identifier,\",\",Identifier,\")\")),PreprocDirective(\"#define\",Identifier,\"(\",\")\",PreprocArg,⚠),⚠))",
            tree.toString()
        )
        val cursor = tree.cursor(IterMode.INCLUDE_ANONYMOUS)
        do {
            assertTrue(
                cursor.from in 0..cursor.to && cursor.to <= text.length,
                "${cursor.name} ${cursor.from}-${cursor.to}"
            )
        } while (cursor.next())
    }
}
