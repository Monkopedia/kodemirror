#!/usr/bin/env python3
"""Tests for `parser_tables.py`. Run: `python3 .github/scripts/test-parser-tables.py`.

Plain unittest, no dependencies and no network: this runs in the CI `check` job next to
`parser_tables.py check`. Each guard is shown to fire on a negative control.
"""

import json
import tempfile
import unittest
from pathlib import Path

import parser_tables as pt

KOTLIN = r'''
val p = LRParser.deserialize(
    ParserSpec(
        version = 14,
        states = "ab\$c" +
            "d\"e\\f",
        stateData = "\u26A0x",
        // a comment between fields
        goto =
        "g$" + "h",
        nodeNames = "⚠ A B",
        maxTerm = 12,
        repeatNodeCount = 2,
        tokenData = """r${'$'}aw""",
        tokenPrec = 7,
        topRules = mapOf("Top" to listOf(0, 3), "Other" to listOf(1, 9)),
        skippedNodes = listOf(0, 4),
        dynamicPrecedences = mapOf(5 to 1, 6 to -1),
        nodeProps = listOf(
            listOf("openedBy", 2, "(", 3, "\u26A0")
        )
    )
)
'''

JS = r'''
const parser = LRParser.deserialize({
  version: 14,
  states: "ab$cd\"e\\f",
  stateData: "\u26A0x",
  goto: "g$h",
  nodeNames: "⚠ A B",
  maxTerm: 12,
  repeatNodeCount: 2,
  tokenData: "r$aw",
  tokenPrec: 7,
  topRules: {"Top":[0,3],"Other":[1,9]},
  skippedNodes: [0,4],
  dynamicPrecedences: {"5":1,"6":-1},
  nodeProps: [
    ["openedBy", 2,"(",3,"\u26A0"]
  ]
});
'''


class Extraction(unittest.TestCase):
    def kotlin(self, text=KOTLIN):
        path = Path(tempfile.mkdtemp()) / "P.kt"
        path.write_text(text, encoding="utf-8")
        return pt.kotlin_tables(path)

    def test_kotlin_and_js_agree(self):
        self.assertEqual(self.kotlin(), pt.js_tables(JS))

    def test_kotlin_unescapes(self):
        t = self.kotlin()
        self.assertEqual(t["states"], 'ab$cd"e\\f')
        self.assertEqual(t["stateData"], "\u26a0x")
        self.assertEqual(t["goto"], "g$h")
        self.assertEqual(t["tokenData"], "r$aw")
        self.assertEqual((t["maxTerm"], t["repeatNodeCount"], t["tokenPrec"]), (12, 2, 7))

    def test_structured_fields_are_canonical(self):
        t = self.kotlin()
        self.assertEqual(t["topRules"], '{"Other":[1,9],"Top":[0,3]}')
        self.assertEqual(t["dynamicPrecedences"], '{"5":1,"6":-1}')
        self.assertEqual(t["nodeProps"], '[["openedBy",2,"(",3,"\u26a0"]]')

    def test_absent_structured_fields_are_empty_on_both_sides(self):
        k = self.kotlin(KOTLIN.replace("skippedNodes = listOf(0, 4),", ""))
        j = pt.js_tables(JS.replace("skippedNodes: [0,4],", ""))
        self.assertEqual(k["skippedNodes"], "[]")
        self.assertEqual(k["skippedNodes"], j["skippedNodes"])

    def test_a_changed_character_is_seen(self):
        self.assertNotEqual(self.kotlin(KOTLIN.replace('"g$"', '"G$"')), pt.js_tables(JS))

    def test_js_needs_exactly_one_deserialize(self):
        with self.assertRaises(ValueError):
            pt.js_tables(JS + JS)

    def test_literal_round_trips(self):
        value = 'x"$\\\u26a0' * 700
        text = KOTLIN.replace(r'"\u26A0x"', pt.kotlin_literal(value))
        self.assertNotEqual(text, KOTLIN)
        self.assertEqual(self.kotlin(text)["stateData"], value)


