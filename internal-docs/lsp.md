# Language Server Design

## Goal

Add a Language Server Protocol (LSP) mode to the Expanse compiler so the same compiler executable can power editor integrations such as the VS Code extension.

The language server is a host-side tool only. It does not emit TMS9900 code, Force Command executable images, TIFILES files, or dumps while running in LSP mode.

## CLI Contract

```sh
expanse --lsp
```

`--lsp` is a top-level mode switch. It starts a stdio LSP server and bypasses normal batch compilation argument handling.

LSP mode rules:

- `--output` is not required.
- `--raw`, `--dump`, `--bank`, and `--not-screen-safe` are ignored or rejected in LSP mode rather than producing output.
- The compiler banner is not printed.
- Compile summaries are not printed.
- stdout is reserved for LSP `Content-Length` framed JSON-RPC messages.
- logs, startup failures, and unexpected server exceptions go to stderr.

## Architecture

```mermaid
flowchart LR
    Editor[Editor / VS Code]
    Client[VS Code Language Client]
    Server[expanse --lsp]
    LS[ExpanseLanguageService]
    Lexer[Lexer]
    Parser[Parser]
    Sema[Semantic Analyzer]
    Api[ApiRegistry + built-ins]

    Editor --> Client
    Client -->|stdio JSON-RPC| Server
    Server --> LS
    LS --> Lexer
    LS --> Parser
    LS --> Sema
    LS --> Api
```

The server layer should know about LSP framing and JSON-RPC. The language-service layer should know about Expanse source text, diagnostics, completions, and hover content. Compiler frontend code remains independent of LSP protocol details.

## Package Layout

Proposed Java package:

```text
src/main/java/com/jedimatt42/expanse/lsp/
```

Suggested classes:

- `LanguageServerMain`: starts the stdio server.
- `LspServer`: handles message framing, dispatch, and lifecycle state.
- `JsonRpcMessage`: small helpers for request, response, notification, and error objects.
- `TextDocumentStore`: tracks open documents by URI, version, and text.
- `ExpanseLanguageService`: validates source text and provides editor-facing feature data.
- `LspTypes`: minimal records for ranges, diagnostics, completion items, markup content, and text-document identifiers.

Keep this minimal. Avoid introducing a large protocol abstraction until the feature surface requires it.

## JSON Dependency Strategy

Prefer a small JSON tree API such as Gson for the first implementation. The project already targets native-image builds, so avoid reflection-heavy dependencies unless their native-image behavior is well understood.

Using `lsp4j` is possible later, but the first server only needs a compact subset of LSP and can be implemented directly.

## Protocol Scope

Required requests and notifications:

- `initialize`
- `initialized`
- `shutdown`
- `exit`
- `textDocument/didOpen`
- `textDocument/didChange`
- `textDocument/didSave`
- `textDocument/didClose`
- `textDocument/completion`
- `textDocument/hover`
- `textDocument/definition`
- `textDocument/references`
- `textDocument/documentSymbol`
- `textDocument/prepareRename`
- `textDocument/rename`

Advertised capabilities:

```json
{
  "textDocumentSync": {
    "openClose": true,
    "change": 1,
    "save": true
  },
  "completionProvider": {
    "resolveProvider": false,
    "triggerCharacters": ["_", "."]
  },
  "hoverProvider": true,
  "definitionProvider": true,
  "referencesProvider": true,
  "documentSymbolProvider": true,
  "renameProvider": {
    "prepareProvider": true
  }
}
```

Use full-document sync (`change: 1`) initially. Incremental text edits can be added later if large files make full sync too expensive.

## Diagnostics

The language service validates the current in-memory document text and publishes diagnostics after open, change, and save.

Validation path:

1. Build a `SourceFile` from the document URI and text.
2. Tokenize with `Lexer`.
3. Parse with `Parser`.
4. Analyze with `SemanticAnalyzer`.
5. Optionally stop before TMS9900 code generation for normal editor validation.

Catch and map these exception types:

- `LexerException`
- `ParserException`
- `SemanticException`
- `CompilerDiagnosticException`

Mapping rules:

- Use `SourceLocation.source().name()` as diagnostic source context.
- Convert 1-based source line and column to LSP 0-based positions.
- Use `SourceLocation.length()` for the range length.
- Use severity `Error` for compiler diagnostics.
- If a diagnostic has no location, publish a range at the start of the document.

