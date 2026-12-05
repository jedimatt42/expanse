# FC API Data Types

The Expanse compiler pre-defines all struct types used by Force Command API
functions. These are defined automatically — no `struct` declaration is needed
in user source code. Simply use the struct name.

All structs follow the TMS9900 ABI: `int` is 16‑bit signed, `char` is 8‑bit
unsigned, and pointers are 16‑bit CPU addresses.

---

## 1. `struct DeviceServiceRoutine`

Describes a device service routine (DSR) in the TI‑99/4A peripheral ROM space.
Returned by `dsr_find()` and passed to all DSR‑related FC APIs.

```c
struct DeviceServiceRoutine {
    char name[8];        // 8‑character device name, e.g. "DSK1"
    int  crubase;        // CRU base address of the device
    int  addr;           // (unsigned) DSR entry program address
    char unit;           // unit number (subdevice)
    int  cpuSup;         // CPU support bitmask
};
```

**Size:** 16 bytes, **Alignment:** 2

**Used by:** `dsr_open`, `dsr_close`, `dsr_read`, `dsr_write`,
`dsr_status`, `dsr_catalog`, `dsr_ea5_load`, `dsr_find` (return),
`path_parse` (as `struct DeviceServiceRoutine**`)

---

## 2. `struct SystemInformation`

System-level information returned by `sys_info()`.

```c
struct SystemInformation {
    struct DeviceServiceRoutine* dsrList;      // linked list of DSRs
    struct DeviceServiceRoutine* currentDsr;   // currently selected DSR
    char*                        currentPath;  // current file path string
    int                          vdp_io_buf;   // (unsigned) VDP I/O buffer address
    int                          vdp_type;     // VDP_F18A, VDP_PICO9918, etc.
};
```

**Size:** 10 bytes, **Alignment:** 2

**Used by:** `sys_info`

---

## 3. `struct SamsInformation`

SAMS memory expansion information returned by `sys_sams_info()`.

```c
struct SamsInformation {
    int next_page;      // first available (free) SAMS page number
    int total_pages;    // total SAMS pages present in the system
};
```

**Size:** 4 bytes, **Alignment:** 2

**Used by:** `sys_sams_info`

---

## 4. `struct PAB` (Peripheral Access Block)

Standard TI‑99/4A Peripheral Access Block used for DSR file I/O operations.
Passed to DSR functions like `dsr_open`, `dsr_read`, etc.

```c
struct PAB {
    char OpCode;          // file operation code
    char Status;          // file status / error code
    int  VDPBuffer;       // (unsigned) VDP data buffer address
    char RecordLength;    // logical record length
    char CharCount;       // bytes transferred
    int  RecordNumber;    // (unsigned) current record number
    char ScreenOffset;    // screen offset for display files
    char NameLength;      // filename string length
    char* pName;          // pointer to C string filename
};
```

**Size:** 12 bytes, **Alignment:** 2

**Used by:** `dsr_open`, `dsr_close`, `dsr_read`, `dsr_read_cpu`,
`dsr_write`, `dsr_status`, `dsr_reset`, `dsr_delete`,
`dsr_prg_load`, `dsr_prg_save`, `dsr_scratch`

---

## 5. `struct AddInfo` (Additional I/O Information)

Extended information block for direct (sector‑level) file I/O via level‑2
routines.

```c
struct AddInfo {
    int  buffer;           // (unsigned) VDP buffer address for I/O
    int  first_sector;     // (unsigned) first sector number
    char flags;            // operation flags
    char recs_per_sec;     // records per sector
    char eof_offset;       // EOF offset within last sector
    char rec_length;       // record length
    int  records;          // (unsigned) total record count
};
```

**Size:** 10 bytes, **Alignment:** 2

**Used by:** `lvl2_input`, `lvl2_input_cpu`, `lvl2_output`,
`lvl2_output_cpu`

---

## 6. `struct DirEntry` (Directory Entry)

A single entry from a disk volume catalog, passed to the `dir_entry_cb`
callback of `dsr_catalog`.

```c
struct DirEntry {
    char name[11];     // 11‑character filename (8.3 format)
    int  type;         // file type flags
    int  sectors;      // file size in sectors
    int  reclen;       // logical record length
    char ts_hour;      // timestamp: hour
    char ts_min;       // timestamp: minute
    char ts_second;    // timestamp: second
    int  ts_year;      // timestamp: year
    char ts_month;     // timestamp: month
    char ts_day;       // timestamp: day
};
```

**Size:** 26 bytes, **Alignment:** 2

**Used by:** `dsr_catalog` (via `funcptr<void(struct DirEntry*)>` callback)

---

## 7. `struct VolInfo` (Volume Information)

Volume-level information for a disk device, passed to the `vol_entry_cb`
callback of `dsr_catalog`.

