# Force Command API Reference

## Overview

All Force Command API functions are automatically available to your Expanse
program without any `extern` declarations. The compiler auto-generates
declarations for every supported FC API at the start of semantic analysis.

### API Function Naming

FC API functions use a category prefix to make their names unique:

- `sys_info(...)` -- system information
- `term_puts(...)` -- terminal output
- `str_from_uint(...)` -- string utilities
- `vdp_set_address(...)` -- VDP operations

The category prefix (e.g., `term_`, `str_`, `sys_`, `vdp_`) is part of the
function name and is always required.

## Category Listing

### Terminal I/O

| Function                 | Signature                                              | Description                                         |
| ------------------------ | ------------------------------------------------------ | --------------------------------------------------- |
| `term_cls`               | `void term_cls()`                                      | Clear the terminal screen                           |
| `term_drop_down`         | `void term_drop_down(int linecount)`                   | Display a drop-down menu with the given line count  |
| `term_gets`              | `void term_gets(char* buf, int maxlen, int echo)`      | Read a line from the keyboard                       |
| `term_gotoxy`            | `void term_gotoxy(int x, int y)`                       | Position the cursor at (x, y)                       |
| `term_kscan`             | `int term_kscan(int mode)`                             | Keyboard scan, returns key code                     |
| `term_putc`              | `void term_putc(int c)`                                | Write a single character to the terminal            |
| `term_puts`              | `void term_puts(char* s)`                              | Write a null-terminated string                      |
| `term_set_bg_color`      | `int term_set_bg_color(int color)`                     | Set background color (returns previous color)       |
| `term_set_border_color`  | `int term_set_border_color(int color)`                 | Set border color (returns previous color)           |
| `term_set_identify_hook` | `void term_set_identify_hook(funcptr<void(int)> hook)` | Set callback invoked during terminal identification |
| `term_set_text_color`    | `int term_set_text_color(int color)`                   | Set text color (returns previous color)             |

### SAMS Memory

| Function           | Signature                                           | Description                                                                          |
| ------------------ | --------------------------------------------------- | ------------------------------------------------------------------------------------ |
| `sams_map_page`    | `void sams_map_page(int page, int slot)`            | Map a SAMS page into a 4K slot                                                       |
| `sams_alloc_pages` | `int sams_alloc_pages(int count)`                   | Allocate contiguous SAMS pages                                                       |
| `sams_free_pages`  | `int sams_free_pages(int page)`                     | Free previously allocated pages                                                      |
| `sams_read_page`   | `int sams_read_page(int slot)`                      | Read the SAMS page mapped at a 4K-aligned slot address (returns -1 for invalid slot) |
| `sams_malloc`      | `int sams_malloc(int size, handle* out)`            | Allocate from SAMS heap memory                                                       |
| `sams_calloc`      | `int sams_calloc(int count, int size, handle* out)` | Allocate and zero from SAMS heap memory                                              |
| `sams_free`        | `int sams_free(handle* h)`                          | Free SAMS heap memory                                                                |

