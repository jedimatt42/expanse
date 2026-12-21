# Language Reference

## Lexical Structure

### Identifiers

```
identifier  = letter , { letter | digit | "_" } ;
letter      = "A".."Z" | "a".."z" | "_" ;
digit       = "0".."9" ;
```

### Integer Literals

```
integer-literal = decimal-literal | hex-literal ;
decimal-literal = digit , { digit } ;
hex-literal     = "0" , ("x" | "X") , hex-digit , { hex-digit } ;
```

### Double Literals

```
double-literal = digit , { digit } , "." , digit , { digit } ;
```

A `double` literal is written as an integer part, a decimal point, and a
fractional part. At least one digit is required on each side of the decimal
point. Examples: `3.14`, `1.0`, `0.5`, `100.25`.

Double literals are the only way to produce a `double` value at compile time.
They are encoded as TI radix-100 8-byte values at compile time (see
[Data and Memory](data-and-memory)).

### Character Literals

Single-quoted character: `'A'`, `'\n'`, `'\\'`.

Supported escapes: `\n`, `\r`, `\t`, `\\`, `\'`, `\0`.

### String Literals

Double-quoted string: `"hello"`. Same escape sequences as char literals.

### Comments

```c
// line comment
/* block comment */
```

## Keywords

```
int  char  bool  void  double  handle  funcptr
if  else  while  for  return  break  continue
struct  union  enum  typedef  sizeof
switch  case  default
true  false  pattern
```

## Compiler-Provided Constants

The compiler reserves the `XFC_` prefix and provides these constants without declaration:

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

Compile date and time are captured once per compiler invocation using local wall-clock
time. Integer constants work in constant expressions, enum values, `case` labels, and
global initializers. String constants behave like string literals and allocate no
program storage when unused. `XFC_*` names are reserved and conflict with user
declarations.

## Type System

### Primitive Types

| Type      | Size    | Description                                                                        |
| --------- | ------- | ---------------------------------------------------------------------------------- |
| `int`     | 2 bytes | 16-bit signed integer (`-32768` to `32767`)                                        |
| `char`    | 1 byte  | 8-bit unsigned character, promoted to `int` in expressions                         |
| `bool`    | 2 bytes | Boolean, represented as `0` or `1`                                                 |
| `void`    | 0 bytes | No value (function return type only)                                               |
| `double`  | 8 bytes | TI radix-100 real number (see [Data and Memory](data-and-memory))                  |
| `handle`  | 4 bytes | 32-bit SAMS heap descriptor (see [Data and Memory](data-and-memory))               |
| `funcptr` | 4 bytes | 32-bit function pointer `{bank, address}` (see [Data and Memory](data-and-memory)) |

### Derived Types

- **Pointers**: `int*`, `char*`, etc. -- native 16-bit CPU addresses.
- **Arrays**: `int arr[10]` -- fixed-size, decay to pointers in expressions.
- **Structs**: `struct Name { members };` -- aggregate with named fields.
- **Unions**: `union Name { members };` -- overlapping fields.
- **Typedef**: `typedef existing_type alias;` -- type aliases.
- **Enum**: `enum Name { A, B, C };` -- named integer constants.

### Type Specifier Grammar

```
type-specifier = "int" | "char" | "bool" | "void"
               | "handle" [ "<" aggregate-type-specifier ">" ]
               | "funcptr" [ "<" type-specifier "(" [ type-list ] ")" ">" ]
               | aggregate-type-specifier
               | typedef-name ;

aggregate-type-specifier = "struct" identifier | "union" identifier ;
```

## Declarations

### Translation Unit

A source file is a sequence of declarations:

```ebnf
translation-unit = { declaration } ;
```

### Global Variables

```c
int counter;
char buffer[256];
int* ptr;
```

Global variables may have initializers:

```c
int answer = 42;
char* greeting = "hello";
int values[3] = { 1, 2, 3 };
```

### Functions

```c
int add(int a, int b) {
    return a + b;
}

void print_summary() {
    term_puts("done\n");
}
```

The entry point is `main(char* args)`. It receives command-line arguments as a
single C string (the text after the program name on the Force Command command
line).

#### Bank Assignment

Use `@bank(N)` before a function definition to place it in a specific SAMS bank:

```c
@bank(1)
void draw_scene() {
    // ...
}
```

Functions without an annotation are automatically assigned to banks by the compiler.

#### `@asm` Bodies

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

## Expressions

### Operator Precedence (highest to lowest)

