# Force Command API Reference

## Overview

All Force Command API functions are automatically available to your Expanse
program without any `extern` declarations. The compiler auto-generates
declarations for every supported FC API at the start of semantic analysis.

### `fc_` Prefix

FC API signatures are defined without the `fc_` prefix in the compiler's
internal registry. When you call a function, the compiler accepts both:

- `fc_sys_info(...)` -- fully qualified name
- `sys_info(...)` -- the compiler auto-prepends `fc_` if the bare name matches
  an API signature

The `fc_` prefix is the recommended style for clarity.

## Category Listing

### Terminal I/O

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_term_putc` | `void term_putc(int c)` | Write a single character to the terminal |
| `fc_term_puts` | `void term_puts(char* s)` | Write a null-terminated string |
| `fc_term_gets` | `void term_gets(char* buf, int maxlen, int echo)` | Read a line from the keyboard |
| `fc_term_kscan` | `int term_kscan(int mode)` | Keyboard scan, returns key code |

### SAMS Memory

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_sams_map_page` | `void sams_map_page(int page, int slot)` | Map a SAMS page into a 4K slot |
| `fc_sams_alloc_pages` | `int sams_alloc_pages(int count)` | Allocate contiguous SAMS pages |
| `fc_sams_free_pages` | `int sams_free_pages(int page)` | Free previously allocated pages |

### System Information

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_sys_info` | `void sys_info(struct SystemInformation*)` | Get system info |
| `fc_sys_display_info` | `void sys_display_info(struct DisplayInformation*)` | Get display info |
| `fc_sys_sams_info` | `void sys_sams_info(struct SamsInformation*)` | Get SAMS info |

### Variables

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_var_get` | `char* var_get(char* name)` | Get a variable value (as string) |
| `fc_var_set` | `void var_set(char* name, char* value)` | Set a variable |

### Execution

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_exec_cmd` | `int exec_cmd(char* cmd)` | Execute a Force Command shell command |

### DSR / File I/O

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_dsr_ea5_load` | `int dsr_ea5_load(struct DeviceServiceRoutine*, char*)` | Load EA5 program from DSR |
| `fc_dsr_find` | `struct DeviceServiceRoutine* dsr_find(char* name, int unit)` | Find a DSR |
| `fc_dsr_open` | `int dsr_open(struct DeviceServiceRoutine*, struct PAB*, char*, int, int)` | Open a file |
| `fc_dsr_close` | `int dsr_close(struct DeviceServiceRoutine*, struct PAB*)` | Close a file |
| `fc_dsr_read` | `int dsr_read(struct DeviceServiceRoutine*, struct PAB*, int)` | Read from file |
| `fc_dsr_read_cpu` | `int dsr_read_cpu(struct DeviceServiceRoutine*, struct PAB*, int, char*)` | Read to CPU memory |
| `fc_dsr_write` | `int dsr_write(struct DeviceServiceRoutine*, struct PAB*, char*, int)` | Write to file |
| `fc_dsr_status` | `int dsr_status(struct DeviceServiceRoutine*, struct PAB*)` | Get file status |
| `fc_dsr_reset` | `int dsr_reset(struct DeviceServiceRoutine*, struct PAB*, int)` | Reset file |
| `fc_dsr_delete` | `int dsr_delete(struct DeviceServiceRoutine*, struct PAB*)` | Delete file |
| `fc_dsr_prg_load` | `int dsr_prg_load(struct DeviceServiceRoutine*, struct PAB*, char*, int, int)` | Load program |
| `fc_dsr_prg_save` | `int dsr_prg_save(struct DeviceServiceRoutine*, struct PAB*, char*, int, int)` | Save program |
| `fc_dsr_scratch` | `int dsr_scratch(struct DeviceServiceRoutine*, struct PAB*, int)` | Scratch (delete) |
| `fc_dsr_catalog` | `int dsr_catalog(struct DeviceServiceRoutine*, char*, funcptr<void(struct VolInfo*)>, funcptr<void(struct DirEntry*)>)` | Catalog a device |
| `fc_path_parse` | `void path_parse(char* path, struct DeviceServiceRoutine**, char* name, int maxlen)` | Parse a device path |
| `fc_path_to_iocode` | `int path_to_iocode(char* path)` | Convert path to I/O code |

