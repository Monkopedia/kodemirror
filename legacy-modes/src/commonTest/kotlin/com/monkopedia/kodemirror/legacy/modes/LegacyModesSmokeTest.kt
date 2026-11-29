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
package com.monkopedia.kodemirror.legacy.modes

import com.monkopedia.kodemirror.language.StreamLanguage
import com.monkopedia.kodemirror.language.StreamParser
import com.monkopedia.kodemirror.language.StringStream
import com.monkopedia.kodemirror.language.syntaxTree
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Each legacy mode tokenizes its sample exactly as upstream does (#239). Before, these tests only
 * checked the tree's top node name and length, which `StreamLanguage` guarantees whatever the
 * parser returns, so a mode that styled nothing passed every one of them. Now [smokeTest] compares
 * the full `(text, style)` token stream with `@codemirror/legacy-modes` 6.5.2's for the same
 * sample ([upstreamSmokeTokens]), and [aParserThatStylesNothingFails] is the negative control.
 */
@Suppress("LargeClass")
class LegacyModesSmokeTest {

    /**
     * The `(text, style)` tokens [parser] produces for [code], line by line, the way upstream's
     * `StreamLanguage` reads them: a fresh `StringStream` per line, `blankLine` for empty lines,
     * and up to ten `token` calls per token until the stream advances (upstream `readToken`).
     */
    private fun <S> tokensOf(parser: StreamParser<S>, code: String): List<Pair<String, String>> {
        val state = parser.startState(2)
        val out = mutableListOf<Pair<String, String>>()
        for (line in code.split("\n")) {
            if (line.isEmpty()) {
                parser.blankLine(state, 2)
                continue
            }
            val stream = StringStream(line, 4, 2)
            while (!stream.eol()) {
                stream.start = stream.pos
                var style: String? = null
                var advanced = false
                for (attempt in 0 until 10) {
                    style = parser.token(stream, state)
                    if (stream.pos > stream.start) {
                        advanced = true
                        break
                    }
                }
                check(advanced) { "Stream parser failed to advance stream." }
                out += stream.current() to (style ?: "")
            }
        }
        return out
    }

    private fun <S> smokeTest(test: String, parser: StreamParser<S>, code: String) {
        val state = EditorState.create(
            EditorStateConfig(
                doc = code.asDoc(),
                extensions = StreamLanguage.define(parser).extension
            )
        )
        val tree = syntaxTree(state)
        assertEquals(code.length, tree.length)
        val expected = assertNotNull(upstreamSmokeTokens(test), "no upstream tokens for $test")
        val actual = tokensOf(parser, code)
        if (test in knownDivergences) {
            // Tracked in #626. Asserted to still differ, so a fix must remove the entry here and
            // let the equality check below take over.
            assertNotEquals(
                expected,
                actual,
                "$test now matches upstream; remove it from knownDivergences"
            )
        } else {
            assertEquals(expected, actual, "$test token stream")
        }
    }

    /** Modes whose samples tokenize differently from upstream today (#626). */
    private val knownDivergences = setOf(
        "brainfuckSmoke",
        "coffeeScriptSmoke",
        "cssSmoke",
        "haxeSmoke",
        "httpSmoke",
        "mathematicaSmoke",
        "ntriplesSmoke",
        "ozSmoke",
        "powerShellSmoke",
        "sasSmoke",
        "stylusSmoke",
        "tclSmoke",
        "textileSmoke",
        "tomlSmoke"
    )

    /** A parser that consumes one character per token and styles nothing. */
    private object NullParser : StreamParser<Unit> {
        override fun startState(indentUnit: Int) = Unit
        override fun copyState(state: Unit) = Unit
        override fun token(stream: StringStream, state: Unit): String? {
            stream.next()
            return null
        }
    }

    /**
     * The negative control from #239: the null parser passed every old smoke test. Against the
     * upstream token streams it fails all of them.
     */
    @Test
    fun aParserThatStylesNothingFails() {
        val samples = mapOf(
            "aplSmoke" to
                "(+/\u237310)\u00d72",
            "javaSmoke" to
                "public class Main { public static void main(String[] args) {} }",
            "pythonSmoke" to
                "def hello():\n    print('hello')",
            "sqlSmoke" to
                "SELECT * FROM users WHERE id = 1;"
        )
        for ((test, code) in samples) {
            assertFailsWith<AssertionError>(test) { smokeTest(test, NullParser, code) }
        }
    }

    @Test fun aplSmoke() = smokeTest(
        "aplSmoke",
        apl,
        "(+/⍳10)×2"
    )

    @Test fun asciiArmorSmoke() = smokeTest(
        "asciiArmorSmoke",

        asciiArmor,
        "-----BEGIN PGP MESSAGE-----\ndata\n-----END PGP MESSAGE-----"
    )

    @Test fun asn1Smoke() = smokeTest(
        "asn1Smoke",

        asn1(),
        "Module DEFINITIONS ::= BEGIN\n  Type ::= INTEGER\nEND"
    )

    @Test fun asteriskSmoke() = smokeTest(
        "asteriskSmoke",
        asterisk,
        "[general]\nexten => 100,1,Answer()"
    )

    @Test fun brainfuckSmoke() = smokeTest(
        "brainfuckSmoke",
        brainfuck,
        "++++++++[>++++<-]>."
    )

    @Test fun cobolSmoke() = smokeTest(
        "cobolSmoke",

        cobol,
        "IDENTIFICATION DIVISION.\nPROGRAM-ID. HELLO.\nPROCEDURE DIVISION." +
            "\nDISPLAY 'HELLO'.\nSTOP RUN."
    )

    @Test fun coffeeScriptSmoke() = smokeTest(
        "coffeeScriptSmoke",
        coffeeScript,
        "hello = -> console.log 'hi'"
    )

    @Test fun commonLispSmoke() = smokeTest(
        "commonLispSmoke",
        commonLisp,
        "(defun hello () (format t \"hello\"))"
    )

    @Test fun cSmoke() = smokeTest(
        "cSmoke",
        c,
        "int main() { return 0; }"
    )

    @Test fun cppSmoke() = smokeTest(
        "cppSmoke",
        cpp,
        "auto x = std::vector<int>{1,2,3};"
    )

    @Test fun javaSmoke() = smokeTest(
        "javaSmoke",

        java,
        "public class Main { public static void main(String[] args) {} }"
    )

    @Test fun csharpSmoke() = smokeTest(
        "csharpSmoke",
        csharp,
        "class Program { static void Main() {} }"
    )

    @Test fun scalaSmoke() = smokeTest(
        "scalaSmoke",
        scala,
        "object Main extends App { println(42) }"
    )

    @Test fun kotlinSmoke() = smokeTest(
        "kotlinSmoke",
        kotlin,
        "fun main() { println(\"hello\") }"
    )

    @Test fun dartSmoke() = smokeTest(
        "dartSmoke",
        dart,
        "void main() { print('hello'); }"
    )

    @Test fun clojureSmoke() = smokeTest(
        "clojureSmoke",
        clojure,
        "(defn hello [name] (str \"Hello \" name))"
    )

    @Test fun cmakeSmoke() = smokeTest(
        "cmakeSmoke",

        cmake,
        "cmake_minimum_required(VERSION 3.10)\nproject(MyProject)"
    )

    @Test fun crystalSmoke() = smokeTest(
        "crystalSmoke",
        crystal,
        "puts \"Hello Crystal\""
    )

    @Test fun cssSmoke() = smokeTest(
        "cssSmoke",
        cssLegacy,
        "body { color: red; font-size: 14px; }"
    )

    @Test fun cypherSmoke() = smokeTest(
        "cypherSmoke",
        cypher,
        "MATCH (n:Person) RETURN n.name"
    )

    @Test fun dSmoke() = smokeTest(
        "dSmoke",
        d,
        "import std.stdio; void main() { writeln(42); }"
    )

    @Test fun diffSmoke() = smokeTest(
        "diffSmoke",
        diff,
        "+added\n-removed\n unchanged"
    )

    @Test fun dockerfileSmoke() = smokeTest(
        "dockerfileSmoke",
        dockerFile,
        "FROM ubuntu:latest\nRUN apt-get update"
    )

    @Test fun dtdSmoke() = smokeTest(
        "dtdSmoke",
        dtd,
        "<!ELEMENT note (to,body)>"
    )

    @Test fun dylanSmoke() = smokeTest(
        "dylanSmoke",
        dylan,
        "define method main() format-out(\"hello\") end"
    )

    @Test fun ebnfSmoke() = smokeTest(
        "ebnfSmoke",
        ebnf,
        "rule = 'a' | 'b' ;"
    )

    @Test fun eclSmoke() = smokeTest(
        "eclSmoke",
        ecl,
        "OUTPUT('Hello ECL');"
    )

    @Test fun eiffelSmoke() = smokeTest(
        "eiffelSmoke",

        eiffel,
        "class HELLO\ncreate make\nfeature\n  make do print(\"hello\") end\nend"
    )

    @Test fun elmSmoke() = smokeTest(
        "elmSmoke",
        elm,
        "main = text \"Hello\""
    )

    @Test fun erlangSmoke() = smokeTest(
        "erlangSmoke",
        erlang,
        "-module(hello).\nhello() -> io:format(\"hello\")."
    )

    @Test fun factorSmoke() = smokeTest(
        "factorSmoke",
        factor,
        "USING: io ; \"hello\" print"
    )

    @Test fun fclSmoke() = smokeTest(
        "fclSmoke",
        fcl,
        "FUNCTION_BLOCK fb1\nEND_FUNCTION_BLOCK"
    )

    @Test fun forthSmoke() = smokeTest(
        "forthSmoke",
        forth,
        ": HELLO .\" Hello World\" ; HELLO"
    )

    @Test fun fortranSmoke() = smokeTest(
        "fortranSmoke",
        fortran,
        "program hello\n  print *, 'hello'\nend program"
    )

    @Test fun gasSmoke() = smokeTest(
        "gasSmoke",
        gas,
        ".text\n.globl _start\n_start: movl \$1, %eax"
    )

    @Test fun gherkinSmoke() = smokeTest(
        "gherkinSmoke",

        gherkin,
        "Feature: Test\n  Scenario: Hello\n    Given a step"
    )

    @Test fun goSmoke() = smokeTest(
        "goSmoke",

        goLang,
        "package main\nimport \"fmt\"\nfunc main() { fmt.Println(42) }"
    )

    @Test fun groovySmoke() = smokeTest(
        "groovySmoke",
        groovy,
        "println 'Hello Groovy'"
    )

    @Test fun haskellSmoke() = smokeTest(
        "haskellSmoke",
        haskell,
        "main = putStrLn \"Hello\""
    )

    @Test fun haxeSmoke() = smokeTest(
        "haxeSmoke",
        haxe,
        "class Main { static function main() {} }"
    )

    @Test fun httpSmoke() = smokeTest(
        "httpSmoke",
        http,
        "GET /path HTTP/1.1\nHost: example.com"
    )

    @Test fun idlSmoke() = smokeTest(
        "idlSmoke",
        idl,
        "pro hello\n  print, 'Hello'\nend"
    )

    @Test fun jsSmoke() = smokeTest(
        "jsSmoke",
        javaScriptLegacy,
        "const x = () => 42;"
    )

    @Test fun jinja2Smoke() = smokeTest(
        "jinja2Smoke",

        jinja2Legacy,
        "{% for item in items %}{{ item }}{% endfor %}"
    )

    @Test fun juliaSmoke() = smokeTest(
        "juliaSmoke",
        julia,
        "function hello()\n  println(\"hello\")\nend"
    )

    @Test fun liveScriptSmoke() = smokeTest(
        "liveScriptSmoke",
        liveScript,
        "hello = -> console.log 'hi'"
    )

    @Test fun luaSmoke() = smokeTest(
        "luaSmoke",
        lua,
        "function hello()\n  print('hello')\nend"
    )

    @Test fun mathematicaSmoke() = smokeTest(
        "mathematicaSmoke",
        mathematica,
        "f[x_] := x^2 + 1"
    )

    @Test fun mboxSmoke() = smokeTest(
        "mboxSmoke",
        mbox,
        "From sender@example.com\nSubject: Test\n\nBody"
    )

    @Test fun mircSmoke() = smokeTest(
        "mircSmoke",
        mirc,
        "on *:TEXT:*:#:{ msg # hello }"
    )

    @Test fun mlLikeSmoke() = smokeTest(
        "mlLikeSmoke",
        oCaml,
        "let hello () = print_endline \"hello\""
    )

    @Test fun modelicaSmoke() = smokeTest(
        "modelicaSmoke",
        modelica,
        "model Hello\n  Real x;\nend Hello;"
    )

    @Test fun mscgenSmoke() = smokeTest(
        "mscgenSmoke",
        mscgen,
        "msc { a -> b [label=\"hello\"]; }"
    )

    @Test fun mumpsSmoke() = smokeTest(
        "mumpsSmoke",
        mumps,
        "HELLO ; comment\n W \"Hello\",!"
    )

    @Test fun nginxSmoke() = smokeTest(
        "nginxSmoke",
        nginx,
        "server { listen 80; server_name example.com; }"
    )

    @Test fun nsisSmoke() = smokeTest(
        "nsisSmoke",

        nsis,
        "Name \"Test\"\nOutFile \"test.exe\"\nSection\nSectionEnd"
    )

    @Test fun ntriplesSmoke() = smokeTest(
        "ntriplesSmoke",

        ntriples,
        "<http://example.org/s> <http://example.org/p> \"hello\" ."
    )

    @Test fun octaveSmoke() = smokeTest(
        "octaveSmoke",
        octave,
        "function y = square(x)\n  y = x.^2;\nendfunction"
    )

    @Test fun ozSmoke() = smokeTest(
        "ozSmoke",
        oz,
        "declare X = 42 in {Browse X} end"
    )

    @Test fun pascalSmoke() = smokeTest(
        "pascalSmoke",
        pascal,
        "program Hello;\nbegin\n  writeln('Hello');\nend."
    )

    @Test fun pegjsSmoke() = smokeTest(
        "pegjsSmoke",
        pegjs,
        "start = 'hello' / 'world'"
    )

    @Test fun perlSmoke() = smokeTest(
        "perlSmoke",
        perl,
        "#!/usr/bin/perl\nprint \"Hello\\n\";"
    )

    @Test fun pigSmoke() = smokeTest(
        "pigSmoke",
        pig,
        "A = LOAD 'data' USING PigStorage(',');"
    )

    @Test fun propertiesSmoke() = smokeTest(
        "propertiesSmoke",
        properties,
        "key=value\n# comment"
    )

    @Test fun protobufSmoke() = smokeTest(
        "protobufSmoke",

        protobuf,
        "syntax = \"proto3\";\nmessage Hello { string name = 1; }"
    )

    @Test fun pugSmoke() = smokeTest(
        "pugSmoke",
        pug,
        "doctype html\nhtml\n  head\n    title Hello"
    )

    @Test fun puppetSmoke() = smokeTest(
        "puppetSmoke",

        puppet,
        "class hello { notify { 'hi': message => 'hello' } }"
    )

    @Test fun powerShellSmoke() = smokeTest(
        "powerShellSmoke",

        powerShell,
        "function Hello { Write-Host \"Hello\" }\nHello"
    )

    @Test fun pythonSmoke() = smokeTest(
        "pythonSmoke",
        pythonLegacy,
        "def hello():\n    print('hello')"
    )

    @Test fun qSmoke() = smokeTest(
        "qSmoke",
        q,
        "f:{x+y}\nf[1;2]"
    )

    @Test fun rSmoke() = smokeTest(
        "rSmoke",
        r,
        "hello <- function() { cat('hello\\n') }"
    )

    @Test fun rpmSmoke() = smokeTest(
        "rpmSmoke",

        rpmSpec,
        "Name: test\nVersion: 1.0\n%description\nTest package"
    )

    @Test fun rubySmoke() = smokeTest(
        "rubySmoke",
        ruby,
        "def hello\n  puts 'hello'\nend"
    )

    @Test fun rustSmoke() = smokeTest(
        "rustSmoke",
        rustLegacy,
        "fn main() { println!(\"hello\"); }"
    )

    @Test fun sasSmoke() = smokeTest(
        "sasSmoke",
        sas,
        "data test; x = 1; run;"
    )

    @Test fun sassSmoke() = smokeTest(
        "sassSmoke",
        sassLegacy,
        "body\n  color: red\n  font-size: 14px"
    )

    @Test fun schemeSmoke() = smokeTest(
        "schemeSmoke",
        scheme,
        "(define (hello) (display \"hello\"))"
    )

    @Test fun shellSmoke() = smokeTest(
        "shellSmoke",
        shell,
        "#!/bin/bash\necho \"hello world\""
    )

    @Test fun sieveSmoke() = smokeTest(
        "sieveSmoke",

        sieve,
        "require \"fileinto\";\nif header :contains \"Subject\" \"test\" { fileinto \"test\"; }"
    )

    @Test fun smalltalkSmoke() = smokeTest(
        "smalltalkSmoke",
        smalltalk,
        "'Hello World' printNl"
    )

    @Test fun solrSmoke() = smokeTest(
        "solrSmoke",
        solr,
        "field:value AND other:test"
    )

    @Test fun sparqlSmoke() = smokeTest(
        "sparqlSmoke",

        sparql,
        "SELECT ?name WHERE { ?person <http://xmlns.com/foaf/0.1/name> ?name }"
    )

    @Test fun spreadsheetSmoke() = smokeTest(
        "spreadsheetSmoke",
        spreadsheet,
        "=SUM(A1:A10)"
    )

    @Test fun sqlSmoke() = smokeTest(
        "sqlSmoke",
        standardSQL,
        "SELECT * FROM users WHERE id = 1;"
    )

    @Test fun stexSmoke() = smokeTest(
        "stexSmoke",

        stex,
        "\\documentclass{article}\n\\begin{document}\nHello\n\\end{document}"
    )

    @Test fun stylusSmoke() = smokeTest(
        "stylusSmoke",
        stylus,
        "body\n  color red\n  font-size 14px"
    )

    @Test fun swiftSmoke() = smokeTest(
        "swiftSmoke",
        swiftLang,
        "func hello() { print(\"hello\") }"
    )

    @Test fun tclSmoke() = smokeTest(
        "tclSmoke",
        tcl,
        "proc hello {} { puts \"hello\" }"
    )

    @Test fun textileSmoke() = smokeTest(
        "textileSmoke",
        textile,
        "h1. Hello World\n\n*bold* _italic_"
    )

    @Test fun tiddlyWikiSmoke() = smokeTest(
        "tiddlyWikiSmoke",
        tiddlyWiki,
        "! Heading\n''bold'' //italic//"
    )

    @Test fun tikiSmoke() = smokeTest(
        "tikiSmoke",
        tiki,
        "! Heading\n__bold__ ''italic''"
    )

    @Test fun tomlSmoke() = smokeTest(
        "tomlSmoke",
        toml,
        "[package]\nname = \"test\"\nversion = \"1.0\""
    )

    @Test fun troffSmoke() = smokeTest(
        "troffSmoke",
        troff,
        ".TH TEST 1\n.SH NAME\ntest \\- a test"
    )

    @Test fun ttcnSmoke() = smokeTest(
        "ttcnSmoke",
        ttcn,
        "module Test { type integer MyInt; }"
    )

    @Test fun ttcnCfgSmoke() = smokeTest(
        "ttcnCfgSmoke",
        ttcnCfg,
        "[LOGGING]\nLogFile := \"test.log\""
    )

    @Test fun turtleSmoke() = smokeTest(
        "turtleSmoke",

        turtle,
        "@prefix ex: <http://example.org/> .\nex:s ex:p ex:o ."
    )

    @Test fun vbSmoke() = smokeTest(
        "vbSmoke",

        vb,
        "Module Hello\n  Sub Main()\n    Console.WriteLine(\"hello\")\n  End Sub\nEnd Module"
    )

    @Test fun vbScriptSmoke() = smokeTest(
        "vbScriptSmoke",
        vbScript,
        "Dim x\nx = 42\nMsgBox x"
    )

    @Test fun velocitySmoke() = smokeTest(
        "velocitySmoke",
        velocity,
        "#set(\$x = 42)\n\$x"
    )

    @Test fun verilogSmoke() = smokeTest(
        "verilogSmoke",
        verilog,
        "module test; wire a; endmodule"
    )

    @Test fun vhdlSmoke() = smokeTest(
        "vhdlSmoke",
        vhdl,
        "entity test is\nend entity test;"
    )

    @Test fun wastSmoke() = smokeTest(
        "wastSmoke",

        wastLegacy,
        "(module (func (export \"add\") (param i32 i32) " +
            "(result i32) local.get 0 local.get 1 i32.add))"
    )

    @Test fun webIdlSmoke() = smokeTest(
        "webIdlSmoke",
        webIDL,
        "interface Foo { void bar(); };"
    )

    @Test fun xQuerySmoke() = smokeTest(
        "xQuerySmoke",

        xQuery,
        "for \$x in doc('books.xml')//book return \$x/title"
    )

    @Test fun xmlSmoke() = smokeTest(
        "xmlSmoke",
        xmlLegacy,
        "<root><child attr=\"value\">text</child></root>"
    )

    @Test fun htmlSmoke() = smokeTest(
        "htmlSmoke",
        html,
        "<html><body><h1>Hello</h1></body></html>"
    )

    @Test fun yacasSmoke() = smokeTest(
        "yacasSmoke",
        yacas,
        "f(x) := x^2 + 1;"
    )

    @Test fun yamlSmoke() = smokeTest(
        "yamlSmoke",

        yamlLegacy,
        "name: test\nversion: 1.0\nitems:\n  - one\n  - two"
    )

    @Test fun z80Smoke() = smokeTest(
        "z80Smoke",
        z80,
        "LD A, 42\nADD A, B\nRET"
    )

    @Test
    fun diffHasTokens() {
        val lang = StreamLanguage.define(diff)
        val state = EditorState.create(
            EditorStateConfig(
                doc = "+added\n-removed\n@@ context".asDoc(),
                extensions = lang.extension
            )
        )
        val tree = syntaxTree(state)
        val tokenNames = mutableSetOf<String>()
        val cursor = tree.cursor()
        while (cursor.next()) {
            tokenNames.add(cursor.type.name)
        }
        assertTrue(
            tokenNames.any { it.isNotEmpty() && it != "Document" },
            "Expected token types besides Document, got: $tokenNames"
        )
    }
}
