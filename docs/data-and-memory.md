# Data and Memory

## Primitive Type Sizes

| Type | Size | Alignment | Notes |
|------|------|-----------|-------|
| `int` | 2 bytes | 2 | 16-bit signed |
| `char` | 1 byte | 1 | 8-bit unsigned |
| `bool` | 2 bytes | 2 | `0` or `1` |
| pointer (`int*`, `char*`, etc.) | 2 bytes | 2 | Native 16-bit CPU address |
| `double` | 8 bytes | 2 | TI radix-100 real number |
| `handle` | 4 bytes | 2 | SAMS heap descriptor (2 words) |
| `funcptr` | 4 bytes | 2 | `{bank, address}` (2 words) |

## Arrays

Arrays have fixed size known at compile time:

```c
int values[10];
char name[32];
```

- Array indexing `a[i]` is equivalent to `*(a + i)`.
- In expressions, array values decay to pointers to their first element.
- Multidimensional arrays use nested syntax: `int matrix[4][4]`.
- Array parameters are adjusted to pointers.

### Pattern Initializer

`char` arrays may be initialized with a visual bitmap using the `pattern` keyword,
for sprite and character pattern data:

```c
// 8×8 sprite pattern (1 byte per row)
char arrow[8] = pattern {
  ...XX...
  ..XXXX..
  .X.XX.X.
  ...XX...
  ...XX...
  ...XX...
  ...XX...
  ...XX...
};

// 16×16 high-res sprite pattern (2 bytes per row, 32 bytes total)
char pointer[32] = pattern {
  ...............X
  .XXXXXX.........
  .XXXXX..........
  .XXXX...........
  .XXXXX..........
  .XX.XXX.........
  .X...XXX........
  ......XX........
  ................
  ................
  ................
  ................
  ................
  ................
  X...............
  ................
};
```

- `.` represents a 0 bit; `X` represents a 1 bit; bits are stored MSB-first.
- Row width must be 8 (1 byte per row) or 16 (2 bytes per row).
- 16-wide patterns divide the grid into four 8×8 quadrants stored in
  column-major order: Q1 (top-left, bytes 0–7), Q3 (bottom-left, bytes 8–15),
  Q2 (top-right, bytes 16–23), Q4 (bottom-right, bytes 24–31).
- Only valid at file scope (global variable declarations).

## Strings

String literals produce null-terminated `char` arrays stored in the program's
data section:

```c
char* msg = "hello";
char buffer[] = "world";
```

String literals may be used to initialize `char` arrays. The compiler provides
standard string utility functions through the FC API (`fc_str_copy`,
`fc_str_len`, `fc_str_cmp`, etc.).

## Pointers

Pointers hold 16-bit CPU addresses:

```c
int x = 42;
int* p = &x;
*p = 99;            // x is now 99
```

- Pointer arithmetic is scaled by the element size: `p + n` advances by
  `n * sizeof(*p)` bytes.
- The `&` operator takes the address of an lvalue.
- The `*` operator dereferences a pointer.

## Structs

```c
struct Point {
    int x;
    int y;
};

int main() {
    struct Point pt;
    pt.x = 10;
    pt.y = 20;
    return pt.x + pt.y;
}
```

- Members are laid out in declaration order.
- Alignment: `char` members at byte boundaries, all others at 2-byte
  boundaries.
- Aggregate values cannot be assigned, passed, or returned by value -- use
  pointers instead.
- Member access: `.` for direct values, `->` for pointers.

## Unions

```c
union Value {
    int i;
    char c;
};
```

- All members start at offset 0.
- The union size equals the size of its largest member, rounded up to the
  alignment requirement.

## Typedef

```c
typedef int my_int;
typedef char* string;
typedef struct { int x; int y; } Point;
typedef Point* PointPtr;
```

Typedefs create type aliases usable in subsequent declarations. Anonymous
struct/union definitions in a typedef use the typedef name as the aggregate
identity.

## Enum

```c
enum Color { RED, GREEN, BLUE };
enum Flags { A = 1, B = 2, C = 4 };

int main() {
    int c = RED;
    return c;
}
```

- First constant defaults to 0; subsequent constants auto-increment by 1.
- Explicit values may be constant expressions (including other enum constants).
- Enum constants live in the global namespace and conflict with variable and
  function names.
- Enum constants are compile-time `int` values -- no storage is allocated.

## Handle Type

The `handle` type is a 32-bit SAMS heap descriptor for accessing memory beyond
the CPU's normal 16-bit address space. A handle consists of two 16-bit words:
`{offset:12, pad:4} + {page_id:16}`.

```c
handle h;                          // untyped handle (4 bytes)
handle<struct Node> hnode;         // typed handle for struct Node
```

Dereferencing a handle (`*h`) calls `__deref_handle` to map the handle's page
into a 4K SAMS heap window and returns the resident 16-bit address. Handle
values are dereferenceable and support `->` member access when typed.

- Handle-to-handle assignment copies all 4 bytes.
- Typed handles (`handle<struct Name>`) allow `->` member access without
  manual dereference.
- Passing handles to FC API calls is limited to 2 handle arguments per call
  (due to a 2-window SAMS heap LRU limit: heap windows at `0xE000` and
  `0xF000`).

Built-in heap management:

| Function | Purpose |
|----------|---------|
| `fc_cc_malloc(int size, handle* out)` | Allocate SAMS heap pages |
| `fc_cc_calloc(int count, int size, handle* out)` | Allocate and zero pages |
| `fc_cc_free(handle* h)` | Free SAMS heap pages |

## Funcptr Type

The `funcptr` type is a 32-bit function pointer `{bank, address}` used for
cross-bank calls through the SAMS trampoline.

```c
funcptr<void(int)> callback;       // typed function pointer
```

A bare `funcptr` is equivalent to `funcptr<void(void)>`. Function-to-pointer
decay occurs when a function name is used in a value context (assignment,
argument passing). Indirect calls through a `funcptr` use the SAMS trampoline
for cross-bank dispatch. Passing an Expanse function as a callback to an FC API
that expects a `funcptr` parameter generates an adapter stub that saves/restores
the code window mapping.

## Sizeof Operator

```c
int s = sizeof(int);       // → 2
int c = sizeof(char);      // → 1
int p = sizeof(int*);      // → 2
int h = sizeof(handle);    // → 4
int f = sizeof(funcptr);   // → 4
int a = sizeof(int[10]);   // → 20
```

`sizeof` evaluates the type at compile time and is usable in constant
expressions (enum values, `case` labels, global initializers).

## Cast Expressions

```c
int x = (int)'A';           // char to int (zero-extend)
char c = (char)0x1234;      // int to char (truncate to low byte)
int b = (bool)42;           // int to bool (1 if nonzero)
int y = (int)(char*)0xA000; // pointer to int (no-op, same width)
```

Supported conversions:

| Conversion | Semantics |
|------------|-----------|
| `char` → `int` | Zero-extend (already the case in registers) |
| `int` → `char` | Truncate to low byte |
| `int`/`char` → `bool` | `1` if nonzero, `0` if zero |
| `bool` → `int`/`char` | No-op (already `0` or `1`) |
| `int` ↔ pointer | No-op (same 16-bit width) |
| `char` ↔ pointer | Truncate or zero-extend, then treat as address |
| `double` → `int` | Truncate via `__fixdfsi` helper |
| `int` → `double` | Promote via `__floatsidf` helper |

Casts to `void` or array types are errors.