| Precedence      | Operators                                                     | Associativity |
| --------------- | ------------------------------------------------------------- | ------------- |
| 1 (primary)     | `identifier` `literal` `(expr)`                               | --            |
| 2 (postfix)     | `[]` `()` `.` `->` `++` `--`                                  | left-to-right |
| 3 (unary)       | `++x` `--x` `-x` `!x` `~x` `&x` `*x` `(type)x` `sizeof(type)` | right-to-left |
| 4               | `*` `/` `%`                                                   | left-to-right |
| 5               | `+` `-`                                                       | left-to-right |
| 6               | `<<` `>>`                                                     | left-to-right |
| 7               | `<` `<=` `>` `>=`                                             | left-to-right |
| 8               | `==` `!=`                                                     | left-to-right |
| 9               | `&`                                                           | left-to-right |
| 10              | `^`                                                           | left-to-right |
| 11              | `\|`                                                          | left-to-right |
| 12              | `&&`                                                          | left-to-right |
| 13              | `\|\|`                                                        | left-to-right |
| 14 (assignment) | `=` `+=` `-=` `*=` `/=` `%=` `&=` `\|=` `^=` `<<=` `>>=`      | right-to-left |
| 15 (comma)      | `,`                                                           | left-to-right |

### Unary Operators

| Operator       | Meaning                                                      |
| -------------- | ------------------------------------------------------------ |
| `++x`          | Pre-increment (adds 1, *or pointer-sized step for pointers*) |
| `--x`          | Pre-decrement                                                |
| `x++`          | Post-increment                                               |
| `x--`          | Post-decrement                                               |
| `-x`           | Arithmetic negation                                          |
| `!x`           | Logical NOT (`0` → `1`, nonzero → `0`)                       |
| `~x`           | Bitwise NOT (one's complement)                               |
| `&x`           | Address-of (requires lvalue)                                 |
| `*x`           | Dereference (pointer required)                               |
| `(type)x`      | Explicit type cast                                           |
| `sizeof(type)` | Compile-time type size in bytes                              |

### Binary Operators

| Category   | Operators                                                |
| ---------- | -------------------------------------------------------- |
| Arithmetic | `+` `-` `*` `/` `%`                                      |
| Comparison | `==` `!=` `<` `<=` `>` `>=`                              |
| Bitwise    | `&` `\|` `^` `<<` `>>`                                   |
| Logical    | `&&` `\|\|`                                              |
| Assignment | `=` `+=` `-=` `*=` `/=` `%=` `&=` `\|=` `^=` `<<=` `>>=` |

### Ternary / Conditional

## Statements

```ebnf
statement = compound-statement | if-statement | switch-statement
           | case-statement | default-statement | while-statement
           | for-statement | return-statement | break-statement
           | continue-statement | expression-statement
           | variable-declaration-statement ;
```

### Compound Statement

```c
{ statement; statement; ... }
```

### If / Else

```c
if (expr) statement [ else statement ]
```

### Switch / Case / Default

```c
switch (expr) {
    case 1:
        /* ... */
        break;
    case 2:
    case 3:
        /* fall-through */
        break;
    default:
        /* ... */
        break;
}
```

- `case` values must be unique integer constant expressions.
- At most one `default` per switch.
- Execution falls through from one case to the next unless a `break` is
  encountered.

### While

```c
while (expr) statement
```

### For

```c
for (init; condition; increment) statement
```

The init may be an expression or a variable declaration.

### Return

```c
return;        // void function
return expr;   // non-void function
```

### Break / Continue

- `break`: exit the nearest `while`, `for`, or `switch`.
- `continue`: advance to the next iteration of the nearest `while` or `for`.

## Semantic Rules

- Arrays are not first-class values; they decay to pointers to their first
  element in expressions. Indexing `a[i]` is `*(a + i)`.
- Pointer arithmetic is scaled by element size.
- Struct members are laid out in declaration order with natural alignment
  (`char` = 1 byte, everything else = 2 bytes).
- Union members all start at offset 0; the union size is the size of its
  largest member rounded up to alignment.
- Aggregate values are not assignable, passable, or returnable by value -- use
  pointers or typed handles instead.
- `.` requires an aggregate lvalue; `->` requires a pointer to an aggregate or
  a typed handle (`handle<struct Name>`).
- Arguments are evaluated left-to-right and passed by value.
- Function names decay to function pointers in value contexts.
- `true` and `false` are boolean literal keywords.
- Enum constants are typed as `int` and produce immediate values in generated
  code (no storage allocated).
- `case` values must be integer constant expressions (may use enum constants).
