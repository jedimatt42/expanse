# Compiler Plan

## Goal

Build a portable Java cross compiler for the TI-99/4A that emits Force Command compatible executables, targets SAMS memory, and initially runs programs through a bundled bytecode interpreter.

## Confirmed Decisions

- The compiler itself should be written in Java.
- The project should use Gradle with the Groovy DSL.
- Version 1 should target a minimal C subset.
- Version 1 should emit a directly loadable FIAD/TIFILES PROGRAM file.
- Version 1 may assume SAMS is present.
- Version 1 should bundle the interpreter inside the executable.
- Later we may move the interpreter into an `fcmd` ROM bank without changing the source language or module format.

## Current Status

- Repository bootstrap is complete.
- Gradle Groovy build files and Gradle wrapper are present.
- Java 17 and Gradle are installed locally through SDKMAN on this machine.
- Grammar and bytecode specification documents exist under `docs/`.
- Architecture documentation exists under `docs/`.
- Core compiler packages are scaffolded.
- The lexer is implemented for the version 1 token set and covered by focused unit tests.
- The parser is implemented for the current version 1 subset and covered by focused unit tests.
- The semantic analyzer is implemented for symbol resolution, scoping, basic type checking, and control-flow validation.
- The compiler-oriented IR and AST-to-IR lowering are implemented and covered by focused unit tests.
- The bytecode generator is implemented and produces a structured pre-serialization bytecode module with functions, imports, globals, literals, and resolved control-flow instructions.
- Bytecode serialization is implemented and produces a VM module binary with header, function/import/global tables, code bytes, and literal data.
- Force Command executable-image packing, runtime payload embedding, and TIFILES PROGRAM wrapping are implemented and covered by focused unit tests.
- A first assembled TI bytecode interpreter runtime is implemented, built with `xas99`, bundled into the Java project, and used by the default executable packer.
- The CLI now compiles source files end to end into both a raw FC image and a TIFILES PROGRAM file.
- A minimal hello-world sample source exists under `examples/hello.tc` and compiles successfully through the CLI.
- The repository build has been verified with `./gradlew test`.

## Working Agreement

- Keep this document current as the implementation changes.
- Record architecture and process decisions in the decision log before or alongside code changes that depend on them.
- Record notable repository changes in the change log with a short explanation of why each change was made.

## Decision Log

### 2026-04-18

