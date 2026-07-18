# Floating Point

## Scope

This document records the current Phase 7 design for the source language `double` type.

`double` is not IEEE-754 in generated programs. It is the TI-99/4A ROM real-number format used by Force Command's floating-point helper functions. The compiler stores `double` values as 8-byte TI radix-100 real numbers and calls the Force Command/GCC helper stubs for arithmetic, comparison, and integer conversion.

## TI Radix-100 Real Format

A `double` value occupies exactly 8 bytes:

| Byte | Meaning                               |
| ---- | ------------------------------------- |
| 0    | Signed radix-100 exponent with bias   |
| 1    | First signed radix-100 mantissa digit |
| 2    | Second radix-100 mantissa digit       |
| 3    | Third radix-100 mantissa digit        |
| 4    | Fourth radix-100 mantissa digit       |
| 5    | Fifth radix-100 mantissa digit        |
| 6    | Sixth radix-100 mantissa digit        |
| 7    | Seventh radix-100 mantissa digit      |

Rules:

- The radix is 100, so each mantissa byte stores two decimal digits in the range `0..99`.
- The decimal point is conceptually after the first mantissa byte.
- The exponent is a radix-100 exponent, not a base-10 or base-2 exponent.
- Positive exponents use a bias of `0x40`.
- Zero is all zero bytes.
- Negative numbers are represented by negating the exponent and the first mantissa digit in byte form. This matches the FCMD `atof.c` conversion behavior.

Examples:

| Source literal | Bytes                     |
| -------------- | ------------------------- |
| `0.0`          | `00 00 00 00 00 00 00 00` |
| `1.5`          | `40 01 32 00 00 00 00 00` |
| `2.5`          | `40 02 32 00 00 00 00 00` |
| `10.0`         | `40 10 00 00 00 00 00 00` |
| `30.0`         | `40 30 00 00 00 00 00 00` |

The byte `0x32` in the examples is decimal `50`, not ASCII `'2'`.

## Storage Size And Alignment

`double` has these storage properties:

- Size: 8 bytes.
- Alignment: 2 bytes.
- Array element stride: 8 bytes.
- Struct member alignment: 2 bytes.
- Stack-frame slots: word-aligned.

There is no 8-byte alignment requirement. The target is a word-oriented TMS9900 environment, so word alignment is sufficient for generated word loads and stores.

## Literal Handling

Double literals are collected during backend layout and emitted into the program data area after string literals, aligned to a 2-byte boundary.

Each literal is assigned a backend symbol such as:

```text
$float_1_5
```

The symbol address resolves into the data area, normally at `0xC000 + offset` for resident data pages.

Loading a double literal copies four words from the literal address into `R1-R4`:

```asm
LI  R9, $float_1_5
MOV *R9, R1
MOV @>0002(R9), R2
MOV @>0004(R9), R3
MOV @>0006(R9), R4
```

The register order is the in-memory word order:

| Register | Bytes     |
| -------- | --------- |
| `R1`     | bytes 0-1 |
| `R2`     | bytes 2-3 |
| `R3`     | bytes 4-5 |
| `R4`     | bytes 6-7 |

## Registers Used For Double Values

Within compiler-generated expression code, a computed `double` value is held in `R1-R4`.

This is an internal compiler convention only. It is not the FCMD helper calling convention. Before calling FCMD helper functions, generated code must spill the 8-byte value to memory and pass a pointer.

## FCMD Helper Functions

Force Command provides GCC-compatible helper stubs at fixed addresses:

| Helper                                | Address  | Operation             |
| ------------------------------------- | -------- | --------------------- |
| `__adddf3`                            | `0x2010` | double addition       |
| `__subdf3`                            | `0x2014` | double subtraction    |
| `__muldf3`                            | `0x2018` | double multiplication |
| `__divdf3`                            | `0x201C` | double division       |
| `d_compare` / ordered compare helpers | `0x2020` | ordered comparison    |
| `__eqdf2`                             | `0x2024` | equality comparison   |
| `__floatsidf`                         | `0x2028` | `int` to double       |
| `__fixdfsi`                           | `0x202C` | double to `int`       |