```c
struct VolInfo {
    char volname[11];                  // 11‑character volume name
    int  total;                        // total sectors on volume
    int  available;                    // available (free) sectors
    char timestamps;                   // timestamp support flag
    struct DeviceServiceRoutine* dsr;  // pointer to device DSR
};
```

**Size:** 20 bytes, **Alignment:** 2

**Used by:** `dsr_catalog` (via `funcptr<void(struct VolInfo*)>` callback)

---

## 8. `struct DateTime`

Date and time information returned by `time_get()`.

```c
struct DateTime {
    int  year;        // (unsigned) year
    char month;       // month (1‑12)
    char day;         // day of month (1‑31)
    char hours;       // hours (0‑23)
    char minutes;     // minutes (0‑59)
    char seconds;     // seconds (0‑59)
    char pm;          // AM/PM flag
    char dayOfWeek;   // day of week (0=Sunday, 6=Saturday)
};
```

**Size:** 10 bytes, **Alignment:** 2

**Used by:** `time_get`

---

## 9. `struct LpcPlaybackCtx`

Speech synthesis playback context, passed to `speech_start` and
`speech_continue`.

```c
struct LpcPlaybackCtx {
    char* addr;       // pointer to LPC‑encoded speech data
    int   remaining;  // remaining bytes to play
};
```

**Size:** 4 bytes, **Alignment:** 2

**Used by:** `speech_start`, `speech_continue`

---

## 10. `struct MouseData`

TIPI mouse delta and position data.

```c
struct MouseData {
    char mx;         // mouse X delta (signed)
    char my;         // mouse Y delta (signed)
    char buttons;    // button state mask (MB_LEFT=0x01, MB_RIGHT=0x02, MB_MID=0x04)
    int  pointerx;   // absolute X position
    int  pointery;   // absolute Y position
};
```

**Size:** 8 bytes, **Alignment:** 2

**Used by:** `mouse_read`, `mouse_move`, `mouse_show`

---

## 11. `struct SocketBuffer`

Reentrant buffered socket I/O context for TIPI network operations.

```c
struct SocketBuffer {
    int  socket_id;   // (unsigned) TIPI socket identifier
    char buffer[256]; // data buffer
    int  available;   // bytes available in buffer
    char lastline[256]; // last complete line read
    int  loaded;      // data loaded flag
    int  tls;         // 1 = TLS, 0 = TCP
};
```

**Size:** 520 bytes, **Alignment:** 2

**Used by:** `sockbuf_init`, `sockbuf_readline`, `sockbuf_readstream`

---

## 12. `struct List`

Linked-list stack memory region for TIPI list operations.

```c
struct List {
    char* addr;     // start address of list memory
    char* end;      // end address of list memory
    char* ceiling;  // ceiling address (limit)
};
```

**Size:** 6 bytes, **Alignment:** 2

**Used by:** `list_init`, `list_push`, `list_pop`, `list_get`

---

## 13. `struct ListEntry`

A single entry within a `List`, returned by `list_get`.

```c
struct ListEntry {
    int  length;  // length of data
    // char data[];  // flexible array member (data follows in memory)
};
```

**Size:** 2 bytes, **Alignment:** 2

**Note:** The original C definition has a flexible array member `char data[]`
following `length`. In the Expanse type system this trailing data is not
represented; access it via pointer arithmetic on the `ListEntry` address.

**Used by:** `list_get` (return type)

---

## 14. `struct GfxInformation`

Current display state returned by `gfx_get_info()`.

```c
struct GfxInformation {
    int isPal;               // 1 = PAL (50Hz) console
    int vdp_type;            // VDP_F18A | VDP_PICO9918 | VDP_9938 | VDP_9958 | VDP_9918
    int mode;                // active GFX_MODE_*
    int width;               // logical drawing width (0..width-1 valid x)
    int height;              // logical drawing height (0..height-1 valid y)
    int physical_width;      // real display resolution, pixels
    int physical_height;     // real display resolution, pixels
    int colors;              // count of legal color indices (0 in YJK modes)
    int color_model;         // GFX_COLOR_*
    int sprite_count;        // 32 when sprites are available, else 0
    int display_page;        // page currently shown
    int draw_page;           // page drawing targets
    int page_count;          // 1, or 2 in GRAPHICS4/5
    int capabilities;        // GFX_CAP_* bitmask
    int image_addr;          // VDP address of the name/image table
    int pattern_addr;        // VDP pattern table
    int color_addr;          // VDP color/attribute table
    int sprite_addr;         // VDP sprite attribute table
    int sprite_pattern_addr; // VDP sprite pattern generator table
};
```

**Size:** 38 bytes (19 ints), **Alignment:** 2

**Used by:** `gfx_get_info`

---

## 15. `struct GfxSpriteStatus`

Hardware sprite status flags returned by `gfx_sprite_status()`.

