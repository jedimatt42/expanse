# String Utilities API (`str_`, `hex_`)

Null-terminated string and number-conversion helpers, all implemented in FC's
banked runtime. The two `hex_` functions live here because they are the
hexadecimal siblings of the `str_` converters.

**Static buffer warning:** `str_from_uint`, `hex_from_uint`, and
`str_from_float` each return a pointer into **one private static buffer owned
by that function**. Calling the same function again overwrites the previous
result; different functions do not clobber each other. Copy results with
`str_copy` if you need to keep two at once. None of these are re-entrant or
interrupt-safe.

**ROM string constants:** string literals in an Expanse program live in the
executable image, which is RAM -- fine to mutate. But never pass a literal to
`str_token` from an context where you assumed immutability: it **rewrites the
input** by replacing delimiters with NUL.

## Function Reference

### `hex_from_uint`

```c
char* hex_from_uint(int value)
```

Converts a 16-bit value to hexadecimal text.

**Parameters:** `value` -- treated as unsigned 16-bit (e.g. `0xFFFF` ->
`"FFFF"` even though the `int` is negative).

**Returns:** pointer to a static 5-byte buffer holding **exactly four uppercase
hex digits with leading zeros** and a NUL (`"0000"`..`"FFFF"`). No prefix.
Clobbered by the next call.

---

### `hex_to_int`

```c
int hex_to_int(char* s)
```

Parses a hexadecimal string.

**Parameters:** `s` -- optional leading whitespace, optional single `+`/`-`
sign, then hex digits. **Only `0-9` and uppercase `A-F` are recognized** --
lowercase letters stop the parse (`"1f"` yields 1, `"ff"` yields 0). No `0x`
support (a leading `"0x"` stops at the `x` and yields 0).

**Returns:** the value (a 16-bit pattern; `"FFFF"` arrives as -1 in a signed
`int`), or `0` on empty input or when the magnitude exceeds 16 bits.

---

### `str_cat`

```c
char* str_cat(char* dst, char* add)
```

Appends `add` to the end of `dst`.

**Returns:** `dst`. No bounds checking -- `dst` must have room for both plus a
NUL.

---

### `str_cmp`

```c
int str_cmp(char* a, char* b)
```

Byte-wise string comparison.

**Returns:** negative if `a < b`, `0` if equal, positive if `a > b` -- the
magnitude is the difference of the first differing bytes. A strict prefix sorts
before the longer string.

---

### `str_cmp_icase`

```c
int str_cmp_icase(char* a, char* b)
```

Case-insensitive comparison. ASCII `A-Z` folds to lowercase; bytes >= 0x80
compare by unsigned value. Sign convention as `str_cmp`.

---

### `str_copy`

```c
char* str_copy(char* dst, char* src)
```

Copies `src` including its NUL into `dst`.

**Returns:** `dst`. No bounds checking (unlike `str_ncopy`). Code-space/literal
`src` is fine; `dst` must be writable.

---

### `str_endswith`

```c
int str_endswith(char* str, char* suffix)
```

**Returns:** 1 if `str` ends with `suffix`, 0 otherwise. An empty suffix
matches everything. Case-sensitive, byte-wise.

---

### `str_from_basic`

```c
int str_from_basic(char* basicString, char* buf)
```

Converts a **TI BASIC length-prefixed string** (one length byte, then that
many characters, no NUL -- the format used by disk catalogs and `CALL LOAD`
data) into a C string.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `basicString` | `char*` | Points at the length byte. |
| `buf` | `char*` | Destination; needs `length + 1` bytes. |