These helpers are implemented by FCMD and the TI ROM real-number routines. They expect TI radix-100 real values.

### Helper Calling Convention

The double arithmetic and comparison helpers take pointer arguments, not register-resident double words.

| Helper class                | Input registers                                               | Return            |
| --------------------------- | ------------------------------------------------------------- | ----------------- |
| binary arithmetic           | `R1 = pointer to left double`, `R2 = pointer to right double` | double in `R1-R4` |
| ordered/equality comparison | `R1 = pointer to left double`, `R2 = pointer to right double` | int in `R1`       |
| `__fixdfsi`                 | `R1 = pointer to double`                                      | int in `R1`       |
| `__floatsidf`               | int in `R1`                                                   | double in `R1-R4` |

This point is important: `__fixdfsi` begins by dereferencing `R1`. Passing the high word of a double in `R1` corrupts execution because the helper treats it as an address.

Generated calls preserve `R8` around helper calls — the same R8 save/restore is applied around all external calls, including FCMD/GCC helper calls.

## Stack Temporaries For Helper Calls

For helper calls that require pointer arguments, generated code spills double values to temporary stack memory.

For a single double argument, such as `(int)d`:

```asm
; R1-R4 contain d
AI  R10, >FFFE
MOV R4, *R10
AI  R10, >FFFE
MOV R3, *R10
AI  R10, >FFFE
MOV R2, *R10
AI  R10, >FFFE
MOV R1, *R10
MOV R10, R1
BL  @__fixdfsi
AI  R10, >0008 ; drop double arg
```

The pushes are intentionally in reverse register order so the final memory block at `R10` is in normal double order:

| Address  | Content                         |
| -------- | ------------------------------- |
| `0(R10)` | `R1` before the call, bytes 0-1 |
| `2(R10)` | `R2` before the call, bytes 2-3 |
| `4(R10)` | `R3` before the call, bytes 4-5 |
| `6(R10)` | `R4` before the call, bytes 6-7 |

For binary arithmetic, the compiler evaluates the right operand first, then the left operand. It spills both values as adjacent 8-byte blocks and passes pointers:

```asm
; stack after spills:
;   R10+0  left double
;   R10+8  right double
MOV R10, R1
MOV R10, R2
AI  R2, >0008
BL  @__adddf3
AI  R10, >0010 ; drop double args
```

The result is returned in `R1-R4`.

## Source-Level Operators

The backend lowers operators as follows:

| Source operation     | Lowering                               |
| -------------------- | -------------------------------------- |
| `a + b`              | `__adddf3`                             |
| `a - b`              | `__subdf3`                             |
| `a * b`              | `__muldf3`                             |
| `a / b`              | `__divdf3`                             |
| `a == b`, `a != b`   | `__eqdf2` plus boolean normalization   |
| `<`, `<=`, `>`, `>=` | `d_compare` plus boolean normalization |
| `(int)d`             | `__fixdfsi`                            |
| `(double)i`          | `__floatsidf`                          |

Unary negation of a double currently flips the sign byte directly in the register-resident value. This must stay consistent with TI radix-100 sign representation.

## Function Parameter Passing

Internal compiler-generated function calls pass `double` arguments the same way FCMD/GCC helper functions do: by pointer to 8-byte TI real storage.

This keeps source-level generated functions consistent with `tms9900-gcc` code used by FCMD. It also avoids treating one `double` as four independent argument registers at call boundaries.

Rules:

- A scalar word argument consumes 1 slot.
- A `double` argument consumes 1 slot containing a pointer.
- Register slots 0-6 map to `R1-R7`.
- The pointer may refer to a stack temporary, a local frame slot, global data, or another addressable 8-byte object.
- Current generated calls conservatively stage double expression arguments into stack temporaries and pass pointers to those temporaries.
- The caller removes any stack temporaries after the call returns.
- Double return values are still returned by value in `R1-R4`.

Example register mapping for `double f(double x, double y)`:

