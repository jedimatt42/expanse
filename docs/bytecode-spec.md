# Bytecode Specification

## Overview

This document defines the version 1 bytecode format for the TI-99/4A SAMS compiler.

Goals:

- simple interpreter
- compact encoding
- clear separation between code, globals, literals, and imports
- support for paged SAMS-backed execution

Version 1 uses a stack machine.

## Machine Model

### Value Size

The VM operates primarily on 16-bit values.

- `int` values are 16-bit
- `bool` values are 16-bit, `0` or `1`
- `char` loads zero-extend into 16-bit values
- pointers are 32-bit logical addresses represented as two stack words

### Stack Model

The VM has:

- evaluation stack
- call frame stack

Each function frame contains:

- previous frame pointer
- return program counter
- local variable area
- argument area reference
- optional temporary metadata used by the interpreter

## Module Structure

A compiled module is embedded after the native interpreter payload in the FC executable.

### Module Header

All multi-byte fields are little-endian unless we decide to mirror TMS9900 word order explicitly during implementation. The runtime and compiler must match exactly.

```text
offset  size  field
0x00    4     magic = "TVM1"
0x04    2     bytecode version
0x06    2     flags
0x08    2     function count
0x0A    2     import count
0x0C    2     global count
0x0E    2     reserved
0x10    4     code size
0x14    4     literal size
0x18    4     global data size
0x1C    4     function table offset
0x20    4     import table offset
0x24    4     global table offset
0x28    4     code offset
0x2C    4     literal offset
0x30    2     entry function id
0x32    2     reserved
```

Section offsets in the header are absolute offsets from the start of the VM module.

## Function Table

Each function table entry:

```text
offset  size  field
0x00    2     function id
0x02    2     flags
0x04    2     parameter count
0x06    2     local slot count
0x08    2     max eval stack
0x0A    2     return type code
0x0C    4     code offset
0x10    4     code length
```

`code offset` is relative to the start of the code section.

### Function Flags

- `0x0001`: extern import stub
- `0x0002`: entry candidate
- `0x0004`: no return value
- `0x0008`: native helper

## Import Table

Each import entry:

```text
offset  size  field
0x00    2     import id
0x02    2     FC API ordinal
0x04    2     parameter count
0x06    2     return type code
0x08    4     name offset in literal pool
```

`name offset` is relative to the start of the literal section.

## Global Table

Each global entry is variable length.

Fixed header:

```text
offset  size  field
0x00    2     global id
0x02    2     type code
0x04    2     flags
0x06    2     dimension count
0x08    4     data offset
0x0C    4     storage size
0x10    4     name offset in literal pool
0x14    4     initializer size
```

Followed by:

- `dimension count` `u16` array lengths
- `initializer size` bytes of encoded initializer payload

`data offset` is relative to the start of the runtime global-data area.

### Global Flags

- `0x0001`: external global
- `0x0002`: has initializer payload

## Initializer Encoding

Global initializers are recursively encoded.

Expression initializer:

```text
offset  size  field
0x00    1     kind = 0x01
0x01    4     code size
0x05    n     serialized instruction bytes
```

List initializer:

```text
offset  size  field
0x00    1     kind = 0x02
0x01    2     item count
0x03    n     nested initializer payloads
```

## Type Codes

- `0`: void
- `1`: int
- `2`: char
- `3`: bool
- `4`: ptr

## Address Model

Pointers are logical VM addresses.

Recommended logical address layout:

- high word: region/page id
- low word: offset within region

Version 1 regions:

- globals
- literals
- heap
- temporary buffers

The runtime maps logical addresses into native CPU addresses through SAMS page windows.

## Instruction Encoding

Each instruction begins with a 1-byte opcode.

Some opcodes are followed by immediate operands.

Immediate operand sizes:

- `u8`: unsigned 8-bit
- `s8`: signed 8-bit
- `u16`: unsigned 16-bit
- `s16`: signed 16-bit
- `u32`: unsigned 32-bit logical address or offset

Branch offsets are relative to the next instruction.

## Evaluation Stack Conventions

- most arithmetic instructions pop right operand, then left operand
- result is pushed back
- 32-bit pointer values occupy two 16-bit stack words
- byte loads still push a 16-bit value

