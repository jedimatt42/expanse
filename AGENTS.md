# AGENTS.md

## What This Is

Expanse for ForceCommand (`expanse`) — a Java cross-compiler that compiles the Expanse language (`.xfc` files) into native TMS9900 machine code for the TI-99/4A Force Command environment. Outputs a TIFILES `PROGRAM` file loadable on the target.

## Developer Commands

```sh
./gradlew test              # Run all tests (JUnit 5 / Jupiter)
./gradlew test --tests '*'  # Run a single test class, e.g. --tests '*LexerTest'
./gradlew classes           # Compile Java sources only (fastest build step)
./gradlew nativeCompile     # Build native executable via GraalVM Native Image
./gradlew assemble          # Alias for nativeCompile (depends on it)
./gradlew compileExamples           # Compile examples/*.xfc -> build/examples/
./gradlew compileExampleCrossbankForce  # Compile crossbank.xfc with helper forced to bank 1
```

**Toolchain:** Java 21 (declared in toolchain), Gradle 9.4.1 (wrapper). No standalone Gradle needed.

**Native Image required** for `nativeCompile` / `assemble`. Not needed for `test` or `classes`.

## CLI Usage

```sh
expanse compile <source.xfc> <output-program> [output-bin] [--bank <function>:<bankId>]...
expanse dump-module <source.xfc> [--bank <function>:<bankId>]...
```

- `compile` writes a TIFILES PROGRAM file and a raw `.bin` executable image.
- `dump-module` prints the native TMS9900 module (functions, imports, code) to stdout — use for debugging backend output.
- `--bank` forces a function into a specific SAMS bank (repeatable).
- Entry point: `com.jedimatt42.expanse.Main`

## Compiler Pipeline

`source -> lexer -> parser -> semantic analysis -> IR -> TMS9900 lowering -> code gen -> executable packer -> TIFILES writer`

Key package boundaries:
- `cli/` — CLI entry, argument parsing
- `lexer/` — tokenization
- `parser/` — recursive-descent + Pratt parsing
- `ast/` — AST nodes
- `sema/` — semantic analysis, type checking, scope
- `ir/` — machine-neutral IR (`ModuleIr` is the front-end/back-end handoff)
- `backend/tms9900/` — TMS9900 lowering, instruction encoding, code generation
- `pack/` — Force Command executable image packing
- `tifiles/` — TIFILES PROGRAM file encoding
- `api/` — FC API symbol metadata (from `src/main/resources/fc_api_signatures.txt`)

## ABI Quick Reference (v1)

| Register | Role |
|----------|------|
| R8 | Frame pointer |
| R10 | Stack pointer |
| R1-R7 | Argument registers (internal calls); FC API imports may also use R8 |
| R1 | 16-bit return value |
| R11 | Link register (BL calls) |

- `int` is 16-bit signed. `char` is 8-bit. `bool` is 16-bit (0 or 1).
- Pointers are native 16-bit CPU addresses.
- Frame: `0(R8)` = saved caller FP; params at positive offsets; locals follow.
- Startup stub saves/restores R2-R9 + R11 around `main`.

## Language v1 Scope

**Included:** `int`/`char`/`bool`/`void`, pointers, arrays, string literals, `if`/`else`/`while`/`for`/`return`/`break`/`continue`, unary/binary arithmetic, comparisons, function calls, `extern` for FC APIs, compound assignments (`+=`, `-=`, etc.), `&&`/`||`, `++`/`--` (pre/post increment and decrement).

**Deferred:** `struct`/`union`/`enum`/`typedef`, `switch`, `goto`, function pointers, variadic functions, floating point, preprocessor, casts.

## Test Structure

Tests are per-package under `src/test/java/com/jedimatt42/expanse/`:
- `lexer/LexerTest`, `parser/ParserTest`, `sema/SemanticAnalyzerTest` — front-end stages
- `ir/IrLoweringTest` — AST-to-IR lowering
- `backend/tms9900/Tms9900CodeGeneratorTest`, `Tms9900AssemblerTest`, `AsmTest` — backend
- `pack/ExecutablePackerTest` — image packing
- `cli/CompilerCliTest` — CLI integration
- `CompilerPipelineTest` — end-to-end pipeline

`examples/hello.xfc` is the primary smoke-test source.

## Key Docs

| File | Purpose |
|------|---------|
| `execplan-compiler.md` | Living plan, decision log, change log — **source of truth for pending work** |
| `docs/architecture.md` | Pipeline stages, component responsibilities, host/target boundary |
| `docs/language-grammar.md` | Full EBNF grammar and semantic rules |
| `docs/tms9900-abi.md` | ABI baseline — **update before changing calling convention** |
| `docs/tms9900.md` | TMS9900 instruction/encoding reference |

## Gotchas

- `assemble` depends on `nativeCompile` — requires GraalVM Native Image. Use `classes` or `test` if you don't have it.
- FC API metadata comes from `src/main/resources/fc_api_signatures.txt`, not from parsing C headers.
- The retired bytecode/runtime path has been removed. Do not reference `bytecode/` or any VM concepts.
- No linter, formatter, or typecheck tool beyond `javac` — just `./gradlew test` for verification.
- SAMS-aware banked layout (Phase 5) is the default output. Code lives in 8K banks at `0xA000-0xBFFF`, data at `0xC000+`. Cross-bank calls use the FC SAMS trampoline at `>2004`.