| Slot | Register | Meaning        |
| ---- | -------- | -------------- |
| 0    | `R1`     | pointer to `x` |
| 1    | `R2`     | pointer to `y` |

The callee copies each pointed-to 8-byte value into its own frame slot during the prologue. Source code can then treat parameters like ordinary local `double` values.

For a call such as `f(1.5, 2.5)`, generated code stages two stack temporaries:

```text
R10+0  left argument temporary, 8 bytes
R10+8  right argument temporary, 8 bytes
```

Then it passes pointers:

```asm
MOV R10, R1
MOV R10, R2
AI  R2, >0008
BL  @f
AI  R10, >0010 ; drop call args
```

If pointer arguments themselves ever exceed the register slots, stack-passed pointer words are located after the callee prologue at:

```text
R8 + frameSize + 2 + stackWordOffset * 2
```

The `+2` skips the saved return address above the current frame. The stack slot contains a pointer to double storage, not the 8-byte double value itself.

## Stack Frame Layout

The function prologue saves `R11`, allocates the full frame, stores the caller frame pointer at `0(R8)`, then copies parameters into frame slots.

Frame layout:

| Area                        | Location                                     |
| --------------------------- | -------------------------------------------- |
| saved caller frame pointer  | `0(R8)`                                      |
| parameters                  | positive offsets from `R8`                   |
| locals                      | after parameters, positive offsets from `R8` |
| saved page value, if needed | final word of the frame                      |

Double parameters and locals reserve 8 bytes and are aligned to 2 bytes.

Double values are copied with four word moves. Loads and stores use the normal memory order:

```asm
MOV *addr, R1
MOV @>0002(addr), R2
MOV @>0004(addr), R3
MOV @>0006(addr), R4
```

Stores use the inverse order to memory:

```asm
MOV R1, *addr
MOV R2, @>0002(addr)
MOV R3, @>0004(addr)
MOV R4, @>0006(addr)
```

## Global And Data Handling

Global `double` objects reserve 8 bytes and are placed in the normal data layout with 2-byte alignment.

Double literal constants are not globals. They are backend-managed data symbols emitted after string literals and before globals. This matters because string literals and double literals share the same data page system and page-switching analysis.

Current limitations:

- Runtime access to global `double` variables is supported by normal 8-byte load/store code.
- Global initializer support is still scalar-width limited in `writeScalar`; constant global `double` initializers are not fully implemented yet.
- Array storage for `double` is supported, with 8-byte element stride.

## Page Mapping Notes

Double literals participate in data page tracking. If a function references a double literal, the literal's page is included in that function's data page use set.

For resident data pages, literal addresses are direct `0xC000 + offset` addresses. For paged data pages, the backend uses the page-relative offset with the existing SAMS data-page model.

Functions that need page save/restore perform the same page handling for double literals as they do for string literals and globals.

## Register Clobbering Rules

Generated code must assume FCMD/GCC helper calls may clobber registers used as scratch by GCC helper code.

Current backend rules:

- `R8` is preserved around double helper calls via the standard external-call save/restore.
- Treat helper results as replacing `R1-R4` for double-returning helpers.
- Treat helper results as replacing `R1` for int-returning helpers.
- Do not keep live generated-code values in `R2-R7` or `R9` across helper calls unless they have been spilled.
- Use explicit stack temporary cleanup after helper calls.

## Debugging Checklist

When a double program fails early, check these first:

- Literal bytes are TI radix-100, not IEEE-754.
- Literal bytes are written at the same data offset used by the resolved `$float_*` symbol.
- Calls to `__fixdfsi`, `__adddf3`, `__subdf3`, `__muldf3`, `__divdf3`, `__eqdf2`, and `d_compare` pass pointers in `R1` and `R2`, not double words.
- `R8` is restored after helper calls before any frame-relative access.
- Any stack temporary space used for helper pointer arguments is dropped before returning or continuing evaluation.
- Stack-passed double function arguments are loaded from `R8 + frameSize + 2 + offset`, not from a fixed `R8 + 4` address.
