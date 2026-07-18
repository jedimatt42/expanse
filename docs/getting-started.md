# Getting Started

## What is Expanse?

Expanse for ForceCommand is a C-like language that compiles directly to native
TMS9900 machine code for the TI-99/4A home computer. Programs run under the
Force Command environment and can call Force Command APIs for terminal I/O,
file access, graphics, speech synthesis, networking, and more.

## System Requirements

- A TI-99/4A emulator (such as MAME) or real hardware with Force Command to run
  the compiled programs.

## Installing the Compiler

The Expanse compiler is distributed as a single native executable.

- **Linux / macOS:** Place the `expanse` binary somewhere in your `PATH`.
- **Windows:** Place `expanse.exe` somewhere in your `PATH`.

## Compiling a Program

```sh
expanse hello.xfc --output HELLO
```

The compiler reads `hello.xfc` and writes a TIFILES `PROGRAM` file named
`HELLO` that you can load on your TI-99/4A.

Use `--raw` to write a raw executable binary instead:

```sh
expanse hello.xfc --output HELLO.raw --raw
```

Use `--dump` to also write a disassembly dump:

```sh
expanse hello.xfc --output HELLO --dump hello.dump
```

Use `@bank(N)` before a function definition to place it in a specific SAMS bank:

```c
@bank(1)
void draw_scene() {
    // ...
}
```

Functions without an annotation are automatically assigned to banks by the compiler.

Use `@asm` before a function definition to author its body directly in TMS9900 assembly. The compiler emits no prologue or epilogue — the body is fully self-contained, including the return sequence (`B *R11`):

```c
@asm
int add(int a, int b) {
    A b, a       ; a += b   (b is an alias for R2, a is an alias for R1)
    B *R11       ; return to caller
}
```

Inside `@asm` bodies:

- A bare parameter name resolves to its incoming argument register (`R1` for the first parameter, `R2` for the second, and so on through `R7`).
- `@name` references a global variable, function entry point, or string literal by symbol; resolution is identical to compiled Expanse code (cross-bank `BL @target` is auto-trampolined).
- Local labels (`name:`) and branches (`jmp name`, `jeq name`, …) are supported.
- Comments start with `;`. Each statement goes on its own line.
- `@asm` and `@bank(N)` may be combined in any order on the same function.

See `examples/asm.xfc` for a complete example, and `internal-docs/tms9900-abi.md` for the full `@asm` body contract.

Use `--not-screen-safe` to mark the program as not screen-safe:

```sh
expanse game.xfc --output GAME --not-screen-safe
```

By default the program header marks it as screen-safe (`0xFCFC`), which means
Force Command will not reset the screen when the program finishes. Pass
`--not-screen-safe` to write `0x0000` instead, signaling Force Command to
restore the screen on return.

Use `--lsp` to run the compiler as a Language Server Protocol server for editor integrations:

```sh
expanse --lsp
```

Language-server mode communicates over stdio, does not require `--output`, and does not write binaries or dumps.

## Output Files

By default the compiler writes a single file:

| File                | Description                                              |
| ------------------- | -------------------------------------------------------- |
| `PROGRAM` (TIFILES) | A TIFILES-format file you can transfer to your TI-99/4A. |

Add `--raw` to write a raw executable image instead (no TIFILES header).
Add `--dump <dumpfile>` to also produce a disassembly dump for debugging.

## Hello World

```c
int main(char* args) {
    term_puts("Hello, TI-99/4A!\n");
    return 0;
}
```

Save as `hello.xfc` and compile:

```sh
expanse hello.xfc --output HELLO
```

Transfer the `HELLO` file to your emulator or real hardware and run it from the
Force Command prompt.

## CLI Reference

```
expanse <source.xfc> --output <file> [--raw] [--dump <dumpfile>] [--not-screen-safe]
expanse --lsp
```

- `--output <file>`: Output file path (required).
- `--raw`: Write raw executable instead of TIFILES PROGRAM.
- `--dump <dumpfile>`: Write disassembly dump to file.
- `--not-screen-safe`: Mark the program as not screen-safe (default is screen-safe).
- `--lsp`: Run as a Language Server Protocol server over stdio.

### Bank Assignment

Place a function in a specific SAMS bank by annotating its definition:

```c
@bank(1)
void my_function() { ... }
```

The bank ID must be a non-negative integer literal. Functions without an annotation are automatically packed into banks by the compiler, with `main` always placed in bank 0.

### `@asm` Bodies

Implement a function in raw TMS9900 assembly by annotating it with `@asm`. The compiler emits no prologue or epilogue; the body must include its own `B *R11` return. Parameters arrive in `R1..R7` in declaration order; parameter names in the signature act as register aliases inside the body.

```c
@asm
int add(int a, int b) {
    A b, a        ; a (R1) += b (R2)
    B *R11        ; return
}
```

`@name` inside an `@asm` body references a global, function, or string-literal symbol and is resolved at finalize time. Local labels and branch instructions are supported (`loop: ... jmp loop`). `@asm` and `@bank(N)` may be combined in any order on the same function.
