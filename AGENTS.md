# AGENTS.md

## What This Is

Expanse for ForceCommand (`expanse`) — a Java cross-compiler that compiles the Expanse language (`.xfc` files) into native TMS9900 machine code for the TI-99/4A Force Command environment. Outputs a TIFILES `PROGRAM` file loadable on the target.

## JS99'er emulator testing

A global OpenCode skill `js99er` documents the local JS99'er agent bridge for running and debugging ForceCommand/Expanse output. Load it with `@js99er` or the `skill` tool before driving the emulator. It covers screen sampling, keystrokes, CPU/VDP state, settings, breakpoints, console ROM/GROM loading, screenshots, and TIPI files.

Quick start:

```sh
cd /home/matthew/dev/ti994a/js99er-angular && npm run agent-bridge
# open http://localhost:4200/#/?agentBridge=1
node /home/matthew/dev/ti994a/js99er-angular/tools/agent.cjs health
```

Put test files in `~/tipi_disk`; the emulated TIPI sees that tree when the `tipi` setting is `FULL` (or `MOUSE`).

## Developer Commands

```sh
./gradlew test              # Run all tests (JUnit 5 / Jupiter)
./gradlew test --tests '*'  # Run a single test class, e.g. --tests '*LexerTest'
./gradlew classes           # Compile Java sources only (fastest build step)
./gradlew nativeCompile     # Build native executable via GraalVM Native Image
./gradlew assemble          # Alias for nativeCompile (depends on it)
./gradlew compileExamples           # Compile examples/*.xfc -> build/examples/
./gradlew buildVsix                 # Package VS Code extension -> build/vsix/*.vsix (npm required)
./gradlew releaseZip                # Build release zip -> build/distributions/expanse-<version>.zip
```

**Toolchain:** Java 21 (declared in toolchain), Gradle 9.4.1 (wrapper). No standalone Gradle needed.

**Native Image required** for `nativeCompile` / `assemble`. Not needed for `test` or `classes`.

## FC API Signature Management

FC API metadata lives in `src/main/resources/fc_api_signatures.txt`. Each entry
has an ordinal (position in the FC dispatch table), return type, function name,
and parameter types. When the FC API list changes (new function added in fcmd),
regenerate this file from the fcmd repo:

```sh
python3 scripts/generate_fc_api_signatures.py <path-to-fcmd-checkout>
```

The script reads `fc_api.lst` from the fcmd repo for the correct ordinal order,
then cross-references the existing signatures file to preserve type signatures.
Any function missing from the current file is marked `UNSUPPORTED` for manual
completion. Test-only entries (like `eight_args`) that are not in `fc_api.lst`
are preserved automatically.

Expanse must also include definitions of any struct types and constants that
appear as parameters to Force Command API functions, so the compiler knows the
layout of those argument types and the values of those constants. When a new
struct-taking API is added, add the corresponding struct definition to the
Expanse side; likewise define any new constants used as parameters.

The API documentation under `docs/fc-api/` must be kept up to date alongside
any change to `fc_api_signatures.txt` or the struct definitions.

Do NOT edit ordinals by hand — use the script.

## CLI Usage

```sh
expanse <source.xfc> --output <file> [--raw] [--dump <dumpfile>] [--quiet] [--bank <function>:<bankId>]...
expanse --version
expanse --help
```

- `--output <file>` is required. By default writes a TIFILES PROGRAM file.
- `--raw` writes a raw executable image instead of TIFILES.
- `--dump <dumpfile>` writes a disassembly dump for debugging.
- `--bank <function>:<bankId>` forces a function into a specific SAMS bank (repeatable).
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

| Register | Role                                                                |
| -------- | ------------------------------------------------------------------- |
| R9       | Frame pointer                                                       |
| R10      | Stack pointer                                                       |
| R1-R7    | Argument registers (internal calls); FC API imports may also use R8 |
| R1       | 16-bit return value                                                 |
| R11      | Link register (BL calls)                                            |

- `int` is 16-bit signed. `char` is 8-bit. `bool` is 16-bit (0 or 1).
- Pointers are native 16-bit CPU addresses.
- Frame: `0(R9)` = saved caller FP; params at positive offsets; locals follow.
- Startup stub saves/restores R2-R9 + R11 around `main`.

