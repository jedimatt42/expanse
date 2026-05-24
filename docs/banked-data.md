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
0xC000-0xCFFF   Near globals (always resident)
0xD000-0xDFFF   Reserved / scratch
0xE000-0xEFFF   Far data access window (4K, switched dynamically)
0xF000-0xFFFF   Far data access window (4K) — optional second slot
```

The SAMS pages mapped at `0xE000`-`0xFFFF` are switched dynamically by the compiler's generated code. The "near" area at `0xC000`-`0xCFFF` stays fixed and holds data that must be always addressable (globals known at compile time). The stack lives independently in the `0x2000-0x3FFF` window and is unaffected.

### Pros

- Fully transparent: programmer writes `*p` or `p->field` normally
- Near and far data handled uniformly by the compiler
- Potentially unlimited data (up to 65536 pages × 4K = 256 MiB)

### Cons

- **Every pointer becomes 32-bit** — doubles pointer storage, bloats globals and stack frames
- ABI break: FC APIs expect 16-bit pointers → every FC API call that passes a pointer needs a *deref to resident address* (for handles) or passes the near address directly (for always-resident data)
- Heavy code bloat: every dereference emits 6-10 instructions (test current page, SAMS switch if needed, access)
- Two pointer sizes in the type system (near vs far) — complexity bleeds into the front end even without source annotations
- Cannot hide this from the type system without either (a) making all pointers 32-bit (bloat) or (b) inferring fat vs thin pointers (complexity)

### FC API Parameter Handling

Before calling an FC API that takes a pointer argument, the compiler must:
1. If the argument is a `handle` type: call `__deref_handle` in the argument push sequence to make the handle's page resident, then pass the resident 16-bit address. If the argument is a native pointer (`char*`, `int*`, etc.): pass the address directly.
2. At most 2 handle arguments per FC API call are allowed (enforced at compile time), matching the 2-slot LRU heap window limit.

This requires the compiler to know which arguments are handles (known at compile time via the type system). Always-resident pointers (`0xC000-0xDFFF`) pass directly with no overhead.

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
0xF000-0xFFFF   Always-resident: heap metadata, pinned globals the
                packer chose not to page
```

### How It Works

1. **Packer phase**: The packer assigns every global variable and string literal to a SAMS data page (4K). It aims to keep a global's page as the "natural" page based on access patterns (or greedily packs to minimize page count). Globals that must be always resident (trampoline data, heap metadata) are pinned to the `0xC000-0xDFFF` area.

2. **Code gen phase**: For each function, the compiler knows which data pages its globals live on. At function entry, it maps the most-used data page into `0xC000`. If the function needs globals on multiple pages, it emits page-switch stubs at the access sites.

3. **Heap access**: Two heap windows at `0xE000-0xEFFF` and `0xF000-0xFFFF` are managed by a single runtime helper `__deref_handle`. When code dereferences a heap handle, the emitted code calls `__deref_handle`, which checks a 2-slot ledger — if the handle's page is already mapped, it returns the resident address directly; otherwise it evicts the LRU slot, maps the new page into the appropriate window, and returns the address. The `0xC000` and `0xD000` global-data windows are independent, so global access and heap access do not conflict.

### Handle Representation

All heap pointers are **32-bit handles** stored as two consecutive 16-bit words:

```
Word 0: [pad:4][offset:12]   — offset within the 4K SAMS page
Word 1: [page_id:16]         — SAMS page number (0-65535)
```

This gives a theoretical maximum of 65536 pages × 4K = 256 MiB of heap space. Individual allocations are limited to one 4K page (roughly 4080 bytes after free-list overhead). The handle is opaque to source code — `malloc` returns it, `free` consumes it, and pointer-type variables in the compiler's IR hold the full 32-bit representation even though the source-level type appears as `T*`.

### Dereference Model

A single runtime helper handles all pointer dereferences. The compiler emits:

```asm
LI   R1, handle_addr         ; R1 = address of the 2-word handle
MOV  @0x2030, R2             ; load __deref_handle address from FC data
BL   *R2                     ; call the runtime helper
; R1 now holds the resident address (within 0xE000-0xFFFF)
```

The function pointer `fc_cc_deref_handle_addr` is at **0x2036** in FC's always-resident data section (`0x2000-0x3FFF`). The helper itself lives in FC cartridge ROM bank 0 at **0x6640** (`0x6000-0x7FFF`).

That's 3 instructions (10 bytes) per `*p` site — no slow/fast path distinction in emitted code. The pointer is loaded from a fixed data address (following the same pattern as FC API dispatch at `0x2000`), so the compiler does not need to know the helper's absolute ROM address.