**Returns:** the number of characters copied (the length byte's value).

---

### `str_from_float`

```c
char* str_from_float(double value)
```

Formats an Expanse `double` (the TI 8-byte radix-100 float) as text.

**Returns:** pointer to a static 80-byte buffer, clobbered by the next call.

**Format rules (no rounding is performed -- up to 14 significant digits are
emitted):**

- Zero prints as `"0"`.
- Negative values print with a leading `-`.
- Ordinary magnitudes print fixed-point with as many fractional digits as the
  mantissa holds, padding small whole numbers with trailing zeros.
- Values below `0.000001` (but not zero) print as `0.000...digits`.
- Very large or very small magnitudes print scientific notation:
  `d.dddde[NN]` or with a negative exponent `d.dddde-NN` (lowercase `e`).

---

### `str_from_uint`

```c
char* str_from_uint(int value)
```

Converts a 16-bit value to decimal text, interpreted **unsigned**.

**Returns:** pointer to a static 8-byte buffer (`"0"` .. `"65535"`, plus NUL).
A negative `int` prints its unsigned magnitude (`-1` -> `"65535"`); there is no
signed formatting anywhere in this family. Clobbered by the next call.

---

### `str_index_of`

```c
int str_index_of(char* str, int c)
```

Finds the first occurrence of byte value `c`.

**Parameters:** `c` is compared byte-wise; pass values 0..255. The NUL
terminator itself is never matched.

**Returns:** the 0-based index, or **-1** when absent.

---

### `str_last_index_of`

```c
int str_last_index_of(char* str, int c, int start)
```

Searches **backwards** for byte `c`, starting at the explicit index `start`
(inclusive) and walking toward index 0.

**Parameters:** `start` must be a valid in-range index (conventionally
`str_len(str) - 1`). It is **not** clamped to the string length, and passing
-1 returns -1 immediately. Searching from beyond the NUL can match garbage
bytes after the terminator.

**Returns:** the found index, or -1.

---

### `str_len`

```c
int str_len(char* s)
```

Counts bytes up to the first NUL. No bounds protection.

---

### `str_ncopy`

```c
char* str_ncopy(char* dst, char* src, int limit)
```

Copies at most `limit` bytes of `src`, **always NUL-terminating** at the stop
point.

**Returns:** `dst`.

**Differences from C `strncpy`:** no NUL padding of the remainder -- bytes
past the copy point keep whatever was in `dst`. Safe truncation: `dst` needs
`min(limit, strlen(src)) + 1` bytes. Use this for anything coming from
untrusted lengths.

---

### `str_set`

```c
void str_set(char* buffer, int value, int limit)
```

**Fills** `limit` bytes of `buffer` with the low byte of `value` (this is a
`memset`, not "set character at index").

**Parameters:** `value` is truncated to 8 bits; `limit` is the byte count and
is never checked against the real size of `buffer`. No NUL termination is
added -- `str_set(buf, 0, sizeof buf)` is the idiom for a cleared, terminated
buffer.

**Returns:** nothing.

---

### `str_startswith`

```c
int str_startswith(char* str, char* prefix)
```

**Returns:** 1 if `str` begins with `prefix`, else 0. Empty prefix matches.
Null-safe on `str` (returns 0).

---

### `str_to_int`

```c
int str_to_int(char* s)
```

Parses a decimal integer.

**Behavior:** skips leading whitespace (any byte <= 32); accepts an optional
sign (`-` then also an optional `+`); consumes `0-9` until any other
character, which ends the parse silently.

**Returns:** the value; `0` for empty/no-digits input, and `0` on overflow --
the 16-bit accumulator that wraps returns 0 rather than clamping, so values
outside `0..32767` magnitude come back as 0.

---

### `str_token`

```c
char* str_token(char* str, int delim)
```

Destructive tokenizer with classic `strtok` semantics and a single global
cursor.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `str` | `char*` | The string to tokenize on the **first** call; pass `0` (NULL) on subsequent calls to resume where the last token ended. Must be writable RAM -- delimiters are overwritten with NUL. |
| `delim` | `int` | A single delimiter byte value. |

**Returns:** pointer **into `str`** at the next token (leading delimiters
skipped, so no empty tokens), or `0` when exhausted.

**Details:** because state is one global cursor, two strings cannot be
tokenized with this function simultaneously -- use `str_token_next` for that,
or finish one loop before starting another. The next call from FC's own
`str_token(0, ...)` convention resumes from the cursor; nothing resets it
except starting a new tokenization with a non-null `str`.

---

### `str_token_next`

```c
char* str_token_next(char* dst, char* str, int delim)
```

Stateless, non-destructive token extraction -- the cursor travels through the
caller's variables instead of a global.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `dst` | `char*` | Receives the token, NUL-terminated. No size limit -- size it yourself for the longest expected token. |
| `str` | `char*` | The remaining string, or the cursor returned by the previous call. Pass `0` to signal end-of-iteration (writes an empty `dst`, returns `0`). |
| `delim` | `int` | Delimiter byte value. |

**Returns:** a pointer **into `str` past the delimiter** -- the cursor for the
next call -- or `0` when there is nothing after the delimiter.

**Details:** unlike `str_token`, **empty tokens are preserved** (`"a;;b"`
yields `"a"`, `""`, `"b"`), and the input is never modified. The idiomatic
loop:

```c
char* cursor = path;
while (str_token_next(entry, cursor, ';') != 0) {
  if (entry[0] == 0) continue;   // skip empties if you want strtok-style
  ...
}
```

---

### `str_token_peek`

```c
char* str_token_peek(char* str, int delim)
```

Returns the **next token without consuming it**.

**Parameters:** same convention as `str_token`: pass the string on first use,
`0` to peek relative to the global cursor position.

**Returns:** pointer to a shared static 256-byte buffer holding the copy, or
`0` when exhausted. Each call overwrites the previous peek. Tokens longer than
255 bytes overflow that buffer.

**Details:** does not mutate the input and does not advance the `str_token`
cursor, so the standard pattern is peek-to-inspect, then `str_token(0, delim)`
to actually advance.

## Summary Tables

### Not-found / false conventions

| Function | Failure indicator |
| -------- | ----------------- |
| `str_index_of`, `str_last_index_of` | -1 |
| `str_token`, `str_token_peek`, `str_token_next` | `0` (NULL) |
| `str_cmp`, `str_cmp_icase` | sign of result |
| `str_startswith`, `str_endswith` | 0 |
| `str_to_int`, `hex_to_int` | 0 (also a legitimate value) |

### Buffer ownership

| Function | Buffer | Size | Reuse behavior |
| -------- | -------- | ---- | -------------- |
| `str_from_uint` | private static | 8 | clobbered by next call |
| `hex_from_uint` | private static | 5 | clobbered by next call |
| `str_from_float` | private static | 80 | clobbered by next call |
| `str_token_peek` | shared static `peekbuf` | 256 | clobbered by next call |
| others | caller-owned | -- | -- |

## See Also

- [TIPI API](tipi.md) and [Socket Buffer API](sockbuf.md) -- network strings.
- [Terminal API](terminal.md) -- printing the results.
