# Variables API (`var_`)

Reads and writes Force Command's **shell environment variables** -- the same
store the `NAME=value` command-line assignments and `$NAME` substitutions use,
and the same one the shell's `ENV` command lists.

## Function Reference

### `var_get`

```c
int var_get(char* name, char* buf, int limit)
```

Looks up an environment variable and copies its value into the caller's
buffer.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `name` | `char*` | Variable name. **Case-insensitive**; the caller's buffer is not modified. Maximum length 10 characters. |
| `buf` | `char*` | Destination buffer for the NUL-terminated value. |
| `limit` | `int` | Capacity of `buf` in bytes, including the terminator. |

**Returns:** `1` when the variable was found and copied, `0` when it is not
set (or the name/buffer/limit is invalid). Test it explicitly:

```c
if (var_get("PATH", buf, 128)) { term_puts(buf); }
```

**Details:**

- The value is copied into your buffer; it remains valid independently of
  later `var_set`/dictionary changes.
- If the value is longer than `limit - 1`, it is truncated to fit.
- `buf[0]` is set to NUL before the lookup, so an unset variable leaves an
  empty string.

---

### `var_set`

```c
void var_set(char* name, char* value)
```

Creates or updates an environment variable.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `name` | `char*` | Variable name, 1..10 characters (longer is rejected). Case is normalized to upper internally; the caller's buffer is not modified. |
| `value` | `char*` | New value, up to 80 characters. **`NULL` or an empty string deletes the variable.** |

**Returns:** nothing.

**Details:**

- A name or value that exceeds the limits prints an error to the terminal and
  makes **no change**; it does not crash, but be aware output can appear.
- The store is **RAM-only**: assignments do not persist to TIPI or any config
  file and are lost on reboot.
- Setting persists into the shell environment after your program exits, so a
  program can leave variables behind for later commands (use deletion to clean
  up).
- `var_set("NAME", "value")` is equivalent to the shell line `NAME=value`.

## Common Variables

| Name | Meaning |
| ---- | ------- |
| `PATH` | Semicolon-separated search path for executables (`;`-delimited -- parse with `str_token_next`). |
| `CLOCK` | Which clock device `time_get` uses (set at boot). |
| `WIDTH` | Console width override. |

## See Also

- [Execution API](exec.md) -- commands see the same environment.
- [String API](str.md) -- parsing multi-value variables.
