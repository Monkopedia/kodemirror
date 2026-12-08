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
package com.monkopedia.kodemirror.lang.php

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The parser tables are from `@lezer/php 1.0.6`, the version npm resolves for the pinned
 * `@codemirror/lang-*` package (#556). Each expectation is `Tree.toString()` of that npm
 * release's parse of the same input; the previous tables parsed it differently.
 */
class PhpUpstreamVersionTest {
    @Test
    fun readonlyPropertyParameter() = assertEquals(
        "Template(TextInterpolation(PhpOpen),ClassDeclaration(class,Name,DeclarationList(\"{\"" +
            ",MethodDeclaration(function,Name,ParamList(\"(\"" +
            ",PropertyParameter(Visibility,readonly" +
            ",NamedType(Name),VariableName),\")\"),Block(\"{\",\"}\")),\"}\")))",
        phpParser.parse(
            "<?php class A { function __construct(public readonly int \$x) {} }"
        ).toString()
    )
}