```c
struct GfxSpriteStatus {
    int collision;     // 1 = any sprite coincidence was latched
    int fifth_sprite;  // index of the 5th sprite on a line (0x1F = none)
    int overflow;      // 1 = more than 32 sprites / sprite limit condition
};
```

**Size:** 6 bytes, **Alignment:** 2

**Used by:** `gfx_sprite_status`

---

## 16. `struct GfxCopy`

Parameter block for `gfx_copy()`. It is passed by pointer so the call stays
within the seven-argument banked-call ABI.

```c
struct GfxCopy {
    int source_page;       // source VRAM page (0 for non-paged modes)
    int destination_page;  // destination VRAM page
    int x1, y1;            // inclusive source rectangle top-left
    int x2, y2;            // inclusive source rectangle bottom-right
    int destination_x;     // destination top-left X
    int destination_y;     // destination top-left Y
    int op;                // GFX_OP_* applied per destination pixel
};
```

**Size:** 18 bytes (9 ints), **Alignment:** 2

**Used by:** `gfx_copy`

---

## 17. `struct F18aGpuInfo`

ForceCommand GPU base information returned by `f18a_gpu_info()`.

```c
struct F18aGpuInfo {
    int version;              // base magic, >FC01
    int free_addr;            // (unsigned) first free GPU GRAM address
    int vector_table;         // (unsigned) host BLKCPY entry
    int user_vector_table;    // (unsigned) active app entry, or 0
};
```

**Size:** 8 bytes, **Alignment:** 2

The `unsigned int` fields are represented as 16-bit Expanse `int` values.

**Used by:** `f18a_gpu_info`

---

## 18. `struct GpuCall`

Argument and result block for `f18a_gpu_call()`.

```c
struct GpuCall {
    char func;                // function ID written to >3F01
    char status;              // GPU status byte read from >3F0F
    int  arg[6];              // arguments written to >3F02-0D
    int  result[6];           // results read from >3F20-2F
};
```

**Size:** 26 bytes, **Alignment:** 2

The original C definition uses `unsigned char` for `func`/`status` and
`unsigned int` for the arrays; both are represented by their 16-bit/8-bit
Expanse equivalents.

**Used by:** `f18a_gpu_call`

---

## 19. `struct tui_widget`

Base record for all TUI widgets (buttons, labels, lists, text fields,
checkboxes, progress bars).

```c
struct tui_widget {
    int type;                 // TUI_WIDGET_*
    int x, y, w, h;
    char flags;
    struct tui_window* parent;
    struct tui_widget* next;
};
```

**Size:** 16 bytes, **Alignment:** 2

**Used by:** the `tui_*` widget functions; `tui_widget_t` is the SDK typedef.

---

## 20. `struct tui_window`

A TUI window (also used for pop-up menus).

```c
struct tui_window {
    int x, y, w, h;
    int cx, cy, cw, ch;       // client area
    int fg, bg;
    char border_flags;        // TUI_BF_*
    char title[41];
    struct tui_widget* children;
    struct tui_widget* focus;
    struct tui_window* next;
};
```

**Size:** 68 bytes, **Alignment:** 2

**Used by:** `tui_win_*` and `tui_menu_*`; `tui_win_t` is the SDK typedef.

---

## 21. `struct tui_event`

A queued mouse/keyboard event.

```c
struct tui_event {
    int type;                 // TUI_EV_*
    struct tui_widget* widget;
    int key;
    int mx, my, buttons;
};
```

**Size:** 12 bytes, **Alignment:** 2

**Used by:** `tui_get_event`, `tui_dispatch_event`

---

## Callback Function Signatures

Two API functions accept callback parameters with funcptr types. The compiler
automatically generates callback adapters when an Expanse function is passed
to these APIs (see `docs/funcptr.md`).

### `dsr_catalog`

```c
int dsr_catalog(
    struct DeviceServiceRoutine* dsr,
    char* pathname,
    funcptr<void(struct VolInfo*)> vol_cb,   // called for each volume
    funcptr<void(struct DirEntry*)> dir_cb    // called for each file
);
```

### `term_set_identify_hook`

```c
void term_set_identify_hook(
    funcptr<void(int)> cb   // called with terminal identify code
);
```

---

## Type Definitions Map

| Source File                                                       | Record                                               |
| ----------------------------------------------------------------- | ---------------------------------------------------- |
| `../fcmd/fcsdk/fc_api.h`                                             | Original C definitions                               |
| `src/main/resources/fc_api_signatures.txt`                        | FC API signatures (type metadata)                    |
| `src/main/java/com/jedimatt42/expanse/sema/SemanticAnalyzer.java` | `declareFcApiAggregates()` — aggregate definitions   |
| `src/main/java/com/jedimatt42/expanse/ir/IrLowerer.java`          | `declareFcApiAggregates()` — IR lowering definitions |
