# CodeMirror 6 - Upstream Project Reference

## Overall Architecture

CodeMirror 6 is a modular code editor for the web, authored primarily by Marijn Haverbeke. It follows a layered architecture:

1. **State Layer** (`@codemirror/state`) -- Immutable data structures representing the editor state, documents, transactions, selections, and a facet-based extension system.
2. **View Layer** (`@codemirror/view`) -- The DOM rendering component that displays the editor state and translates user interactions into state updates.
3. **Command Layer** (`@codemirror/commands`) -- Editing commands and keymaps that operate on the view.
4. **Infrastructure Packages** -- `@codemirror/language`, `@codemirror/autocomplete`, `@codemirror/search`, `@codemirror/lint`, `@codemirror/collab` provide cross-cutting features.
5. **Language Packages** (`@codemirror/lang-*`) -- Each language has its own package providing parsing (via Lezer grammars), syntax highlighting, and language-specific features.
6. **Convenience Package** (`codemirror` / `@codemirror/basic-setup`) -- Re-exports common packages as a single import.

Extensions compose via a **facet-based system** that deduplicates values and respects precedence ordering.

## Upstream Version Tracking

Each kodemirror module was ported from a specific upstream npm version. When updating a module,
diff the upstream source between the "Ported Version" and the latest release to identify changes.

### Lezer Parser Infrastructure

| Kodemirror Module | Upstream Package | Ported Version |
|---|---|---|
| `:lezer-common` | `@lezer/common` | 1.5.1 |
| `:lezer-highlight` | `@lezer/highlight` | 1.2.3 |
| `:lezer-lr` | `@lezer/lr` | 1.4.8 |

### Core Packages

| Kodemirror Module | Upstream Package | Ported Version |
|---|---|---|
| `:state` | `@codemirror/state` | 6.5.4 |
| `:view` | `@codemirror/view` | 6.39.16 |
| `:commands` | `@codemirror/commands` | 6.10.2 |
| `:language` | `@codemirror/language` | 6.12.2 |
| `:autocomplete` | `@codemirror/autocomplete` | 6.20.1 |
| `:search` | `@codemirror/search` | 6.6.0 |
| `:lint` | `@codemirror/lint` | 6.9.5 |
| `:collab` | `@codemirror/collab` | 6.1.1 |
| `:merge` | `@codemirror/merge` | 6.12.0 |
| `:lsp-client` | `@codemirror/lsp-client` | 6.2.4 (see below) |

