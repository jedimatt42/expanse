# Banked Data Handling

## Problem

The current memory map gives data a single 16K region at `0xC000-0xFFFF` (4 SAMS pages). This is enough for small programs but limits:
- large string tables or tile maps
- multi-level game data that could be paged in on demand
- programs where data exceeds what fits in one contiguous 16K block

The user (`.fc` programmer) should not need to annotate pointers or variables with storage-class qualifiers (`__far`, `__bank`, etc.). The goal is to make banked data transparent or nearly transparent at the source level.

## Current Memory Map (Phase 5 Baseline)

```
0xA000-0xA007   FC executable header (8 bytes)
0xA008-0xBFFF   Banked code (8K per bank, switched via SAMS trampoline)
                  trampoline data optionally packed at end of each bank
0xC000-0xFFFF   Flat data section (16K, not banked)
                  Literals → globals (trampoline data not needed here)
```

SAMS pages are 4K. Each code bank uses 2 pages. The data section uses 4 fixed pages mapped at `0xC000`, `0xD000`, `0xE000`, `0xF000` — these pages are never switched.

Note: cross-bank trampoline data (target_bank, return_bank, func_addr — 6 bytes per stub) is currently packed into the data section, but this is unnecessary. The FC SAMS trampoline at `0x2004` saves the return bank on the stack before switching, so trampoline data need only be accessible while the caller's bank is mapped. It can live in the code bank alongside the stub code, freeing data section space. All memory maps below reflect this improvement.

## Design Goals

