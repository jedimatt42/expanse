# Force Command API Reference

## Overview

All Force Command API functions are automatically available to your Expanse
program without any `extern` declarations. The compiler auto-generates
declarations for every supported FC API at the start of semantic analysis, and
each call compiles to the standard dispatch sequence: load the ordinal into
`R0`, store it in the fixed API-index word at `>2002`, then branch through the
FC system vector at `>2000`. Force Command routes the call into its banked
implementation and returns per the Expanse ABI.

A handful of `cru_`, `vdp_`, and `sams_malloc`/`sams_calloc`/`sams_free`
functions are **compiler builtins** instead: they lower directly to inline
CRU/VDP instructions or to fixed FC runtime cells, with no dispatch round-trip.
Each domain page notes which is which.

### API Function Naming

FC API functions use a category prefix to make their names unique. The prefix
(e.g. `term_`, `str_`, `sys_`, `gfx_`) is part of the function name and is
always required.

The reference is split into one page per domain prefix:

```{toctree}
:maxdepth: 2
:caption: API Domains

fc-api/terminal
fc-api/gfx
fc-api/f18a-gpu
fc-api/tui
fc-api/vdp
fc-api/sams
fc-api/sys
fc-api/cru
fc-api/str
fc-api/dsr
fc-api/lvl2
fc-api/net
fc-api/sockbuf
fc-api/tipi
fc-api/time
fc-api/exec
fc-api/var
fc-api/audio
fc-api/snd
fc-api/speech
fc-api/mouse
fc-api/list
```

## Domain Index

| Page | Prefix | Functions | Purpose |
| ---- | ------ |-----------| -------- |
| [Terminal](fc-api/terminal.md) | `term_` | 11 | Text screen output with ANSI/VT52 emulation, keyboard scan, colors, line input. |
| [Graphics](fc-api/gfx.md) | `gfx_` | 24 | Unified display modes, pixel/shape drawing, tiles, sprites, palette. |
| [F18A GPU](fc-api/f18a-gpu.md) | `f18a_gpu_` | 5 | F18A GPU block copy/fill, base information, and compiled-routine dispatch. |
| [Text User Interface](fc-api/tui.md) | `tui_` | 61 | Windows, widgets, events, dialogs, menus over the text screen. |
| [Video / VDP](fc-api/vdp.md) | `vdp_` | 10 | VDP registers, VRAM read/write, status, cursor address. |
| [SAMS Memory](fc-api/sams.md) | `sams_` | 7 | Page mapping, page allocator, and the SAMS heap (`handle`s). |
| [System Information](fc-api/sys.md) | `sys_` | 2 | Device list, current path, SAMS capacity. |
| [CRU Operations](fc-api/cru.md) | `cru_` | 5 | Raw CRU bit set/clear/test/read/write (compiler builtins). |
| [String Utilities](fc-api/str.md) | `str_`, `hex_` | 20 | Length/copy/compare/tokenize, number and float conversion. |
| [DSR & File I/O](fc-api/dsr.md) | `dsr_`, `path_` | 16 | Open/read/write/close files, catalogs, device discovery, path parsing. |
| [Level 2 I/O](fc-api/lvl2.md) | `lvl2_` | 13 | Raw sectors, format, rename/protect, directories. |
| [Networking](fc-api/net.md) | `tcp_`, `tls_` | 8 | TIPI TCP/TLS sockets. |
| [Socket Buffer](fc-api/sockbuf.md) | `sockbuf_` | 3 | Buffered line/stream reads over sockets. |
| [TIPI](fc-api/tipi.md) | `tipi_` | 5 | TIPI presence, enable, raw messages, user log. |
| [Time](fc-api/time.md) | `time_` | 1 | Date/time from the best available clock. |
| [Execution](fc-api/exec.md) | `exec_`, `fc_` | 2 | Run shell commands, exit to the shell. |
| [Variables](fc-api/var.md) | `var_` | 2 | Shell environment variables. |
| [Audio](fc-api/audio.md) | `audio_` | 2 | System beep and honk. |
| [Soundlist](fc-api/snd.md) | `snd_` | 5 | Programmatic soundlists (blocking and ticked). |
| [Speech](fc-api/speech.md) | `speech_` | 7 | TMS5220 vocabulary phrases and LPC data. |
| [Mouse](fc-api/mouse.md) | `mouse_` | 5 | TIPI mouse deltas and F18A pointer rendering. |
| [List](fc-api/list.md) | `list_` | 4 | Fixed-buffer LIFO blob stack with eviction. |

The `hex_` helpers are documented with the string utilities they belong to,
and `exec_cmd`/`fc_exit`, `dsr_*`/`path_*` likewise share a page with their
domain partners.

## Example Coverage