- Use Java for the host compiler so the toolchain stays portable across development environments.
- Use Gradle with the Groovy DSL for the Java project definition to keep the initial bootstrap simple.
- Target a minimal C-like language subset for version 1 instead of broader C compatibility.
- Emit a directly loadable FIAD/TIFILES PROGRAM file in version 1 rather than requiring an external packer.
- Use a bundled bytecode interpreter in the generated executable for version 1.
- Use a stack-based VM first because it keeps both the compiler backend and the TI runtime smaller and easier to debug.
- Treat `execplan-compiler.md` as the living plan, decision log, and change log for the project.
- Use SDKMAN-managed Java and Gradle locally, but also commit the Gradle wrapper so builds remain reproducible without relying on host setup.
- Scaffold the Java source tree around the planned host pipeline: CLI, lexer, parser, AST, semantic analysis, IR, bytecode, API metadata, executable packing, and TIFILES writing.
- Keep the version 1 lexer intentionally simple: skip whitespace and comments, preserve raw lexeme text, and classify punctuation/operators under a generic `SYMBOL` token type.
- Have lexer failures throw a lexer-specific exception for now instead of introducing a broader diagnostics pipeline before the parser exists.
- Use a recursive-descent parser over the current lexer token stream, with dedicated AST nodes for declarations, statements, expressions, and initializers.
- Allow `extern` on function declarations as well as variable declarations, since Force Command API bindings need source-level extern function prototypes.
- Preserve declarator-list commas by parsing scalar initializers with assignment-expression precedence instead of full comma-expression parsing in `=` initializers.
- Make semantic analysis a distinct phase before IR generation, responsible for symbol collection, scope checking, control-flow validation, lvalue checks, and a minimal compatibility model for numeric and pointer types.
- Keep the first semantic type system intentionally small: base type name, pointer depth, and array extents are enough for current parser output and bytecode planning.
- Keep the first IR structured rather than flattened into jumps or bytecode too early, so semantic validation and bytecode generation stay decoupled.
- Keep the IR type and node model nested under `ModuleIr` for now to reduce file count while the design is still moving quickly.
- Have semantic analysis return lowered IR as its public result for now, while still keeping semantic checking and IR lowering as separate internal phases.
- Make the first bytecode-generation pass produce a symbolic module representation rather than final serialized bytes, so branch resolution, import binding, and literal pooling can be tested independently of the final binary encoder.
- Allow the bytecode model to include `ADDR_LOCAL` and `ADDR_ARG` operations even though the current spec document focuses on the serialized VM contract; local/parameter address-taking is required for `&` and array decay in the source language.
- For now, treat bytecode local counts and eval-stack counts as generator metadata for the structured module, with final packed-frame sizing to be refined when the interpreter and serializer are implemented.
- Extend the serialized VM module header to include global count and global table offset, because the runtime needs global metadata and initializer payloads in addition to code/import information.
- Serialize the literal section as a null-terminated byte string table used for both program string literals and metadata names referenced by import/global tables.
- Let the serializer rewrite symbolic bytecode operands into serialized offsets: global IDs become global-data offsets, literal IDs become literal-section offsets, and branch instruction deltas become relative byte offsets.
- Encode the outer Force Command executable header as four big-endian 16-bit words, matching how `fcmd` reads the header directly on the TMS9900 side.
- Use a bundled assembled TI runtime by default, and keep the old placeholder runtime only as a fallback if the bundled resource is unavailable.
- Pad embedded SAMS runtimes up to `samsPageCount * 4096` bytes before appending the VM module, so the runtime region has a stable banked layout.
- Emit TIFILES PROGRAM headers with a program flag byte of `0x01`, big-endian sector count, little-endian level-3 record count, a 10-character uppercase TI filename field, and a body padded to full 256-byte sectors.
- Resolve FC API imports from a bundled copy of `fc_api.lst`, and accept both bare API names like `tputs` and source-level names like `fc_tputs`.
- Build the first interpreter runtime as a bank-0 resident TMS9900 assembly payload at `0xA008`, bundled as `src/main/resources/runtime/ti99/runtime.bin`.
- Keep the first interpreter intentionally limited: it supports the currently useful opcode subset for literals, locals/args/globals, branches, calls/import calls, returns, indexing, and simple integer comparisons/arithmetic, but it traps unsupported opcodes.
- Implement first-pass VM pointers as direct CPU addresses into the current runtime/global/literal memory view instead of the full logical-pointer paging model; this is enough for the initial interpreter slice but not the final SAMS-aware design.
- Correct the SAMS banked-runtime capacity rule so the first `header.sams` pages include the 8-byte FC executable header; the runtime payload itself therefore gets `samsPageCount * 4096 - 8` bytes in the banked region.
- The first interpreter slice does not yet page VM code/literals through SAMS windows. It assumes the serialized VM module is reachable in the fixed `0xC000` region loaded by `fcmd`.
- Keep the first CLI intentionally small: a single `compile` command is enough for now, and it should emit both the directly loadable TIFILES program and the raw FC image for debugging.
- Treat `examples/hello.tc` as the first end-to-end smoke sample for the compiler/runtime path.

## Change Log

### 2026-04-18

- Added `execplan-compiler.md` to capture the initial architecture, target ABI, runtime strategy, milestones, and risks.
Reason: the compiler design depends on Force Command loader constraints and SAMS paging behavior, so the project needed a concrete written baseline.

- Added `docs/language-grammar.md`.
Reason: the language subset needs a stable grammar contract before parser work begins.

- Added `docs/bytecode-spec.md`.
Reason: the VM/runtime boundary needs a stable bytecode contract before either the Java backend or TI interpreter is implemented.

- Added `build.gradle` and `settings.gradle`.
Reason: the repository needed a real Java build definition before code scaffolding could proceed.

- Added `src/main/java/com/ti994a/compiler/Main.java` and the first application bootstrap.
Reason: the Gradle application plugin needs a valid entry point and the project needed a minimal executable baseline.

- Installed SDKMAN, Temurin Java 17, and Gradle 9.4.1 on the local machine.
Reason: the workspace initially had no Java or Gradle installation, so the project could not be built or verified.

