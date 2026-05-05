# Architecture

## Overview

The compiler now targets native TMS9900 machine code directly.

There is no bytecode module and no bundled VM runtime. The Java compiler owns the full pipeline from source text through target-specific code generation and executable packing. The generated program runs as native code under the existing Force Command loader environment.

Host-side Java responsibilities:

- read source files
- tokenize source text
- parse tokens into an AST
- validate and lower the AST into compiler IR
- lower IR into TMS9900-oriented operations
- assign stack-frame layout and symbol addresses
- encode native instructions and data
- resolve relocations and external API references
- pack a Force Command compatible executable image
- emit a TIFILES PROGRAM file

Target-side responsibilities:

- execute the generated native code
- provide the Force Command loader and API entry points already present on the machine

## Compiler Pipeline

```mermaid
flowchart LR
    CLI[CLI / Main]
    SRC[Source Files]
    LEX[Lexer]
    PAR[Parser]
    AST[AST]
    SEMA[Semantic Analyzer]
    IR[IR / Module IR]
    LOW[TMS9900 Lowering]
    CG[Machine Code Generator]
    OBJ[Code/Data + Relocations]
    PAK[Executable Packer]
    TIF[TIFILES Writer]
    OUT[FC PROGRAM File]

    CLI --> SRC
    SRC --> LEX
    LEX --> PAR
    PAR --> AST
    AST --> SEMA
    SEMA --> IR
    IR --> LOW
    LOW --> CG
    CG --> OBJ
    OBJ --> PAK
    PAK --> TIF
    TIF --> OUT
```

## Native Packaging Relationship

```mermaid
flowchart TB
    OBJ[Native Code and Data]
    API[FC API Metadata]
    HDR[FC Executable Header]
    PAK[Executable Packer]
    IMG[Executable Image]
    TIF[TIFILES Writer]
    FILE[Loadable PROGRAM File]

    OBJ --> PAK
    API --> PAK
    HDR --> PAK
    PAK --> IMG
    IMG --> TIF
    TIF --> FILE
```

## Design Direction

- Keep the AST and semantic-analysis stages target-independent.
- Keep `ModuleIr` as the machine-neutral handoff between language semantics and backend work.
- Introduce a TMS9900 backend that handles calling convention, register usage, stack layout, instruction selection, and relocation records.
- Use the FC-compatible ABI baseline documented in `docs/tms9900-abi.md`, starting with `R10` as stack pointer, `R1-R7` argument registers, and `R1` 16-bit return values.
- Treat Force Command API calls as normal external symbol references from native code, not VM import opcodes.
- Let the executable packer work with native sections and entry-point metadata instead of a runtime image plus bytecode payload.

## Component Responsibilities

### Lexer

- converts source text into tokens
- removes comments and irrelevant whitespace
- preserves raw lexemes for literals and operators
- reports tokenization errors early

### Parser

- consumes lexer output
- builds the AST
- enforces source-level syntax structure
- handles precedence and associativity for expressions

### AST

- represents declarations, statements, initializers, and expressions
- acts as the contract between parsing and semantic analysis

### Semantic Analyzer

- resolves declarations and scopes
- checks type rules
- validates lvalues, calls, and control flow usage
- prepares data needed for IR generation

### IR

- provides a simpler, compiler-oriented representation than the AST
- separates syntax concerns from backend concerns
- is the handoff point to target lowering

### TMS9900 Lowering

- maps IR operations onto backend-ready control flow, storage classes, and calling conventions
- decides where values live before final instruction encoding
- introduces relocation sites for symbols, literals, globals, and external calls

### Machine Code Generator

- emits TMS9900 instructions and native data records
- builds text/data/bss-style sections or an equivalent internal model
- records fixups that must be resolved during final layout

### Linker / Executable Packer

- assigns final addresses for code, literals, globals, and stack-related entry metadata
- resolves internal relocations and external Force Command API bindings
- builds the Force Command executable image
- may later split into separate linker and packer stages if layout rules become more complex

### TIFILES Writer

- wraps the raw executable payload in a TIFILES header
- emits a PROGRAM file directly loadable by Force Command environments

## Host/Target Boundary

```mermaid
flowchart LR
    subgraph Host[Java Host Compiler]
        PAR[Parser]
        SEMA[Semantic Analyzer]
        LOW[TMS9900 Lowering]
        CG[Machine Code Generator]
        PAK[Executable Packer]
    end

    subgraph Target[TI-99/4A Execution]
        FC[Force Command Loader]
        API[FC APIs]
        PRG[Generated Native Program]
    end

    PAR --> SEMA
    SEMA --> LOW
    LOW --> CG
    CG --> PAK
    PAK --> FC
    FC --> PRG
    PRG --> API
```

## Repository Note

The current Java package layout still reflects the VM-oriented implementation in places. As the migration continues, VM-specific packages and concepts should be replaced by native-backend concepts such as TMS9900 lowering, machine-code emission, relocation handling, and native executable layout.

## Near-Term Implementation Order

1. remove VM-specific documentation and runtime assets
2. define the TMS9900 backend contract and calling convention
3. replace bytecode generation with native lowering and code emission
4. update executable packing to consume native sections and relocations
5. restore end-to-end compilation and sample-program validation