### Level 2 I/O

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_lvl2_input` | `int lvl2_input(int, int, char*, int, struct AddInfo*)` | Level 2 input |
| `fc_lvl2_input_cpu` | `int lvl2_input_cpu(int, int, char*, int, struct AddInfo*)` | Level 2 input to CPU |
| `fc_lvl2_output` | `int lvl2_output(int, int, char*, int, struct AddInfo*)` | Level 2 output |
| `fc_lvl2_output_cpu` | `int lvl2_output_cpu(int, int, char*, int, struct AddInfo*)` | Level 2 output from CPU |
| `fc_lvl2_protect` | `int lvl2_protect(int, int, char*, int)` | Protect/unprotect file |
| `fc_lvl2_rename` | `int lvl2_rename(int, int, char*, char*)` | Rename file |
| `fc_lvl2_setdir` | `int lvl2_setdir(int, int, char*)` | Set directory |
| `fc_lvl2_mkdir` | `int lvl2_mkdir(int, int, char*)` | Create directory |
| `fc_lvl2_rmdir` | `int lvl2_rmdir(int, int, char*)` | Remove directory |
| `fc_lvl2_rendir` | `int lvl2_rendir(int, int, char*, char*)` | Rename directory |
| `fc_lvl2_sector_read` | `int lvl2_sector_read(int, int, int, char*)` | Read raw sector |
| `fc_lvl2_sector_write` | `int lvl2_sector_write(int, int, int, char*)` | Write raw sector |
| `fc_lvl2_format` | `int lvl2_format(int, int, int, int, int, int)` | Format a device |

### Networking

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_tcp_connect` | `int tcp_connect(int, char*, char*)` | TCP connect |
| `fc_tcp_close` | `int tcp_close(int)` | Close TCP connection |
| `fc_tcp_read_socket` | `int tcp_read_socket(int, char*, int)` | Read from TCP socket |
| `fc_tcp_send_chars` | `int tcp_send_chars(int, char*, int)` | Send data to TCP socket |
| `fc_tls_connect` | `int tls_connect(int, char*, char*)` | TLS connect |
| `fc_tls_close` | `int tls_close(int)` | Close TLS connection |
| `fc_tls_read_socket` | `int tls_read_socket(int, char*, int)` | Read from TLS socket |
| `fc_tls_send_chars` | `int tls_send_chars(int, char*, int)` | Send data to TLS socket |

### TIPI

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_tipi_on` | `int tipi_on()` | Enable TIPI |
| `fc_tipi_off` | `void tipi_off()` | Disable TIPI |
| `fc_tipi_sendmsg` | `void tipi_sendmsg(int, char*)` | Send TIPI message |
| `fc_tipi_recvmsg` | `void tipi_recvmsg(int*, char*)` | Receive TIPI message |
| `fc_tipi_log` | `void tipi_log(char*)` | Write TIPI log entry |

### Time

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_time_get` | `void time_get(struct DateTime*)` | Get current date/time |

### String Utilities

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_str_from_uint` | `char* str_from_uint(int)` | Unsigned int to string |
| `fc_hex_from_uint` | `char* hex_from_uint(int)` | Unsigned int to hex string |
| `fc_str_to_int` | `int str_to_int(char*)` | String to integer |
| `fc_hex_to_int` | `int hex_to_int(char*)` | Hex string to integer |
| `fc_str_copy` | `char* str_copy(char*, char*)` | String copy |
| `fc_str_ncopy` | `char* str_ncopy(char*, char*, int)` | Bounded copy |
| `fc_str_cat` | `char* str_cat(char*, char*)` | Concatenate |
| `fc_str_token` | `char* str_token(char*, int)` | Tokenize |
| `fc_str_token_peek` | `char* str_token_peek(char*, int)` | Peek at next token |
| `fc_str_len` | `int str_len(char*)` | String length |
| `fc_str_cmp` | `int str_cmp(char*, char*)` | String compare |
| `fc_str_cmp_icase` | `int str_cmp_icase(char*, char*)` | Case-insensitive compare |
| `fc_str_index_of` | `int str_index_of(char*, int)` | Index of character |
| `fc_str_last_index_of` | `int str_last_index_of(char*, int, int)` | Last index of character |
| `fc_str_startswith` | `int str_startswith(char*, char*)` | Prefix test |
| `fc_str_endswith` | `int str_endswith(char*, char*)` | Suffix test |
| `fc_str_from_float` | `char* str_from_float(double)` | Double to string |
| `fc_str_from_basic` | `int str_from_basic(char*, char*)` | TI-BASIC string to C string |
| `fc_str_set` | `void str_set(char*, int, int)` | Set character at index |
| `fc_str_token_next` | `char* str_token_next(char*, char*, int)` | Get next token |

### Audio

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_audio_beep` | `void audio_beep()` | Play system beep |
| `fc_audio_honk` | `void audio_honk()` | Play system honk |