The helper `fc_cc_deref_handle` lives in FC cartridge ROM bank 0 (assembled from `b0_fc_cc_runtime.asm`) and maintains a 2-slot ledger adjacent to the function pointer in FC's always-resident `.data` section:

```
0x2030: last_used           — 0 = slot 0 was most recently used, 1 = slot 1 (2 bytes)
0x2032: slot0_page_id       — page mapped at 0xE000 (heap window A, 2 bytes)
0x2034: slot1_page_id       — page mapped at 0xF000 (heap window B, 2 bytes)
0x2036: deref_handle_addr   — pointer to fc_cc_deref_handle (2 bytes)
0x2038: fc_cc_malloc_addr   — pointer to fc_cc_malloc (2 bytes)
0x203A: fc_cc_free_addr     — pointer to fc_cc_free (2 bytes)
0x203C: fc_cc_calloc_addr   — pointer to fc_cc_calloc (2 bytes)
```

The ledger is initialized to `{0xFCFC, 0xFCFC, 0xFCFC}` in `api_data.c` to force `.data` placement (GCC would put zeros in `.bss`), giving deterministic addresses adjacent to the function pointer. FC's `_start` routine in `b0_crt0.c` zeros the ledger after the `.data` copy, so a cold start sees all-zero ledger entries (no false LRU hits — heap pages start at 2+).

The ledger uses a simple 2-slot true LRU algorithm (no age counters needed — the non-MRU slot is always the eviction candidate):

**Fast path** (page already resident, ~11 helper instructions):
1. Extract page_id from handle word 1, offset from word 0 bits 11-0
2. Look up page_id in ledger
3. If match: mark this slot as MRU, return `(window_base + offset)` in R1

**Slow path** (page not resident — page-in required, ~16 helper instructions):
1. Evict the slot NOT marked as last_used (true 2-way LRU)
2. Write the new page_id to the evicted slot's SAMS mapping register, with CRU protection:
   - `0x401C` controls 0xE000-0xEFFF (slot 0)
   - `0x401E` controls 0xF000-0xFFFF (slot 1)
3. Update ledger entry with the new page_id and mark it as MRU
4. Return `(window_base + offset)` in R1

The ledger (3 words, at 0x2030-0x2034) and the function pointer (1 word, at 0x2036) are in FC's always-resident data section (`0x2000-0x3FFF`), placed by the linker after the GCC runtime branch table.

### Pros

- Up to 256 MiB of heap space (full SAMS addressability)
- Two resident heap pages (8K) simultaneously accessible — no window thrashing for common working-set patterns
- Minimal code-gen per dereference: 2 instructions, regardless of fast/slow path
- Ledger-based LRU eviction is fully transparent to source code
- No annotation burden

### Cons