class Check(unittest.TestCase):
    FILE = "lang-x/src/commonMain/kotlin/P.kt"

    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        self.write(KOTLIN)
        tables = pt.js_tables(JS)
        self.manifest = {"lang-x": {
            "package": "@lezer/x", "version": "1.0.0", "file": self.FILE,
            "sha256": {k: pt.digest(v) for k, v in tables.items()},
        }}

    def write(self, text, file=FILE):
        path = self.root / file
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")

    def check(self, **kw):
        return pt.check(self.manifest, self.root, **kw)

    def test_matching_tables_pass(self):
        self.assertEqual(self.check(), [])

    def test_a_corrupted_table_fails(self):
        self.write(KOTLIN.replace("ab\\$c", "ab\\$C"))
        self.assertEqual(self.check(), ["lang-x: states differs from @lezer/x@1.0.0"])

    def test_a_one_id_top_rule_change_fails(self):
        self.write(KOTLIN.replace('"Other" to listOf(1, 9)', '"Other" to listOf(1, 8)'))
        self.assertEqual(self.check(), ["lang-x: topRules differs from @lezer/x@1.0.0"])

    def test_a_changed_skipped_node_or_precedence_fails(self):
        self.write(KOTLIN.replace("listOf(0, 4)", "listOf(0, 5)").replace("6 to -1", "6 to 1"))
        self.assertEqual(self.check(), [
            "lang-x: dynamicPrecedences differs from @lezer/x@1.0.0",
            "lang-x: skippedNodes differs from @lezer/x@1.0.0",
        ])

    def test_a_missing_table_fails(self):
        self.write(KOTLIN.replace("tokenPrec = 7", ""))
        self.assertEqual(self.check(), [f"lang-x: tokenPrec not found in {self.FILE}"])

    def test_a_module_missing_from_the_manifest_fails(self):
        self.write(KOTLIN, "lang-y/src/commonMain/kotlin/Q.kt")
        self.assertEqual(self.check(), ["lang-y: has a ParserSpec but no entry in parser-tables.json"])

    def test_an_explicit_exclusion_skips_a_module(self):
        self.write(KOTLIN, "lang-y/src/commonMain/kotlin/Q.kt")
        self.assertEqual(self.check(excluded={"lang-y": "reason"}), [])

    def test_an_entry_missing_a_field_fails(self):
        del self.manifest["lang-x"]["sha256"]["goto"]
        self.write(KOTLIN.replace('"g$"', '"G$"'))
        self.assertEqual(self.check(), ["lang-x: manifest entry lacks goto"])

    def test_an_entry_without_tables_fails(self):
        self.write("val nothing = 1\n")
        self.assertEqual(self.check(), ["lang-x: in parser-tables.json but has no ParserSpec"])

    def test_a_broken_escape_is_reported_not_raised(self):
        self.write(KOTLIN.replace("\\u26A0x", "\\u26Gx"))
        failures = self.check()
        self.assertEqual(len(failures), 1)
        self.assertTrue(failures[0].startswith("lang-x: cannot read tables:"), failures[0])


class CommandLine(unittest.TestCase):
    """`check` exits non-zero on the gaps above, run as CI runs it, against a copy of the repo."""

    def run_check(self, mutate):
        import shutil
        import subprocess
        root = Path(tempfile.mkdtemp())
        shutil.copytree(pt.ROOT / ".github", root / ".github")
        for m in pt.parser_modules():
            src = pt.module_file(m)
            dest = root / src.relative_to(pt.ROOT)
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(src, dest)
        mutate(root)
        return subprocess.run(["python3", str(root / ".github/scripts/parser_tables.py"), "check"],
                              capture_output=True, text=True)

    def test_clean_copy_passes(self):
        self.assertEqual(self.run_check(lambda root: None).returncode, 0)

    def test_missing_module_exits_1(self):
        def drop(root):
            path = root / ".github/parser-tables.json"
            manifest = json.loads(path.read_text())
            del manifest["lang-json"]
            path.write_text(json.dumps(manifest))
        result = self.run_check(drop)
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("lang-json: has a ParserSpec but no entry", result.stdout)

    def test_missing_field_exits_1(self):
        def drop(root):
            path = root / ".github/parser-tables.json"
            manifest = json.loads(path.read_text())
            del manifest["lang-css"]["sha256"]["goto"]
            path.write_text(json.dumps(manifest))
        result = self.run_check(drop)
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("lang-css: manifest entry lacks goto", result.stdout)


class Manifest(unittest.TestCase):
    def test_every_module_with_tables_is_recorded(self):
        manifest = pt.load_manifest()
        modules = sorted(p.relative_to(pt.ROOT).parts[0]
                         for p in pt.ROOT.glob("lang-*/src/commonMain/**/*.kt")
                         if "ParserSpec(" in p.read_text(encoding="utf-8"))
        self.assertEqual(sorted(manifest), modules)

    def test_manifest_is_canonical_json(self):
        text = pt.MANIFEST.read_text(encoding="utf-8")
        self.assertEqual(text, json.dumps(json.loads(text), indent=2, sort_keys=True) + "\n")


if __name__ == "__main__":
    unittest.main()
