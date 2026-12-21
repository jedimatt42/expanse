# Language Grammar

## Overview

Expanse for ForceCommand is a small C-like language designed for the TI-99/4A SAMS compiler.

Version 1 is intentionally limited. It is not full C.

Primary goals:

- predictable compilation to native TMS9900 code
- simple pointer and array semantics
- explicit control flow
- easy mapping to Force Command APIs

## Lexical Structure

### Identifiers

```ebnf
identifier = letter , { letter | digit | "_" } ;
letter     = "A".."Z" | "a".."z" | "_" ;
digit      = "0".."9" ;
```

### Integer Literals

```ebnf
integer-literal =
    decimal-literal
  | hex-literal ;

decimal-literal = digit , { digit } ;
hex-literal     = "0" , ("x" | "X") , hex-digit , { hex-digit } ;
hex-digit       = digit | "A".."F" | "a".."f" ;
```

### Character Literals

```ebnf
char-literal = "'" , character , "'" ;
```

Supported escapes:

- `\n`
- `\r`
- `\t`
- `\\`
- `\'`
- `\0`

### String Literals

```ebnf
string-literal = "\"" , { string-char } , "\"" ;
```

Supported escapes are the same as for character literals.

### Comments

```ebnf
line-comment  = "//" , { any-char-except-newline } ;
block-comment = "/*" , { any-char } , "*/" ;
```

## Keywords

- `int`
- `char`
- `bool`
- `void`
- `handle`
- `funcptr`
- `struct`
- `union`
- `if`
- `else`
- `while`
- `for`
- `return`
- `break`
- `continue`
- `true`
- `false`
- `typedef`
- `enum`
- `sizeof`
- `double`
- `pattern`

## Types

Version 1 types:

- `int`
- `char`
- `bool`
- `void`
- `handle`
- `funcptr`
- named `struct` types
- named `union` types
- typedef aliases
- pointer types
- array types

Notes:

- `int` is 16-bit signed
- `char` is 8-bit unsigned for storage, promoted to `int` in expressions
- `bool` is represented as `0` or `1`
- pointers are native 16-bit CPU addresses in version 1
- `void*` is a generic object pointer. Any object pointer, array, or handle is
  assignable to it; cast it to a typed pointer before dereferencing or indexing.
  Arithmetic on `void*` is byte-wise. It is not a function pointer; use
  `funcptr<...>` for callbacks.
- `handle` is a 32-bit SAMS heap descriptor `{offset:12, pad:4} + {page_id:16}` (2 words). Dereferencing a handle (`*h`) calls `__deref_handle` to map the handle's page into a 4K heap window and returns the resident 16-bit address. Handle-to-handle assignment copies 4 bytes. Handles are pointer-like (returns address, not value) and scalar.
- typed heap handles use `handle<struct Name>` or `handle<union Name>`, allowing `->` member access through heap handles
- `funcptr` is a 32-bit function pointer `{bank, address}` (2 words). A function pointer stores the SAMS bank ID and CPU address of a function. Calling through a function pointer uses the SAMS trampoline for cross-bank calls.
- `funcptr<retType(paramTypes)>` declares a typed function pointer. Bare `funcptr` is equivalent to `funcptr<void(void)>`.
- Function-to-pointer decay occurs when a function name is used in a value context (assignment, argument passing, etc.), producing a `funcptr` value.
- typedef aliases may name scalar, pointer, array, handle, funcptr, `struct`, or `union` types
- anonymous `struct` or `union` definitions in typedef declarations use the typedef name as the aggregate identity

## Translation Unit Grammar

```ebnf
translation-unit = { declaration } ;
```

## Declarations

Forward declarations are not supported. Functions, global variables, types, and enum
constants may be referenced before their definition — the compiler collects all top-level
names before analyzing any function bodies or initializers.

