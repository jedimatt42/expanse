# Force Command API example ports

These programs are Expanse ports of the Force Command SDK examples in
`fcmd/example/gcc`. Each `.xfc` file is self-contained: it carries a copy of the
small `fctest.h`-style harness at the top and then the ported test body.

The ports follow the `[PASS]` / `[FAIL]` / `[SKIP]` / `[OBSERVE]` report
protocol and finish with `pass=N fail=N skip=N`. Programs whose hardware is not
present report `[SKIP]` rather than failing.

## Building

The normal example build compiles every file:

```sh
./gradlew compileExamples
```

The compiled TIFILES programs are written to `build/examples/` with an
`FCAPI_` prefix (for example `FCAPI_STRTEST`). Copy them to a Force Command
disk and run them by name.

## Coverage

The port covers every supported entry in
`src/main/resources/fc_api_signatures.txt`. `FcApiCoverageTest` runs as part of
`./gradlew test` and fails if a supported API is no longer referenced by any
example.

| Port | Exercises |
| ---- | --------- |
| `apitest` | harness self-test |
| `sysinfo` | `sys_info`, `sys_sams_info`, `time_get`, `hex_from_uint`, `hex_to_int` |
| `strtest` | string operations, tokenizers, affix tests |
| `strfmt` | `str_from_uint`, `str_from_float`, `str_from_basic` |
| `listtest` | `list_init`, `list_push`, `list_pop`, `list_get`, eviction |
| `vartest` | `var_set`, `var_get`, status codes, limits and removal |
| `exectest` | `exec_cmd` built-ins, assignment, unknown-command path |
| `termtest` | terminal output and colors |
| `termread` | `term_gets`, `term_kscan`, `term_drop_down`, identify hook |
| `vdptool` | `vdp_cursor_addr`, `vdp_setchar` and VDP reads |
| `audio` | `audio_beep`, `audio_honk` |
| `sndtest` | sound-list start/tick/play/stop |
| `exittest` | `fc_exit` success and error paths |
| `samstest` | SAMS allocation, mapping, reads |
| `dsrtest` | DSR open/close/read/write/status/reset/delete and program save/load |
| `dsrcat` | `dsr_catalog` callbacks and optional `dsr_ea5_load` |
| `lvl2file` | level-2 direct file I/O and `path_to_iocode` |
| `lvl2dir` | level-2 directory create/rename/protect |
| `lvl2sector` | level-2 raw sector read/write |
| `mousetest` | mouse read/show/move/hide/pointer style |
| `tipitest` | TIPI on/off/send/receive/log |
| `socktest` | TCP connect/send/read/close and socket buffering |
| `tlstest` | TLS connect/send/read/close |
| `speechtest` | speech detect/reset/vocabulary/LPC streaming |
| `gfxmodes`, `gfxpixels`, `gfxlines`, `gfxcircle`, `gfxpaint`, `gfxpages`, `gfxtiles`, `gfxpal`, `gfxattr`, `gfxbitmap` | display modes, pixels, lines, circles, paint/draw, pages/copy, tiles/sprites, palette, attributes |
| `f18agpu` | F18A GPU info, fill, copy, exec, call |
| `tuidraw`, `tuiwin`, `tuiwidgets`, `tuievents`, `tuidialogs` | TUI primitives, windows, widgets, events/focus, dialogs/menus |
| `graphicsdemo`, `tuidemo` | combined graphics and TUI demos |
| `hello`, `ntscpal`, `samshello` | minimal programs and a `@bank` cross-bank call |
| `say`, `scratch`, `server` | speech file player, DSR scratch demo, TIPI server |

## Porting notes

A few Force Command SDK constructs have direct Expanse equivalents:

- `FC_SAMS(1, fn)` / `FC_SAMS_VOIDBANKED` become `@bank(1)` on the function.
- `exit(x)` becomes `fc_exit(x)`.
- `tui_win_t` / `tui_widget_t` become `struct tui_window` / `struct tui_widget`.
- `VDPRD`/`VDPST`/`VDPWA` register macros become `vdp_read_byte()`,
  `vdp_status()`, and `vdp_set_address()`.
- C `void*` parameters map directly to Expanse `void*`; `char*` buffers are
  assignable to them.
- `VDP_IS_F18A(t)` is written out as
  `t == VDP_F18A || t == VDP_PICO9918` (Expanse has no macros).
- Local arrays need explicit lengths (`char buf[16]`), and adjacent C string
  literals are joined into one literal.