- Added the Gradle wrapper: `gradlew`, `gradlew.bat`, and `gradle/wrapper/*`.
Reason: wrapper scripts make the build reproducible and avoid depending on a preinstalled Gradle binary.

- Added `.gitignore` for Gradle build output.
Reason: generated files in `.gradle/` and `build/` should not become part of the tracked project state.

- Added placeholder package scaffolding under `src/main/java/com/ti994a/compiler/` for `cli`, `lexer`, `parser`, `ast`, `sema`, `ir`, `bytecode`, `api`, `pack`, `tifiles`, and `util`.
Reason: the repository needed concrete package entry points matching the planned compiler pipeline so implementation can now proceed incrementally.

- Verified the bootstrap with `./gradlew test`.
Reason: the wrapper and the initial source tree needed to be proven buildable before moving on to real compiler implementation.

- Implemented `Lexer` and `LexerException` in `src/main/java/com/ti994a/compiler/lexer/`.
Reason: the compiler now needs a real tokenizer before parser work can start.

- Added `src/test/java/com/ti994a/compiler/lexer/LexerTest.java`.
Reason: the lexer needed executable coverage for the first supported token shapes, comment skipping, and failure cases.

- Updated `build.gradle` to include `testRuntimeOnly 'org.junit.platform:junit-platform-launcher'`.
Reason: Gradle 9.4.1 required the launcher on the test runtime classpath for the JUnit 5 test task to start correctly in this project.

- Verified the lexer implementation with `./gradlew test`.
Reason: the lexer and its tests needed to be confirmed buildable and passing before moving on to parser work.

- Added `docs/architecture.md` with pipeline and runtime relationship diagrams.
Reason: the project needed one place that shows how the lexer, parser, semantic analysis, bytecode generation, linking/packing, and TIFILES output fit together.

- Expanded the AST under `src/main/java/com/ti994a/compiler/ast/` to represent declarations, statements, expressions, declarators, parameters, and initializers.
Reason: the parser needed a real syntax tree contract instead of placeholder declaration names.

- Implemented `Parser` and `ParserException` in `src/main/java/com/ti994a/compiler/parser/`.
Reason: the compiler needed to turn lexer output into a structured translation unit before semantic analysis can begin.

- Added `src/test/java/com/ti994a/compiler/parser/ParserTest.java`.
Reason: the parser needed focused coverage for declaration parsing, nested statement parsing, expression precedence, and one explicit failure case.

- Tightened initializer parsing so declaration-list commas are not absorbed into scalar initializers.
Reason: `int a = 1, b;` must parse as two declarators, not one declarator initialized with a comma expression.

- Verified the parser implementation with `./gradlew test`.
Reason: the parser, AST, and supporting tests needed to be proven stable before moving on to semantic analysis.

- Replaced the semantic-analysis placeholder with a real `SemanticAnalyzer` and added `SemanticException`.
Reason: the compiler needed an actual validation pass before IR and bytecode generation can be built safely on top of parsed syntax.

- Updated `ModuleIr` to return a simple validated module summary of function and global names.
Reason: the old declaration-count placeholder was no longer useful once semantic analysis started producing real validated module structure.

- Added `src/test/java/com/ti994a/compiler/sema/SemanticAnalyzerTest.java`.
Reason: semantic analysis needed focused coverage for name resolution, loop control rules, void-type rejection, argument-count validation, assignment target checks, and return-value rules.

- Verified the semantic analyzer with `./gradlew test`.
Reason: the new semantic pass changes the compiler contract materially and needed to be proven stable before IR work begins.

- Replaced the placeholder `ModuleIr` with a structured compiler IR for functions, globals, statements, expressions, initializers, and references.
Reason: the bytecode generator needs a compiler-oriented handoff model that is more precise than the AST and more stable than raw parser output.

- Added `src/main/java/com/ti994a/compiler/ir/IrLowerer.java`.
Reason: lowering needed to be its own implementation step so semantic analysis and bytecode generation remain separated by a clear intermediate representation.

- Updated `SemanticAnalyzer` to return lowered IR after successful validation.
Reason: the compiler currently has no later orchestration layer, so semantic analysis is the natural place to hand back the first validated IR module.