```ebnf
declaration =
    aggregate-definition
  | enum-definition
  | typedef-declaration
  | function-definition
  | global-variable-declaration ;

enum-definition =
    "enum" , identifier , "{" , enum-constant-list , "}" , ";" ;

enum-constant-list =
    enum-constant , { "," , enum-constant } ;

enum-constant =
    identifier , [ "=" , constant-expression ] ;

constant-expression =
    integer-literal
  | char-literal
  | "true"
  | "false"
  | unary-operator , constant-expression
  | constant-expression , binary-operator , constant-expression ;

aggregate-definition =
    aggregate-kind , identifier , "{" , { aggregate-member-declaration } , "}" , ";" ;

aggregate-kind =
    "struct"
  | "union" ;

aggregate-member-declaration =
    type-specifier , declarator , { "," , declarator } , ";" ;

typedef-declaration =
    "typedef" , typedef-type-specifier , declarator , ";" ;

typedef-type-specifier =
    type-specifier
  | aggregate-kind , [ identifier ] , "{" , { aggregate-member-declaration } , "}" ;

global-variable-declaration =
    type-specifier , init-declarator-list , ";" ;

init-declarator-list =
    init-declarator , { "," , init-declarator } ;

init-declarator =
    declarator , [ "=" , initializer ] ;

function-definition =
    { function-attribute } , type-specifier , function-declarator , function-body ;

function-attribute =
    bank-attribute | asm-attribute | gpu-attribute ;

bank-attribute = "@" , "bank" , "(" , integer-literal , ")" ;

asm-attribute = "@" , "asm" ;

gpu-attribute = "@" , "gpu" ;

; @bank and @asm may be combined in either order.  @gpu is
; exclusive: it cannot be combined with @bank or @asm, and it
; is only valid on function definitions.  Duplicates are
; rejected.

; When @asm or @gpu is one of the function-attributes, the
; function-body is captured verbatim (character-scanned between
; the matching braces) as raw assembly text rather than parsed as
; Expanse statements.  The asm text is fed through the backend
; assembler at codegen time; see internal-docs/tms9900-abi.md
; for the calling convention and the @asm body contract.
;
; @gpu bodies are F18A GPU assembly (a TMS9900-family dialect;
; comments use ';', not '//').  All @gpu bodies are assembled
; into one position-independent GPU blob linked through the
; extended Force Command header; see the @gpu semantics note
; under Semantic Rules.

function-body =
    compound-statement | raw-asm-body | raw-gpu-body ;

raw-asm-body =
    "{" , raw-asm-text , "}" ;

raw-gpu-body =
    "{" , raw-asm-text , "}" ;
```

## Declarators

```ebnf
declarator =
    pointer-prefix , direct-declarator ;

pointer-prefix =
    { "*" } ;

direct-declarator =
    identifier , { array-suffix } ;

array-suffix =
    "[" , integer-literal , "]" ;

function-declarator =
    pointer-prefix , identifier ,
    "(" , [ parameter-list ] , ")" ;

parameter-list =
    parameter , { "," , parameter } ;

parameter =
    type-specifier , declarator ;
```

## Type Specifiers

```ebnf
type-specifier =
    "int"
  | "char"
  | "bool"
  | "void"
  | "handle"
  | "handle" , "<" , aggregate-type-specifier , ">"
  | "funcptr" , [ "<" , type-specifier , "(" , [ type-list ] , ")" , ">" ]
  | aggregate-type-specifier
  | typedef-name ;

aggregate-type-specifier =
    "struct" , identifier
  | "union" , identifier ;

typedef-name =
    identifier ;
```

## Initializers

```ebnf
initializer =
    expression
  | string-literal
  | "{" , initializer-list , "}"
  | "pattern" , "{" , pattern-rows , "}" ;

initializer-list =
    initializer , { "," , initializer } ;

pattern-rows =
    pattern-row , { newline , pattern-row } ;

pattern-row =
    { "." | "X" } , 8 | 16 characters ;
```

### Pattern Initializer

The `pattern` keyword introduces a visual bitmap initializer for `char` arrays, intended for sprite and character pattern data on the TI-99/4A.

- Each row consists of exactly 8 or 16 characters (`.` or `X`).
- `.` represents a 0 bit; `X` represents a 1 bit.
- Bits are stored MSB-first within each byte.

**8-wide patterns** (1 byte per row, suitable for 8×8 sprites/characters):
```c
char sprite[8] = pattern {
  XXXXXXXX
  X......X
  X......X
  X......X
  X......X
  X......X
  X......X
  XXXXXXXX
};
```

