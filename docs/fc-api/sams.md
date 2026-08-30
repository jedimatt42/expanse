# SAMS Memory API (`sams_`)

These functions manage the 32K banking registers of a **SAMS** memory
expansion (Sega Anthropomorphic SAMS compatible, as used by the Force Command
card). SAMS hardware divides CPU memory into sixteen 4K "slots" (`>0000`
through `>F000`), each of which can map any of up to 256 4K **pages** (up to
1 MB of RAM). Force Command uses SAMS to host its own banked code, per-process
memory, and a paging heap.

Two layers are exposed:

1. **Page API** (`sams_map_page`, `sams_alloc_pages`, `sams_free_pages`,
   `sams_read_page`) -- raw page mapping and a shared linear bump allocator.
2. **Heap runtime** (`sams_malloc`, `sams_calloc`, `sams_free`) -- a C-style
   allocator over SAMS pages that hands out 4-byte `handle` descriptors. In
   Expanse these are compiler builtins wired to FC's heap runtime, not
   dispatched API calls.

For the memory-map constraints that make these safe to mix with Expanse code
and data banks, read
[Memory Map and SAMS API Compatibility](../data-and-memory.md#sams-api-compatibility)
first.

## Constants and Layout

| Item | Value |
| ---- | ----- |
| SAMS CRU base | `>1E00` (byte form; bit base `>F000`) |
| CRU bit 0 | map-register write enable -- every map write is bracketed by SBO/SBZ 0 |
| CRU bit 1 | mapper enable (RAM visible when set; console/ROM returns when cleared) |
| CRU bit 2 | wait-state control (set = fast / no wait states) |
| Map register for 4K block `n` | CRU byte address `>4000 + 2n` |
| Reserved pages | page 0 mapped at `>2000`, page 1 at `>3000`; allocation starts at page **2** |
| Heap window pages | the heap runtime maps blocks at `>E000` (and `>F000` for a second live handle page) |

## Function Reference

### `sams_alloc_pages`

```c
int sams_alloc_pages(int count)
```

Reserves `count` contiguous SAMS pages from FC's global page allocator.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `count` | `int` | Number of 4K pages to take. |

**Returns:** the **first page number** of the reserved block. The allocator is
a pure bump pointer -- it **does not fail and never returns -1**: if you ask
for pages past the end of installed memory you get page numbers that map
nothing. Check capacity yourself with `sys_sams_info` (`next_page + count
<= total_pages`) before allocating.

**Details:** `sams_free_pages` only unwinds the most recent allocation, so
treat this as stack discipline. FC's own allocations (process code/data banks)
share the same counter -- everything you allocate is reclaimed when your
process exits.

---

### `sams_calloc`

```c
int sams_calloc(int count, int size, handle* out)
```

Allocates `count * size` bytes from the SAMS heap and zeroes them.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `count`, `size` | `int` | Element count and size; the product is computed as a 16-bit int and **can overflow** (e.g. `0x100 * 0x40 == 0`). |
| `out` | `handle*` | Receives the 4-byte handle of the block. |

**Returns:** `0` on success, `1` if the underlying allocation failed (bad
size or out of memory).

**Details:** like `sams_calloc` in C, the whole allocated block (rounded up to
an even, word-aligned size) is zeroed -- potentially slightly more than you
asked for. Maximum single allocation is 4094 bytes; larger requests must be
spread across handles.

---

### `sams_free`

```c
int sams_free(handle* h)
```

Frees the block described by the handle.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `h` | `handle*` | Address of the handle variable. **The handle is zeroed in place** as a side effect. |

**Returns:**

| Code | Meaning |
| ---- | ------- |
| `0` | freed |
| `1` | bad block offset (handle did not point at a valid block header) |
| `2` | unknown page id |
| `3` | block was not allocated (double free) |

**Details:** freed blocks coalesce forward within their page and return to the
page's free list. **Pages are never returned to the page allocator** while
your process runs -- a heavily fragmented heap keeps its pages until process
exit.

---

### `sams_free_pages`

```c
int sams_free_pages(int count)
```

Releases the `count` most recently allocated pages.

**Parameters:** `count` pages to unwind.

**Returns:** the new first-free page number (i.e. the updated allocator
position). There is no underflow check and no validation that you allocated
`count` -- freeing fewer pages than you took leaves the earlier pages claimed.

---

### `sams_map_page`

```c
void sams_map_page(int page, int addr)
```

Maps a physical SAMS page into a 4K CPU slot.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `page` | `int` | Physical page number (0..255; only 8 bits reach the hardware, higher values wrap silently). |
| `addr` | `int` | Any address in the target 4K block -- only the top four bits matter (`addr >> 12`). `0xE800` behaves as `0xE000`. |

**Returns:** nothing; there is no error path. Any 4K block (`>0000`..`>F000`)
can be remapped, but mapping below `>A000` will almost certainly break your
running code and stack, and mapping at `>2000`/`>3000` disturbs FC's API
tables.

**Details:**

- Implemented as the hardware CRU sequence: enable map writes (SBO 0), write
  the page byte to the map register for that block, disable (SBZ 0). Because
  map registers are word-addressed, the write touches the neighboring slot's
  byte too -- map multi-block ranges in **ascending order** so each neighbor is
  rewritten correctly immediately after.
- Addresses `>A000` and above are recorded in FC's shadow map, visible to
  `sams_read_page`.
- The Expanse heap-handle mechanism (`handle` dereference) and FC's banked-call
  trampoline both manipulate `>E000`/`>F000` and `>A000`/`>B000` behind your
  back -- do not `sams_map_page` into those slots while handles are live or
  save/restore them around your own use (see
  [Data and Memory](../data-and-memory.md#sams-api-compatibility)).

---

### `sams_malloc`

```c
int sams_malloc(int size, handle* out)
```

Allocates `size` bytes from the SAMS paging heap.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `size` | `int` | Bytes to allocate, 1..4094. Every block lives entirely within one 4K page. |
| `out` | `handle*` | Receives a 4-byte handle (two words) describing the block. |

**Returns:** `0` on success, `1` bad size, `2` out of SAMS pages.

**The handle representation** (identical for malloc and calloc):

| Word | Bits | Meaning |
| ---- | ---- | ------- |
| `out[0]` | 11..0 | byte offset of the block's payload within its 4K page (always even) |
| `out[0]` | 15..12 | unused |
| `out[1]` | 15..0 | SAMS physical page id containing the block |

A handle is **not a CPU address** and must never be used as one. Expanse
transparently converts handle arguments to CPU addresses by mapping the
handle's page into a heap window (`>E000`/`>F000`) immediately before an API
call or `*h` dereference -- see [Data and Memory](../data-and-memory.md).
Practical consequences:

- At most **two** heap pages are windowed at once (LRU); holding dereferenced
  pointers to a third page invalidates an earlier one.
- FC API calls accept at most **2 handle arguments** for this reason.
- The heap's own bookkeeping remaps `>E000`; any raw address you saved from an
  earlier dereference becomes stale across a `sams_malloc`/`free`/`calloc` call.

Blocks are word-aligned, first-fit within pages, and split when the remainder
is >= 4 bytes. There are no guard bytes: writing past `size` corrupts the next
block's header.

---

### `sams_read_page`

```c
int sams_read_page(int slot)
```

Reads back the page currently mapped into a CPU slot, from FC's shadow map.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `slot` | `int` | Slot address: one of `0xA000`, `0xB000`, `0xC000`, `0xD000`, `0xE000`, `0xF000` (values inside the range behave as the containing 4K block). |

**Returns:** the page id mapped there, or **-1** if `slot` is outside
`0xA000..0xF000`.

**Important caveat:** the shadow map is only updated by `sams_map_page` itself.
Mappings performed by the Expanse runtime, FC's bank trampoline, `resetSams`,
or the heap windowing code bypass the shadow, so the value can be **stale**.
Use it for save/restore pairs around your own `sams_map_page` calls into
`>C000`-`>D000`-style data slots, not as ground truth for the whole machine.

## Usage Notes

- Save the existing mapping (`sams_read_page`) before remapping a slot, and
  restore it afterwards -- other code assumes the default layout: code in
  `>A000`/`>B000`, data `>C000`+, heap windows `>E000`/`>F000`.
- `sams_alloc_pages` + manual mapping is the right tool for big flat buffers
  (screen captures, data logs): allocate N contiguous pages, map one on
  demand, index within the 4K window.
- The heap handles are the right tool for many small variable-lifetime
  objects, especially `handle<struct T>` collections Expanse can dereference
  directly.

## See Also

- [System Information API](sys.md) -- `sys_sams_info` for capacity checks.
- [Data and Memory](../data-and-memory.md) -- the full memory map and handle
  semantics in Expanse.