- Zero annotation burden: no `__far`, `__bank`, `__near` qualifiers in source
- Backward compatible with existing `.fc` programs
- FC API calls must work without the caller knowing where data lives
- Keep 16-bit pointers as the default where possible
- Implementation complexity proportional to actual need (programs that don't need banked data pay no cost)

---

## Option 1: Flat Data Only With Overflow To Extra Banks

### Concept

Keep the current model. If data exceeds 16K, overflow goes into additional SAMS data pages that are loaded at startup and never swapped. The packer allocates more payload pages after the code banks, and the loader maps them at `0xC000-0xFFFF` (using extra SAMS pages beyond the first 4). Pointers stay 16-bit and are directly addressable because all data pages are resident at load time.

### Memory Map

```
Code banks (contiguous in file):
  0xA000-0xA007   FC header
  0xA008-0xBFFF   Bank 0 code (8K)
  0xA000-0xBFFF   Bank 1 code (8K)
  ...
Data (contiguous after code banks in file):
  0xC000-0xCFFF   Data page 0 (string literals + globals)
  0xD000-0xDFFF   Data page 1 (globals cont'd)
  0xE000-0xEFFF   Data page 2 (globals / heap start)
  0xF000-0xFFFF   Data page 3 (heap)
  0x?000-0x?FFF   Extra data pages (more SAMS pages mapped at load time)
```

The loader maps all data pages consecutively starting at `0xC000`. The SAMS page count in the FC header includes both code and data pages.

### Pros

- Trivial to implement: mostly a packer change to allow data > 16K
- Zero source changes
- 16-bit pointers, no ABI change
- FC API calls work directly — data is always resident
- No runtime page-switching overhead

### Cons

- All data must fit in available SAMS memory (typically 1 MiB = 256 pages, but many reserved by OS). Practical limit is maybe 128-192K after OS and code banks.
- No "paging on demand" — everything loaded at startup
- Wastes SAMS pages if data is sparse

### FC API Parameter Handling

No change. All pointers are native 16-bit addresses. Data is always resident.

### Allocation Model

Compiler assigns globals and literals to sequential offsets in the flat data area. No heap — just compiler-managed placement. If a runtime heap is needed later, it lives at the end of the data area with a simple bump allocator.

---

## Option 2: Transparent 32-Bit Far Pointers (Handles)

### Concept

Every pointer becomes a 32-bit handle `{page_id:16, offset:16}`. The compiler emits inline page-switching code before every memory access through a pointer. A fixed 4K "data window" at `0xE000-0xEFFF` (or another reserved range) is the sole portal for far data. To read/write a handle, the compiler maps `handle.page_id` into the window, then accesses `handle.offset & 0xFFF` within the window.

### Memory Map

```
Stack at 0x2000-0x3FFF — always-resident SAMS window managed by Force Command.

0xA008-0xBFFF   Code banks (unchanged)
0xC000-0xCFFF   Near globals / FC API bounce buffer (always resident)
0xD000-0xDFFF   Reserved / scratch
0xE000-0xEFFF   Far data access window (4K, switched dynamically)
0xF000-0xFFFF   Far data access window (4K) — optional second slot
```

The SAMS pages mapped at `0xE000`-`0xFFFF` are switched dynamically by the compiler's generated code. The "near" area at `0xC000`-`0xCFFF` stays fixed and holds data that must be always addressable (globals known at compile time, API bounce buffer). The stack lives independently in the `0x2000-0x3FFF` window and is unaffected.

### Pros

- Fully transparent: programmer writes `*p` or `p->field` normally
- Near and far data handled uniformly by the compiler
- Potentially unlimited data (up to 65536 pages × 4K = 256 MiB)

### Cons

- **Every pointer becomes 32-bit** — doubles pointer storage, bloats globals and stack frames
- ABI break: FC APIs expect 16-bit pointers → every FC API call that passes a pointer needs a **bounce buffer copy** from the far window to the near area
- Heavy code bloat: every dereference emits 6-10 instructions (test current page, SAMS switch if needed, access)
- Two pointer sizes in the type system (near vs far) — complexity bleeds into the front end even without source annotations
- Cannot hide this from the type system without either (a) making all pointers 32-bit (bloat) or (b) inferring fat vs thin pointers (complexity)

### FC API Parameter Handling

Before calling an FC API that takes a pointer argument, the compiler must:
1. Allocate space in the bounce buffer (`0xC000` near area)
2. Copy data from the far window to the bounce buffer
3. Pass the bounce buffer address (16-bit) as the pointer argument
4. After the call, copy results back if the data was modified

This requires the compiler to know which pointer arguments are "out" or "in/out" — hard without annotations. Conservative approach: always copy back.

### Allocation Model

A `_fnew(size)` library function allocates from a page pool and returns a 32-bit handle. The compiler treats the return value as an opaque two-word struct. Free-list page management lives in a small runtime library in the near data area.

---

## Option 3: Auto-Paged Globals With Paged Heap

### Concept

The compiler and packer automatically assign global data and string literals to SAMS data pages at link time, similar to how code is assigned to code banks. A runtime heap (`malloc`/`free`) is available for dynamic allocations, using SAMS pages accessed through a dedicated window. The heap page window is separate from the global-data page slot, so active globals and heap data can be simultaneously resident.

### Memory Map

```
Stack at 0x2000-0x3FFF (always resident, ~6K, managed by Force Command — grows down from 0x3FFF)

0xA008-0xBFFF   Code banks (unchanged)
0xC000-0xCFFF   Global data page slot — the "hot" page, switched on demand by
                compiler-generated stubs for cross-page global access
0xD000-0xDFFF   Secondary data slot — pinned for always-resident globals, or
                also switchable if needed
0xE000-0xEFFF   Heap window — the dedicated portal for paged-heap access.
                The runtime maps one SAMS heap page here at a time.
0xF000-0xFFFF   Always-resident: FC API bounce buffer, heap metadata,
                pinned globals the packer chose not to page
```

### How It Works

1. **Packer phase**: The packer assigns every global variable and string literal to a SAMS data page (4K). It aims to keep a global's page as the "natural" page based on access patterns (or greedily packs to minimize page count). Globals that must be always resident (trampoline data, heap metadata, bounce buffer) are pinned to the `0xF000` page.

2. **Code gen phase**: For each function, the compiler knows which data pages its globals live on. At function entry, it maps the most-used data page into `0xC000`. If the function needs globals on multiple pages, it emits page-switch stubs at the access sites.

3. **Heap access**: The heap window at `0xE000-0xEFFF` is managed by the runtime library. When code dereferences a heap pointer, the runtime maps the pointer's SAMS page into `0xE000`. The `0xC000` and `0xE000` windows are independent, so global data access and heap data access do not conflict.

### Smart Pointer Representation

All heap pointers use a **tagged pointer** stored in a single 16-bit word:
- High 4 bits: page ID (0-15)
- Low 12 bits: offset within the 4K page

This gives 16 pages × 4K = 64K of heap space. Each allocation is limited to one page (minus overhead). The tagged pointer fits in a normal `int` and requires no front-end type system changes.

### Pros

- Pointers stay 16-bit — no ABI break for FC APIs when passing near pointers
- Zero annotation burden for globals
- 64K of paged heap space (16 pages × 4K)
- Global data and heap data can be simultaneously resident (different windows)
- Pages swapped on demand, not loaded all at startup

### Cons

- Tagged pointers lose 4 bits of address range (12-bit offset = 4K max per allocation)
- Heap pointer dereference requires a page-switch call to the runtime
- FC API calls with heap pointers need a bounce copy to the near area
- Complex compiler logic for auto-assigning globals to pages
- 16 pages max limits total heap to 64K

### FC API Parameter Handling

- **Near pointers** (pointing to `0xC000` or `0xF000` pages): passed directly — no overhead.
- **Heap pointers** (tagged): the compiler copies data to the bounce buffer at `0xF000` and passes the bounce buffer address. For strings this is a single copy; for struct-sized data the programmer may want to manage this explicitly.
- The compiler can always know a pointer's kind: globals are known at compile time, and heap pointers are the return value of `malloc`/`calloc`.

### Allocation Model — Paged Heap Runtime

The runtime library provides standard malloc-family functions:

```c
// Allocate 'size' bytes from the paged heap.
// Returns a tagged pointer: (page_id << 12) | offset, or 0 on failure.
// Individual allocations are limited to one page (roughly 4080 bytes after overhead).
int malloc(int size);

// Allocate zero-initialized memory.
int calloc(int count, int size);

// Free a heap allocation previously returned by malloc/calloc.
void free(int ptr);
```

**Internal structure:**

The runtime maintains two data structures in the always-resident `0xF000` page:

1. **Page allocation table** — a bitmap or small array tracking which SAMS pages are in use by the heap. A pool of free SAMS pages (allocated at program load or on first use) supplies pages to the heap.

2. **Per-page free list** — each active heap page has a free-list header at its base tracking free blocks within that page. The heap window at `0xE000` is used to access the current page's free list during allocation/free.

**Allocation flow:**

```
malloc(256):
  1. Scan the page allocation table for a page with a free block ≥ 256 bytes
  2. If found, map that page into the 0xE000 window, carve out the block,
     update the free list, return tagged pointer
  3. If no page has room, allocate a fresh SAMS page from the free pool,
     add it to the heap, repeat step 2
  4. If no free pages remain, return 0
```

**Free flow:**

```
free(ptr):
  1. Extract page_id = ptr >> 12, offset = ptr & 0xFFF
  2. Map page_id into the 0xE000 window
  3. Add the block back to the page's free list
  4. If the page is now completely free, return it to the free page pool
```

**Limitations:**
- Max single allocation: `PAGE_SIZE - sizeof(free_list_header)` ≈ 4080 bytes
- Total heap: 16 pages × 4K = 64K (limited by tagged-pointer page ID field)
- Fragmentation: the free list coalesces adjacent free blocks on free

**Example usage:**

```c
// Load a file into a heap buffer
char* buf = malloc(file_size);
if (buf == 0) { fc_tputs("OOM\n"); return; }

// Read file data into buf (file API returns data via bounce buffer)
// ... then use buf ...

// Pass to FC API — need a bounce copy for heap pointers:
near_copy(buf, fc_buffer, file_size);   // runtime copies via 0xE000 → 0xF000
fc_tputs(fc_buffer);                     // fc_buffer is at 0xF000, API can see it

free(buf);
```

---

## Option 4: Explicit Window Switching Via Library Calls

### Concept

Don't try to make bank switching transparent. Instead, provide a library of functions that let the programmer manage data windows explicitly in source code. The programmer calls `_page_in(id)` / `_page_out()` to switch which SAMS page is visible at `0xE000-0xEFFF`, then accesses data through a pointer into that window. The compiler supports this by providing the intrinsic functions and using the `0xE000` range for far data.

This is the "minimum compiler impact" approach — almost all the complexity lives in a runtime library.

### Memory Map

```
Stack at 0x2000-0x3FFF — always resident, managed by Force Command (~6K).

0xA008-0xBFFF   Code banks (unchanged)
0xC000-0xCFFF   Near globals, literals (always resident)
0xD000-0xDFFF   Reserved / scratch
0xE000-0xEFFF   Far data window (switched by library calls)
0xF000-0xFFFF   FC API bounce buffer / scratch
```

### Library API

```c
// Switch the window at 0xE000 to show SAMS page `pageId`
void _page_in(int pageId);

// (Optional) Switch back to the previous page
void _page_out();

// Allocate `size` bytes in a paged heap, return {page, offset} handle
// Handle stored as: (page << 12) | offset  (fits in 16 bits)
int _fnew(int size);

// Copy `size` bytes from far handle to near buffer
void _fread(int handle, char* buf, int size);

// Copy `size` bytes from near buffer to far handle
void _fwrite(int handle, char* buf, int size);

// Given a handle, page it into the window and return a near pointer
char* _faccess(int handle);
```

### Example Usage

```c
int handle = _fnew(1024);     // allocate 1K in far heap
char* p = _faccess(handle);   // page it in, get near ptr
p[0] = 'A';                   // write through the window
fc_tputs(p);                  // FAILS: window at 0xE000 may not be
                              // visible to FC APIs if they expect 0xC000+
```

### Pros

- Minimal compiler impact: just add intrinsic function declarations
- Full programmer control over paging
- Pointers stay 16-bit
- No ABI change for normal code
- Simple to implement

### Cons

- Not transparent: programmer must manually manage pages
- Easy to make mistakes (forget to page in, access window while switched out)
- FC API interaction requires explicit copy to bounce buffer
- More verbose code

### FC API Parameter Handling

The programmer must explicitly copy data to the bounce buffer at `0xC000` (or a known near address) before calling FC APIs:

```c
int handle = _fnew(256);
_fwrite(handle, mydata, 256);   // data starts in near memory, copy to far
// ... later ...
char buf[256];
_fread(handle, buf, 256);       // copy from far to near
fc_tputs(buf);                  // buf is at 0xC000-range, API can see it
```

---

## Comparison

| Criterion | Option 1 (Flat+Overflow) | Option 2 (32-bit Handles) | Option 3 (Paged Heap + Globals) | Option 4 (Lib Calls) |
|-----------|--------------------------|---------------------------|---------------------------------|----------------------|
| Source changes | None | None | `malloc`/`free` calls | Library calls |
| Pointer size | 16-bit | 32-bit | 16-bit (tagged for heap) | 16-bit |
| Heap support | Bump allocator | Via `_fnew` | `malloc`/`calloc`/`free` | `_fnew`/`_fread`/`_fwrite` |
| Max allocation | Unlimited contiguous | 64K (handle) | 4K (one page) | 4K (one page) |
| FC API compat | Native | Bounce copy | Mostly native (near) / bounce (heap) | Manual copy |
| Max far data | ~128K+ | 256 MiB | 64K heap + paged globals | Unlimited |
| Runtime overhead | None | High per deref | Low on page switch only | On page switch only |
| Compiler impact | Packer only | Front-end + backend | Backend for globals; none for heap | Add intrinsics only |
| Perf predictability | Deterministic | Variable | Mostly predictable | Programmer-controlled |
| Requires runtime lib | No | Yes | Yes | Yes |

---

## Recommendation

**Start with Option 1 (Flat Data With Overflow)** as the immediate next step. It is the smallest change, costs nothing at runtime, and covers the case where data exceeds 16K. The packer already supports variable-length payloads; the only change is allowing more data pages after code banks and increasing `samsPageCount` accordingly.

**Build the Paged Heap (Option 3 runtime)** as the next step. `malloc`/`free` with tagged pointers via a dedicated `0xE000` heap window gives programmers dynamic allocation without compiler changes.

**Add Auto-Paged Globals (Option 3 compiler support)** after the heap runtime is proven. The tagged-pointer scheme keeps 16-bit pointers, avoids source annotations, and can be layered in:

1. Runtime library: `malloc`, `calloc`, `free` over a pool of SAMS pages, accessed through `0xE000`
2. Packer auto-assigns globals/literals to data page IDs
3. Compiler emits page-switch stubs for cross-page global access through `0xC000`
4. Both windows active simultaneously — globals in `0xC000`, heap in `0xE000`

## Memory Map (Recommended Target)

```
Stack at 0x2000-0x3FFF (always-resident SAMS window, ~6K, FC-managed).

0xA000-0xA007   FC header
0xA008-0xBFFF   Banked code (2 SAMS pages per bank)
0xC000-0xCFFF   Global data page slot — "hot" page, compiler switches this
                on demand for cross-page global/literal access
0xD000-0xDFFF   Secondary data slot — pinned for always-resident globals
0xE000-0xEFFF   Heap window — runtime maps heap pages here for malloc/free
0xF000-0xFFFF   Always-resident: FC API bounce buffer, heap metadata,
                pinned globals the packer chose not to page
```

SAMS pages beyond these first 4 data pages back the heap: free pages are drawn from a pool and mapped through the `0xE000` window on demand.

## Implementation Phasing

### Phase 6a: Flat Data Overflow (Packer Only)
- Allow the data section to span multiple 4K pages
- Increment `samsPageCount` to account for data pages
- No code-gen changes

### Phase 6b: Paged Heap Runtime
- Implement `malloc`, `calloc`, `free` in a small runtime assembly blob using the `0xE000` heap window
- Implement the page allocation table and per-page free list in the `0xF000` always-resident area
- Tagged-pointer representation: `(page_id << 12) | offset`, returned by `malloc`
- Intrinsic declarations in the compiler's built-in symbol table so programs can call them
- FC API bounce buffer at `0xF000` for passing heap data to external calls

### Phase 6c: Auto-Assign Globals To Data Pages
- Packer assigns each global and literal to a page group, tracking per-function page affinity
- Code generator emits page-switch prologue stubs for the `0xC000` window
- Globals accessed through the `0xC000` window; heap accessed through `0xE000`

### Phase 6d: Compiler-Assisted Heap Dereference
- When a tagged-pointer value (returned by `malloc`) is dereferenced, the compiler emits a call to the runtime to map the right page into `0xE000`
- Or inline the page-switch sequence for speed (extract page ID, compare, write SAMS mapper)
- Optimize: cache the current heap page ID and skip switch if already mapped

---

## Appendix: FC API Bounce Buffer Layout

```
0xF000-0xF0FF   Bounce buffer slot 0 (256 bytes)
0xF100-0xF1FF   Bounce buffer slot 1 (256 bytes)
0xF200-0xFFFF   Reserved for future slots / stack overflow
```

The compiler uses slot 0 by convention for FC API pointer arguments that point to far data. At most one FC API call may be in flight at a time, so one slot suffices for the common case.