Diagnostic accumulation: `Parser.parseWithRecovery()` uses panic-mode recovery at both declaration and statement levels. On parse error, it records the diagnostic, skips to the next synchronization point (`;` or `}` at statement level; next declaration keyword at top level), and continues. The `ExpanseLanguageService.diagnostics()` method accumulates all diagnostics from lexer (one-at-a-time), parser (multiple, via recovery), and semantic analyzer (fail-fast, first error only) into a single list. This allows the language server to publish multiple diagnostics per document, even with syntax errors in multiple locations.

## Completions

Completion sources include both static items and dynamic semantic index items:

Static items (always available):
- language keywords: `if`, `else`, `while`, `for`, `return`, `break`, `continue`, `switch`, `case`, `default`, `sizeof`, `typedef`, `struct`, `union`, `enum`, `pattern`
- builtin types: `int`, `char`, `bool`, `void`, `double`, `handle`, `funcptr`
- boolean literals: `true`, `false`
- Force Command API functions from `ApiRegistry.symbols()`
- compiler built-ins such as `sams_malloc`, `sams_calloc`, `sams_free`, `cru_set`, `cru_clear`, `cru_test`, `cru_write`, `cru_read`, and `vdp_*`
- builtin constants from `KscanConstants` and `VocabConstants`

Semantic index items (scope-aware, uses `SemanticIndex.completionsAt`):
- user-defined functions
- global variables
- local variables and parameters visible at the cursor position
- user-defined typedefs and enum constants
- aggregate definitions and their members

The `ExpanseLanguageService.completions(text, line, character)` method merges both sources. The context-free `completions()` method returns only static items (for editors that pre-filter client-side).

## Hover

Hover resolves in priority order:

1. If the cursor is over a known Force Command API function, compiler builtin, or builtin constant — show its signature/value from the static `hoverByWord` map.
2. If the cursor is over a user-defined symbol — look it up in the semantic index by name, then by position, and show a fenced type description.

## Semantic Index

The `SemanticIndex` is a standalone class built by walking the analyzed `TranslationUnit` post-analysis. It does not depend on `SemanticAnalyzer` private state.

Current index contents:

- declarations with name, kind (`FUNCTION`, `GLOBAL`, `LOCAL`, `PARAMETER`, `TYPEDEF`, `ENUM_CONSTANT`, `AGGREGATE`, `AGGREGATE_MEMBER`), type/signature string, full range, and selection range
- references with source range and resolved declaration name
- scope ranges (offset-based with brace-matched extents) for local/parameter visibility

Queries supported:

- `declarationAt(position)` — returns the declaration an identifier at the given position refers to (go-to-definition)
- `declarationByName(name)` — finds a declaration by name (hover fallback)
- `completionsAt(position)` — scope-aware completions including visible locals/params
- `documentSymbols()` — top-level declarations for outline view
- `referencesTo(name)` — all references to a given declaration (used by find-references)
- `renameLocations(name)` — declaration + reference ranges for rename workspace edit
- `canRename(position)` — returns `RenameInfo` (name + range) for `prepareRename`

## VS Code Client

The existing extension under `editors/vscode/` should keep its TextMate grammar, snippets, and language configuration. Add an activation script that starts the compiler as an LSP server.

Recommended extension settings:

- `expanse.server.path`: compiler executable path, default `expanse`
- `expanse.server.trace`: optional LSP trace level for debugging

The client starts the server with:

```text
<expanse.server.path> --lsp
```

The server should work for any LSP-capable editor, not just VS Code.

## Testing

Add tests at two levels.

Language-service tests:

- valid source returns no diagnostics
- syntax error returns a parser diagnostic with the expected range
- semantic error returns an undefined-identifier diagnostic with the expected range
- completion includes known FC API functions
- hover returns a known API signature

Protocol/server tests:

- `initialize` returns expected capabilities
- `didOpen` validates and publishes diagnostics
- `didChange` replaces document text and republishes diagnostics
- `didClose` clears diagnostics
- `shutdown` and `exit` follow LSP lifecycle behavior

CLI tests:

- `--lsp` does not require `--output`
- `--lsp` does not print the banner to stdout
- normal compile mode remains unchanged

## Native Image Notes

If the native executable is used as the language server, include any JSON library reflection/resource configuration needed by GraalVM Native Image. The LSP implementation should avoid dynamic classpath scanning, service loading, or reflection-heavy serialization where possible.