**16-wide patterns** (2 bytes per row, 32 bytes total, suitable for 16×16 sprites):
```c
char hi_res[32] = pattern {
  ............XXXX
  ............XXXX
  ............XXXX
  ............XXXX
  ............XXXX
  ............XXXX
  ............XXXX
  ............XXXX
  ....XXXX........
  ....XXXX........
  ....XXXX........
  ....XXXX........
  ....XXXX........
  ....XXXX........
  ....XXXX........
  ....XXXX........
};
```

The 16-wide layout divides the 16×16 visual grid into four 8×8 quadrants:

```
Q1 | Q2
---+---
Q3 | Q4
```

Bytes are stored in column-major quadrant order: Q1 (top-left, bytes 0–7), Q3 (bottom-left, bytes 8–15), Q2 (top-right, bytes 16–23), Q4 (bottom-right, bytes 24–31). This matches the TI-99/4A high-resolution sprite pattern format.

Restrictions:

- `pattern` initializers are only supported at file scope (global variable declarations)
- The array element type must be `char`
- The array size must match the pattern data: `rows` bytes for 8-wide, 32 bytes for 16-wide
- Only `.` and `X` characters are allowed inside the pattern block
- Comments inside the pattern block are not supported

## Statements

```ebnf
statement =
    compound-statement
  | if-statement
  | switch-statement
  | case-statement
  | default-statement
  | while-statement
  | for-statement
  | return-statement
  | break-statement
  | continue-statement
  | expression-statement
  | variable-declaration-statement ;

compound-statement =
    "{" , { statement } , "}" ;

if-statement =
    "if" , "(" , expression , ")" , statement ,
    [ "else" , statement ] ;

switch-statement =
    "switch" , "(" , expression , ")" , statement ;

case-statement =
    "case" , expression , ":" , statement ;

default-statement =
    "default" , ":" , statement ;

while-statement =
    "while" , "(" , expression , ")" , statement ;

for-statement =
    "for" , "(" ,
        [ for-init ] , ";" ,
        [ expression ] , ";" ,
        [ expression ] ,
    ")" , statement ;

for-init =
    expression
  | variable-declaration-for ;

variable-declaration-for =
    type-specifier , init-declarator-list ;

return-statement =
    "return" , [ expression ] , ";" ;

break-statement =
    "break" , ";" ;

continue-statement =
    "continue" , ";" ;

expression-statement =
    [ expression ] , ";" ;

variable-declaration-statement =
    type-specifier , init-declarator-list , ";" ;
```

## Expressions

```ebnf
expression =
    assignment-expression , { "," , assignment-expression } ;

assignment-expression =
    logical-or-expression
  | unary-expression , assignment-operator , assignment-expression ;

assignment-operator =
    "=" | "+=" | "-=" | "*=" | "/=" | "%="
  | "&=" | "|=" | "^=" | "<<=" | ">>=" ;

logical-or-expression =
    logical-and-expression ,
    { "||" , logical-and-expression } ;

logical-and-expression =
    bitwise-or-expression ,
    { "&&" , bitwise-or-expression } ;

bitwise-or-expression =
    bitwise-xor-expression ,
    { "|" , bitwise-xor-expression } ;

bitwise-xor-expression =
    bitwise-and-expression ,
    { "^" , bitwise-and-expression } ;

bitwise-and-expression =
    equality-expression ,
    { "&" , equality-expression } ;

equality-expression =
    relational-expression ,
    { ("==" | "!=") , relational-expression } ;

relational-expression =
    shift-expression ,
    { ("<" | "<=" | ">" | ">=") , shift-expression } ;

shift-expression =
    additive-expression ,
    { ("<<" | ">>") , additive-expression } ;

additive-expression =
    multiplicative-expression ,
    { ("+" | "-") , multiplicative-expression } ;

multiplicative-expression =
    unary-expression ,
    { ("*" | "/" | "%") , unary-expression } ;

unary-expression =
    postfix-expression
  | unary-operator , unary-expression
  | "sizeof" , "(" , type-specifier , ")"
  | "(" , type-specifier , ")" , unary-expression ;

unary-operator =
    "++" | "--" | "-" | "!" | "~" | "&" | "*" ;

postfix-expression =
    primary-expression ,
    { postfix-operator } ;

postfix-operator =
    "[" , expression , "]"
  | "(" , [ argument-list ] , ")"
  | "." , identifier
  | "->" , identifier
  | "++" | "--" ;

argument-list =
    assignment-expression ,
    { "," , assignment-expression } ;

primary-expression =
    identifier
  | integer-literal
  | char-literal
  | string-literal
  | "true"
  | "false"
  | "(" , expression , ")" ;
```

