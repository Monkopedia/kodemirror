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
package com.monkopedia.kodemirror.vim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VimTextObjectTest {

    @Test
    fun diw_deletes_inner_word() = testVim(value = "foo bar baz", cursor = LinePos(0, 5)) { h ->
        h.doKeys("d", "i", "w")
        assertEquals("foo  baz", h.cm.getValue())
    }

    @Test
    fun daw_deletes_a_word() = testVim(value = "foo bar baz", cursor = LinePos(0, 4)) { h ->
        h.doKeys("d", "a", "w")
        assertEquals("foo baz", h.cm.getValue())
    }

    @Test
    fun di_paren_deletes_inner_parens() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("d", "i", "(")
            assertEquals("foo () qux", h.cm.getValue())
        }

    // ci( and friends (#227). Expected values come from @replit/codemirror-vim 6.4.0 driven in
    // jsdom with the same document, cursor and keys.
    @Test
    fun ci_paren_enters_insert_with_parens_emptied() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", "(")
            assertEquals("foo () qux", h.cm.getValue())
            assertTrue(h.vim.insertMode)
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_paren_changes_inner_parens() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", "(", "X", "<Esc>")
            assertEquals("foo (X) qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_close_paren_changes_inner_parens() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", ")", "X", "<Esc>")
            assertEquals("foo (X) qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun cib_changes_inner_parens() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", "b", "X", "<Esc>")
            assertEquals("foo (X) qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_paren_on_open_paren() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 4)) { h ->
            h.doKeys("c", "i", "(", "X", "<Esc>")
            assertEquals("foo (X) qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_paren_on_close_paren() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 12)) { h ->
            h.doKeys("c", "i", "(", "X", "<Esc>")
            assertEquals("foo (X) qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_paren_before_parens_targets_next_pair() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 1)) { h ->
            h.doKeys("c", "i", "(", "X", "<Esc>")
            assertEquals("foo (X) qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_paren_empty_parens() = testVim(value = "foo () qux", cursor = LinePos(0, 4)) { h ->
        h.doKeys("c", "i", "(", "X", "<Esc>")
        assertEquals("foo (X) qux", h.cm.getValue())
        h.assertCursorAt(0, 5)
    }

    @Test
    fun ci_paren_nested_changes_innermost() =
        testVim(value = "a (b (c) d) e", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", "(", "X", "<Esc>")
            assertEquals("a (b (X) d) e", h.cm.getValue())
            h.assertCursorAt(0, 6)
        }

    @Test
    fun ci_paren_nested_from_outer_level() =
        testVim(value = "a (b (c) d) e", cursor = LinePos(0, 3)) { h ->
            h.doKeys("c", "i", "(", "X", "<Esc>")
            assertEquals("a (X) e", h.cm.getValue())
            h.assertCursorAt(0, 3)
        }

    @Test
    fun ci_paren_multiline() = testVim(value = "f(\n  a,\n  b\n)", cursor = LinePos(1, 2)) { h ->
        h.doKeys("c", "i", "(", "X", "<Esc>")
        assertEquals("f(X)", h.cm.getValue())
        h.assertCursorAt(0, 2)
    }

    @Test
    fun ci_paren_dot_repeat() = testVim(value = "x (a) y (b)", cursor = LinePos(0, 3)) { h ->
        h.doKeys("c", "i", "(", "Z", "<Esc>", "f", "b", ".")
        assertEquals("x (Z) y (Z)", h.cm.getValue())
        h.assertCursorAt(0, 9)
    }

    @Test
    fun ci_brace_changes_inner_braces() =
        testVim(value = "foo {bar baz} qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", "{", "X", "<Esc>")
            assertEquals("foo {X} qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_capital_b_changes_inner_braces() =
        testVim(value = "foo {bar baz} qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", "B", "X", "<Esc>")
            assertEquals("foo {X} qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    @Test
    fun ci_bracket_changes_inner_brackets() =
        testVim(value = "foo [bar baz] qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "i", "[", "X", "<Esc>")
            assertEquals("foo [X] qux", h.cm.getValue())
            h.assertCursorAt(0, 5)
        }

    // Upstream ignores a count on i( / a(: the innermost pair is still targeted.
    @Test
    fun c_count_ci_paren_ignores_count() =
        testVim(value = "a (b (c) d) e", cursor = LinePos(0, 6)) { h ->
            h.doKeys("c", "2", "i", "(", "X", "<Esc>")
            assertEquals("a (b (X) d) e", h.cm.getValue())
            h.assertCursorAt(0, 6)
        }

    @Test
    fun d_count_di_paren_ignores_count() =
        testVim(value = "a (b (c) d) e", cursor = LinePos(0, 6)) { h ->
            h.doKeys("d", "2", "i", "(")
            assertEquals("a (b () d) e", h.cm.getValue())
            h.assertCursorAt(0, 6)
        }

    @Test
    fun da_paren_deletes_including_parens() =
        testVim(value = "foo (bar baz) qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("d", "a", "(")
            assertEquals("foo  qux", h.cm.getValue())
        }

    @Test
    fun di_quote_deletes_inner_quotes() =
        testVim(value = """foo "bar baz" qux""", cursor = LinePos(0, 6)) { h ->
            h.doKeys("d", "i", "\"")
            assertEquals("""foo "" qux""", h.cm.getValue())
        }

    @Test
    fun da_quote_deletes_including_quotes() =
        testVim(value = """foo "bar baz" qux""", cursor = LinePos(0, 6)) { h ->
            h.doKeys("d", "a", "\"")
            assertEquals("foo  qux", h.cm.getValue())
        }

    @Test
    fun di_brace_deletes_inner_braces() =
        testVim(value = "foo {bar baz} qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("d", "i", "{")
            assertEquals("foo {} qux", h.cm.getValue())
        }

    @Test
    fun di_bracket_deletes_inner_brackets() =
        testVim(value = "foo [bar baz] qux", cursor = LinePos(0, 6)) { h ->
            h.doKeys("d", "i", "[")
            assertEquals("foo [] qux", h.cm.getValue())
        }
}
