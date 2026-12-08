#!/usr/bin/env python3
"""Check the hand-transcribed Lezer parser tables in `lang-*` against upstream (#370, #556).

Every `:lang-*` module carries an upstream Lezer parser's serialized tables (`states`,
`stateData`, `goto`, `nodeNames`, `tokenData`, plus a few scalars) as Kotlin string literals
inside `LRParser.deserialize(ParserSpec(...))`, and hand-ports its structured fields (`topRules`,
`skippedNodes`, `dynamicPrecedences`, `nodeProps`). A dropped or swapped character, or a stale
state id, compiles and mostly runs, so nothing else catches it.

`.github/parser-tables.json` records, per module, the npm package and version its tables were
taken from and the SHA-256 of each field as found in that package's `dist/index.js` (structured
fields as canonical JSON). The digests come from npm, never from the Kotlin source.

    python3 .github/scripts/parser_tables.py check
        Offline. Extract the tables from the Kotlin sources and compare them with the manifest.
        This is what CI runs.

    python3 .github/scripts/parser_tables.py record <module> <npm-package> <version>
        `npm pack` that version, extract its tables, and write their digests into the manifest.
        Run this when a module's tables are regenerated from a new upstream version.

    python3 .github/scripts/parser_tables.py identify <module> <npm-package> [versions...]
        Rank published versions (all of them by default) by how many tables match the Kotlin
        source, to find out which version a module was transcribed from.

    python3 .github/scripts/parser_tables.py apply <module> <npm-package> <version>
        Rewrite the module's table literals in place from that npm version, then `record` it.
        Only the tables are touched: term constants, specializer maps, external tokenizers and
        the rest of the spec still have to be ported by hand from the same version.

Run `python3 .github/scripts/test-parser-tables.py` for the script's own tests.
"""

import hashlib
import json
import re
import subprocess
import sys
import tarfile
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / ".github" / "parser-tables.json"
STRING_FIELDS = ("states", "stateData", "goto", "nodeNames", "tokenData")
INT_FIELDS = ("maxTerm", "repeatNodeCount", "tokenPrec")
# Hand-ported structured fields, compared as canonical JSON. An absent field counts as empty.
JSON_FIELDS = ("topRules", "skippedNodes", "dynamicPrecedences", "nodeProps")
JSON_EMPTY = {"topRules": {}, "skippedNodes": [], "dynamicPrecedences": {}, "nodeProps": []}
TABLE_FIELDS = STRING_FIELDS + INT_FIELDS
FIELDS = TABLE_FIELDS + JSON_FIELDS


def canonical(field, value):
    """The comparable form of a JSON field: dynamicPrecedences keys as strings, sorted keys."""
    if field == "dynamicPrecedences":
        value = {str(k): v for k, v in value.items()}
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=False)


# ---- Kotlin side ---------------------------------------------------------------------------

def _kotlin_string(src, i):
    """Parse one Kotlin string literal starting at src[i] (a quote). Returns (value, end)."""
    if src.startswith('"""', i):
        end = src.index('"""', i + 3)
        raw = src[i + 3:end]
        return raw.replace("${'$'}", "$"), end + 3
    out, i = [], i + 1
    while True:
        c = src[i]
        if c == '"':
            return "".join(out), i + 1
        if c == "\\":
            n = src[i + 1]
            if n == "u":
                out.append(chr(int(src[i + 2:i + 6], 16)))
                i += 6
                continue
            out.append({"n": "\n", "t": "\t", "r": "\r", "b": "\b", "0": "\0"}.get(n, n))
            i += 2
            continue
        if c == "$" and src.startswith("${'$'}", i):
            out.append("$")
            i += 6
            continue
        out.append(c)
        i += 1


def _skip_space(src, i):
    while True:
        while i < len(src) and src[i] in " \t\r\n":
            i += 1
        if src.startswith("//", i):
            i = src.index("\n", i)
            continue
        return i


def _field_spans(src):
    """Yield (field, start, end) for each table value inside the `ParserSpec(` call."""
    start = src.find("ParserSpec(")
    for field in TABLE_FIELDS:
        m = re.compile(r"\b" + field + r"\s*=\s*").search(src, start)
        if not m:
            continue
        i = m.end()
        if field in INT_FIELDS:
            yield field, i, i + re.match(r"-?\d+", src[i:]).end()
            continue
        while True:
            i = _skip_space(src, i)
            _, i = _kotlin_string(src, i)
            j = _skip_space(src, i)
            if src[j] != "+":
                break
            i = j + 1
        yield field, m.end(), i


