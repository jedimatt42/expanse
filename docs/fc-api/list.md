# List API (`list_`)

A tiny fixed-buffer **stack of byte blobs** with an eviction policy: pushing
onto a full list silently discards the oldest entries to make room. Force
Command uses it for its own bookkeeping; it is exported so programs can build
the same kind of bounded recent-item ring (key logs, undo rings, message
queues) without writing the buffer juggling themselves.

Entries are length-prefixed and stored **inside one flat caller-owned
buffer**; the newest entry always sits at the front.

## The Structures (pre-defined)

```c
struct List {
  char* addr;      // start of the buffer -- head of the stack
  char* end;       // one past the last used byte
  char* ceiling;   // one past the end of the whole buffer
};

struct ListEntry {
  int length;      // payload byte count
  char data[];     // payload follows immediately; NOT NUL-terminated
};
```

```c
struct List myStack;      // control block, anywhere
char myBuf[1024];         // storage, anywhere (must outlive the List)
```

## Function Reference

### `list_get`

```c
struct ListEntry* list_get(struct List* list, int index)
```

Peeks at an entry without removing it.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `list` | `struct List*` | The list. |
| `index` | `int` | `0` = newest, `1` = next-oldest, and so on. |

**Returns:** pointer **into the list's buffer** to the entry header (use
`entry->length`, then `entry + 1` bytes of data), or `0` when the index runs
off the end or the list is empty.

**Details:** the pointer is invalidated by any subsequent `list_push`/
`list_pop` (entries shift in memory). Copy what you need.

---

### `list_init`

```c
void list_init(struct List* list, void* buffer, void* ceiling)
```

Binds a list to a flat buffer spanning `[buffer, ceiling)`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `list` | `struct List*` | Control block to initialize. |
| `buffer` | `void*` | CPU address of the storage. |
| `ceiling` | `void*` | One past the last usable byte (pass `buffer + size`). |

**Returns:** nothing. The buffer starts empty; its contents are untouched.

---

### `list_pop`

```c
void list_pop(struct List* list, char* buffer, int limit)
```

Removes the **newest** entry and copies it out.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `buffer` | `char*` | Destination for the payload. |
| `limit` | `int` | Maximum bytes to copy. |

**Returns:** nothing.

**Details:** no-ops on an empty list. If `limit` is smaller than the entry,
the copy is **truncated with no indication** and no NUL is appended -- fetch
the true size first with `list_get(list, 0)->length` when that matters.

---

### `list_push`

```c
void list_push(struct List* list, char* buffer, int length)
```

Adds a new entry at the head, copying `length` bytes from `buffer`.

**Parameters:** as pop, but `length` is exact.

**Returns:** nothing.

**Details:**

- Each entry costs `2 + length` bytes (16-bit length word + payload).
- When the buffer is full, entries are **dropped from the oldest end** until
  the new one fits. Pushing more bytes than the whole buffer can hold never
  succeeds (the trim walks to an empty list); keep pushes clearly smaller
  than the allocation.
- Every push memshifts the existing contents toward the tail -- O(n). This is
  a small-record structure, not a fast path for bulk data.

## Example

```c
struct List recent;
char recentBuf[256];
char line[40];

void remember() {
  list_push(&recent, line, str_len(line));
}

int main() {
  list_init(&recent, recentBuf, recentBuf + 256);
  ...
  str_copy(line, "DSK1.NOTES.TXT");
  remember();
  ...
  // peek newest: entry->length is the byte count, payload follows the
  // 2-byte length word in the list's buffer
  struct ListEntry* e = list_get(&recent, 0);
  if (e != 0) {
    int n = e->length;
    ...
  }
  list_pop(&recent, line, 39);   // remove newest into line (bounded copy)
  return 0;
}
```

Expanse models the flexible member as `char data[1]`, which decays to a
`char*` to the payload; index it as `entry->data[i]` for `i` less than
`entry->length`. `list_pop` still copies the payload out for you when a bounded
copy is more convenient.

## See Also

- [String API](str.md) -- payload string handling.
- [SAMS API](sams.md) -- for growable/unbounded storage needs.