## Instruction Set

### Constants

#### `NOP`

```text
opcode: 0x00
stack:  ... -> ...
```

#### `PUSH_I16 imm16`

```text
opcode: 0x01
operands: s16
stack:  ... -> ..., value
```

#### `PUSH_I8 imm8`

```text
opcode: 0x02
operands: s8
stack:  ... -> ..., value
```

#### `PUSH_TRUE`

```text
opcode: 0x03
stack:  ... -> ..., 1
```

#### `PUSH_FALSE`

```text
opcode: 0x04
stack:  ... -> ..., 0
```

#### `PUSH_NULL`

```text
opcode: 0x05
stack:  ... -> ..., null-ptr
```

### Local/Argument Access

Locals and parameters are addressed by slot index.

#### `LOAD_LOCAL slot`

```text
opcode: 0x10
operands: u8
stack:  ... -> ..., value
```

#### `STORE_LOCAL slot`

```text
opcode: 0x11
operands: u8
stack:  ..., value -> ...
```

#### `LOAD_ARG slot`

```text
opcode: 0x12
operands: u8
stack:  ... -> ..., value
```

#### `STORE_ARG slot`

```text
opcode: 0x13
operands: u8
stack:  ..., value -> ...
```

#### `ADDR_LOCAL slot`

```text
opcode: 0x14
operands: u8
stack:  ... -> ..., ptr
```

#### `ADDR_ARG slot`

```text
opcode: 0x15
operands: u8
stack:  ... -> ..., ptr
```

### Global Access

Globals are addressed by byte offset in global storage.

#### `LOAD_GLOBAL_I16 offset`

```text
opcode: 0x20
operands: u16
stack:  ... -> ..., value
```

#### `STORE_GLOBAL_I16 offset`

```text
opcode: 0x21
operands: u16
stack:  ..., value -> ...
```

#### `LOAD_GLOBAL_U8 offset`

```text
opcode: 0x22
operands: u16
stack:  ... -> ..., value
```

#### `STORE_GLOBAL_U8 offset`

```text
opcode: 0x23
operands: u16
stack:  ..., value -> ...
```

#### `ADDR_GLOBAL offset`

```text
opcode: 0x24
operands: u16
stack:  ... -> ..., ptr
```

### Literal Access

#### `ADDR_LITERAL offset`

```text
opcode: 0x28
operands: u32
stack:  ... -> ..., ptr
```

### Indirect Memory Access

#### `LOAD_I16`

```text
opcode: 0x30
stack:  ..., ptr -> ..., value
```

#### `STORE_I16`

```text
opcode: 0x31
stack:  ..., ptr, value -> ...
```

#### `LOAD_U8`

```text
opcode: 0x32
stack:  ..., ptr -> ..., value
```

#### `STORE_U8`

```text
opcode: 0x33
stack:  ..., ptr, value -> ...
```

### Stack Manipulation

#### `POP`

```text
opcode: 0x40
stack:  ..., value -> ...
```

#### `DUP`

```text
opcode: 0x41
stack:  ..., value -> ..., value, value
```

#### `SWAP`

```text
opcode: 0x42
stack:  ..., a, b -> ..., b, a
```

### Arithmetic

#### `ADD_I16`

```text
opcode: 0x50
stack:  ..., a, b -> ..., a + b
```

#### `SUB_I16`

```text
opcode: 0x51
stack:  ..., a, b -> ..., a - b
```

#### `MUL_I16`

```text
opcode: 0x52
stack:  ..., a, b -> ..., a * b
```

#### `DIV_I16`

```text
opcode: 0x53
stack:  ..., a, b -> ..., a / b
```

#### `MOD_I16`

```text
opcode: 0x54
stack:  ..., a, b -> ..., a % b
```

#### `NEG_I16`

```text
opcode: 0x55
stack:  ..., a -> ..., -a
```

### Logical and Compare

#### `NOT`

```text
opcode: 0x60
stack:  ..., a -> ..., !a
```

#### `EQ_I16`

```text
opcode: 0x61
stack:  ..., a, b -> ..., (a == b)
```

#### `NE_I16`

```text
opcode: 0x62
stack:  ..., a, b -> ..., (a != b)
```