- Added `src/test/java/com/ti994a/compiler/ir/IrLoweringTest.java`.
Reason: IR lowering needed direct structural coverage so the next bytecode stage can rely on a tested input contract.

- Verified IR lowering with `./gradlew test`.
Reason: the new IR model changes the compiler handoff boundary and needed to be proven stable before bytecode generation work begins.

- Replaced the placeholder bytecode model with a structured `BytecodeModule` that carries functions, imports, globals, string literals, and instructions.
Reason: the next stages need a real bytecode contract, not just a list of opcode names.

- Expanded `Opcode` to cover the currently generated subset, including address operations for locals, parameters, globals, and literals.
Reason: the source language already needs address-taking and array decay, so the bytecode layer needs matching operations.

- Added `src/main/java/com/ti994a/compiler/bytecode/BytecodeGenerator.java`.
Reason: the compiler needed a real IR-to-bytecode lowering stage before executable packing can become meaningful.

- Updated `ExecutablePacker` to use bytecode instruction counts instead of the deleted placeholder opcode list.
Reason: the old packer still referenced the removed placeholder bytecode structure.

- Added `src/test/java/com/ti994a/compiler/bytecode/BytecodeGeneratorTest.java`.
Reason: bytecode generation needed direct coverage for import binding, globals, locals, literal pooling, and control-flow emission.

- Verified bytecode generation with `./gradlew test`.
Reason: the bytecode stage changes the compiler output boundary materially and needed to be proven stable before executable serialization work begins.

- Added `src/main/java/com/ti994a/compiler/bytecode/BytecodeSerializer.java`.
Reason: the structured bytecode module needed a real binary encoder before the executable packer can produce meaningful output.

- Updated `ExecutablePacker` to serialize `BytecodeModule` instances instead of returning a placeholder byte array.
Reason: packing now has a real serialized VM module to embed.

- Added `src/test/java/com/ti994a/compiler/bytecode/BytecodeSerializerTest.java`.
Reason: serialization needed direct coverage for header layout, section offsets, global initializer encoding, operand rewriting, and packer delegation.

- Updated `docs/bytecode-spec.md` to describe the serialized header, global table, initializer encoding, local/argument address operations, and literal section rules.
Reason: the serializer implementation introduced concrete binary layout decisions that must be documented for the future interpreter and loader work.

- Verified bytecode serialization with `./gradlew test`.
Reason: the serializer and packer change the compiler's binary output contract and needed to be proven stable before executable image work continues.

- Added `src/main/java/com/ti994a/compiler/pack/RuntimeImage.java`.
Reason: the executable packer needed an explicit description of the embedded TI runtime payload, SAMS page budget, entry offset, and screen-safety flag.

- Updated `ExecutablePacker` to build real Force Command executable images and to offer TIFILES PROGRAM wrapping.
Reason: outer executable packaging is now the next binary contract after VM module serialization.

- Implemented real `TiFilesWriter` output instead of returning the raw payload unchanged.
Reason: the compiler must now produce directly loadable TIFILES PROGRAM files rather than only raw executable images.

- Added `src/test/java/com/ti994a/compiler/pack/ExecutablePackerTest.java`.
Reason: FC header encoding, runtime padding, and TIFILES wrapping needed direct structural coverage.

- Updated `BytecodeSerializerTest` to validate packer integration against the new outer executable contract.
Reason: the packer no longer returns the raw VM module bytes, so the integration assertion had to move up one level.

- Verified Force Command image packing and TIFILES wrapping with `./gradlew test`.
Reason: the final packaging path now spans multiple binary layers and needed to be proven stable before CLI/output workflow work continues.

- Added `runtime/ti99/interpreter.asm` and `runtime/ti99/build-runtime.sh`.
Reason: the project needed a real TI-target interpreter payload and a reproducible way to build it with the available `xas99` assembler.

- Built and bundled the first interpreter binary at `src/main/resources/runtime/ti99/runtime.bin`.
Reason: the default executable packer now needs an actual runtime image to embed instead of the old placeholder payload.

- Updated `RuntimeImage` and `ExecutablePacker` to load the bundled runtime and to account for the FC header occupying part of the SAMS banked region.
Reason: the previous packer layout gave the runtime 8 bytes too much and would have misaligned the appended VM module with the `fcmd` loader's `0xC000` boundary.