def _kotlin_value(src, i):
    """Parse a Kotlin expression made of literals, `listOf(...)`, `mapOf(...)` and `a to b`."""
    i = _skip_space(src, i)
    if src[i] == '"':
        value, i = _kotlin_string(src, i)
    elif src.startswith("listOf(", i) or src.startswith("mapOf(", i):
        is_map = src.startswith("mapOf(", i)
        i = src.index("(", i) + 1
        items = []
        while True:
            i = _skip_space(src, i)
            if src[i] == ")":
                i += 1
                break
            item, i = _kotlin_value(src, i)
            items.append(item)
            i = _skip_space(src, i)
            if src[i] == ",":
                i += 1
        value = dict(items) if is_map else items
    else:
        m = re.compile(r"-?\d+").match(src, i)
        if not m:
            raise ValueError(f"unsupported Kotlin expression at {src[i:i + 30]!r}")
        value, i = int(m.group(0)), m.end()
    j = _skip_space(src, i)
    if src.startswith("to ", j):
        other, i = _kotlin_value(src, j + 3)
        value = (value, other)
    return value, i


def kotlin_tables(path):
    """Extract the tables from the (single) `ParserSpec(` call in a Kotlin file."""
    src = Path(path).read_text(encoding="utf-8")
    start = src.find("ParserSpec(")
    if start < 0:
        raise ValueError(f"{path}: no ParserSpec(")
    body = src[start:]
    result = {}
    for field in FIELDS:
        m = re.search(r"\b" + field + r"\s*=\s*", body)
        if not m:
            if field in JSON_FIELDS:
                result[field] = canonical(field, JSON_EMPTY[field])
            continue
        i = m.end()
        if field in JSON_FIELDS:
            result[field] = canonical(field, _kotlin_value(body, i)[0])
            continue
        if field in INT_FIELDS:
            result[field] = int(re.match(r"-?\d+", body[i:]).group(0))
            continue
        parts = []
        while True:
            i = _skip_space(body, i)
            if body[i] != '"':
                raise ValueError(f"{path}: {field} is not a plain string-literal concatenation")
            value, i = _kotlin_string(body, i)
            parts.append(value)
            i = _skip_space(body, i)
            if body[i] != "+":
                break
            i += 1
        result[field] = "".join(parts)
    return result


# ---- npm side ------------------------------------------------------------------------------

def _js_string(src, i):
    quote, out, i = src[i], [], i + 1
    while True:
        c = src[i]
        if c == quote:
            return "".join(out), i + 1
        if c == "\\":
            n = src[i + 1]
            if n == "u":
                out.append(chr(int(src[i + 2:i + 6], 16)))
                i += 6
            elif n == "x":
                out.append(chr(int(src[i + 2:i + 4], 16)))
                i += 4
            else:
                out.append({"n": "\n", "t": "\t", "r": "\r", "b": "\b", "0": "\0"}.get(n, n))
                i += 2
            continue
        out.append(c)
        i += 1


def js_tables(source):
    """Extract the tables from the `LRParser.deserialize({...})` call in a dist file.

    The parser is usually `parser`, but the `@codemirror/lang-*` packages that embed a grammar
    name it otherwise, so any single deserialize call is accepted.
    """
    calls = list(re.finditer(r"LRParser\.deserialize\(\{", source))
    if len(calls) != 1:
        raise ValueError(f"expected one LRParser.deserialize call, found {len(calls)}")
    m = calls[0]
    body = source[m.end():]
    result = {}
    for field in FIELDS:
        f = re.search(r"\b" + field + r"\s*:\s*", body)
        if not f:
            if field in JSON_FIELDS:
                result[field] = canonical(field, JSON_EMPTY[field])
            continue
        i = f.end()
        if field in JSON_FIELDS:
            result[field] = canonical(field, json.JSONDecoder().raw_decode(body, i)[0])
        elif field in INT_FIELDS:
            result[field] = int(re.match(r"-?\d+", body[i:]).group(0))
        else:
            result[field], _ = _js_string(body, i)
    return result


def npm_dist(package, version, workdir):
    """`npm pack` package@version into workdir and return its dist/index.js text."""
    out = subprocess.run(["npm", "pack", "--silent", f"{package}@{version}"], cwd=workdir,
                         check=True, capture_output=True, text=True).stdout.split()[-1]
    with tarfile.open(Path(workdir) / out) as tar:
        member = tar.extractfile("package/dist/index.js")
        return member.read().decode("utf-8")


def npm_versions(package):
    out = subprocess.run(["npm", "view", package, "versions", "--json"], check=True,
                         capture_output=True, text=True).stdout
    return json.loads(out)


# ---- manifest ------------------------------------------------------------------------------

def digest(value):
    return hashlib.sha256(str(value).encode("utf-8")).hexdigest()


def load_manifest(path=MANIFEST):
    return json.loads(Path(path).read_text(encoding="utf-8")) if Path(path).exists() else {}


# Modules with a `ParserSpec(` that `check` deliberately skips, each with the reason. Empty: every
# module's tables are checked. An entry here is the only way to leave a module out.
EXCLUDED = {}


def parser_modules(root=ROOT):
    """Every `lang-*` module whose commonMain sources contain a `ParserSpec(` call."""
    return sorted({p.relative_to(root).parts[0] for p in root.glob("lang-*/src/commonMain/**/*.kt")
                   if "ParserSpec(" in p.read_text(encoding="utf-8")})