#### `LT_I16`

```text
opcode: 0x63
stack:  ..., a, b -> ..., (a < b)
```

#### `LE_I16`

```text
opcode: 0x64
stack:  ..., a, b -> ..., (a <= b)
```

#### `GT_I16`

```text
opcode: 0x65
stack:  ..., a, b -> ..., (a > b)
```

#### `GE_I16`

```text
opcode: 0x66
stack:  ..., a, b -> ..., (a >= b)
```

### Branching

#### `JMP rel16`

```text
opcode: 0x70
operands: s16
stack:  ... -> ...
```

#### `JZ rel16`

```text
opcode: 0x71
operands: s16
stack:  ..., cond -> ...
```

#### `JNZ rel16`

```text
opcode: 0x72
operands: s16
stack:  ..., cond -> ...
```

### Calls

#### `CALL funcId argc`

```text
opcode: 0x80
operands: u16, u8
stack:  ..., arg1, ..., argN -> ..., ret?
```

The callee metadata defines local allocation and stack requirements.

#### `CALL_IMPORT importId argc`

```text
opcode: 0x81
operands: u16, u8
stack:  ..., arg1, ..., argN -> ..., ret?
```

This invokes an FC API wrapper in the runtime.

#### `RET`

```text
opcode: 0x82
stack:  ... -> ...
```

#### `RET_VAL`

```text
opcode: 0x83
stack:  ..., value -> ...
```

### Pointer Arithmetic

#### `ADD_PTR_I16 scale`

```text
opcode: 0x90
operands: u8
stack:  ..., ptr, index -> ..., ptr'
```

Used for `ptr + index`, where `scale` is element size.

#### `INDEX_ADDR scale`

```text
opcode: 0x91
operands: u8
stack:  ..., basePtr, index -> ..., elementPtr
```

### Runtime Helpers

#### `MEMCPY`

```text
opcode: 0xA0
stack:  ..., dstPtr, srcPtr, len -> ...
```

#### `MEMSET`

```text
opcode: 0xA1
stack:  ..., dstPtr, value, len -> ...
```

#### `HALT`

```text
opcode: 0xAF
stack:  ... -> ...
```

Interpreter stops with success unless an error code is latched.

## Calling Convention

### VM Function Calls

Caller pushes arguments in source order.

`CALL`:

- records return PC
- allocates callee locals
- transfers control

Return value:

- `RET_VAL` pushes one 16-bit value back to caller
- pointer returns push one pointer value
- `RET` returns no value

### Import Calls

`CALL_IMPORT` dispatches to runtime wrappers.

Wrappers are responsible for:

- mapping VM pointers to native CPU addresses
- copying through scratch buffers if needed
- calling Force Command API by ordinal
- converting native return values back to VM values

## Literal Section

The literal section is a null-terminated byte string table.

It contains:

- program string literals, stored as decoded byte strings with a trailing zero byte
- import names used by the import table
- global names used by the global table

Offsets written into `ADDR_LITERAL`, the import table, and the global table are relative to the start of this section.

## Boolean Semantics

- zero is false
- non-zero is true
- compare opcodes normalize result to `0` or `1`

## Error Model

Runtime traps:

- invalid opcode
- stack underflow
- stack overflow
- bad function id
- bad import id
- null dereference
- unmapped logical address
- illegal write to literal storage
- division by zero

Recommended behavior:

- print a diagnostic in debug builds
- return a non-zero error code to Force Command

## Compiler Lowering Rules

### Variables

- scalar locals occupy one slot
- pointers occupy one pointer slot abstraction
- arrays live in local frame storage or global storage, not on eval stack

### Strings

- string literals are emitted into the literal pool
- expressions evaluate to pointers to literal storage

### Short-Circuit Operators

`&&` and `||` are compiled with conditional branches, not eager arithmetic.

## Example

Source:

```c
int add(int a, int b) {
    return a + b;
}
```

Possible bytecode:

```text
LOAD_ARG 0
LOAD_ARG 1
ADD_I16
RET_VAL
```

## Versioning

Any change to:

- opcode meanings
- pointer encoding
- function table layout
- import dispatch layout

must increment the bytecode version in the module header.
