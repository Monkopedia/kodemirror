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
package com.monkopedia.kodemirror.lang.python

import com.monkopedia.kodemirror.language.getIndentation
import com.monkopedia.kodemirror.language.indentUnit
import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorState
import com.monkopedia.kodemirror.state.EditorStateConfig
import com.monkopedia.kodemirror.state.ExtensionList
import com.monkopedia.kodemirror.state.asDoc
import kotlin.test.Test
import kotlin.test.assertEquals

class PythonIndentTest {

    private fun check(code: String) {
        val stripped = code.replace(Regex("^\\n+"), "")
        val lang = python()
        val state = EditorState.create(
            EditorStateConfig(
                doc = stripped.asDoc(),
                extensions = ExtensionList(
                    listOf(lang.language.extension, indentUnit.of("  "))
                )
            )
        )
        val lines = stripped.split("\n")
        var pos = 0
        for ((i, line) in lines.withIndex()) {
            val expectedIndent = line.takeWhile { it == ' ' }.length
            val actual = getIndentation(state, DocPos(pos))
            assertEquals(
                expectedIndent,
                actual,
                "Line ${i + 1}: \"$line\""
            )
            pos += line.length + 1
        }
    }

    @Test
    fun indentsBodies() = check(
        """
def foo():
  bar
  baz

"""
    )

    @Test
    fun indentsFunctionArgLists() = check(
        """
foo(
  bar,
  baz
)"""
    )

    @Test
    fun indentsNestedBodies() = check(
        """
def foo():
  if True:
    a
  elif False:
    b
  else:
    c
"""
    )

    @Test
    fun dedentsExcept() = check(
        """
try:
  foo()
except e:
  bar()
"""
    )

    @Test
    fun multiLineBlockTryExcept() = check(
        """
try:
  foo()
  fooz()
except e:
  bar()
  barz()
finally:
  baz()
  bazz()
"""
    )

    @Test
    fun multiLineNestedBlockTryExcept() = check(
        """
try:
  foo()
  fooz()
  try:
    inner()
    inner2()
  except e2:
    f3()
    f4()
  else:
    f5()
    f6()
  finally:
    f7()
    f8()
except e:
  bar()
  barz()
finally:
  baz()
  bazz()
"""
    )

    @Test
    fun matchCase() = check(
        """
match x:
  case 1:
    foo()
  case 2:
    bar()
  case _:
    bar()
"""
    )

    @Test
    fun matchCaseMultiLineBlock() = check(
        """
def func():
  match x:
    case 1:
      foo()
      fooz()
    case 2:
      bar()
      bar()
      bar()
      match y:
        case 3:
          bar()
        case 4:
          bar()
    case _:
      bar()
"""
    )

    @Test
    fun classWithDecorators() = check(
        """
@decorator1
@decorator2(
  param1,
  param2
)
class MyClass:
  def method(self):
    pass
"""
    )

    @Test
    fun listComprehension() = check(
        """
result = [
  x * y
  for x in range(10)
  for y in range(5)
  if x > y
]
"""
    )

    @Test
    fun multiLineExpressions() = check(
        """
result = (
  very_long_variable_name +
  another_long_variable *
  some_computation(
    arg1,
    arg2
  )
)
"""
    )

    @Test
    fun asyncFunctionAndWith() = check(
        """
async def process_data():
  async with context() as ctx:
    result = await ctx.fetch(
      url,
      timeout=30
    )
    return result
"""
    )

    @Test
    fun nestedFunctions() = check(
        """
def outer():
  x = 1
  def inner1():
    y = 2
    def inner2():
      z = 3
      return x + y + z
    return inner2()
  return inner1()
"""
    )

    @Test
    fun typeHintsAndAnnotations() = check(
        """
def process_data(
  data: list[str],
  config: dict[str, Any]
) -> tuple[int, str]:
  result: Optional[str] = None
  if data:
    result = data[0]
  return len(data), result
"""
    )

    @Test
    fun multiLineDictComprehension() = check(
        """
config = {
  key: value
  for key, value in items
  if is_valid(
    key,
    value
  )
}
"""
    )

