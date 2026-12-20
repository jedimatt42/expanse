# Banked Data Handling

## Problem

The current memory map gives data a single 16K region at `0xC000-0xFFFF` (4 SAMS pages). This is enough for small programs but limits:
- large string tables or tile maps
- multi-level game data that could be paged in on demand
- programs where data exceeds what fits in one contiguous 16K block

The user (`.xfc` programmer) should not need to annotate pointers or variables with storage-class qualifiers (`__far`, `__bank`, etc.). The goal is to make banked data transparent or nearly transparent at the source level.

## Memory Map

```
Stack at 0x2000-0x3FFF (always-resident SAMS window, ~6K, FC-managed).

0xA000-0xA007   FC header
0xA008-0xBFFF   Banked code (2 SAMS pages per bank, switched via SAMS trampoline)
0xC000-0xCFFF   Global data page slot — "hot" page, compiler switches this
                on demand for cross-page global/literal access
0xD000-0xDFFF   Secondary data slot — pages 1-3 always resident
0xE000-0xEFFF
0xF000-0xFFFF
```

SAMS pages are 4K. Each code bank uses 2 pages. Data pages follow code pages sequentially in SAMS address space. Pages 0-3 of data are mapped at `0xC000`, `0xD000`, `0xE000`, `0xF000` respectively — these pages are **always resident** and directly accessible at their natural addresses.

Pages 4+ must be accessed through the `0xC000` SAMS window (mapper register `>4018`), which the compiler switches on demand.

## Per-Function Data Page Assignment

The code generator (`Tms9900CodeGenerator`) scans every function's IR with `DataPageScanVisitor` to discover which globals and string literals it references, then maps each reference to its SAMS data page:

1. `partitionDataPages()` — partitions the flat data blob (globals + literals) into 4K pages and computes each page's SAMS page number (`dataBaseSamsPage + pageIndex`).
2. `FunctionDataPageInfo` — per-function record tracking:
   - `referencedPages`: set of data page IDs the function touches
   - `primaryPage`: the first page >= 4 (`RESIDENT_DATA_PAGE_COUNT`), or -1 if none
   - `needsPageSave`: true if the function accesses page 0 OR any pages >= 4

### Guard: Mixed Resident + Paged Access

If a function references both resident pages (0-3) and paged pages (4+), compilation fails with `UnsupportedOperationException`. This is a v1 safety check — the compiler doesn't yet handle functions that need both page 0 globals and pages 4+ globals through the shared `0xC000` window.

## Page-Switch Stubs

The data window is the mapper register at `>4018` (`0xC000-0xCFFF`). The register is written as a memory-mapped word, the same way `sams_map_page` writes it: the program-relative page is added to the process base page, then the word is byte-swapped so the page's low byte is in the high byte of the word. The register at `>4014` is the code window (`0xA000`) and is never used for data.

### Map sequence (`emitMapDataWindow`)

```
LI   R12, >1E00        ; SAMS mapper CRU base
SBO  0                 ; enable mapper register access
MOV  @>2006, R12       ; PROC_INFO_PTR -> ProcInfo
MOV  *R12, R1          ; base_page
LI   R8, $$samsPage_N  ; program-relative page
A    R8, R1            ; absolute page
SWPB R1                ; page word: low byte in the high byte
LI   R12, >1E00
SBO  0
MOV  R1, @>4018        ; map the page into 0xC000
SBZ  0
```

### Prologue (at function entry)

Only emitted when `needsPageSave` is true. The caller's raw window word is saved in the frame first, then the primary page (or page 0) is mapped.

```
LI   R12, >1E00
SBO  0
MOV  @>4018, R1        ; raw word of the caller's window
MOV  R1, @off(R9)      ; saved in the frame
SBZ  0
<map sequence for the primary page, or page 0>
```

### Epilogue (before return)

The saved raw word is written back. A raw read and a raw write are exact inverses, so no page decoding is needed.

```
MOV  @off(R9), R8
LI   R12, >1E00
SBO  0
MOV  R8, @>4018
SBZ  0
```

### Inline Switches (within function body)

Every access to a global on page 4+ runs the map sequence before its address is loaded. There is no cache of the current page. A switch made on one branch of an `if` does not happen on the other path, so a cached page would be wrong after the join.

## Heap Handles

The `handle` type (4 bytes) is supported for `sams_malloc`/`sams_free`/`sams_calloc`. Dereference (`*h`) calls the `__deref_handle` runtime helper via the dispatch pointer at `0x2036`. Handle copy (`h2 = h`) copies 4 bytes. At most 2 handle arguments per FC API call (compile-time error).

### Handle Representation