`examples/fcapi/` contains Expanse ports of the Force Command SDK example
programs. Together they reference every supported API in the table above, and
`FcApiCoverageTest` enforces that in `./gradlew test`. See
`examples/fcapi/README.md` for the port list and the mapping from SDK idioms to
Expanse equivalents.

## Predefined Constants

The compiler injects the constant groups below into every program; they need
no declaration. Domain pages document the constants they use and give exact
values:

| Group | Constants | Documented in |
| ----- | --------- | ------------- |
| Colors | `COLOR_TRANS` .. `COLOR_WHITE` (0..15) | [Graphics](fc-api/gfx.md#predefined-constants) |
| Graphics modes | `GFX_MODE_*`, `GFX_SCREEN_INTERLACED`, `GFX_SCREEN_LOAD_FONT`, `GFX_SPRITE_*` | [Graphics](fc-api/gfx.md#predefined-constants) |
| Graphics results | `GFX_OK`, `GFX_ERR_INVALID` .. `GFX_ERR_NO_VRAM` | [Graphics](fc-api/gfx.md#predefined-constants) |
| Graphics features | `GFX_CAP_*`, `GFX_COLOR_*` models, `GFX_OP_*`, `GFX_LINE_*`, `GFX_COLOR_DEFAULT` | [Graphics](fc-api/gfx.md#predefined-constants) |
| F18A GPU vectors | `F18A_GPU_BLKCPY` | [F18A GPU](fc-api/f18a-gpu.md#gpu-routine-vectors) |
| VDP identity | `VDP_F18A`, `VDP_PICO9918`, `VDP_9938`, `VDP_9958`, `VDP_9918` | [Graphics](fc-api/gfx.md#predefined-constants) |
| VDP screen modes | `VDP_SCREENMODE_*` | [Video / VDP](fc-api/vdp.md) |
| VDP status | `VDP_ST_INT`, `VDP_ST_5SP`, `VDP_ST_COINC`, `VDP_ST_MASK` | [Video / VDP](fc-api/vdp.md) |
| Keyboard | `KSCAN_MODE_*`, `KSCAN_CODE` keys (below) | [Terminal](fc-api/terminal.md) |
| File modes | `DSR_TYPE_*` | [DSR](fc-api/dsr.md) |
| Path options | `PR_OPTIONAL`, `PR_REQUIRED`, `PR_WILDCARD` | [DSR](fc-api/dsr.md) |
| Transport | `TCP`, `TLS` | [Socket Buffer](fc-api/sockbuf.md) |
| Mouse buttons/styles | `MB_LEFT`, `MB_RIGHT`, `MB_MID`, `MP_NORMAL` .. `MP_BUSY` | [Mouse](fc-api/mouse.md) |
| TUI | `TUI_EV_*`, `TUI_WIDGET_*`, `TUI_BF_*` | [TUI](fc-api/tui.md) |
| Speech | `VOCAB_*` phrase addresses | [Speech](fc-api/speech.md) |

### Keyboard Constants

`enum KSCAN_MODE` -- scan modes for `term_kscan()` -- and `enum KSCAN_CODE` --
the key/joystick codes it can return -- are documented with the
[Terminal API](fc-api/terminal.md#term_kscan). The full key code tables:

Joystick directions:

| Constant | Value |
| -------- | ----- |
| `JOY_LEFT` | 0xFC |
| `JOY_RIGHT` | 0x04 |
| `JOY_UP` | 0x04 |
| `JOY_DOWN` | 0xFC |

FCTN-key combinations:

| Constant | Value | Constant | Value | Constant | Value |
| -------- | ----- | -------- | ----- | -------- | ----- |
| `KEY_FCTN_A` | 124 | `KEY_FCTN_J` | 192 | `KEY_FCTN_S` | 8 |
| `KEY_FCTN_B` | 190 | `KEY_FCTN_K` | 193 | `KEY_FCTN_T` | 93 |
| `KEY_FCTN_C` | 96 | `KEY_FCTN_L` | 194 | `KEY_FCTN_U` | 95 |
| `KEY_FCTN_D` | 9 | `KEY_FCTN_M` | 195 | `KEY_FCTN_V` | 127 |
| `KEY_FCTN_E` | 11 | `KEY_FCTN_N` | 196 | `KEY_FCTN_W` | 126 |
| `KEY_FCTN_F` | 123 | `KEY_FCTN_O` | 39 | `KEY_FCTN_X` | 10 |
| `KEY_FCTN_G` | 125 | `KEY_FCTN_P` | 34 | `KEY_FCTN_Y` | 198 |
| `KEY_FCTN_H` | 192 | `KEY_FCTN_Q` | 197 | `KEY_FCTN_Z` | 92 |
| `KEY_FCTN_I` | 63 | `KEY_FCTN_R` | 91 | | |

CTRL-key combinations:

| Constant | Value | Constant | Value | Constant | Value |
| -------- | ----- | -------- | ----- | -------- | ----- |
| `KEY_CTRL_A` | 129 | `KEY_CTRL_J` | 138 | `KEY_CTRL_S` | 147 |
| `KEY_CTRL_B` | 130 | `KEY_CTRL_K` | 139 | `KEY_CTRL_T` | 148 |
| `KEY_CTRL_C` | 131 | `KEY_CTRL_L` | 140 | `KEY_CTRL_U` | 149 |
| `KEY_CTRL_D` | 132 | `KEY_CTRL_M` | 141 | `KEY_CTRL_V` | 150 |
| `KEY_CTRL_E` | 133 | `KEY_CTRL_N` | 142 | `KEY_CTRL_W` | 151 |
| `KEY_CTRL_F` | 134 | `KEY_CTRL_O` | 143 | `KEY_CTRL_X` | 152 |
| `KEY_CTRL_G` | 135 | `KEY_CTRL_P` | 144 | `KEY_CTRL_Y` | 153 |
| `KEY_CTRL_H` | 136 | `KEY_CTRL_Q` | 145 | `KEY_CTRL_Z` | 154 |
| `KEY_CTRL_I` | 137 | `KEY_CTRL_R` | 146 | | |

Special keys:

| Constant | Value | Description |
| -------- | ----- | ----------- |
| `KEY_AID` | 1 | AID (FCTN alone) |
| `KEY_BREAK` | 2 | Break (FCTN-4) |
| `KEY_DELETE` | 3 | Delete (FCTN-1) |
| `KEY_INSERT` | 4 | Insert (FCTN-2) |
| `KEY_REDO` | 6 | Redo |
| `KEY_ERASE` | 7 | Erase (FCTN-3) |
| `KEY_LEFT` | 8 | Left arrow |
| `KEY_RIGHT` | 9 | Right arrow |
| `KEY_DOWN` | 10 | Down arrow |
| `KEY_UP` | 11 | Up arrow |
| `KEY_PROCD` | 12 | Proced |
| `KEY_ENTER` | 13 | Enter |
| `KEY_BEGIN` | 14 | Begin |
| `KEY_BACK` | 15 | Back |
| `KEY_ESC` | 15 | Escape (alias for KEY_BACK) |
| `KEY_SPACE` | 0x20 | Space |
| `KEY_TILDE` | 0x7E | Tilde |
| `KEY_TAB` | 137 | Tab (alias for KEY_CTRL_I) |
| `KEY_QUIT` | 145 | Quit (alias for KEY_CTRL_Q) |

The TI-99/4A keyboard has no END key. ForceCommand uses `KEY_CTRL_S` (147) for
BEGIN and `KEY_CTRL_D` (132) for END, paired with `KEY_CTRL_E` (133) page up
and `KEY_CTRL_X` (152) page down. `KEY_BACK` (15) is the back/escape key and
`KEY_ESC` is an alias for it.

## Predefined Struct Types

The compiler pre-defines the struct types used across the API. They can be
declared and used directly, with no definition needed in your source:

| Struct | Used by | Documented in |
| ------ | ------- | ------------- |
| `struct SystemInformation` | `sys_info` | [System Information](fc-api/sys.md) |
| `struct SamsInformation` | `sys_sams_info` | [System Information](fc-api/sys.md) |
| `struct DeviceServiceRoutine` | the whole `dsr_` family | [DSR & File I/O](fc-api/dsr.md) |
| `struct PAB` | record-oriented `dsr_` calls | [DSR & File I/O](fc-api/dsr.md) |
| `struct VolInfo`, `struct DirEntry` | `dsr_catalog` callbacks | [DSR & File I/O](fc-api/dsr.md) |
| `struct AddInfo` | `lvl2_input*`/`lvl2_output*` | [Level 2 I/O](fc-api/lvl2.md) |
| `struct DateTime` | `time_get` | [Time](fc-api/time.md) |
| `struct LpcPlaybackCtx` | `speech_start`/`speech_continue` | [Speech](fc-api/speech.md) |
| `struct MouseData` | the `mouse_` family | [Mouse](fc-api/mouse.md) |
| `struct SocketBuffer` | the `sockbuf_` family | [Socket Buffer](fc-api/sockbuf.md) |
| `struct List`, `struct ListEntry` | the `list_` family | [List](fc-api/list.md) |
| `struct GfxInformation`, `struct GfxSpriteStatus`, `struct GfxCopy` | `gfx_get_info`/`gfx_sprite_status`/`gfx_copy` | [Graphics](fc-api/gfx.md#the-graphics-structures) |
| `struct F18aGpuInfo`, `struct GpuCall` | `f18a_gpu_info`/`f18a_gpu_call` | [F18A GPU](fc-api/f18a-gpu.md#the-f18agpuinfo-structure) |
| `struct tui_widget`, `struct tui_window`, `struct tui_event` | the `tui_` family | [Text UI](fc-api/tui.md#predefined-structures) |