    @Test
    fun multiLineWithComments() = check(
        """
def process(
  x: int,  # The input value
  y: float  # The coefficient
):
  # Compute first step
  result = x * y
  # Apply additional processing
  if result > 0:
    # Positive case
    return result
  else:
    # Negative case
    return -result
"""
    )

    /**
     * On an empty last line, indentation starts from the innermost unfinished node before the
     * position (upstream `syntaxIndentation`'s `enterUnfinishedNodesBefore` splice, #471). npm
     * @codemirror/language 6.12.2 + lang-python: `"def f(a,\n"` gives `[0, 6]`, and a simulated
     * break at the end of line 2 gives 6 (`/home/jmonk/km-040/langcore-npm/probe471b.mjs`).
     */
    @Test
    fun unfinishedNodeAtTheEndOfTheDocument() {
        val state = EditorState.create(
            EditorStateConfig(
                doc = "def f(a,\n".asDoc(),
                extensions = ExtensionList(listOf(python().language.extension, indentUnit.of("  ")))
            )
        )
        assertEquals(6, getIndentation(state, DocPos(9)))
        assertEquals(6, getIndentation(state, DocPos(9), simulateBreak = DocPos(9)))
    }

    private fun lineIndents(doc: String): List<Int?> {
        val state = EditorState.create(
            EditorStateConfig(
                doc = doc.asDoc(),
                extensions = ExtensionList(listOf(python().language.extension, indentUnit.of("  ")))
            )
        )
        val starts = doc.split("\n").runningFold(0) { acc, l -> acc + l.length + 1 }.dropLast(1)
        return starts.map { getIndentation(state, DocPos(it)) }
    }

    /**
     * A deindenting keyword (`else:`, `elif `, `except `...) indented deeper than the block is
     * left to the next level up, as upstream's `lineIndent > base` check says (#538). npm
     * @codemirror/lang-python 6.2.1 (`/home/jmonk/km-040/langcore-npm/probe538.mjs`).
     */
    @Test
    fun deindentKeywordAboveTheBlockDefersToTheNextLevel() {
        assertEquals(
            listOf<Int?>(0, 2, 0, 2),
            lineIndents("if a:\n    x\n        else:\n            y")
        )
        assertEquals(
            listOf<Int?>(0, 2, 6, 4, 8),
            lineIndents("def f():\n    if a:\n        x\n      elif b:\n        y")
        )
        assertEquals(listOf<Int?>(0, 2, 0, 2), lineIndents("try:\n  x\n    except E:\n  y"))
    }

    private data class Case(val doc: String, val br: Int, val double: Boolean, val expected: Int?)

    /**
     * `IndentContext.lineAt` splits the line at a simulated break (and is empty at a double
     * break), so `indentBody`'s blank-last-line check sees the line as upstream does (#566):
     * Enter twice after a block header dedents. npm @codemirror/lang-python 6.2.1
     * (`/home/jmonk/km-040/langcore-npm/probe566.mjs` / `.out`).
     */
    @Test
    fun simulatedBreaksSplitTheLine() {
        val cases = listOf(
            Case("def f(a):\n", 9, true, 0),
            Case("def f(a):\n", 9, false, 2),
            Case("    def f(a):\n    ", 13, true, 0),
            Case("    def f(a):\n    ", 13, false, 6),
            Case("def f(a,\n", 8, true, 6),
            Case("def f():\n    x = 1", 18, true, 0),
            Case("def f():\n    x = 1", 18, false, 2),
            Case("if a:\n    b\n", 11, true, 0),
            Case("def f():\n    return 1", 17, false, 2),
            Case("def f():\n    return 1", 17, true, 2)
        )
        val wrong = cases.filter { c ->
            val state = EditorState.create(
                EditorStateConfig(
                    doc = c.doc.asDoc(),
                    extensions = ExtensionList(
                        listOf(python().language.extension, indentUnit.of("  "))
                    )
                )
            )
            getIndentation(state, DocPos(c.br), DocPos(c.br), c.double) != c.expected
        }
        assertEquals(emptyList(), wrong)
    }
}