- Updated `ApiRegistry` and `BytecodeGenerator` to emit real FC API ordinals for import calls.
Reason: the interpreter cannot dispatch `CALL_IMPORT` correctly if the import table only contains placeholder ordinals.

- Added runtime and import integration assertions to the Java test suite.
Reason: interpreter embedding now affects the default packaging path and import call ABI, so both needed automated coverage.

- Verified the interpreter build and integration with `xas99` plus `./gradlew test`.
Reason: the interpreter work now spans native assembly output, Java resource embedding, import ABI resolution, and executable packaging.

- Added `src/main/java/com/ti994a/compiler/CompilerPipeline.java` and replaced the CLI bootstrap with a real `compile` command.
Reason: the project needed an end-to-end host-side entry point that exercises the implemented compiler phases and produces actual output files.

- Added `examples/hello.tc`.
Reason: the repository needed a minimal source-level smoke test that uses the current runtime and FC API import path.

- Added `CompilerPipelineTest` and `CompilerCliTest`.
Reason: the end-to-end compile path and file-writing CLI behavior needed direct automated coverage.

- Verified the new compile workflow with `./gradlew run --args='compile examples/hello.tc build/out/HELLO build/out/HELLO.bin'`.
Reason: this is the closest end-to-end validation available in the current environment short of actually loading the generated program under a TI emulator or on hardware.

- Added opcode-level and helper-level comments to `runtime/ti99/interpreter.asm`.
Reason: the first interpreter slice is now substantial enough that debugging and extending it will be much easier if each handler documents its bytecode value, stack effect, and side effects directly in the assembly source.

- Added a second documentation pass to `runtime/ti99/interpreter.asm` covering frame layout, call/return flow, and import-call register mapping.
Reason: debugging the interpreter now depends as much on understanding frame memory layout and FC API call ABI as it does on understanding individual opcode handlers.

## Facts From Existing `fcmd`

### Executable ABI

Force Command executable images begin at `0xA000` with a 4-word header:

- `0xA000`: `0xFCFC` magic
- `0xA002`: SAMS page count
- `0xA004`: screen-safe flag
- `0xA006`: entry address

Relevant files:

- `../fcmd/b11_handleExecutable.c`
- `../fcmd/example/gcc/hello/_header.asm`
- `../fcmd/example/gcc/samshello/_header.asm`

### Loader Behavior

Flat executable:

- `header.sams == 0`
- Loaded contiguously into `0xA000-0xFFFF`
- Truncated at 24K by the current loader

SAMS executable:

- `header.sams != 0`
- Requires SAMS
- First `header.sams` pages are banked code pages for `0xA000-0xBFFF`
- Remaining file content is loaded into `0xC000-0xFFFF` and extra SAMS pages

Relevant files:

- `../fcmd/b11_handleExecutable.c`
- `../fcmd/example/gcc/samshello/linkfile`
- `../fcmd/example/gcc/samshello/README.md`

### Memory Already Reserved By Force Command

Do not use `0x2000-0x3FFF` as general program RAM.

Important runtime ABI locations:

- `0x2000`: FC API dispatcher pointer
- `0x2002`: FC SAMS trampoline data pointer
- `0x2004`: FC SAMS trampoline entry
- `0x2008-0x202C`: GCC runtime branch stubs
- `0xA006`: entry vector used by `bk_runExecutable`

Relevant files:

- `../fcmd/example/gcc/fcsdk/fc_api.h`
- `../fcmd/example/gcc/fcsdk/fc.ld`
- `../fcmd/b0_runext.c`
- `../fcmd/b0_fc_api.c`
- `../fcmd/api_data.c`

### SAMS Model

SAMS maps 4K pages into:

- `0x2000-0x3FFF`
- `0xA000-0xFFFF`

Your current code uses the upper mapping for process execution and banked code. The banked function trampoline treats one logical code bank as 8K, backed by two 4K SAMS pages.

Relevant files:

- `../fcmd/b0_sams.c`
- `../fcmd/b0_sams.h`
- `../fcmd/b0_sams_tramp.asm`
- `../fcmd/example/gcc/samshello/README.md`

## Recommended Overall Architecture

Split the project into three parts:

- Java host compiler
- TI-target VM runtime/interpreter
- executable packer/TIFILES writer

