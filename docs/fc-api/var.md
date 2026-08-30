# Variables API (`var_`)

Reads and writes Force Command's **shell environment variables** -- the same
store the `NAME=value` command-line assignments and `$NAME` substitutions use,
and the same one the shell's `ENV` command lists.

## Function Reference

### `var_get`

```c
char* var_get(char* name)
```

Looks up an environment variable.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `name` | `char*` | Variable name. **Case-insensitive** -- but note the lookup upper-cases the buffer in place, so pass writable memory, not a value you need preserved. Max useful length 10 characters. |

**Returns:** a pointer to the stored value string, or **`(char*)-1` (0xFFFF)
when the variable is not set** -- this is *not* NULL. Test it explicitly:

```c
char* v = var_get("PATH");
if (v != -1) { term_puts(v); }
```

**Details:**

- The returned pointer aliases FC's internal dictionary storage. It stays
  valid only until the next `var_set`/dictionary change compacts the store --
  **copy anything you intend to keep** (`str_copy` into your own buffer).
- Values come out as NUL-terminated C strings (the dictionary deliberately
  keeps its allocations NUL-padded).

---

### `var_set`

```c
void var_set(char* name, char* value)
```

Creates or updates an environment variable.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `name` | `char*` | Variable name, 1..10 characters (longer is rejected). Case is normalized to upper; the caller's buffer is modified. |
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