## Language Scope

**Included:** `int`/`char`/`bool`/`void`/`double`, pointers, arrays, string literals, `struct`, `union`, `enum`, `typedef`, `funcptr`, `handle`, `if`/`else`/`while`/`for`/`return`/`break`/`continue`/`switch`/`case`/`default`, unary/binary arithmetic, comparisons, function calls (direct and indirect), compound assignments (`+=`, `-=`, etc.), `&&`/`||`, `++`/`--` (pre/post increment and decrement), `sizeof`, casts, FC API imports (auto-generated, no `extern` keyword needed), `@bank(N)` bank-forcing attribute, `@asm` raw-TMS9900-assembly body attribute (composables in either order), `@gpu` F18A-GPU-assembly body attribute (exclusive with `@bank`/`@asm`; bodies assemble into one GPU blob linked via the extended FC header).

## Test Structure

Tests are per-package under `src/test/java/com/jedimatt42/expanse/`:
- `lexer/LexerTest`, `parser/ParserTest`, `sema/SemanticAnalyzerTest` — front-end stages
- `ir/IrLoweringTest` — AST-to-IR lowering
- `backend/tms9900/Tms9900CodeGeneratorTest`, `Tms9900AssemblerTest`, `AsmTest`, `AsmTextParserTest` — backend
- `pack/ExecutablePackerTest` — image packing
- `cli/CompilerCliTest` — CLI integration
- `CompilerPipelineTest` — end-to-end pipeline

`examples/hello.xfc` is the primary smoke-test source; `examples/asm.xfc` demonstrates `@asm`.

## Key Docs

| File                                | Purpose                                                                      |
| ----------------------------------- | ---------------------------------------------------------------------------- |
| `execplan-compiler.md`              | Living plan, decision log, change log — **source of truth for pending work** |
| `internal-docs/architecture.md`     | Pipeline stages, component responsibilities, host/target boundary            |
| `internal-docs/language-grammar.md` | Full EBNF grammar and semantic rules                                         |
| `internal-docs/tms9900-abi.md`      | ABI baseline — **update before changing calling convention**                 |
| `internal-docs/tms9900.md`          | TMS9900 instruction/encoding reference                                       |

## Gotchas

- `assemble` depends on `nativeCompile` — requires GraalVM Native Image. Use `classes` or `test` if you don't have it.
- FC API metadata comes from `src/main/resources/fc_api_signatures.txt`, not from parsing C headers.
- The retired bytecode/runtime path has been removed. Do not reference `bytecode/` or any VM concepts.
- No linter, formatter, or typecheck tool beyond `javac` — just `./gradlew test` for verification.
- SAMS-aware banked layout (Phase 5) is the default output. Code lives in 8K banks at `0xA000-0xBFFF`, data at `0xC000+`. Cross-bank calls use the FC SAMS trampoline at `>2004`.
- `@gpu` bodies are F18A GPU assembly: comments are `;`-style (NOT `//`), parameter names are
  NOT register aliases (arguments arrive via the `>3F02-0D` mailbox), and CPU global/function
  references are errors; body labels are scoped to their routine (`gpu_add.loop`). Bodies use the F18A
  instruction set (`F18aGpuIsa`, checked against the PICO9918 F18A GPU docs): `RET`/`CALL`/`PUSH`/`POP`/`SLC`
  and `PIX`/`XOP` are valid only in `@gpu`, and `BLWP`/`LWPI`/`STWP`/`LIMI`/`RTWP`/`LDCR`/`STCR`/`CKON`/`CKOF` are rejected there. `CKON`/`CKOF` are rejected in `@asm` too (`Tms9900Isa`). All bodies assemble into one blob (`GpuBlobBuilder`) with an auto
  dispatcher at offset 0; the CPU wrapper calls `f18a_gpu_call` (FC API ordinal 208) and
  returns the GPU status byte. Result-mailbox values are read by `f18a_gpu_call` but not yet
  surfaced to Expanse callers. The blob rides the extended FC header (`>FC03` magic, `FCH_EXT`
  flag), so `--raw` output includes it automatically.