### Why This Split

- The compiler stays portable and self-contained in Java.
- The TI-specific complexity is isolated in the VM runtime.
- We can later replace the bundled interpreter with an `fcmd` ROM-resident interpreter while keeping the Java front-end and bytecode format stable.

## Recommended v1 Runtime Layout

Use a SAMS executable from day one.

Initial runtime budget:

- `header.sams = 4`
- This gives 2 logical 8K code banks for the interpreter
- Bank 0 contains header and entry point
- Bank 1 is available for cold paths, API marshalling, or debug helpers

Recommended process memory layout:

```text
0x2000-0x3FFF  FC runtime, native stack, reserved
0x4000-0x5FFF  DSR / SAMS mapper registers
0x6000-0x7FFF  cartridge ROM window
0x8000-0x9FFF  VDP, GROM, scratchpad, devices
0xA000-0xBFFF  interpreter code banks
0xC000-0xDFFF  fixed VM runtime state
0xE000-0xFFFF  remappable VM page cache windows
```

Recommended use of upper RAM:

- `0xC000-0xDFFF`: fixed runtime data
- `0xE000-0xFFFF`: two 4K cache windows for paged bytecode and paged data
- extra SAMS pages beyond the fixed area hold bytecode pages, globals, literals, and heap pages

This avoids banking out the interpreter while still allowing large bytecode/data spaces.

## VM Strategy

### Recommended VM Style

Use a stack-based bytecode VM first.

Reasons:

- simplest compiler backend
- simplest interpreter bring-up
- easiest to debug
- easiest to keep small in code size

A register VM can be revisited later if profiling proves dispatch cost is too high.

### Core VM Model

- 16-bit `int`
- 8-bit `char`
- 16-bit `bool`
- 32-bit pointers in the language/runtime
- pointers are logical VM addresses, not native TMS9900 CPU pointers
- code space and data space are VM-managed and paged through SAMS

This is still valid for a C-like language because pointer size is implementation-defined.

### Core Bytecode Categories

- constants
- arithmetic
- comparisons
- branches
- local/global loads and stores
- indirect loads and stores
- pointer arithmetic
- function calls
- returns
- API calls
- memory copy/fill helpers

### Function Model

Each compiled function gets metadata:

- argument count
- local count
- max eval stack
- code offset
- flags

The VM runtime maintains:

- call frame stack
- eval stack
- current bytecode PC
- current page mappings
- small scratch area for API marshalling

## Language v1

### Included In v1

- file-scope functions
- file-scope globals
- `int`, `char`, `void`, `bool`
- pointer types
- arrays
- string literals
- `if`, `else`, `while`, `for`, `return`
- unary and binary arithmetic
- comparisons
- function calls
- `extern` declarations for FC APIs

### Explicitly Deferred From v1

- preprocessor macros
- variadic functions
- function pointers
- `struct` and `union`
- floating point
- bitfields
- `switch`
- `goto`
- recursion if runtime stack budget becomes a problem
- full C compatibility

### Recommended Source Entry Model

Use source-level:

```c
int main(char* args)
```

The native executable entry remains `fc_main` in the bundled runtime. The runtime invokes VM function `main`.

This keeps source code cleaner and decouples the language from the Force Command ABI.

## FC API Integration

Do not try to parse `../fcmd/example/gcc/fcsdk/fc_api.h` in v1.

Instead:

- treat `../fcmd/fc_api.lst` as the source of truth
- generate a compiler-side API spec from that list
- generate Java metadata for API names, ordinals, and signatures
- encode API calls in bytecode by ordinal

Why:

- `fc_api.h` is macro-heavy and tied to the GCC/native model
- `fc_api.lst` is much easier to consume
- your own `makeapi.py` already treats the list order as the ABI source

### API Coverage Plan

v1 supports first:

- terminal output
- string functions
- numeric conversion helpers
- environment variable helpers
- `exec`
- simple SAMS info/allocation calls if needed by runtime internals

Later add:

- file APIs
- directory APIs
- socket/TIPI APIs
- struct-heavy APIs

### Pointer Marshalling Rule

For API calls with pointer arguments:

- if the VM pointer is already mapped in a cache window, pass the native address directly
- otherwise map the required page into a cache window
- if the argument spans a page boundary or must remain stable across nested work, copy into a fixed scratch buffer before the call

