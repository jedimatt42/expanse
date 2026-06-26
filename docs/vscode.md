# VS Code And Language Server

Expanse includes a VS Code extension for `.xfc` files and the compiler provides a Language Server Protocol mode for live editor feedback.

## Features

The VS Code extension provides:

- syntax highlighting for Expanse source files
- language configuration for comments, brackets, auto-closing pairs, indentation, and folding
- snippets for language constructs and Force Command API calls

With a language-server client enabled, editors can also provide:

- compiler diagnostics while editing
- completions for keywords, builtin types, compiler built-ins, Force Command API functions, and predefined constants
- hover text for Force Command API and builtin function signatures

Initial language-server diagnostics are expected to report the first compiler error found in the current document. Multi-error recovery, local-symbol hover, and go-to-definition are follow-up features.

## Install The Compiler

The language server uses the same `expanse` executable as the command-line compiler. Put the compiler somewhere in your `PATH`, or configure the VS Code extension to point at the executable directly.

Check that VS Code will be able to launch it:

```sh
expanse --version
```

Language-server mode is available as:

```sh
expanse --lsp
```

This mode speaks LSP over stdio. It does not compile binaries, does not write dumps, and does not require `--output`.

## Install The VS Code Extension

From a local checkout, install the extension by copying it into your VS Code extensions directory:

```sh
cp -r editors/vscode ~/.vscode/extensions/jedimatt42.expanse-language-0.1.0
```

Or package and install a VSIX:

```sh
npm install -g @vscode/vsce
cd editors/vscode
vsce package
code --install-extension expanse-language-0.1.0.vsix
```

Restart VS Code after installing or updating the extension.

## Configure The Language Server

The VS Code extension provides these settings:

| Setting | Default | Description |
|---------|---------|-------------|
| `expanse.server.path` | `expanse` | Path to the compiler executable used for `expanse --lsp`. |
| `expanse.server.trace` | `off` | Optional LSP trace/log setting for debugging server communication. |

Example workspace settings:

```json
{
  "expanse.server.path": "/home/user/bin/expanse",
  "expanse.server.trace": "off"
}
```

If `expanse.server.path` is left as `expanse`, VS Code must be launched with a `PATH` that can find the compiler.

## Editing Workflow

1. Open a folder containing `.xfc` files.
2. Open an Expanse source file.
3. The extension activates for the `expanse` language.
4. The VS Code language client starts `expanse --lsp`.
5. Diagnostics appear in the editor and Problems panel as the file changes.
6. Completion and hover use compiler-provided language and Force Command API metadata.

Batch compilation is unchanged:

```sh
expanse hello.xfc --output HELLO
```

Use normal compile mode when you want a TIFILES `PROGRAM`, raw executable image, or dump file. Use language-server mode only through the editor integration or another LSP client.

## Troubleshooting

- If no diagnostics appear, confirm the extension is installed and the file has the `.xfc` extension.
- If the server fails to start, check `expanse.server.path` and run `expanse --version` from the same environment used to launch VS Code.
- If completions show but diagnostics do not, check the VS Code Output panel for the Expanse language server logs.
- If stdout contains the compiler banner in language-server mode, that is a server bug. LSP mode must reserve stdout for protocol messages only.