## Semantic Rules

### Arrays

- arrays are not first-class values
- in expressions, array values decay to pointers to their first element
- array indexing `a[i]` is equivalent to `*(a + i)`

### Pointers

- pointer arithmetic is scaled by element size
- pointer subtraction is not included in version 1
- dereference requires a pointer-typed operand
- address-of requires an lvalue
- pointers may be compared with integer values (commonly `ptr == 0` for a null check); the comparison treats the integer as a raw 16-bit address
- casts to `struct Name*` and `union Name*` are accepted

### Aggregates

- `struct` members are laid out in declaration order with natural alignment (`char` = 1 byte, everything else = 2 bytes)
- `union` members all start at offset 0; the union size is the size of its largest member rounded up to its alignment
- `.` requires an aggregate lvalue
- `->` requires a pointer to an aggregate or a typed heap handle such as `handle<struct Node>`
- aggregate values are not currently assignable, passable, or returnable by value; use pointers or typed handles instead

### Typedefs

- `typedef` introduces a type alias usable in later declarations and type specifiers
- typedef aliases do not create storage and do not appear as globals
- aliases preserve the full aliased type, including pointer depth, array suffixes, handle targets, and aggregate metadata
- `typedef struct { ... } Name;` and `typedef union { ... } Name;` define an anonymous aggregate whose compiler-visible aggregate name is `Name`
- typedef declarations may reference earlier typedef aliases, such as `typedef Name* NamePtr;`

### Compiler-Provided Constants

The compiler reserves the `XFC_` identifier prefix and provides these constants without declaration:

| Constant | Type | Value |
| --- | --- | --- |
| `XFC_VERSION` | `char*` | Compiler version string, e.g. `"1.0.0"` |
| `XFC_VERSION_MAJOR` | `int` | Compiler major version number |
| `XFC_VERSION_MINOR` | `int` | Compiler minor version number |
| `XFC_VERSION_PATCH` | `int` | Compiler patch version number |
| `XFC_COMPILE_DATE` | `char*` | Source compile date as `"YYYY-MM-DD"` (local time) |
| `XFC_COMPILE_TIME` | `char*` | Source compile time as `"HH:MM:SS"` (local time) |
| `XFC_BUILD_DATE` | `char*` | Compiler binary build date as `"YYYY-MM-DD"` |
| `XFC_FILE` | `char*` | Source file name as passed to the compiler |
| `XFC_LINE` | `int` | Current source line number |
| `XFC_FUNCTION` | `char*` | Current function name; valid only inside a function |

- Compile date and time are captured once per compiler invocation using local wall-clock time.
- Integer constants are usable in constant expressions, enum values, `case` labels, and global initializers.
- String constants behave like string literals, use the normal literal pool, and allocate no program storage when unused.
- `XFC_FILE` and `XFC_LINE` resolve at each use; `XFC_FUNCTION` is an error at global scope.
- `XFC_*` names are reserved and conflict with user globals, functions, enum constants, and locals.

### Enum Constants

- `enum Name { A, B, C };` defines named integer constants in the global namespace
- The first constant defaults to 0; subsequent constants increment by 1 unless explicitly assigned
- Explicit values may be any constant expression (integer literals, character literals, boolean literals, or arithmetic/comparison operations on constant expressions); `sizeof` is not allowed
- Enum constant names share the global namespace with variables and functions; duplicate names are errors
- Enum constants are usable in expressions, initializers, and `case` labels
- Enum constants are typed as `int` and produce immediate values in generated code (no storage allocated)

### Sizeof Operator

- `sizeof(type)` returns the storage size in bytes of the specified type as a compile-time constant
- The result is always of type `int`
- `sizeof` is usable in constant expressions such as `case` labels and global initializers, but not in enum constant values
- Sizes: `int` = 2, `char` = 1, `bool` = 2, pointers = 2, `handle` = 4, `funcptr` = 4, arrays = element_size × count
- `sizeof(struct/union)` returns the aggregate size including padding for alignment

### Cast Expressions