This is the main reason the VM should own pointer semantics.

## Executable Format Produced By The Compiler

The compiler should emit one TIFILES PROGRAM file containing:

- FC header
- interpreter code banks
- VM module blob

### FC Header

- magic = `0xFCFC`
- sams page count = interpreter code page count
- screen-safe flag = `0xFCFC` initially
- entry = native runtime entry in bank 0

### VM Module Blob

Immediately after the interpreter banks, place a VM-specific module header and payload.

Recommended VM module header fields:

- VM magic
- VM version
- target ABI version
- required FC API table version/hash
- bytecode offset
- bytecode length
- literal/rodata offset
- global data size
- heap reservation hint
- function table offset/count
- import table offset/count
- entry function id

This lets us keep the outer FC executable format stable while evolving the inner VM format.

## Direct TIFILES / FIAD Output

v1 should write a 128-byte TIFILES header in Java.

For PROGRAM files:

- header starts with `0x07` + `"TIFILES"`
- file type flag should indicate PROGRAM
- sectors = payload size rounded up to 256-byte sectors
- EOF offset = bytes used in last sector
- record fields = zero for PROGRAM
- filename = derived from output name, uppercased and truncated to TI limits

The Force Command loader only cares about the PROGRAM file payload, but direct TIFILES output matches the requested workflow and current examples.

Reference material:

- `../fcmd/example/gcc/virgil/tifiles.h`
- `../fcmd/example/gcc/hello/README.md`
- external TIFILES documentation used during planning

## Java Compiler Structure

Recommended package split:

```text
compiler/
  cli/
  lexer/
  parser/
  ast/
  sema/
  ir/
  bytecode/
  api/
  pack/
  tifiles/
  util/
```

### Host-Side Pipeline

- tokenize source
- parse to AST
- resolve symbols and types
- lower to a simple typed IR or emit directly from AST
- generate bytecode
- build function/import tables
- pack VM module blob
- prepend interpreter pages
- write TIFILES PROGRAM file

### Parser Choice

Use:

- recursive-descent for declarations/statements
- Pratt parser for expressions

Do not use a parser generator in v1.

### Dependency Strategy

Prefer:

- Java 17 LTS
- no runtime dependencies beyond the JDK for v1

This keeps the compiler portable and easy to build.

## Build System

The Java compiler project should use Gradle with the Groovy DSL.

Initial files:

- `settings.gradle`
- `build.gradle`

Initial Gradle shape:

- `java` plugin
- `application` plugin
- Java toolchain set to 17
- main class `com.ti994a.compiler.Main`
- standard source layout under `src/main/java` and `src/test/java`

Do not require the Gradle wrapper in the first commit unless needed by the environment.

## TI Runtime Source Strategy

The interpreter runtime should live in this repo as source, but the Java compiler should not require the TI toolchain at end-user compile time.

Recommended approach:

- keep the interpreter source in `runtime/ti99/`
- build it during project development with your existing TI tools
- check in the generated runtime bank binaries as versioned resources
- have the Java compiler embed those resources into final output

This preserves portability for compiler users while still allowing low-level runtime work.

## Specs To Maintain

Create and maintain these design docs alongside the implementation:

- `docs/language-grammar.md`
- `docs/bytecode-spec.md`

The compiler implementation should follow these documents unless the ABI or VM changes, in which case the docs must be updated first or in the same change.

## Suggested Milestones

### Phase 1: Target Spec And Repo Bootstrap

Deliverables:

- TI target architecture doc
- FC executable ABI doc
- VM module format doc
- language grammar spec
- bytecode spec
- Gradle project skeleton
- generated API metadata from `../fcmd/fc_api.lst`

### Phase 2: Runtime Bring-Up Spike

Deliverables:

- minimal native runtime entry
- bundled interpreter shell
- page cache manager
- VM hello-world bytecode
- first FC-loadable executable

Success criteria:

- executable loads under Force Command
- returns cleanly
- can print through FC APIs

### Phase 3: Front-End v1

Deliverables:

- lexer
- parser
- AST
- semantic analysis
- diagnostics

Success criteria:

- parses and type-checks the minimal C subset
- emits usable errors with source locations

### Phase 4: Bytecode Generator