def check(manifest, root=ROOT, excluded=EXCLUDED):
    """Return human-readable failures; empty only when every module with tables matches npm.

    Modules are found from the sources, not from the manifest, so a module missing from the
    manifest, or an entry missing a table, fails rather than going unchecked.
    """
    failures = []
    modules = parser_modules(root)
    for module in modules:
        if module in excluded:
            continue
        entry = manifest.get(module)
        if entry is None:
            failures.append(f"{module}: has a ParserSpec but no entry in {MANIFEST.name}")
            continue
        missing = [f for f in FIELDS if f not in entry.get("sha256", {})]
        if missing:
            failures.append(f"{module}: manifest entry lacks {', '.join(missing)}")
        try:
            tables = kotlin_tables(module_file(module, root))
        except (ValueError, IndexError, SystemExit) as e:
            failures.append(f"{module}: cannot read tables: {e}")
            continue
        for field, expected in sorted(entry.get("sha256", {}).items()):
            if field not in tables:
                failures.append(f"{module}: {field} not found in {entry['file']}")
            elif digest(tables[field]) != expected:
                failures.append(
                    f"{module}: {field} differs from {entry['package']}@{entry['version']}"
                )
    for module in sorted(set(manifest) - set(modules)):
        failures.append(f"{module}: in {MANIFEST.name} but has no ParserSpec")
    return failures


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        print(__doc__)
        return 0
    cmd = argv[0]
    if cmd == "check":
        manifest = load_manifest()
        failures = check(manifest)
        for f in failures:
            print("FAIL", f)
        print(f"{len(parser_modules())} modules checked, {len(failures)} failures")
        return 1 if failures else 0
    if cmd == "record":
        module, package, version = argv[1:4]
        file = module_file(module)
        with tempfile.TemporaryDirectory() as tmp:
            tables = js_tables(npm_dist(package, version, tmp))
        manifest = load_manifest()
        manifest[module] = {
            "package": package,
            "version": version,
            "file": str(file.relative_to(ROOT)),
            "sha256": {k: digest(v) for k, v in sorted(tables.items())},
        }
        MANIFEST.write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        mismatches = [f for f in check(manifest) if f.startswith(module + ":")]
        print(f"recorded {module} = {package}@{version}; {len(mismatches)} mismatches now")
        for f in mismatches:
            print("FAIL", f)
        return 1 if mismatches else 0
    if cmd == "identify":
        module, package = argv[1:3]
        versions = argv[3:] or npm_versions(package)
        kt = kotlin_tables(module_file(module))
        with tempfile.TemporaryDirectory() as tmp:
            for v in versions:
                try:
                    js = js_tables(npm_dist(package, v, tmp))
                except Exception as e:  # noqa: BLE001 - report and keep ranking
                    print(f"{v}: {e}")
                    continue
                same = [f for f in FIELDS if f in js and js[f] == kt.get(f)]
                diff = [f for f in FIELDS if f in js and js[f] != kt.get(f)]
                print(f"{len(same)}/{len(same) + len(diff)} {package}@{v}  differs: {' '.join(diff)}")
        return 0
    if cmd == "apply":
        module, package, version = argv[1:4]
        file = module_file(module)
        with tempfile.TemporaryDirectory() as tmp:
            tables = js_tables(npm_dist(package, version, tmp))
        src = file.read_text(encoding="utf-8")
        for field, start, end in sorted(_field_spans(src), key=lambda t: -t[1]):
            if field in tables:
                src = src[:start] + kotlin_literal(tables[field]) + src[end:]
        file.write_text(src, encoding="utf-8")
        return main(["record", module, package, version])
    print(f"unknown command {cmd}", file=sys.stderr)
    return 2


def module_file(module, root=ROOT):
    files = [p for p in (root / module / "src" / "commonMain").rglob("*.kt")
             if "ParserSpec(" in p.read_text(encoding="utf-8")]
    if len(files) != 1:
        raise SystemExit(f"{module}: expected one file with ParserSpec(, found {len(files)}")
    return files[0]


def kotlin_literal(value, chunk=2000):
    """Render a table value as Kotlin source: an Int, or `"..." +` chunks of string literals.

    It replaces only the value, so the whitespace after `field =` in the file is kept.
    """
    if isinstance(value, int):
        return str(value)

    def esc(s):
        out = []
        for c in s:
            if c in '"\\':
                out.append("\\" + c)
            elif c == "$":
                out.append("\\$")
            elif ord(c) < 0x20 or ord(c) > 0x7e:
                out.append("\\u%04X" % ord(c))
            else:
                out.append(c)
        return "".join(out)

    chunks = [value[i:i + chunk] for i in range(0, len(value), chunk)] or [""]
    return " +\n            ".join('"' + esc(c) + '"' for c in chunks)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