`:lsp-client` was scaffolded on 2026-05-22 (#35/#46), when the latest release was 6.2.4
(2026-05-15). No version was recorded at the time; 6.2.4 is inferred from that date. The current
release is 6.3.1 (2026-11-16). Its `src/` differs from 6.2.4 only in the changes listed below.
Fixes since #435 have been checked against 6.3.1.

- 6.2.4's own completion changes are **not ported** (#534). These are the label from `filterText`
  with `displayLabel`, the `itemDefaults.insertTextFormat` fallback, and the `CompletionContext`
  with `triggerKind` in the request. For completion the port behaves like 6.2.3. 6.2.4 also stopped
  sending `validFor` for `isIncomplete` lists. The port keeps sending it on purpose, a documented
  deviation (#114).
- 6.2.5 `additionalTextEdits` mapped through edits made after the request (`resultMapper` and
  `applyEdits`): ported in #435/#437.
- 6.2.5 backslash escapes stripped in snippets (`lspToSnippet`): covered by the port's own
  `lspSnippetToTemplate`, which unescapes `\$`, `\}` and `\\`.
- 6.2.5 `fromPositionChecked` drops an `additionalTextEdits` entry outside the document: **not
  ported**. The port clamps the position instead (#532).
- 6.3.0 `initializationOptions` in the client config: present since the scaffold
  (`LSPClientConfig.initializationOptions`).
- 6.3.1 `diagnostic` removed from the declared client capabilities: not applicable. The port sends
  the caller's `LSPClientConfig.capabilities`, which defaults to an empty `ClientCapabilities()`.
  Upstream instead declares a fixed set.

Once both #532 and #534 land, every change up to 6.3.1 is in the port (apart from the #114
deviation), and this row can read 6.3.1.

### Convenience / Theme / Legacy

| Kodemirror Module | Upstream Package | Ported Version |
|---|---|---|
| `:theme-one-dark` | `@codemirror/theme-one-dark` | 6.1.3 |
| `:legacy-modes` | `@codemirror/legacy-modes` | 6.5.2 |

### thememirror Themes

The following theme modules are ported from [thememirror](https://github.com/vadimdemedes/thememirror)
by Vadim Demedes (MIT license), fetched at commit HEAD as of 2026-04-08.

| Kodemirror Module | thememirror Theme | Original Author |
|---|---|---|
| `:theme-amy` | `amy` | William D. Neumann |
| `:theme-ayu-light` | `ayuLight` | Konstantin Pschera |
| `:theme-barf` | `barf` | unknown |
| `:theme-bespin` | `bespin` | Michael Diolosa |
| `:theme-birds-of-paradise` | `birdsOfParadise` | Joe Bergantine |
| `:theme-boys-and-girls` | `boysAndGirls` | unknown |
| `:theme-clouds` | `clouds` | Fred LeBlanc |
| `:theme-cobalt` | `cobalt` | Jacob Rus |
| `:theme-cool-glow` | `coolGlow` | unknown |
| `:theme-dracula` | `dracula` | Zeno Rocha |
| `:theme-espresso` | `espresso` | TextMate |
| `:theme-noctis-lilac` | `noctisLilac` | Liviu Schera |
| `:theme-rose-pine-dawn` | `rosePineDawn` | Rosé Pine |
| `:theme-smoothy` | `smoothy` | Kenneth Reitz |
| `:theme-solarized-light` | `solarizedLight` | Ethan Schoonover |
| `:theme-tomorrow` | `tomorrow` | Chris Kempson |

### Language Packages

| Kodemirror Module | Upstream Package | Ported Version |
|---|---|---|
| `:lang-javascript` | `@codemirror/lang-javascript` | 6.2.5 |
| `:lang-html` | `@codemirror/lang-html` | 6.4.11 |
| `:lang-css` | `@codemirror/lang-css` | 6.3.1 |
| `:lang-json` | `@codemirror/lang-json` | 6.0.2 |
| `:lang-xml` | `@codemirror/lang-xml` | 6.1.0 |
| `:lang-python` | `@codemirror/lang-python` | 6.2.1 |
| `:lang-rust` | `@codemirror/lang-rust` | 6.0.2 |
| `:lang-cpp` | `@codemirror/lang-cpp` | 6.0.3 |
| `:lang-java` | `@codemirror/lang-java` | 6.0.2 |
| `:lang-php` | `@codemirror/lang-php` | 6.0.2 |
| `:lang-go` | `@codemirror/lang-go` | 6.0.1 |
| `:lang-sass` | `@codemirror/lang-sass` | 6.0.2 |
| `:lang-yaml` | `@codemirror/lang-yaml` | 6.1.2 |
| `:lang-markdown` | `@codemirror/lang-markdown` + `@lezer/markdown` | 6.5.0 / 1.6.3 |
| `:lang-sql` | `@codemirror/lang-sql` | 6.10.0 |
| `:lang-less` | `@codemirror/lang-less` | 6.0.2 |
| `:lang-vue` | `@codemirror/lang-vue` | 0.1.3 |
| `:lang-angular` | `@codemirror/lang-angular` | 0.1.4 |
| `:lang-wast` | `@codemirror/lang-wast` | 6.0.2 |
| `:lang-liquid` | `@codemirror/lang-liquid` | 6.3.2 |
| `:lang-jinja` | `@codemirror/lang-jinja` | 6.0.0 |
| `:lang-grammar` | `@codemirror/lang-lezer` | 6.0.2 |

*Versions recorded 2026-03-05 — the latest npm releases at time of porting.*

### Grammar Tables

Each `:lang-*` module's Lezer parser tables (`states`, `stateData`, `goto`, `nodeNames`,
`tokenData`, `maxTerm`, `repeatNodeCount`, `tokenPrec`) and its hand-ported structured fields
(`topRules`, `skippedNodes`, `dynamicPrecedences`, `nodeProps`, compared as canonical JSON) come from
the npm package below. `.github/parser-tables.json` records the version and the SHA-256 of each one
as found in that package's `dist/index.js`. CI's `parser_tables.py check` finds every module with a `ParserSpec(` from
the sources, and fails if one has no manifest entry, if an entry lacks a table, or if a Kotlin table
no longer matches (#370). The only way to skip a module is a commented `EXCLUDED` entry in the
script.

When the tables come from a `@lezer/*` grammar, the target is the version that npm resolves for
the pinned `@codemirror/lang-*` package. A module whose tables are behind that version lacks
upstream's later grammar fixes, even though its own tests pass.

To regenerate a module from a new version, run `python3 .github/scripts/parser_tables.py apply
<module> <package> <version>`. It rewrites the tables and the manifest. Term constants,
specializer maps, external tokenizers, highlighting and the other spec fields still have to be
ported by hand from the same version.

| Kodemirror Module | Grammar Package | Tables Version | npm Resolves |
|---|---|---|---|
| `:lang-angular` | `@codemirror/lang-angular` | 0.1.4 | (same package) |
| `:lang-cpp` | `@lezer/cpp` | 1.1.6 | 1.1.6 (`^1.0.0`) |
| `:lang-css` | `@lezer/css` | 1.3.9 | 1.3.9 (`^1.1.7`) |
| `:lang-go` | `@lezer/go` | 1.0.1 | 1.0.1 (`^1.0.0`) |
| `:lang-grammar` | `@lezer/lezer` | 1.1.3 | 1.1.3 (`^1.0.0`) |
| `:lang-html` | `@lezer/html` | 1.3.13 | 1.3.13 (`^1.3.12`) |
| `:lang-java` | `@lezer/java` | 1.2.1 | 1.2.1 (`^1.0.0`) |
| `:lang-javascript` | `@lezer/javascript` | 1.5.7 | 1.5.7 (`^1.0.0`) |
| `:lang-jinja` | `@codemirror/lang-jinja` | 6.0.0 | (same package) |
| `:lang-json` | `@lezer/json` | 1.0.3 | 1.0.3 (`^1.0.0`) |
| `:lang-less` | `@codemirror/lang-less` | 6.0.2 | (same package) |
| `:lang-liquid` | `@codemirror/lang-liquid` | 6.3.2 | (same package) |
| `:lang-php` | `@lezer/php` | 1.0.6 | 1.0.6 (`^1.0.0`) |
| `:lang-python` | `@lezer/python` | 1.1.20 | 1.1.20 (`^1.1.4`) |
| `:lang-rust` | `@lezer/rust` | 1.0.3 | 1.0.3 (`^1.0.0`) |
| `:lang-sass` | `@lezer/sass` | 1.1.0 | 1.1.0 (`^1.0.0`) |
| `:lang-sql` | `@codemirror/lang-sql` | 6.10.0 | (same package) |
| `:lang-vue` | `@codemirror/lang-vue` | 0.1.3 | (same package) |
| `:lang-wast` | `@codemirror/lang-wast` | 6.0.2 | (same package) |
| `:lang-xml` | `@lezer/xml` | 1.0.6 | 1.0.6 (`^1.0.0`) |
| `:lang-yaml` | `@lezer/yaml` | 1.0.4 | 1.0.4 (`^1.0.0`) |

## Test Infrastructure

| Component | Tool |
|-----------|------|
| Test runner | `cm-runtests` from `@codemirror/buildhelper` |
| Underlying test tool | `@marijn/testtool` |
| Test framework | Mocha-style `describe`/`it` blocks |
| Assertion library | [`ist`](https://github.com/marijnh/ist) by Marijn Haverbeke |
| Node tests | Files matching `test/test-*.ts` |
| Browser tests | Files matching `test/webtest-*.ts` |
| Build tool | `cm-buildhelper` from `@codemirror/buildhelper` |

## All Repositories

All active packages are **MIT licensed** unless noted otherwise.

### Core Packages

| Repo | npm Package | Description |
|------|-------------|-------------|
| [`state`](https://github.com/codemirror/state) | `@codemirror/state` | Immutable editor state (EditorState, Transaction, Selection, Facets, StateFields) |
| [`view`](https://github.com/codemirror/view) | `@codemirror/view` | DOM view component (EditorSession, decorations, DOM sync) |
| [`commands`](https://github.com/codemirror/commands) | `@codemirror/commands` | Editing commands and key bindings (defaultKeymap, history, commenting) |
| [`language`](https://github.com/codemirror/language) | `@codemirror/language` | Language support infrastructure (syntax trees, highlighting, folding, indentation) |
| [`autocomplete`](https://github.com/codemirror/autocomplete) | `@codemirror/autocomplete` | Autocompletion system |
| [`search`](https://github.com/codemirror/search) | `@codemirror/search` | Search and replace |
| [`lint`](https://github.com/codemirror/lint) | `@codemirror/lint` | Linting infrastructure |
| [`collab`](https://github.com/codemirror/collab) | `@codemirror/collab` | Collaborative editing (OT-based) |
| [`merge`](https://github.com/codemirror/merge) | `@codemirror/merge` | Side-by-side merge/diff view |
| [`lsp-client`](https://github.com/codemirror/lsp-client) | `@codemirror/lsp-client` | Language Server Protocol client integration |

### Convenience / Meta Packages

| Repo | npm Package | Description |
|------|-------------|-------------|
| [`basic-setup`](https://github.com/codemirror/basic-setup) | `codemirror` | Convenience package bundling common extensions |
| [`theme-one-dark`](https://github.com/codemirror/theme-one-dark) | `@codemirror/theme-one-dark` | One Dark editor theme |
| [`language-data`](https://github.com/codemirror/language-data) | `@codemirror/language-data` | Language metadata and dynamic loading for all lang-* packages |
| [`legacy-modes`](https://github.com/codemirror/legacy-modes) | `@codemirror/legacy-modes` | Ported legacy CM5 language modes |

### Language Packages

| Repo | npm Package | Description |
|------|-------------|-------------|
| [`lang-javascript`](https://github.com/codemirror/lang-javascript) | `@codemirror/lang-javascript` | JavaScript/TypeScript/JSX/TSX |
| [`lang-html`](https://github.com/codemirror/lang-html) | `@codemirror/lang-html` | HTML (with embedded JS/CSS) |
| [`lang-css`](https://github.com/codemirror/lang-css) | `@codemirror/lang-css` | CSS |
| [`lang-json`](https://github.com/codemirror/lang-json) | `@codemirror/lang-json` | JSON |
| [`lang-python`](https://github.com/codemirror/lang-python) | `@codemirror/lang-python` | Python |
| [`lang-markdown`](https://github.com/codemirror/lang-markdown) | `@codemirror/lang-markdown` | Markdown |
| [`lang-xml`](https://github.com/codemirror/lang-xml) | `@codemirror/lang-xml` | XML |
| [`lang-sql`](https://github.com/codemirror/lang-sql) | `@codemirror/lang-sql` | SQL (multiple dialects) |
| [`lang-rust`](https://github.com/codemirror/lang-rust) | `@codemirror/lang-rust` | Rust |
| [`lang-cpp`](https://github.com/codemirror/lang-cpp) | `@codemirror/lang-cpp` | C/C++ |
| [`lang-java`](https://github.com/codemirror/lang-java) | `@codemirror/lang-java` | Java |
| [`lang-php`](https://github.com/codemirror/lang-php) | `@codemirror/lang-php` | PHP (with embedded HTML) |
| [`lang-go`](https://github.com/codemirror/lang-go) | `@codemirror/lang-go` | Go |
| [`lang-sass`](https://github.com/codemirror/lang-sass) | `@codemirror/lang-sass` | Sass/SCSS |
| [`lang-less`](https://github.com/codemirror/lang-less) | `@codemirror/lang-less` | Less |
| [`lang-vue`](https://github.com/codemirror/lang-vue) | `@codemirror/lang-vue` | Vue templates |
| [`lang-angular`](https://github.com/codemirror/lang-angular) | `@codemirror/lang-angular` | Angular templates |
| [`lang-yaml`](https://github.com/codemirror/lang-yaml) | `@codemirror/lang-yaml` | YAML |
| [`lang-liquid`](https://github.com/codemirror/lang-liquid) | `@codemirror/lang-liquid` | Liquid templates |
| [`lang-jinja`](https://github.com/codemirror/lang-jinja) | `@codemirror/lang-jinja` | Jinja templates |
| [`lang-wast`](https://github.com/codemirror/lang-wast) | `@codemirror/lang-wast` | WebAssembly Text Format |
| [`lang-lezer`](https://github.com/codemirror/lang-lezer) | `@codemirror/lang-lezer` | Lezer grammar language |

### Tooling / Development

| Repo | Description |
|------|-------------|
| [`dev`](https://github.com/codemirror/dev) | Monorepo dev environment; clones all packages, dev server on port 8090 |
| [`buildhelper`](https://github.com/codemirror/buildhelper) | Build utility providing `cm-buildhelper` and `cm-runtests` binaries |
| [`lang-example`](https://github.com/codemirror/lang-example) | Template repo for building a language package (uses Mocha directly + Rollup) |
| [`website`](https://github.com/codemirror/website) | Source for codemirror.net |

### Legacy

| Repo | Description |
|------|-------------|
| [`codemirror5`](https://github.com/codemirror/codemirror5) | CodeMirror version 5 (legacy) |
| [`CodeMirror-v1`](https://github.com/codemirror/CodeMirror-v1) | Historical CodeMirror version 1 |

### Archived (Merged into Core)

These were separate packages in early CM6 but have been merged:

| Repo | Merged Into |
|------|-------------|
| `text` | `@codemirror/state` |
| `rangeset` | `@codemirror/state` |
| `history` | `@codemirror/commands` |
| `comment` | `@codemirror/commands` |
| `fold` | `@codemirror/language` |
| `closebrackets` | `@codemirror/autocomplete` |
| `rectangular-selection` | `@codemirror/view` |
| `stream-parser` | `@codemirror/language` |
| `highlight` | `@codemirror/language` (and `@lezer/highlight`) |
| `tooltip` | `@codemirror/view` |
| `matchbrackets` | `@codemirror/language` |
| `gutter` | `@codemirror/view` |
| `panel` | `@codemirror/view` |

## Dependency Graph (Simplified)

```
codemirror (basic-setup)
  |-- @codemirror/view
  |     |-- @codemirror/state
  |-- @codemirror/commands
  |     |-- @codemirror/state, @codemirror/view, @codemirror/language
  |-- @codemirror/language
  |     |-- @codemirror/state, @codemirror/view
  |     |-- @lezer/common, @lezer/highlight, @lezer/lr
  |-- @codemirror/autocomplete
  |     |-- @codemirror/state, @codemirror/view, @codemirror/language
  |-- @codemirror/search
  |     |-- @codemirror/state, @codemirror/view
  |-- @codemirror/lint
  |     |-- @codemirror/state, @codemirror/view

@codemirror/lang-* packages
  |-- @codemirror/language
  |-- @lezer/* (language-specific parser)

@codemirror/collab
  |-- @codemirror/state

@codemirror/merge
  |-- @codemirror/state, @codemirror/view, @codemirror/language
```
