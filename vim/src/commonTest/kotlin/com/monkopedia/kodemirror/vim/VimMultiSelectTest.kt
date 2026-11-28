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

import com.monkopedia.kodemirror.state.DocPos
import com.monkopedia.kodemirror.state.EditorSelection
import com.monkopedia.kodemirror.state.SelectionSpec
import com.monkopedia.kodemirror.state.TransactionSpec
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Multiple cursors through [Vim.multiSelectHandleKey], the entry point the editor uses (#452).
 *
 * Every expected value was produced by driving the real `@replit/codemirror-vim` 6.4.0 package
 * (vim-core 0.1.0) in jsdom with the same document, cursors and keys, through the same
 * `Vim.multiSelectHandleKey(cm, key, "user")` call. Unhandled printable keys in insert mode are
 * inserted at every selection, as the browser would. `j`/`k` are not covered: jsdom has no layout,
 * so upstream's vertical motions land on the wrong line even with a single cursor.
 */
class VimMultiSelectTest {

    private val threeLines = "foo bar\nbaz qux\nzed wix"

    private fun check(
        value: String,
        cursors: List<Int>,
        keys: List<String>,
        doc: String,
        sel: String,
        main: Int,
        mode: String,
        setup: (VimHelpers) -> Unit = {}
    ) = checkRanges(value, cursors.map { it to it }, keys, doc, sel, main, mode, setup)

    private fun checkRanges(
        value: String,
        ranges: List<Pair<Int, Int>>,
        keys: List<String>,
        doc: String,
        sel: String,
        main: Int,
        mode: String,
        setup: (VimHelpers) -> Unit = {}
    ) {
        checkRangesIn(live = false, value, ranges, keys, doc, sel, main, mode, setup)
        checkRangesIn(live = true, value, ranges, keys, doc, sel, main, mode, setup)
    }

    private fun checkRangesIn(
        live: Boolean,
        value: String,
        ranges: List<Pair<Int, Int>>,
        keys: List<String>,
        doc: String,
        sel: String,
        main: Int,
        mode: String,
        setup: (VimHelpers) -> Unit
    ) = testVim(value = value, live = live) { h ->
        h.cm.session.dispatch(
            TransactionSpec(
                selection = SelectionSpec.EditorSelectionSpec(
                    EditorSelection.create(
                        ranges.map { (a, hd) -> EditorSelection.range(DocPos(a), DocPos(hd)) }
                    )
                )
            )
        )
        if (!live) {
            // What VimExtension.update does for a selection set from outside vim: a non-empty
            // selection puts vim into visual mode (handleExternalSelection), as in the editor.
            h.cm.onSelectionChange()
            h.cm.onBeforeEndOperation()
        }
        setup(h)
        h.doKeys(*keys.toTypedArray())
        val vim = h.cm.vim!!
        val s = h.cm.session.state.selection
        val actualSel = s.ranges.joinToString(",") {
            if (it.anchor == it.head) "${it.head.value}" else "${it.anchor.value}-${it.head.value}"
        }
        val actualMode = when {
            vim.insertMode -> "insert"
            vim.visualMode -> if (vim.visualBlock) "vblock" else "visual"
            else -> "normal"
        }
        assertEquals(
            listOf(doc, sel, main.toString(), mode),
            listOf(h.cm.getValue(), actualSel, s.mainIndex.toString(), actualMode),
            "[doc, selection, mainIndex, mode] after $keys with ranges $ranges (live=$live)"
        )
    }

    @Test
    fun ctl_single_x() {
        check(
            threeLines,
            listOf(0),
            listOf("x"),
            doc = "oo bar\nbaz qux\nzed wix",
            sel = "0",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun ctl_single_dw() {
        check(
            threeLines,
            listOf(0),
            listOf("d", "w"),
            doc = "bar\nbaz qux\nzed wix",
            sel = "0",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun x_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("x"),
            doc = "oo bar\naz qux\nzed wix",
            sel = "0,7",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun x_3() {
        check(
            threeLines,
            listOf(0, 8, 16),
            listOf("x"),
            doc = "oo bar\naz qux\ned wix",
            sel = "0,7,14",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun dw_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("d", "w"),
            doc = "bar\nqux\nzed wix",
            sel = "0,4",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun tilde_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("~"),
            doc = "Foo bar\nBaz qux\nzed wix",
            sel = "1,9",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun shift_a_x_esc_2() {
        // upstream probe case: A_X_esc_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("A", "X", "<Esc>"),
            doc = "foo barX\nbaz quxX\nzed wix",
            sel = "7,16",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun i_z_esc_2() {
        // upstream probe case: i_Z_esc_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("i", "Z", "<Esc>"),
            doc = "Zfoo bar\nZbaz qux\nzed wix",
            sel = "0,9",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun i_z_esc_dot_2() {
        // upstream probe case: i_Z_esc_dot_2
        // Upstream doubles the replayed insert here:
        // "Zfoo ZZbar\nZbaz ZZqux".
        // Its enterInsertMode adds a `change` listener once per cursor, so with two cursors
        // every typed key is recorded twice into the `.` register. kodemirror registers the
        // recorder once, so `.` replays exactly what was typed at each cursor. This is a
        // deliberate deviation.
        check(
            threeLines,
            listOf(0, 8),
            listOf("i", "Z", "<Esc>", "w", "."),
            doc = "Zfoo Zbar\nZbaz Zqux\nzed wix",
            sel = "5,15",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun x_dot_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("x", "."),
            doc = "o bar\nz qux\nzed wix",
            sel = "0,6",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun yl_p_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("y", "l", "p"),
            doc = "fboo bar\nbbaz qux\nzed wix",
            sel = "1,10",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun cw_n_esc_2() {
        // upstream probe case: cw_N_esc_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("c", "w", "N", "<Esc>"),
            doc = "N bar\nN qux\nzed wix",
            sel = "0,6",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun dd_2() {
        // Upstream reports "0,0": it dispatches its in-place-mutated selection without
        // normalizing, so the two collapsed cursors survive until the next transaction.
        // Kotlin's EditorSelection always merges them (see VimEditor.forEachSelection).
        check(
            threeLines,
            listOf(0, 8),
            listOf("d", "d"),
            doc = "zed wix",
            sel = "0",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun w_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("w"),
            doc = "foo bar\nbaz qux\nzed wix",
            sel = "4,12",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun l_l_x_2() {
        check(
            threeLines,
            listOf(0, 12),
            listOf("l", "l", "x"),
            doc = "fo bar\nbaz qu\nzed wix",
            sel = "2,12",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun esc_normal_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("<Esc>"),
            doc = "foo bar\nbaz qux\nzed wix",
            sel = "0,8",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun u_after_x_2() {
        // TODO(#518): upstream ends with mainIndex 0. kodemirror records the two per-cursor
        // deletions as two undo events (no input.type.compose grouping yet), so the ranges come
        // back in reverse order and normalize to main 1.
        check(
            threeLines,
            listOf(0, 8),
            listOf("x", "u"),
            doc = "foo bar\nbaz qux\nzed wix",
            sel = "0,8",
            main = 1,
            mode = "normal"
        )
    }

    @Test
    fun vb_shift_i() {
        // upstream probe case: vb_I
        check(
            "test\nme\nplease",
            listOf(0),
            listOf("<C-v>", "2", "j", "l", "l", "I", "h", "e", "l", "l", "o"),
            doc = "hellotest\nhellome\nhelloplease",
            sel = "5,15,23",
            main = 0,
            mode = "insert"
        )
    }

    @Test
    fun vb_shift_i_esc() {
        // upstream probe case: vb_I_esc
        check(
            "test\nme\nplease",
            listOf(0),
            listOf("<C-v>", "2", "j", "l", "l", "I", "h", "e", "l", "l", "o", "<Esc>"),
            doc = "hellotest\nhellome\nhelloplease",
            sel = "4",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun vb_shift_a() {
        // upstream probe case: vb_A
        check(
            "test\nme\nplease",
            listOf(0),
            listOf("<C-v>", "2", "j", "l", "l", "A", "h", "e", "l", "l", "o", "<Esc>"),
            doc = "teshellot\nmehello\nplehelloase",
            sel = "7",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun vb_c() {
        check(
            "1234\n5678\nabcdefg",
            listOf(1),
            listOf("<C-v>", "2", "j", "l", "c", "f", "o", "<Esc>"),
            doc = "1fo4\n5fo8\nafodefg",
            sel = "2",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun count_x_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("2", "x"),
            doc = "o bar\nz qux\nzed wix",
            sel = "0,6",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun shift_d_2() {
        // upstream probe case: D_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("D"),
            doc = "\n\nzed wix",
            sel = "0,1",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun shift_r_x_esc_2() {
        // upstream probe case: R_x_esc_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("R", "x", "<Esc>"),
            doc = "xoo bar\nxaz qux\nzed wix",
            sel = "0,8",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun o_y_esc_2() {
        // upstream probe case: o_Y_esc_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("o", "Y", "<Esc>"),
            doc = "foo bar\nY\nbaz qux\nY\nzed wix",
            sel = "8,18",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun cw_n_esc_dot_2() {
        // upstream probe case: cw_N_esc_dot_2
        // Upstream doubles the replayed insert here:
        // "N NN\nN NN".
        // Its enterInsertMode adds a `change` listener once per cursor, so with two cursors
        // every typed key is recorded twice into the `.` register. kodemirror registers the
        // recorder once, so `.` replays exactly what was typed at each cursor. This is a
        // deliberate deviation.
        check(
            threeLines,
            listOf(0, 8),
            listOf("c", "w", "N", "<Esc>", "w", "."),
            doc = "N N\nN N\nzed wix",
            sel = "2,6",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun shift_a_x_esc_dot_2() {
        // upstream probe case: A_X_esc_dot_2
        // Upstream doubles the replayed insert here:
        // "foo barXXX\nbaz quxXXX".
        // Its enterInsertMode adds a `change` listener once per cursor, so with two cursors
        // every typed key is recorded twice into the `.` register. kodemirror registers the
        // recorder once, so `.` replays exactly what was typed at each cursor. This is a
        // deliberate deviation.
        check(
            threeLines,
            listOf(0, 8),
            listOf("A", "X", "<Esc>", "."),
            doc = "foo barXX\nbaz quxXX\nzed wix",
            sel = "8,18",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun x_u_ctrlr_2() {
        // TODO(#518): upstream ends with mainIndex 0. kodemirror records the two per-cursor
        // deletions as two undo events (no input.type.compose grouping yet), so the ranges come
        // back in reverse order and normalize to main 1.
        check(
            threeLines,
            listOf(0, 8),
            listOf("x", "u", "<C-r>"),
            doc = "oo bar\naz qux\nzed wix",
            sel = "0,7",
            main = 1,
            mode = "normal"
        )
    }

    @Test
    fun dw_3() {
        check(
            threeLines,
            listOf(0, 8, 16),
            listOf("d", "w"),
            doc = "bar\nqux\nwix",
            sel = "0,4,8",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun rz_2() {
        // upstream probe case: rZ_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("r", "Z"),
            doc = "Zoo bar\nZaz qux\nzed wix",
            sel = "0,8",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun yw_shift_p_2() {
        // upstream probe case: yw_P_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("y", "w", "P"),
            doc = "baz foo bar\nbaz baz qux\nzed wix",
            sel = "4,16",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun ciw_q_esc_2() {
        // upstream probe case: ciw_Q_esc_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("c", "i", "w", "Q", "<Esc>"),
            doc = "Q bar\nQ qux\nzed wix",
            sel = "0,6",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun dollar_x_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("$", "x"),
            doc = "foo ba\nbaz qu\nzed wix",
            sel = "5,12",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun i_ab_esc_2() {
        // upstream probe case: i_ab_BS_esc_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("i", "a", "b", "<Esc>"),
            doc = "abfoo bar\nabbaz qux\nzed wix",
            sel = "1,11",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun x_rev_order() {
        check(
            threeLines,
            listOf(8, 0),
            listOf("x"),
            doc = "oo bar\naz qux\nzed wix",
            sel = "0,7",
            main = 1,
            mode = "normal"
        )
    }

    @Test
    fun x_main1() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("x"),
            doc = "oo bar\naz qux\nzed wix",
            sel = "0,7",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun yl_shift_p_2() {
        // upstream probe case: yl_P_2
        check(
            threeLines,
            listOf(0, 8),
            listOf("y", "l", "P"),
            doc = "bfoo bar\nbbaz qux\nzed wix",
            sel = "1,10",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun yw_p_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("y", "w", "p"),
            doc = "fbaz oo bar\nbbaz az qux\nzed wix",
            sel = "4,16",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun yy_p_2() {
        check(
            threeLines,
            listOf(0, 8),
            listOf("y", "y", "p"),
            doc = "foo bar\nbaz qux\nbaz qux\nbaz qux\nzed wix",
            sel = "8,24",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun ranges_d_2() = checkRanges(
        threeLines,
        listOf(0 to 3, 8 to 11),
        listOf("d"),
        doc = " bar\n qux\nzed wix",
        sel = "0,5",
        main = 0,
        mode = "normal"
    )

    @Test
    fun ranges_tilde_2() = checkRanges(
        threeLines,
        listOf(0 to 3, 8 to 11),
        listOf("~"),
        doc = "FOO bar\nBAZ qux\nzed wix",
        sel = "0,8",
        main = 0,
        mode = "normal"
    )

    @Test
    fun ranges_c_x_esc_2() = checkRanges(
        threeLines,
        listOf(0 to 3, 8 to 11),
        listOf("c", "X", "<Esc>"),
        doc = "X bar\nX qux\nzed wix",
        sel = "0,6",
        main = 0,
        mode = "normal"
    )

    @Test
    fun ranges_rev_d_2() = checkRanges(
        threeLines,
        listOf(3 to 0, 11 to 8),
        listOf("d"),
        doc = " bar\n qux\nzed wix",
        sel = "0,5",
        main = 0,
        mode = "normal"
    )

    @Test
    fun ranges_l_d_2() = checkRanges(
        threeLines,
        listOf(0 to 3, 8 to 11),
        listOf("l", "d"),
        doc = "bar\nqux\nzed wix",
        sel = "0,4",
        main = 0,
        mode = "normal"
    )

    @Test
    fun i_ab_esc_dot_2() {
        // Upstream doubles the replayed insert here:
        // "abfoo aabbbar\nabbaz aabbqux".
        // Same per-cursor `change` listener duplication as i_z_esc_dot_2; deliberate deviation.
        check(
            threeLines,
            listOf(0, 8),
            listOf("i", "a", "b", "<Esc>", "w", "."),
            doc = "abfoo abbar\nabbaz abqux\nzed wix",
            sel = "7,19",
            main = 0,
            mode = "normal"
        )
    }

    @Test
    fun ranges_y_shift_p_2() = checkRanges(
        threeLines,
        listOf(0 to 3, 8 to 11),
        listOf("y", "P"),
        doc = "bazfoo bar\nbazbaz qux\nzed wix",
        sel = "3,14",
        main = 0,
        mode = "normal"
    )

    // Insert-mode mapping prefix: each cursor keeps its own changeQueue between keys, so the
    // `j` typed before `k` completes `jk` is removed at every cursor.
    @Test
    fun imap_jk_2() = check(
        threeLines,
        listOf(0, 8),
        listOf("i", "j", "k"),
        doc = "foo bar\nbaz qux\nzed wix",
        sel = "0,8",
        main = 0,
        mode = "normal",
        setup = { Vim.map("jk", "<Esc>", "insert") }
    )

    @Test
    fun imap_x_jk_2() = check(
        threeLines,
        listOf(0, 8),
        listOf("i", "X", "j", "k"),
        doc = "Xfoo bar\nXbaz qux\nzed wix",
        sel = "0,9",
        main = 0,
        mode = "normal",
        setup = { Vim.map("jk", "<Esc>", "insert") }
    )

    // <CR> only dismisses an open notification; the next key acts normally.
    @Test
    fun notification_cr_then_x_2() = check(
        threeLines,
        listOf(0, 8),
        listOf("<CR>", "x"),
        doc = "oo bar\naz qux\nzed wix",
        sel = "0,7",
        main = 0,
        mode = "normal",
        setup = { h -> Vim.handleEx(h.cm, "registers") }
    )

    // Marks are shared by the per-cursor state clones: the second cursor's `ma` wins.
    @Test
    fun mark_shared_between_cursors_2() = check(
        threeLines,
        listOf(0, 8),
        listOf("m", "a", "$", "`", "a", "x"),
        doc = "foo bar\naz qux\nzed wix",
        sel = "8",
        main = 0,
        mode = "normal"
    )

    // #530: Replace mode + `imap jk`, per cursor.
    @Test
    fun replace_imap_jk_2() = check(
        threeLines,
        listOf(2, 10),
        listOf("R", "j", "k"),
        doc = "foo bar\nbaz qux\nzed wix",
        sel = "2,10",
        main = 0,
        mode = "normal",
        setup = { Vim.map("jk", "<Esc>", "insert") }
    )

    @Test
    fun replace_imap_a_jk_2() = check(
        threeLines,
        listOf(2, 10),
        listOf("R", "a", "j", "k"),
        doc = "foa bar\nbaa qux\nzed wix",
        sel = "3,11",
        main = 0,
        mode = "normal",
        setup = { Vim.map("jk", "<Esc>", "insert") }
    )
}
