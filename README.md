# Expanse for ForceCommand

```
███████ ██   ██ ██████   █████  ███    ██ ███████ ███████
██       ██ ██  ██   ██ ██   ██ ████   ██ ██      ██
█████     ███   ██████  ███████ ██ ██  ██ ███████ █████      jedimatt42.com
██       ██ ██  ██      ██   ██ ██  ██ ██      ██ ██
███████ ██   ██ ██      ██   ██ ██   ████ ███████ ███████
```

`expanse` is a cross compiler for the TI-99/4A Force Command environment. It compiles the Expanse for ForceCommand language (`.xfc` sources) into native TMS9900 machine code, packages the result as a Force Command executable image, and emits a TIFILES `PROGRAM` file that can be loaded on the target system.

The current compiler pipeline is:

`source -> lexer -> parser -> semantic analysis -> IR -> TMS9900 code generation -> executable packing -> TIFILES output`

## Build Requirements

- Java 21. The Gradle build declares a Java 21 toolchain.
- GraalVM Native Image if you want to build the native host executable with `nativeCompile`, `assemble`, or `releaseZip`.
- Python 3 (with `pip` and `venv` support) for the Sphinx documentation build used by `renderDocs`, `build`, and `releaseZip`. The build creates a virtualenv under `build/docs/venv/` and installs `docs/requirements.txt` automatically. Network access is needed the first time to download packages.
- Node.js and npm for the VS Code extension build used by `buildVsix`, `build`, and `releaseZip`. The `vscodeNpmInstall` task installs the extension's dependencies (including `@vscode/vsce`) into `editors/vscode/node_modules/` automatically. Network access is needed the first time to download packages.
- No standalone Gradle install is required; the repository includes the Gradle wrapper in `gradlew` and `gradlew.bat`.

## Build

Run the test suite:

```sh
./gradlew test
```

Build the native host compiler executable:

```sh
./gradlew nativeCompile
```

This writes the native executable to:

`build/native/nativeCompile/expanse`

Compile the bundled example sources:

```sh
./gradlew compileExamples
```

This writes sample outputs under:

`build/examples/`

Because `assemble` depends on `nativeCompile`, a full assemble build also requires Native Image support.

Build the release zip (native executable, HTML docs, compiled examples, and the VS Code extension `.vsix`):

```sh
./gradlew releaseZip
```

This writes the release zip to:

`build/distributions/expanse-<version>.zip`

## High-Level Project Layout

| Path                                                    | Purpose                                                                                                                       |
| ------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------- |
| `docs/`                                                 | Programmer documentation, including setup, language reference, API reference, and editor setup.                               |
| `examples/`                                             | Sample `.xfc` source files used for smoke testing and example output generation.                                              |
| `src/main/java/com/jedimatt42/expanse/cli/`             | Command-line entrypoints and argument handling.                                                                               |
| `src/main/java/com/jedimatt42/expanse/lexer/`           | Source loading, tokenization, and lexer diagnostics.                                                                          |
| `src/main/java/com/jedimatt42/expanse/lsp/`             | Language Server Protocol support for editor integrations.                                                                     |
| `src/main/java/com/jedimatt42/expanse/parser/`          | Recursive-descent parsing and parser diagnostics.                                                                             |
| `src/main/java/com/jedimatt42/expanse/ast/`             | Abstract syntax tree nodes for declarations, statements, and expressions.                                                     |
| `src/main/java/com/jedimatt42/expanse/sema/`            | Semantic analysis, type checking, and scope validation.                                                                       |
| `src/main/java/com/jedimatt42/expanse/ir/`              | Machine-neutral intermediate representation.                                                                                  |
| `src/main/java/com/jedimatt42/expanse/backend/tms9900/` | Native TMS9900 code generation, assembly modeling, and module dumping.                                                        |
| `src/main/java/com/jedimatt42/expanse/api/`             | Force Command API symbol metadata used during native packaging.                                                               |
| `src/main/java/com/jedimatt42/expanse/pack/`            | Executable image construction and Force Command packing.                                                                      |
| `src/main/java/com/jedimatt42/expanse/tifiles/`         | TIFILES `PROGRAM` file encoding.                                                                                              |
| `src/test/java/com/jedimatt42/expanse/`                 | Unit and pipeline tests across the compiler stages.                                                                           |
| `build.gradle`                                          | Gradle build definition, native-image configuration, and example compile tasks.                                               |
| `execplan-compiler.md`                                  | Working implementation plan and decision log for the project.                                                                 |
| `editors/vscode/`                                       | [VS Code extension](editors/vscode/README.md) for syntax highlighting, snippets, language configuration, and LSP integration. |

## Programmer Documentation

The language and API reference is in `docs/` as Markdown source files. Build
the HTML output with:

```sh
./gradlew renderDocs         # HTML site → build/docs/html/
```

The Sphinx-based build creates a Python virtualenv under `build/docs/venv/` and
installs dependencies automatically (Python 3 and pip are required on the host).

### Online Pages

- [`docs/getting-started.md`](docs/getting-started.md): Compiler setup, first program, CLI usage.
- [`docs/language-reference.md`](docs/language-reference.md): Lexical structure, type system, expressions, statements.
- [`docs/data-and-memory.md`](docs/data-and-memory.md): Types, arrays, pointers, structs/unions, handles, funcptr, sizeof, casts.
- [`docs/force-command-api.md`](docs/force-command-api.md): All FC API functions, call conventions, predefined struct types.
- [`docs/speech-vocabulary.md`](docs/speech-vocabulary.md): Predefined `VOCAB_*` constants for the speech synthesizer.
- [`docs/vscode.md`](docs/vscode.md): VS Code extension setup and language-server usage.

Internal design documentation is maintained in `internal-docs/`.

## Related Project Notes

- [`execplan-compiler.md`](execplan-compiler.md): Ongoing design notes, decisions, and change history.
- [`editors/vscode/README.md`](editors/vscode/README.md): VS Code extension setup, LSP integration, packaging notes, and snippet generation.
