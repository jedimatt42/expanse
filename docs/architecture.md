# Architecture

## Overview

The compiler is split into host-side Java components and TI-target runtime components.

Host-side Java responsibilities:

- read source files
- tokenize source text
- parse tokens into an AST
- validate and lower the AST into compiler IR
- generate bytecode modules
- pack bytecode with the TI runtime image
- emit a Force Command compatible TIFILES PROGRAM file

TI-target responsibilities:

- provide the bytecode interpreter
- map SAMS pages
- bridge bytecode calls into Force Command APIs

## Host Pipeline

```mermaid
flowchart LR
    CLI[CLI / Main]
    SRC[Source Files]
    LEX[Lexer]
    PAR[Parser]
    AST[AST]
    SEMA[Semantic Analyzer]
    IR[IR / Module IR]
    BCG[Bytecode Generator]
    BCM[Bytecode Module]
    LNK[Linker / Executable Packer]
    TIF[TIFILES Writer]
    OUT[FC PROGRAM File]

    CLI --> SRC
    SRC --> LEX
    LEX --> PAR
    PAR --> AST
    AST --> SEMA
    SEMA --> IR
    IR --> BCG
    BCG --> BCM
    BCM --> LNK
    LNK --> TIF
    TIF --> OUT
```

## Runtime Packaging Relationship

```mermaid
flowchart TB
    BCM[Bytecode Module]
    RT[TI Runtime / Interpreter Image]
    HDR[FC Executable Header]
    PAK[Executable Packer]
    IMG[Executable Image]
    TIF[TIFILES Writer]
    FILE[Loadable PROGRAM File]

    BCM --> PAK
    RT --> PAK
    HDR --> PAK
    PAK --> IMG
    IMG --> TIF
    TIF --> FILE
```

## Current Code Organization

```text
src/main/java/com/ti994a/compiler/
  cli/       command-line entry and orchestration
  lexer/     tokenization
  parser/    recursive-descent parser
  ast/       syntax tree nodes
  sema/      semantic analysis and symbol checking
  ir/        lowered compiler IR
  bytecode/  bytecode model and generator
  api/       Force Command API metadata
  pack/      executable linking/packing
  tifiles/   TIFILES PROGRAM writer
  util/      shared helpers
```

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
- separates syntax concerns from code generation concerns
- is the handoff point to bytecode generation

### Bytecode Generator

- lowers IR into VM bytecode
- produces function tables, literal pools, and import references
- uses the bytecode specification in `docs/bytecode-spec.md`

### Linker / Executable Packer

- combines the FC executable header, TI runtime image, and bytecode module
- assigns final layout for the generated executable image
- is currently represented by `pack/ExecutablePacker`
- may later split into separate linker and packer stages if layout rules become more complex

### TIFILES Writer

- wraps the raw executable payload in a TIFILES header
- emits a PROGRAM file directly loadable by Force Command environments

## Boundary Between Host Compiler And TI Runtime

```mermaid
flowchart LR
    subgraph Host[Java Host Compiler]
        PAR[Parser]
        SEMA[Semantic Analyzer]
        BCG[Bytecode Generator]
        PAK[Executable Packer]
    end

    subgraph Target[TI Runtime]
        INT[Bytecode Interpreter]
        SAMS[SAMS Page Manager]
        API[FC API Bridge]
    end

    PAR --> SEMA
    SEMA --> BCG
    BCG --> PAK
    PAK --> INT
    INT --> SAMS
    INT --> API
```

## Near-Term Implementation Order

1. lexer
2. parser
3. semantic analysis skeleton
4. IR shape
5. bytecode generation
6. executable packing and TIFILES emission
7. TI runtime integration
