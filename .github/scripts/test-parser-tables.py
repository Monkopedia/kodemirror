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
        tokenPrec = 7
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
  tokenPrec: 7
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
    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        (self.root / "P.kt").write_text(KOTLIN, encoding="utf-8")
        tables = pt.js_tables(JS)
        self.manifest = {"lang-x": {
            "package": "@lezer/x", "version": "1.0.0", "file": "P.kt",
            "sha256": {k: pt.digest(v) for k, v in tables.items()},
        }}

    def test_matching_tables_pass(self):
        self.assertEqual(pt.check(self.manifest, self.root), [])

    def test_a_corrupted_table_fails(self):
        (self.root / "P.kt").write_text(KOTLIN.replace("ab\\$c", "ab\\$C"), encoding="utf-8")
        self.assertEqual(pt.check(self.manifest, self.root),
                         ["lang-x: states differs from @lezer/x@1.0.0"])

    def test_a_missing_table_fails(self):
        (self.root / "P.kt").write_text(KOTLIN.replace("tokenPrec = 7", ""), encoding="utf-8")
        self.assertEqual(pt.check(self.manifest, self.root), ["lang-x: tokenPrec not found in P.kt"])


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