Deliverables:

- bytecode instruction set
- function metadata
- globals/literals layout
- branch fixups

Success criteria:

- compile simple loops, locals, globals, calls, strings

### Phase 5: API Calls And Pointer Semantics

Deliverables:

- `extern` API import support
- API ordinal binding
- pointer marshalling
- indirect load/store bytecodes

Success criteria:

- compiled program can call `fc_tputs`, `fc_exec`, and selected string helpers

### Phase 6: TIFILES Writer

Deliverables:

- pure Java TIFILES writer
- PROGRAM file output
- filename normalization rules

Success criteria:

- output loads without external packing tools

### Phase 7: Samples And Validation

Deliverables:

- `hello`
- `args`
- `sams-array`
- `api-smoke`
- `pager-stress`

Success criteria:

- the examples load under Force Command
- the runtime survives repeated bank switches
- large arrays or rodata beyond fixed RAM can be read correctly

## Validation Plan

### Unit Tests

- lexer tokens
- parser precedence
- semantic errors
- bytecode encoding
- import table generation
- TIFILES header generation

### Golden Tests

- expected bytecode for tiny programs
- expected VM module header bytes
- expected FC outer header bytes
- expected TIFILES metadata bytes

### Integration Tests

- compile hello-world
- compile loop/math sample
- compile API-call sample
- verify produced file structure
- manually or emulator-test under Force Command

### Runtime Diagnostics

Include a temporary debug build of the VM runtime with:

- page-map trace
- function-entry trace
- API-call trace
- fatal error codes

Remove or gate this behind a debug flag later.

## Main Risks

### Interpreter Size Risk

Risk:

- the interpreter may not fit comfortably in one 8K bank

Mitigation:

- start with 2 banks for the interpreter
- keep bank 0 hot
- move cold paths to bank 1
- revisit ROM-resident interpreter later

### Performance Risk

Risk:

- a switch interpreter on a 3 MHz TMS9900 may be slow

Mitigation:

- keep v1 bytecode simple
- use compact opcodes
- add superinstructions only after profiling
- avoid pointer-heavy API marshalling on hot paths

### Pointer/API Boundary Risk

Risk:

- native FC APIs expect native addresses, while the VM uses logical pointers

Mitigation:

- centralize pointer marshalling
- restrict early API coverage
- use scratch buffers for unstable or cross-page arguments

### SAMS Page Thrash Risk

Risk:

- code/data fetches may remap pages too frequently

Mitigation:

- two cache windows initially
- place hot literals and metadata in fixed RAM
- keep bytecode functions spatially clustered during packing

### ABI Drift Risk

Risk:

- `fc_api.lst` order changes and invalidates compiled API ordinals

Mitigation:

- generate compiler/runtime API metadata from the same source list
- stamp an API ABI hash/version into the VM module header

## Recommended First Demo Programs

- `hello`: print text via `fc_tputs`
- `args`: echo the command-line string
- `counter`: integer math and loops
- `sams-array`: walk an array larger than fixed RAM
- `execdemo`: call `fc_exec`

## Immediate Next Step

1. Bootstrap the Gradle Java project.
2. Add a target ABI document based on the confirmed `fcmd` loader behavior.
3. Implement the bytecode format structures in Java.
4. Build the smallest possible native runtime that can load and execute one bytecode `PRINT` instruction.

## References Used For This Plan

Local codebase:

- `../fcmd/b11_handleExecutable.c`
- `../fcmd/b0_sams.c`
- `../fcmd/b0_sams.h`
- `../fcmd/b0_runext.c`
- `../fcmd/b0_fc_api.c`
- `../fcmd/b0_sams_tramp.asm`
- `../fcmd/api_data.c`
- `../fcmd/fc_api.lst`
- `../fcmd/example/gcc/hello/README.md`
- `../fcmd/example/gcc/samshello/README.md`
- `../fcmd/example/gcc/samshello/linkfile`
- `../fcmd/example/gcc/fcsdk/fc_api.h`
- `../fcmd/example/gcc/fcsdk/fc.ld`
- `../fcmd/example/gcc/virgil/tifiles.h`

External references used during planning:

- TI-99/4A memory map summaries
- TMS9900 architecture manuals
- SuperAMS technical notes
- TIFILES format documentation