For details on safe SAMS slot usage, mixing low-level page operations with
the heap runtime, and saving/restoring mappings with `sams_read_page`, see
[Memory Map and SAMS API Compatibility](data-and-memory.md#sams-api-compatibility)
in the Data and Memory documentation.

### System Information

| Function           | Signature                                           | Description      |
| ------------------ | --------------------------------------------------- | ---------------- |
| `sys_info`         | `void sys_info(struct SystemInformation*)`          | Get system info  |
| `sys_sams_info`    | `void sys_sams_info(struct SamsInformation*)`       | Get SAMS info    |

### CRU Operations

| Function    | Signature                                 | Description                    |
| ----------- | ----------------------------------------- | ------------------------------ |
| `cru_set`   | `void cru_set(int cru_bit)`               | Set a CRU bit (SBO)            |
| `cru_clear` | `void cru_clear(int cru_bit)`             | Clear a CRU bit (SBZ)          |
| `cru_test`  | `int cru_test(int cru_bit)`               | Test a CRU bit (TB)            |
| `cru_write` | `void cru_write(int cru_base, int value)` | Write multiple CRU bits (LDCR) |
| `cru_read`  | `int cru_read(int cru_base)`              | Read multiple CRU bits (STCR)  |

### Variables

| Function  | Signature                               | Description                      |
| --------- | --------------------------------------- | -------------------------------- |
| `var_get` | `char* var_get(char* name)`             | Get a variable value (as string) |
| `var_set` | `void var_set(char* name, char* value)` | Set a variable                   |

### Execution

| Function   | Signature                 | Description                           |
| ---------- | ------------------------- | ------------------------------------- |
| `exec_cmd` | `int exec_cmd(char* cmd)` | Execute a Force Command shell command |
| `fc_exit`  | `void fc_exit(int status)` | Exit to Force Command                |

### DSR / File I/O

| Function         | Signature                                                                                                               | Description               |
| ---------------- | ----------------------------------------------------------------------------------------------------------------------- | ------------------------- |
| `dsr_ea5_load`   | `void dsr_ea5_load(struct DeviceServiceRoutine*, char*)`                                                               | Load EA5 program from DSR |
| `dsr_find`       | `struct DeviceServiceRoutine* dsr_find(char* name, int unit)`                                                           | Find a DSR                |
| `dsr_open`       | `int dsr_open(struct DeviceServiceRoutine*, struct PAB*, char*, int, int)`                                              | Open a file               |
| `dsr_close`      | `int dsr_close(struct DeviceServiceRoutine*, struct PAB*)`                                                              | Close a file              |
| `dsr_read`       | `int dsr_read(struct DeviceServiceRoutine*, struct PAB*, int)`                                                          | Read from file            |
| `dsr_read_cpu`   | `int dsr_read_cpu(struct DeviceServiceRoutine*, struct PAB*, int, char*)`                                               | Read to CPU memory        |
| `dsr_write`      | `int dsr_write(struct DeviceServiceRoutine*, struct PAB*, char*, int)`                                                  | Write to file             |
| `dsr_status`     | `int dsr_status(struct DeviceServiceRoutine*, struct PAB*)`                                                             | Get file status           |
| `dsr_reset`      | `int dsr_reset(struct DeviceServiceRoutine*, struct PAB*, int)`                                                         | Reset file                |
| `dsr_delete`     | `int dsr_delete(struct DeviceServiceRoutine*, struct PAB*)`                                                             | Delete file               |
| `dsr_prg_load`   | `int dsr_prg_load(struct DeviceServiceRoutine*, struct PAB*, char*, int, int)`                                          | Load program              |
| `dsr_prg_save`   | `int dsr_prg_save(struct DeviceServiceRoutine*, struct PAB*, char*, int, int)`                                          | Save program              |
| `dsr_scratch`    | `int dsr_scratch(struct DeviceServiceRoutine*, struct PAB*, int)`                                                       | Scratch (delete)          |
| `dsr_catalog`    | `int dsr_catalog(struct DeviceServiceRoutine*, char*, funcptr<void(struct VolInfo*)>, funcptr<void(struct DirEntry*)>)` | Catalog a device          |
| `path_parse`     | `void path_parse(char* path, struct DeviceServiceRoutine**, char* name, int maxlen)`                                    | Parse a device path       |
| `path_to_iocode` | `int path_to_iocode(char* path)`                                                                                        | Convert path to I/O code  |

### Level 2 I/O

| Function            | Signature                                                    | Description             |
| ------------------- | ------------------------------------------------------------ | ----------------------- |
| `lvl2_input`        | `int lvl2_input(int, int, char*, int, struct AddInfo*)`      | Level 2 input           |
| `lvl2_input_cpu`    | `int lvl2_input_cpu(int, int, char*, int, struct AddInfo*)`  | Level 2 input to CPU    |
| `lvl2_output`       | `int lvl2_output(int, int, char*, int, struct AddInfo*)`     | Level 2 output          |
| `lvl2_output_cpu`   | `int lvl2_output_cpu(int, int, char*, int, struct AddInfo*)` | Level 2 output from CPU |
| `lvl2_protect`      | `int lvl2_protect(int, int, char*, int)`                     | Protect/unprotect file  |
| `lvl2_rename`       | `int lvl2_rename(int, int, char*, char*)`                    | Rename file             |
| `lvl2_setdir`       | `int lvl2_setdir(int, int, char*)`                           | Set directory           |
| `lvl2_mkdir`        | `int lvl2_mkdir(int, int, char*)`                            | Create directory        |
| `lvl2_rmdir`        | `int lvl2_rmdir(int, int, char*)`                            | Remove directory        |
| `lvl2_rendir`       | `int lvl2_rendir(int, int, char*, char*)`                    | Rename directory        |
| `lvl2_sector_read`  | `int lvl2_sector_read(int, int, int, char*)`                 | Read raw sector         |
| `lvl2_sector_write` | `int lvl2_sector_write(int, int, int, char*)`                | Write raw sector        |
| `lvl2_format`       | `int lvl2_format(int, int, int, int, int)`                    | Format a device         |

### Networking

| Function          | Signature                              | Description             |
| ----------------- | -------------------------------------- | ----------------------- |
| `tcp_connect`     | `int tcp_connect(int, char*, char*)`   | TCP connect             |
| `tcp_close`       | `int tcp_close(int)`                   | Close TCP connection    |
| `tcp_read_socket` | `int tcp_read_socket(int, char*, int)` | Read from TCP socket    |
| `tcp_send_chars`  | `int tcp_send_chars(int, char*, int)`  | Send data to TCP socket |
| `tls_connect`     | `int tls_connect(int, char*, char*)`   | TLS connect             |
| `tls_close`       | `int tls_close(int)`                   | Close TLS connection    |
| `tls_read_socket` | `int tls_read_socket(int, char*, int)` | Read from TLS socket    |
| `tls_send_chars`  | `int tls_send_chars(int, char*, int)`  | Send data to TLS socket |

### TIPI

| Function       | Signature                        | Description          |
| -------------- | -------------------------------- | -------------------- |
| `tipi_on`      | `int tipi_on()`                  | Enable TIPI          |
| `tipi_off`     | `void tipi_off()`                | Disable TIPI         |
| `tipi_sendmsg` | `void tipi_sendmsg(int, char*)`  | Send TIPI message    |
| `tipi_recvmsg` | `void tipi_recvmsg(int*, char*)` | Receive TIPI message |
| `tipi_log`     | `void tipi_log(char*)`           | Write TIPI log entry |

### Time

| Function   | Signature                         | Description           |
| ---------- | --------------------------------- | --------------------- |
| `time_get` | `void time_get(struct DateTime*)` | Get current date/time |

### String Utilities

| Function            | Signature                                 | Description                 |
| ------------------- | ----------------------------------------- | --------------------------- |
| `str_from_uint`     | `char* str_from_uint(int)`                | Unsigned int to string      |
| `hex_from_uint`     | `char* hex_from_uint(int)`                | Unsigned int to hex string  |
| `str_to_int`        | `int str_to_int(char*)`                   | String to integer           |
| `hex_to_int`        | `int hex_to_int(char*)`                   | Hex string to integer       |
| `str_copy`          | `char* str_copy(char*, char*)`            | String copy                 |
| `str_ncopy`         | `char* str_ncopy(char*, char*, int)`      | Bounded copy                |
| `str_cat`           | `char* str_cat(char*, char*)`             | Concatenate                 |
| `str_token`         | `char* str_token(char*, int)`             | Tokenize                    |
| `str_token_peek`    | `char* str_token_peek(char*, int)`        | Peek at next token          |
| `str_len`           | `int str_len(char*)`                      | String length               |
| `str_cmp`           | `int str_cmp(char*, char*)`               | String compare              |
| `str_cmp_icase`     | `int str_cmp_icase(char*, char*)`         | Case-insensitive compare    |
| `str_index_of`      | `int str_index_of(char*, int)`            | Index of character          |
| `str_last_index_of` | `int str_last_index_of(char*, int, int)`  | Last index of character     |
| `str_startswith`    | `int str_startswith(char*, char*)`        | Prefix test                 |
| `str_endswith`      | `int str_endswith(char*, char*)`          | Suffix test                 |
| `str_from_float`    | `char* str_from_float(double)`            | Double to string            |
| `str_from_basic`    | `int str_from_basic(char*, char*)`        | TI-BASIC string to C string |
| `str_set`           | `void str_set(char*, int, int)`           | Set character at index      |
| `str_token_next`    | `char* str_token_next(char*, char*, int)` | Get next token              |

### Audio

| Function     | Signature           | Description      |
| ------------ | ------------------- | ---------------- |
| `audio_beep` | `void audio_beep()` | Play system beep |
| `audio_honk` | `void audio_honk()` | Play system honk |

### Soundlist

| Function      | Signature                         | Description                                                                                 |
| ------------- | --------------------------------- | ------------------------------------------------------------------------------------------- |
| `snd_start`   | `void snd_start(char* soundlist)` | Start a soundlist from a soundlist data structure                                           |
| `snd_tick`    | `void snd_tick()`                 | Advance soundlist processing by one tick (call from a timer interrupt handler or main loop) |
| `snd_playing` | `int snd_playing()`               | Return non-zero if a soundlist is currently playing, zero otherwise                         |
| `snd_stop`    | `void snd_stop()`                 | Stop the currently playing soundlist                                                        |
| `snd_play`    | `void snd_play(char* soundlist)`  | Play a soundlist once (blocking, returns after soundlist is complete)                       |

### Video / VDP

| Function                | Signature                                    | Description                           |
| ----------------------- | -------------------------------------------- | ------------------------------------- |
| `vdp_setchar`           | `void vdp_setchar(int addr, char value)`     | Set VDP character at a given address  |
| `vdp_cursor_addr`       | `int vdp_cursor_addr()`                      | Get VDP cursor address                |
| `vdp_set_address`       | `void vdp_set_address(int addr)`             | Set VDP read/write address            |
| `vdp_set_address_write` | `void vdp_set_address_write(int addr)`       | Set VDP write address                 |
| `vdp_set_register`      | `void vdp_set_register(char reg, char val)`  | Set a VDP register                    |
| `vdp_write_byte`        | `void vdp_write_byte(char val)`              | Write a byte to VDP VRAM              |
| `vdp_read_byte`         | `char vdp_read_byte()`                       | Read a byte from VDP VRAM             |
| `vdp_status`            | `char vdp_status()`                          | Read the VDP status register (0x8802) |
| `vdp_write_bytes`       | `void vdp_write_bytes(char* src, int count)` | Write multiple bytes to VDP VRAM      |
| `vdp_read_bytes`        | `void vdp_read_bytes(char* dst, int count)`  | Read multiple bytes from VDP VRAM     |

### Graphics

`gfx_screen` replaces the legacy `vdp_screenmode` API. Use the `GFX_MODE_*`
constants to select a mode, and `gfx_get_info` to query the active display.

| Function               | Signature                                                        | Description                    |
| ---------------------- | ---------------------------------------------------------------- | ------------------------------ |
| `gfx_screen`           | `int gfx_screen(int mode, int sprite_mode, int flags)`          | Select graphics mode           |
| `gfx_get_info`         | `int gfx_get_info(struct GfxInformation*)`                      | Query graphics capabilities    |
| `gfx_color`            | `int gfx_color(int foreground, int background, int border)`     | Set drawing colors             |
| `gfx_set_page`         | `int gfx_set_page(int display_page, int draw_page)`             | Select display/draw pages      |
| `gfx_set_cursor`       | `int gfx_set_cursor(int x, int y)`                              | Set graphics cursor            |
| `gfx_get_cursor`       | `int gfx_get_cursor(int*, int*)`                                | Read graphics cursor           |
| `gfx_clear`            | `int gfx_clear(int color)`                                      | Clear the active drawing page  |
| `gfx_pset`             | `int gfx_pset(int x, int y, int color, int op)`                 | Set a pixel or color cell      |
| `gfx_preset`           | `int gfx_preset(int x, int y, int color, int op)`               | Set a pixel to background      |
| `gfx_point`            | `int gfx_point(int x, int y, int*)`                             | Read a pixel or color cell     |
| `gfx_line`             | `int gfx_line(int, int, int, int, int, int, int)`               | Draw a line or rectangle       |
| `gfx_circle`           | `int gfx_circle(int, int, int, int, int, int, int, int)`        | Draw a circle or arc           |
| `gfx_paint`             | `int gfx_paint(int, int, int, int, int)`                        | Flood-fill an area             |
| `gfx_draw`              | `int gfx_draw(char*, int, int)`                                 | Draw vector commands           |
| `gfx_copy`              | `int gfx_copy(int, int, int, int, int, int, int, int, int)`     | Copy a rectangle between pages |
| `gfx_pattern_define`    | `int gfx_pattern_define(int, char*, int)`                       | Upload a tile pattern          |
| `gfx_tile`              | `int gfx_tile(int, int, int, int)`                              | Place a tile                   |
| `gfx_sprite_pattern`    | `int gfx_sprite_pattern(int, char*, int)`                       | Upload a sprite pattern        |
| `gfx_sprite`            | `int gfx_sprite(int, int, int, int, int)`                       | Set a sprite                   |
| `gfx_sprite_loc`        | `int gfx_sprite_loc(int, int, int)`                             | Move a sprite                  |
| `gfx_sprite_hide`       | `int gfx_sprite_hide(int)`                                      | Hide a sprite                  |
| `gfx_sprite_enable`     | `int gfx_sprite_enable(int)`                                    | Enable or disable sprites      |
| `gfx_sprite_status`     | `int gfx_sprite_status(struct GfxSpriteStatus*)`                | Read sprite status             |
| `gfx_palette_set`       | `int gfx_palette_set(int, int, int, int)`                       | Set a palette entry            |

Graphics functions return `GFX_OK` on success or a `GFX_ERR_*` status code.

#### Graphics Parameters and Results

All graphics coordinates are logical coordinates in the active mode. `color`
arguments use the active mode's color model; `-1` selects the current default
where supported. `op` is one of `GFX_OP_PSET`, `GFX_OP_PRESET`, `GFX_OP_AND`,
`GFX_OP_OR`, or `GFX_OP_XOR`.

| Function | Parameters | Return value |
| -------- | ---------- | ------------ |
| `gfx_screen` | `mode`: `GFX_MODE_*`; `sprite_mode`: `GFX_SPRITE_*`; `flags`: mode flags | `GFX_OK`, or an unsupported/invalid error |
| `gfx_get_info` | Pointer to a `GfxInformation` structure to fill | `GFX_OK`, or `GFX_ERR_INVALID` |
| `gfx_color` | Foreground, background, and border colors | `GFX_OK`, or a color/mode error |
| `gfx_set_page` | Display page and drawing page numbers | `GFX_OK`, or an unsupported/range error |
| `gfx_set_cursor` | Logical `x` and `y` coordinates | `GFX_OK`, or `GFX_ERR_RANGE` |
| `gfx_get_cursor` | Pointers receiving logical `x` and `y` | `GFX_OK`, or `GFX_ERR_INVALID` |
| `gfx_clear` | Color; `-1` selects the current background | `GFX_OK`, or an invalid color/mode error |
| `gfx_pset` / `gfx_preset` | `x`, `y`, color, and logical operation | `GFX_OK`, or a range/mode error |
| `gfx_point` | `x`, `y`, and pointer receiving the color | `GFX_OK`, or an invalid/range/mode error |
| `gfx_line` | Endpoints, color, line style, and operation | `GFX_OK`, or an invalid/range/mode error |
| `gfx_circle` | Center, radius, color, start/end angles, aspect, and operation | `GFX_OK`, or an invalid/range/mode error |
| `gfx_paint` | Start position, fill color, border color, and operation | `GFX_OK`, or an invalid/busy/mode error |
| `gfx_draw` | Null-terminated vector command string, color, and operation | `GFX_OK`, or `GFX_ERR_INVALID` |
| `gfx_copy` | Source/destination pages, source rectangle, destination position, and operation | `GFX_OK`, or an unsupported/range/mode error |
| `gfx_pattern_define` | Pattern number, source data pointer, and byte count | `GFX_OK`, or an invalid/range/mode error |
| `gfx_tile` | Tile `x,y`, pattern number, and color | `GFX_OK`, or an invalid/range/mode error |
| `gfx_sprite_pattern` | Pattern number, source data pointer, and byte count | `GFX_OK`, or an invalid/range/mode error |
| `gfx_sprite` | Sprite number, pattern, color, and `x,y` position | `GFX_OK`, or an invalid/range/mode error |
| `gfx_sprite_loc` | Sprite number and `x,y` position | `GFX_OK`, or an invalid/range/mode error |
| `gfx_sprite_hide` | Sprite number | `GFX_OK`, or a range/mode error |
| `gfx_sprite_enable` | Nonzero to enable, zero to disable sprites | `GFX_OK`, or `GFX_ERR_WRONG_MODE` |
| `gfx_sprite_status` | Pointer to a `GfxSpriteStatus` structure to fill | `GFX_OK`, or an invalid/mode error |
| `gfx_palette_set` | Palette index and red, green, blue components | `GFX_OK`, or an unsupported/range error |

### Text User Interface

TUI parameters are positional as shown in each signature. Coordinates and
dimensions are screen cells, `handle` identifies a window or widget, and string
pointers refer to null-terminated strings. Functions returning `void` report
failure through no return value; functions returning `int` return the documented
value (such as a count, selection, or state) or a nonzero error status.

Creation functions return a `handle` for the new object. `tui_list_add` and
`tui_list_insert` return an operation status, while `tui_list_count`, selection
accessors, checkbox accessors, and screen-size functions return integer values.
The remaining mutating, drawing, focus, visibility, and window functions return
`void` as indicated in the table.

| Function                  | Signature                                      | Description                    |
| ------------------------- | ---------------------------------------------- | ------------------------------ |
| `tui_box`                 | `void tui_box(int, int, int, int)`             | Draw a box                     |
| `tui_box_title`            | `void tui_box_title(int, int, int, int, char*)`| Draw a titled box              |
| `tui_button_create`        | `handle tui_button_create(handle, int, int, int, char*)` | Create a button           |
| `tui_button_set_label`     | `void tui_button_set_label(handle, char*)`     | Set button label               |
| `tui_checkbox_create`      | `handle tui_checkbox_create(handle, int, int, char*)` | Create a checkbox          |
| `tui_checkbox_get`         | `int tui_checkbox_get(handle)`                 | Read checkbox state            |
| `tui_checkbox_set`         | `void tui_checkbox_set(handle, int)`          | Set checkbox state             |
| `tui_confirm_box`          | `int tui_confirm_box(char*, char*)`            | Show confirmation dialog      |
| `tui_dispatch_event`       | `int tui_dispatch_event(handle)`              | Dispatch an event             |
| `tui_done`                 | `void tui_done()`                              | Shut down the TUI             |
| `tui_fill`                 | `void tui_fill(int, int, int, int, int)`      | Fill a region                 |
| `tui_get_event`            | `int tui_get_event(handle)`                    | Get the next event            |
| `tui_get_focus`            | `handle tui_get_focus()`                       | Get focused widget            |
| `tui_gotoxy`               | `void tui_gotoxy(int, int)`                    | Position the TUI cursor       |
| `tui_has_color`            | `int tui_has_color()`                          | Check color support           |
| `tui_hline`                | `void tui_hline(int, int, int)`               | Draw a horizontal line        |
| `tui_init`                 | `int tui_init(handle, int)`                    | Initialize the TUI            |
| `tui_input_box`             | `int tui_input_box(char*, char*, char*, int)` | Show an input dialog          |
| `tui_label_create`          | `handle tui_label_create(handle, int, int, char*)` | Create a label             |
| `tui_label_set_text`        | `void tui_label_set_text(handle, char*)`      | Set label text                |
| `tui_list_add`              | `int tui_list_add(handle, char*)`              | Add a list item               |
| `tui_list_clear`            | `void tui_list_clear(handle)`                  | Clear a list                  |
| `tui_list_count`            | `int tui_list_count(handle)`                   | Count list items              |
| `tui_list_create`           | `handle tui_list_create(handle, int, int, int, int)` | Create a list            |
| `tui_list_get_selected`     | `int tui_list_get_selected(handle)`            | Get selected list item        |
| `tui_list_insert`           | `int tui_list_insert(handle, int, char*)`      | Insert a list item            |
| `tui_list_remove`           | `void tui_list_remove(handle, int)`            | Remove a list item            |
| `tui_list_set_selected`     | `void tui_list_set_selected(handle, int)`     | Select a list item            |
| `tui_menu_create`           | `handle tui_menu_create(int, int, handle, int)` | Create a menu              |
| `tui_menu_destroy`          | `void tui_menu_destroy(handle)`                | Destroy a menu                |
| `tui_menu_get_selected`     | `int tui_menu_get_selected(handle)`           | Get selected menu item        |
| `tui_message_box`           | `int tui_message_box(char*, char*)`            | Show a message dialog         |
| `tui_progressbar_create`    | `handle tui_progressbar_create(handle, int, int, int)` | Create a progress bar   |
| `tui_progressbar_set`       | `void tui_progressbar_set(handle, int)`       | Set progress value            |
| `tui_putc`                  | `void tui_putc(int)`                           | Write a character             |
| `tui_puts`                  | `void tui_puts(char*)`                         | Write a string                |
| `tui_screen_height`         | `int tui_screen_height()`                      | Get screen height             |
| `tui_screen_width`          | `int tui_screen_width()`                       | Get screen width              |
| `tui_set_color`             | `void tui_set_color(int, int)`                | Set foreground/background     |
| `tui_set_focus`             | `void tui_set_focus(handle)`                   | Focus a widget                |
| `tui_textfield_create`      | `handle tui_textfield_create(handle, int, int, int)` | Create a text field       |
| `tui_textfield_get`         | `char* tui_textfield_get(handle)`              | Get text field contents       |
| `tui_textfield_set`         | `void tui_textfield_set(handle, char*)`       | Set text field contents       |
| `tui_textfield_set_cursor`  | `void tui_textfield_set_cursor(handle, int)`  | Set text cursor position      |
| `tui_vline`                 | `void tui_vline(int, int, int)`               | Draw a vertical line          |
| `tui_widget_destroy`        | `void tui_widget_destroy(handle)`             | Destroy a widget              |
| `tui_widget_disable`        | `void tui_widget_disable(handle)`             | Disable a widget              |
| `tui_widget_enable`         | `void tui_widget_enable(handle)`              | Enable a widget               |
| `tui_widget_focus`          | `void tui_widget_focus(handle)`               | Focus a widget                |
| `tui_widget_hide`           | `void tui_widget_hide(handle)`                | Hide a widget                 |
| `tui_widget_show`           | `void tui_widget_show(handle)`                | Show a widget                 |
| `tui_win_close`             | `void tui_win_close(handle)`                  | Close a window                |
| `tui_win_gotoxy`            | `void tui_win_gotoxy(handle, int, int)`       | Position within a window     |
| `tui_win_move`              | `void tui_win_move(handle, int, int)`        | Move a window                |
| `tui_win_open`              | `handle tui_win_open(int, int, int, int)`     | Open a window                |
| `tui_win_printf`            | `void tui_win_printf(handle, char*)`          | Print formatted text         |
| `tui_win_putc`              | `void tui_win_putc(handle, int)`              | Write to a window            |
| `tui_win_puts`              | `void tui_win_puts(handle, char*)`            | Write a string to a window   |
| `tui_win_resize`            | `void tui_win_resize(handle, int, int)`      | Resize a window              |
| `tui_win_scroll`            | `void tui_win_scroll(handle, int)`           | Scroll a window              |
| `tui_win_set_colors`        | `void tui_win_set_colors(handle, int, int)`  | Set window colors            |
| `tui_win_set_title`         | `void tui_win_set_title(handle, char*)`      | Set window title             |
| `tui_win_set_border`        | `void tui_win_set_border(handle, int)`       | Set window border flags      |

### Speech

| Function           | Signature                                      | Description               |
| ------------------ | ---------------------------------------------- | ------------------------- |
| `speech_detect`    | `int speech_detect()`                          | Detect speech synthesizer |
| `speech_reset`     | `void speech_reset()`                          | Reset speech synthesizer  |
| `speech_say_vocab` | `void speech_say_vocab(int)`                   | Speak a vocabulary phrase |
| `speech_say_data`  | `void speech_say_data(char*, int)`             | Speak LPC-encoded data    |
| `speech_start`     | `void speech_start(struct LpcPlaybackCtx*)`    | Start LPC playback        |
| `speech_continue`  | `void speech_continue(struct LpcPlaybackCtx*)` | Continue LPC playback     |
| `speech_wait`      | `void speech_wait()`                           | Wait for speech to finish |

### Mouse

| Function     | Signature                            | Description       |
| ------------ | ------------------------------------ | ----------------- |
| `mouse_read` | `void mouse_read(struct MouseData*)` | Read mouse state  |
| `mouse_move` | `void mouse_move(struct MouseData*)` | Move mouse cursor |
| `mouse_show` | `void mouse_show(struct MouseData*)` | Show mouse cursor |
| `mouse_set_pointer` | `void mouse_set_pointer(int)`       | Set pointer shape |
| `mouse_hide` | `void mouse_hide()`                  | Hide mouse cursor |

### Socket Buffer

| Function             | Signature                                                  | Description        |
| -------------------- | ---------------------------------------------------------- | ------------------ |
| `sockbuf_init`       | `void sockbuf_init(struct SocketBuffer*, int, int)`        | Init socket buffer |
| `sockbuf_readline`   | `char* sockbuf_readline(struct SocketBuffer*)`             | Read line          |
| `sockbuf_readstream` | `int sockbuf_readstream(struct SocketBuffer*, char*, int)` | Read stream        |

### List

| Function    | Signature                                       | Description     |
| ----------- | ----------------------------------------------- | --------------- |
| `list_init` | `void list_init(struct List*, void*, void*)`    | Initialize list |
| `list_push` | `void list_push(struct List*, char*, int)`      | Push to list    |
| `list_pop`  | `void list_pop(struct List*, char*, int)`       | Pop from list   |
| `list_get`  | `struct ListEntry* list_get(struct List*, int)` | Get list entry  |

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

### struct GfxInformation

```c
struct GfxInformation {
    int isPal;
    int vdp_type;
    int mode;
    int width;
    int height;
    int physical_width;
    int physical_height;
    int colors;
    int color_model;
    int sprite_count;
    int display_page;
    int draw_page;
    int page_count;
    int capabilities;
    int image_addr;
    int pattern_addr;
    int color_addr;
    int sprite_addr;
    int sprite_pattern_addr;
};
```

### struct GfxSpriteStatus

```c
struct GfxSpriteStatus {
    int collision;
    int fifth_sprite;
    int overflow;
};
```

## Predefined Enum Types

The compiler pre-defines the following enum types for use with FC APIs.
Their constants are available by name in all Expanse programs.

### enum KSCAN_MODE — Keyboard scan modes for `term_kscan()`

| Constant            | Value | Description                              |
| ------------------- | ----- | ---------------------------------------- |
| `KSCAN_MODE_LAST`   | 0     | Last mode scanned                        |
| `KSCAN_MODE_LEFT`   | 1     | Left side of keyboard and joystick 1     |
| `KSCAN_MODE_RIGHT`  | 2     | Right side of keyboard and joystick 2    |
| `KSCAN_MODE_994`    | 3     | Upper-case only, 99/4 compatible results |
| `KSCAN_MODE_PASCAL` | 4     | PASCAL mapping, different control keys   |
| `KSCAN_MODE_BASIC`  | 5     | Normal 99/4A BASIC mode                  |

### enum KSCAN_CODE — Joystick direction and key scan codes

Joystick directions returned by `term_kscan()`:

| Constant    | Value |
| ----------- | ----- |
| `JOY_LEFT`  | 0xFC  |
| `JOY_RIGHT` | 0x04  |
| `JOY_UP`    | 0x04  |
| `JOY_DOWN`  | 0xFC  |

FCTN-key combinations:

| Constant     | Value | Constant     | Value | Constant     | Value |
| ------------ | ----- | ------------ | ----- | ------------ | ----- |
| `KEY_FCTN_A` | 124   | `KEY_FCTN_J` | 192   | `KEY_FCTN_S` | 8     |
| `KEY_FCTN_B` | 190   | `KEY_FCTN_K` | 193   | `KEY_FCTN_T` | 93    |
| `KEY_FCTN_C` | 96    | `KEY_FCTN_L` | 194   | `KEY_FCTN_U` | 95    |
| `KEY_FCTN_D` | 9     | `KEY_FCTN_M` | 195   | `KEY_FCTN_V` | 127   |
| `KEY_FCTN_E` | 11    | `KEY_FCTN_N` | 196   | `KEY_FCTN_W` | 126   |
| `KEY_FCTN_F` | 123   | `KEY_FCTN_O` | 39    | `KEY_FCTN_X` | 10    |
| `KEY_FCTN_G` | 125   | `KEY_FCTN_P` | 34    | `KEY_FCTN_Y` | 198   |
| `KEY_FCTN_H` | 192   | `KEY_FCTN_Q` | 197   | `KEY_FCTN_Z` | 92    |
| `KEY_FCTN_I` | 63    | `KEY_FCTN_R` | 91    |              |       |

CTRL-key combinations:

| Constant     | Value | Constant     | Value | Constant     | Value |
| ------------ | ----- | ------------ | ----- | ------------ | ----- |
| `KEY_CTRL_A` | 129   | `KEY_CTRL_J` | 138   | `KEY_CTRL_S` | 147   |
| `KEY_CTRL_B` | 130   | `KEY_CTRL_K` | 139   | `KEY_CTRL_T` | 148   |
| `KEY_CTRL_C` | 131   | `KEY_CTRL_L` | 140   | `KEY_CTRL_U` | 149   |
| `KEY_CTRL_D` | 132   | `KEY_CTRL_M` | 141   | `KEY_CTRL_V` | 150   |
| `KEY_CTRL_E` | 133   | `KEY_CTRL_N` | 142   | `KEY_CTRL_W` | 151   |
| `KEY_CTRL_F` | 134   | `KEY_CTRL_O` | 143   | `KEY_CTRL_X` | 152   |
| `KEY_CTRL_G` | 135   | `KEY_CTRL_P` | 144   | `KEY_CTRL_Y` | 153   |
| `KEY_CTRL_H` | 136   | `KEY_CTRL_Q` | 145   | `KEY_CTRL_Z` | 154   |
| `KEY_CTRL_I` | 137   | `KEY_CTRL_R` | 146   |              |       |

Special keys:

| Constant     | Value | Description                 |
| ------------ | ----- | --------------------------- |
| `KEY_LEFT`   | 8     | Left arrow                  |
| `KEY_RIGHT`  | 9     | Right arrow                 |
| `KEY_DOWN`   | 10    | Down arrow                  |
| `KEY_UP`     | 11    | Up arrow                    |
| `KEY_DELETE` | 3     | Delete                      |
| `KEY_INSERT` | 4     | Insert                      |
| `KEY_ERASE`  | 7     | Erase                       |
| `KEY_BEGIN`  | 14    | Begin                       |
| `KEY_PROCD`  | 12    | Proced                      |
| `KEY_AID`    | 1     | AID                         |
| `KEY_REDO`   | 6     | Redo                        |
| `KEY_BACK`   | 15    | Back                        |
| `KEY_SPACE`  | 0x20  | Space                       |
| `KEY_TILDE`  | 0x7E  | Tilde                       |
| `KEY_ENTER`  | 13    | Enter                       |
| `KEY_QUIT`   | 145   | Quit (alias for KEY_CTRL_Q) |
| `KEY_TAB`    | 137   | Tab (alias for KEY_CTRL_I)  |
| `KEY_ESC`    | 15    | Escape (alias for KEY_BACK) |

### enum VDP_STATUS — VDP status register bitmasks

Used with `vdp_status()` to interpret the VDP status register value.

| Constant       | Value | Description                                               |
| -------------- | ----- | --------------------------------------------------------- |
| `VDP_ST_INT`   | 0x80  | Interrupt ready                                           |
| `VDP_ST_5SP`   | 0x40  | 5 sprites-on-a-line                                       |
| `VDP_ST_COINC` | 0x20  | Sprite coincidence                                        |
| `VDP_ST_MASK`  | 0x1F  | Mask for the 5 bits indicating the fifth sprite on a line |

### Graphics Constants

The graphics API exposes mode, sprite, operation, capability, color-model, and
status constants as built-ins. The most commonly used values are:

| Constant | Value |
| -------- | ----- |
| `GFX_MODE_GRAPHICS1` | 0 |
| `GFX_MODE_TEXT40` | 1 |
| `GFX_MODE_GRAPHICS2` / `GFX_MODE_BITMAP` | 2 |
| `GFX_MODE_MULTICOLOR` | 3 |
| `GFX_MODE_GRAPHICS3` through `GFX_MODE_F18A_TEXT80X30` | 4 through 13 |
| `GFX_SCREEN_INTERLACED` | 0x0001 |
| `GFX_SPRITE_8X8` | 0 |
| `GFX_SPRITE_8X8_MAG` | 1 |
| `GFX_SPRITE_16X16` | 2 |
| `GFX_SPRITE_16X16_MAG` | 3 |
| `GFX_OK` | 0 |
| `GFX_ERR_INVALID` through `GFX_ERR_NO_VRAM` | -1 through -6 |

Color constants range from `COLOR_TRANS` (0) through `COLOR_WHITE` (15).
Additional built-ins include `GFX_CAP_*`, `GFX_COLOR_*`, `GFX_OP_*`,
`GFX_LINE_*`, `GFX_COLOR_DEFAULT`, the `VDP_*` device identifiers, and the
TUI, mouse, transport, path, and DSR constants defined by the FC SDK.
