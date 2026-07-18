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

Pages 4+ must be accessed through the `0xC000` SAMS window (CRU `0x4014`), which the compiler switches on demand.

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

### Prologue (at function entry)

```
LI   R12, >4014      ; CRU address for 0xC000 window
STCR R1, 8           ; save current page into R1
MOV  R1, @off(R8)    ; store saved page in frame
LI   R1, $$samsPage_N ; load target page symbol
LDCR R1, 8           ; switch to target page
```

- Target page = primary page if paged globals used, otherwise page 0.
- Frame grows by 2 bytes when `needsPageSave` is true.

### Epilogue (before return)

```
MOV  @off(R8), R9    ; restore saved page into R9 (scratch reg)
LI   R12, >4014
LDCR R9, 8           ; switch back to caller's page
```

Uses R9 (`REG_SCRATCH`) rather than R1 to avoid clobbering the return value.

### Inline Switches (within function body)

Before loading a global address on a non-current paged page:

```
LI   R12, >4014
LI   R1, $$samsPage_M
LDCR R1, 8
LI   R1, globalName  ; actual address load
```

A `currentMappedPage` field tracks which page is mapped at `0xC000` between accesses, avoiding redundant switches. After switching to page M, a subsequent access to page N triggers another inline switch. Back-to-back accesses to the same page produce one switch total.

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

The `$$samsPage_N` symbols are resolved at finalize time via `symbolAddresses`. These are added to the symbol table BEFORE the banks-loop finalize call.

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
| `0x4014` | CRU 0x4014 | 8-bit SAMS page number for the `0xC000-0xCFFF` window        |
| `0x401C` | CRU 0x401C | 8-bit SAMS page number for the `0xE000-0xEFFF` heap window A |
| `0x401E` | CRU 0x401E | 8-bit SAMS page number for the `0xF000-0xFFFF` heap window B |

STCR reads the current page from the CRU; LDCR writes a new page.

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

| Register | Role in Data Paging                                        |
| -------- | ---------------------------------------------------------- |
| R1       | Page number temp (prologue save/switch, inline switch)     |
| R9       | Page number temp (epilogue restore — avoids clobbering R1) |
| R12      | SAMS CRU address (`>4014`) for the `0xC000` window         |

## Key Constants

```java
private static final int DATA_BASE_ADDRESS = 0xC000;
private static final int DATA_PAGE_SIZE = 4096;
private static final int RESIDENT_DATA_PAGE_COUNT = 4;  // pages 0-3
private static final int SAMS_CRU_GLOBAL_WINDOW = 0x4014;
private static final int SAMS_CRU_BITS = 8;
```

## Test Coverage

- `dataPagesPartitionedCorrectlyForSmallData` — small data produces one page
- `largeGlobalSpansMultipleDataPages` — 16K+ data produces 5+ pages
- `globalDataPageIdReflectsOffset` — global on page 4+ gets correct ID
- `functionUsingPageFourPlusGetsPageSwitchPrologue` — STCR/LDCR in function entry
- `inlinePageSwitchBetweenPagedGlobals` — inline switches between pages 4 and 6
- Pipeline tests for large/small data layout