- `(type)expr` performs an explicit type conversion
- Supported conversions:
  - `int` ↔ `char`: truncates to lower byte (int→char) or zero-extends (char→int)
  - `int`/`char` → `bool`: produces `1` if nonzero, `0` if zero
  - `bool` → `int`/`char`: no-op (bool is already 0 or 1)
  - `int` ↔ pointer: no-op (both are 16-bit native addresses)
  - `char` ↔ pointer: truncates or zero-extends then treats as address
- Casts to `void` or array types are errors
- Casts are usable in constant expressions when the operand is constant

### Function Calls

- arguments are evaluated left to right
- all arguments are passed by value
- arrays are passed as pointers
- FC API calls may accept at most 2 `handle` arguments (enforced by the 2-window SAMS heap LRU limit). Handles passed to FC APIs are automatically dereferenced via `__deref_handle` and the resident 16-bit address is passed to the API.

### GPU Functions (`@gpu`)

- `@gpu` marks a function whose body is F18A GPU assembly (TMS9900-family
  dialect; comments use `;`, not `//`) instead of Expanse statements
- the body may not be combined with `@asm` or `@bank`
- validation (at semantic analysis time):
  - parameters are limited to `int`/`char`/`bool` scalars (no pointers, no arrays), at most 6
  - the return type must be non-pointer `int` or `void`
  - at most 256 `@gpu` functions per module; the assembled blob is limited to 1732 bytes
- all `@gpu` bodies are assembled into one position-independent GPU blob,
  linked through the extended Force Command header; the loader stages it
  into GRAM and records its base in the `>3F1E/1F` mailbox
- the compiler emits a dispatcher at blob offset 0 that reads the function
  id from `>3F01` and branches to the selected routine; function ids are
  assigned in declaration order (0-based)
- the CPU-side wrapper looks like a normal call: it builds a `GpuCall`
  struct on its frame, calls `f18a_gpu_call` (FC API ordinal 208), and
  returns the GPU status byte (`0` = success; negative values are
  transport errors such as busy or unsupported)
- labels defined in a body are scoped to that routine (a `loop:` in
  `gpu_add` is `gpu_add.loop`), so routines may reuse label names; the
  dispatcher's entry labels `gpu_func_N` are global
- instruction set: `@gpu` bodies assemble for the F18A GPU, not the CPU.
  The F18A extensions `RET`, `CALL`, `PUSH`, `POP`, and `SLC` are valid only
  here, and `PIX` (the GPU meaning of the `XOP` opcode) is valid here as `PIX`
  or `XOP`; in `@asm` bodies the extensions are GPU-only errors. The F18A does
  not implement `BLWP`, `LWPI`, `STWP`, or `LIMI`, and the PICO9918 accepts
  them, so programs that use them would not run on an F18A; they are rejected.
  `RTWP` (the F18A restores only PC from R14 and status from R15), `LDCR` and
  `STCR` (the F18A SPI flash port), and `CKON` and `CKOF` (ignored by the
  PICO9918, so not portable) are rejected too. `CKON` and `CKOF` are also
  rejected in `@asm` bodies, since they have no use on the TI-99/4A CPU. Encodings match xdt99's `xas99 -18` table; the rules follow
  the PICO9918 Programmer's Reference, F18A GPU section
- `--dump` prints a blob-relative disassembly of the GPU blob
- arguments travel through the `>3F02`–`>3F0D` mailbox, not in registers;
  the GPU body reads them as `@>3F02`, `@>3F04`, ... (parameter names are
  not resolvable symbols in the body)
- a body may not reference CPU globals or functions (compile error);
  bare `@>XXXX` operands (e.g. mailbox addresses) pass through as literal
  absolute words
- values written to the result mailbox (`>3F20`+) are read by
  `f18a_gpu_call` into the call struct but are not (yet) surfaced to the
  Expanse caller

### Control Flow

- `switch` dispatches to the matching `case` label or `default`; execution then falls through until a `break` or the end of the switch body
- `case` values must be unique integer constant expressions, and each `switch` may contain at most one `default`
- `break` exits the nearest `while`, `for`, or `switch`
- `continue` advances the nearest `while` or `for`

## Possible Future Work

- variadic functions
- ternary (`? :`) operator
- pointer subtraction
- bitfields