- Pointers are 32-bit internally — ABI break from 16-bit native pointers
- 4K max per allocation (SAMS page size)
- Every heap dereference costs 3 instructions (10 bytes) + BL to the runtime helper (even fast path: ~11 helper instructions)
- FC API calls with heap pointers need deref to resident address in argument sequence; limited to 2 handles per call (2-window LRU limit)
- Helper `fc_cc_deref_handle` must be placed in FC cartridge ROM bank 0 (`0x6000-0x7FFF`)
- Compiler depends on fixed FC data address: function pointer at 0x2036 (coupled to FC's `api_data.c` layout)

### FC API Parameter Handling

- **Near pointers** (pointing to `0xC000` or `0xD000` always-resident pages): passed directly — no overhead. The compiler can identify these statically.
- **Heap pointers** (32-bit handles): the compiler calls `__deref_handle` in the argument push sequence to make the handle's page resident, then passes the resident 16-bit address directly — no bounce copy needed. At most 2 handle arguments per FC API call (enforced at compile time).
- **Mixed pointers**: The compiler always knows a pointer's kind — globals are known at compile time, and heap pointers are the return value of `malloc`/`calloc`.

### Allocation Model — Paged Heap Runtime

The runtime library provides standard malloc-family functions:

```c
// Allocate 'size' bytes from the paged heap.
// Returns a 32-bit handle stored at *out: {pad:4, offset:12} + {page_id:16}.
// Returns 0 on success, -1 on failure.
// Individual allocations are limited to one page (roughly 4080 bytes after overhead).
void malloc(int size, int* out);

// Allocate zero-initialized memory.
void calloc(int count, int size, int* out);

// Free a heap allocation previously returned by malloc/calloc.
// ptr points to the 2-word handle (which is zeroed on success).
void free(int* ptr);
```

**Internal structure:**

The runtime maintains two data structures in the always-resident `0xC000-0xDFFF` area:

1. **Page allocation table** — a bitmap or small array tracking which SAMS pages are in use by the heap. A pool of free SAMS pages (allocated at program load or on first use) supplies pages to the heap.

2. **Per-page free list** — each active heap page has a free-list header at its base tracking free blocks within that page. The heap window at `0xE000` is used to access the current page's free list during allocation/free.

**Allocation flow:**

```
malloc(256, &handle):
  1. Scan the page allocation table for a page with a free block ≥ 256 bytes
  2. If found, map that page into the 0xE000 window (via SAMS register 0x401C),
     carve out the block, update the free list,
     write handle.word0 = offset, handle.word1 = page_id
  3. If no page has room, allocate a fresh SAMS page from the free pool,
     add it to the heap, repeat step 2
  4. If no free pages remain, return -1
```

**Free flow:**

```
free(&handle):
  1. Read page_id from handle.word1, offset from handle.word0
  2. Map page_id into the 0xE000 window (via SAMS register 0x401C)
  3. Add the block back to the page's free list
  4. Zero both handle words
  5. If the page is now completely free, return it to the free page pool
```

**Limitations:**
- Max single allocation: `PAGE_SIZE - sizeof(free_list_header)` ≈ 4080 bytes
- Total heap: up to 65536 pages × 4K = 256 MiB (limited by SAMS page count)
- Fragmentation: the free list coalesces adjacent free blocks on free

**Example usage:**

```c
// Load a file into a heap buffer (handle is 2 words)
int handle[2];                          // caller-allocated handle storage
if (malloc(file_size, handle) != 0) { fc_tputs("OOM\n"); return; }

// Read file data into buf (dereference — compiler emits BL @__deref_handle ...)
// ... then use buf through dereference ...

// Pass to FC API — compiler derefs handle in argument push and passes resident address:
fc_tputs(handle);                          // compiler emits deref + pass resident addr

free(handle);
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
| Pointer size | 16-bit | 32-bit | 32-bit (handle, runtime helper) | 16-bit |
| Heap support | Bump allocator | Via `_fnew` | `malloc`/`calloc`/`free` | `_fnew`/`_fread`/`_fwrite` |
| Max allocation | Unlimited contiguous | 64K (handle) | 4K (one page) | 4K (one page) |
| FC API compat | Native | Deref to resident addr | Near: native / Heap: deref to resident addr | Manual copy |
| Max far data | ~128K+ | 256 MiB | 256 MiB heap + paged globals | Unlimited |
| Runtime overhead | None | High per deref | 2 insn + BL per deref (constant) | On page switch only |
| Compiler impact | Packer only | Front-end + backend | Backend for globals; runtime helper for heap | Add intrinsics only |
| Perf predictability | Deterministic | Variable | Nearly deterministic (LRU ledger) | Programmer-controlled |
| Requires runtime lib | No | Yes | Yes (helper at 0x6000-0x7FFF) | Yes |

---

## Recommendation

**Start with Option 1 (Flat Data With Overflow)** as the immediate next step. It is the smallest change, costs nothing at runtime, and covers the case where data exceeds 16K. The packer already supports variable-length payloads; the only change is allowing more data pages after code banks and increasing `samsPageCount` accordingly.

**Build the Paged Heap (Option 3 runtime)** as the next step. `malloc`/`free` with 32-bit handles and the `__deref_handle` runtime helper gives programmers dynamic allocation over the full SAMS address space.

**Add Auto-Paged Globals (Option 3 compiler support)** after the heap runtime is proven. The 32-bit handle scheme keeps a single pointer representation, avoids source annotations, and can be layered in:

1. Runtime library: `__deref_handle` helper, `malloc`, `calloc`, `free` over a pool of SAMS pages, accessed through `0xE000`/`0xF000` windows
2. Packer auto-assigns globals/literals to data page IDs
3. Compiler emits page-switch stubs for cross-page global access through `0xC000`
4. Both windows active simultaneously — globals in `0xC000`/`0xD000`, heap in `0xE000`/`0xF000`

## Memory Map (Recommended Target)

```
Stack at 0x2000-0x3FFF (always-resident SAMS window, ~6K, FC-managed).

0xA000-0xA007   FC header
0xA008-0xBFFF   Banked code (2 SAMS pages per bank)
0xC000-0xCFFF   Global data page slot — "hot" page, compiler switches this
                on demand for cross-page global/literal access
0xD000-0xDFFF   Secondary data slot — pinned for always-resident globals
0xE000-0xEFFF   Heap window A — resident heap page slot (managed by ledger)
0xF000-0xFFFF   Heap window B — resident heap page slot (managed by ledger)
```

SAMS pages beyond these first 4 data pages back the heap: free pages are drawn from a pool and mapped through the `0xE000`/`0xF000` windows on demand by `__deref_handle`. The always-resident `0xC000-0xDFFF` area (8K) holds pinned globals and heap metadata.

## Implementation Phasing

### Phase 6a: Flat Data Overflow (Packer Only)
- Allow the data section to span multiple 4K pages
- Increment `samsPageCount` to account for data pages
- No code-gen changes

### Phase 6b: `__deref_handle` Runtime Helper
- Implement the `__deref_handle` subroutine in TMS9900 assembly, placed in FC cartridge ROM space (`0x6000-0x7FFF`)
- Available space: `0xC86` bytes (3206 bytes) — ample for the helper, malloc/free runtime, and future expansion
- Implement the 2-slot ledger in the always-resident `0xC000-0xDFFF` area with page_id and age fields
- Fast path: lookup page_id in ledger, return window base + offset
- Slow path: LRU eviction, write SAMS mapping registers (`0x401C`, `0x401E`), update ledger
- Handle the TMS9900 ±127 byte branch limit internally (use `B`/`BL` for internal control flow)

### Phase 6c: Paged Heap Runtime
- Implement `malloc`, `calloc`, `free` in a small runtime assembly blob using the `0xE000`/`0xF000` heap windows
- Implement the page allocation table and per-page free list in the always-resident `0xC000-0xDFFF` area
- 32-bit handle representation: `{pad:4, offset:12}` + `{page_id:16}` (2 consecutive words)
- `malloc` writes the handle to a caller-supplied pointer (avoiding the 32-bit return ABI question)
- Intrinsic declarations in the compiler's built-in symbol table so programs can call them

### Phase 6d: `handle` Type And Compiler-Emitted Dereference

The compiler adds `handle` as a built-in type (4 bytes, 2 words) recognized by the parser, semantic analyzer, and code generator:

```c
handle h;            // 4-byte handle variable on stack/globals
malloc(size, &h);    // stores handle via pointer argument
char c = *h;         // dereference: emits helper call, then loads byte
*h = c;              // assignment through handle: emits helper call, then stores byte
h1 = h2;             // handle copy: compiler emits 4-byte memcpy
```

**Codegen for `*h` (dereference):**
```asm
; R1 = address of handle variable (via emitAddress)
MOV  @0x2036, R2    ; load fc_cc_deref_handle_addr
BL   *R2            ; call helper
; R1 = address in 0xE000-0xFFFF data window
```

After the helper call, R1 holds a resident address in the data window. For rvalue context, the codegen loads a byte from that address. For lvalue context (assignment target), the address is used directly for a byte store.

**Type system integration:**
- `handle` is pointer-like (passes `isPointerLike` checks) and scalar
- `elementType(handle)` = `char` (dereferencing gives byte access)
- `elementSize(handle)` = 4 (2 words for `{offset, page_id}`)
- Handles behave like arrays for `emitReferenceValue` — address is returned, value stays in memory
- Handle-to-handle assignment copies 4 bytes (2 word loads + 2 word stores)

The old "pointer" model where the user declares `int* p` and the compiler somehow knows it holds a handle was not implemented. Instead, `handle` is a first-class type that gives explicit, transparent dereference semantics.

### Phase 6e: Auto-Assign Globals To Data Pages
- Packer assigns each global and literal to a page group, tracking per-function page affinity
- Code generator emits page-switch prologue stubs for the `0xC000` window
- Globals accessed through the `0xC000`/`0xD000` windows; heap accessed through `0xE000`/`0xF000`

---

## Appendix: FC API Heap Handle Passing

Passing heap handles to FC API calls (which expect 16-bit native pointers):

1. The compiler identifies `handle`-typed arguments at the call site.
2. For each handle argument, the compiler emits `emitAddress` (to get the handle struct address) followed by a call to `__deref_handle` (dispatch at `0x2036`), which maps the handle's page into a heap window and returns the resident 16-bit address.
3. The resident address is pushed onto the stack as the argument value.
4. Non-handle arguments are emitted normally.
5. A compile-time error is raised if >2 handle arguments appear in a single FC API call (the 2-slot LRU ledger at `0xE000`/`0xF000` can keep at most 2 heap pages resident simultaneously).

No bounce-buffer copy is needed — the heap data is already resident in a window that the FC API can read directly. The 2-window LRU ensures pages stay resident through the register-pop and register-save sequence between argument push and the API dispatch.