```
Word 0: [pad:4][offset:12]   — offset within the 4K SAMS page
Word 1: [page_id:16]         — SAMS page number (0-65535)
```

### Runtime Function Pointers

```
0x2036: deref_handle_addr   — pointer to cc_deref_handle (2 bytes)
0x2038: sams_malloc_addr   — pointer to sams_malloc (2 bytes)
0x203A: sams_free_addr     — pointer to sams_free (2 bytes)
0x203C: sams_calloc_addr   — pointer to sams_calloc (2 bytes)
```

## Page Table and Address Computation

### SAMS Page Numbering

```
dataBaseSamsPage = (maxBankId + 1) * 2   // code pages come first
$$samsPage_0 = dataBaseSamsPage + 0       // page 0 of data
$$samsPage_1 = dataBaseSamsPage + 1       // page 1 of data
...
```

The `$$samsPage_N` symbols are resolved at finalize time via `symbolAddresses`. They are relative to the program: at run time the process base page (`ProcInfo.base_page`) is added before the page is written, as the FC trampoline and the callback adapter do. These are added to the symbol table BEFORE the banks-loop finalize call.

### Global/Literal Addresses

For globals/literals on pages 0-3 (always resident):
```
address = DATA_BASE_ADDRESS(0xC000) + flatOffset
```
For globals/literals on pages 4+ (accessed through 0xC000 window):
```
address = DATA_BASE_ADDRESS(0xC000) + (flatOffset % DATA_PAGE_SIZE(4096))
```

Pages 4+ use modulo-4096 offsets because the data window always starts at `0xC000` regardless of which SAMS page is mapped there.

### CRU Details
| Register | Address    | Purpose                                                      |
| -------- | ---------- | ------------------------------------------------------------ |
| `>4014`  | CRU 0x4014 | Code window `0xA000-0xAFFF` (bank switching, not data)       |
| `>4016`  | CRU 0x4016 | Code window `0xB000-0xBFFF` (bank switching, not data)       |
| `>4018`  | CRU 0x4018 | Data window `0xC000-0xCFFF`                                  |
| `>401C`  | CRU 0x401C | Heap window `0xE000-0xEFFF` (FC heap runtime)                |
| `>401E`  | CRU 0x401E | Heap window `0xF000-0xFFFF` (FC heap runtime)                |

The mapper registers are memory-mapped words, so they are read and written with `MOV`, and each access is bracketed by `SBO 0` / `SBZ 0`. A value is a 16-bit word that holds the page byte-swapped (see the map sequence above). Expanse does not use `STCR` or `LDCR` on these registers.

## Data Section Layout

```
Data bytes at build time (flat blob):
  [string literals][globals]

Data pages at runtime:
  Page 0 (0xC000-0xCFFF): first 4K of data — always resident
  Page 1 (0xD000-0xDFFF): next 4K — always resident
  Page 2 (0xE000-0xEFFF): next 4K — always resident
  Page 3 (0xF000-0xFFFF): next 4K — always resident
  Page 4+ (0xC000 window): switched on demand
```

Data pages are purely metadata in `Tms9900Module.dataPages`. The `ExecutablePacker` does not change — the data blob is still written as a flat region. Page assignments are used only for code generation (address computation + switch stubs).

## Register Usage

| Register | Role in Data Paging                                                                 |
| -------- | ----------------------------------------------------------------------------------- |
| R1       | Page word; holds the saved raw window word in the prologue                          |
| R8       | Page symbol during the map sequence; saved window word in the epilogue              |
| R9       | Frame pointer; the saved window word lives at a frame offset                        |
| R12      | Mapper CRU base (`>1E00`) and, briefly, the `PROC_INFO_PTR` pointer                 |

## Key Constants

```java
private static final int DATA_BASE_ADDRESS = 0xC000;
private static final int DATA_PAGE_SIZE = 4096;
private static final int RESIDENT_DATA_PAGE_COUNT = 4;  // pages 0-3
private static final int SAMS_DATA_WINDOW = 0x4018;     // 0xC000 mapper register
private static final int PROC_INFO_PTR = 0x2006;        // ProcInfo*; base_page at offset 0
```

## Test Coverage

- `dataPagesPartitionedCorrectlyForSmallData` — small data produces one page
- `largeGlobalSpansMultipleDataPages` — 16K+ data produces 5+ pages
- `globalDataPageIdReflectsOffset` — global on page 4+ gets correct ID
- `pagedDataSwitchMapsTheDataWindowWithBasePageAndWordSwap` — the switch targets `>4018`, adds the base page, and byte-swaps the word
- `examples/paged-data.xfc` (run in JS99'er) — paged data round trips, a branch join reads the right page, and resident data survives paged writes
- Pipeline tests for large/small data layout