### Video / VDP

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_vdp_setchar` | `void vdp_setchar(int, int)` | Set a VDP character |
| `fc_vdp_cursor_addr` | `int vdp_cursor_addr()` | Get VDP cursor address |

### UI

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_ui_drop_down` | `void ui_drop_down(int)` | Drop-down menu |
| `fc_ui_gotoxy` | `void ui_gotoxy(int, int)` | Position cursor |
| `fc_color_text` | `int color_text(int)` | Set text color |
| `fc_color_bg` | `int color_bg(int)` | Set background color |
| `fc_color_border` | `int color_border(int)` | Set border color |

### Speech

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_speech_detect` | `int speech_detect()` | Detect speech synthesizer |
| `fc_speech_reset` | `void speech_reset()` | Reset speech synthesizer |
| `fc_speech_say_vocab` | `void speech_say_vocab(int)` | Speak a vocabulary phrase |
| `fc_speech_say_data` | `void speech_say_data(char*, int)` | Speak LPC-encoded data |
| `fc_speech_start` | `void speech_start(struct LpcPlaybackCtx*)` | Start LPC playback |
| `fc_speech_continue` | `void speech_continue(struct LpcPlaybackCtx*)` | Continue LPC playback |
| `fc_speech_wait` | `void speech_wait()` | Wait for speech to finish |

### Mouse

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_mouse_read` | `void mouse_read(struct MouseData*)` | Read mouse state |
| `fc_mouse_move` | `void mouse_move(struct MouseData*)` | Move mouse cursor |
| `fc_mouse_show` | `void mouse_show(struct MouseData*)` | Show mouse cursor |
| `fc_mouse_hide` | `void mouse_hide()` | Hide mouse cursor |

### Socket Buffer

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_sockbuf_init` | `void sockbuf_init(struct SocketBuffer*, int, int)` | Init socket buffer |
| `fc_sockbuf_readline` | `char* sockbuf_readline(struct SocketBuffer*)` | Read line |
| `fc_sockbuf_readstream` | `int sockbuf_readstream(struct SocketBuffer*, char*, int)` | Read stream |

### List

| Function | Signature | Description |
|----------|-----------|-------------|
| `fc_list_init` | `void list_init(struct List*, void*, void*)` | Initialize list |
| `fc_list_push` | `void list_push(struct List*, char*, int)` | Push to list |
| `fc_list_pop` | `void list_pop(struct List*, char*, int)` | Pop from list |
| `fc_list_get` | `struct ListEntry* list_get(struct List*, int)` | Get list entry |

## Terminal I/O Built-ins (fc_term_set_identify_hook)

```c
void fc_term_set_identify_hook(funcptr<void(int)> hook);
```

Sets a callback invoked during terminal identification. The function pointer
type preserves compatibility with FC's callback mechanism.

## Predefined Struct Types

The compiler pre-defines the following struct types for FC API use. You can use
them directly in your code without declaring them.

### struct DeviceServiceRoutine

```c
struct DeviceServiceRoutine {
    char name[8];     // 8-character device name (e.g. "DSK1")
    int  crubase;     // CRU base address
    int  addr;        // DSR entry program address
    char unit;        // Unit number (subdevice)
    int  cpuSup;      // CPU support bitmask
};
```

**Size:** 14 bytes

### struct SystemInformation

```c
struct SystemInformation {
    struct DeviceServiceRoutine* dsrList;     // linked list of DSRs
    struct DeviceServiceRoutine* currentDsr;  // currently selected DSR
    char*                        currentPath; // current file path
    int                          vdp_io_buf;  // VDP I/O buffer address
};
```

**Size:** 8 bytes

### struct DisplayInformation

```c
struct DisplayInformation {
    int isPal;             // 1 if PAL, 0 if NTSC
    int vdp_type;          // VDP_F18A, VDP_9938, VDP_9958, VDP_9918
    int displayWidth;      // Horizontal pixels
    int displayHeight;     // Vertical pixels
    int imageAddr;         // VDP image table address
    int patternAddr;       // VDP pattern table address
    int colorAddr;         // VDP color table address
    int spritePatternAddr; // VDP sprite pattern table address
};
```

**Size:** 16 bytes

### struct SamsInformation

```c
struct SamsInformation {
    int next_page;     // first available (free) SAMS page
    int total_pages;   // total SAMS pages present
};
```

**Size:** 4 bytes

### struct PAB (Peripheral Access Block)

```c
struct PAB {
    char OpCode;          // file operation code
    char Status;          // status / error code
    int  VDPBuffer;       // VDP data buffer address
    char RecordLength;    // logical record length
    char CharCount;       // bytes transferred
    int  RecordNumber;    // current record number
    char ScreenOffset;    // screen offset for display files
    char NameLength;      // filename string length
    char* pName;          // pointer to filename string
};
```

**Size:** 14 bytes

### struct DateTime

```c
struct DateTime {
    int year;
    char month;
    char day;
    char hour;
    char minute;
    char second;
};
```

**Size:** 8 bytes

### struct MouseData

```c
struct MouseData {
    int x;
    int y;
    int buttons;
    int wheel;
};
```

**Size:** 8 bytes

### struct VolInfo

```c
struct VolInfo {
    int  totalSectors;
    int  freeSectors;
    char volName[11];
};
```

**Size:** 16 bytes

### struct DirEntry

```c
struct DirEntry {
    char fileName[10];
    char fileExt[3];
    int  fileType;
    int  fileSectors;
};
```

**Size:** 18 bytes

### struct SocketBuffer

```c
struct SocketBuffer {
    int  socket;
    int  size;
    int  head;
    int  tail;
    char* data;
};
```

**Size:** 12 bytes

### struct List

```c
struct List {
    char* data;
    int   count;
    int   capacity;
    int   elementSize;
};
```

**Size:** 10 bytes

### struct ListEntry

```c
struct ListEntry {
    char* data;
    int   size;
};
```

**Size:** 4 bytes

### struct AddInfo

```c
struct AddInfo {
    char  mode;
    char  density;
    int   recordLen;
    int   offset;
    int   devNameLen;
    char* devName;
};
```

**Size:** 12 bytes

### struct LpcPlaybackCtx

```c
struct LpcPlaybackCtx {
    int  playAddr;
    int  status;
};
```

**Size:** 4 bytes

## Built-in Functions

The following functions are built into the compiler (not FC API calls) and are
always available:

| Function | Signature | Purpose |
|----------|-----------|---------|
| `fc_cc_malloc` | `int fc_cc_malloc(int size, handle* out)` | Allocate SAMS heap memory |
| `fc_cc_calloc` | `int fc_cc_calloc(int count, int size, handle* out)` | Allocate and zero SAMS heap memory |
| `fc_cc_free` | `int fc_cc_free(handle* h)` | Free SAMS heap memory |

## Inlined Built-ins

Some FC APIs are compiled to inline TMS9900 instructions rather than dispatch
calls. These include:

- **CRU operations:** `fc_cru_set`, `fc_cru_clear`, `fc_cru_test`,
  `fc_cru_write`, `fc_cru_read`
- **VDP operations:** `fc_vdp_set_address`, `fc_vdp_set_address_write`,
  `fc_vdp_set_register`, `fc_vdp_write_byte`, `fc_vdp_read_byte`,
  `fc_vdp_write_bytes`, `fc_vdp_read_bytes`

These functions produce no external call and execute in a few cycles. CRU
operations use the TMS9900's CRU instructions (`SBO`, `SBZ`, `TB`, `LDCR`,
`STCR`). VDP operations emit direct VDP register and VRAM access instructions.
