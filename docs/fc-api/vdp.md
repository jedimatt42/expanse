# Video / VDP API (`vdp_`)

Direct access to the TMS9918/9938/9958/F18A Video Display Processor: register
programming, VRAM read/write with auto-incrementing address, status reads, and
the text cursor's VRAM address. This is the lowest-level display layer -- the
[Graphics API](gfx.md) is built on these same ports but manages tables and
coord spaces for you.

Two of these are Force Command dispatch calls (`vdp_setchar`,
`vdp_cursor_addr`); the rest are **Expanse compiler builtins** lowered straight
to `MOVB` instructions against the VDP ports, so they run inline with no call
overhead and no banked round-trip.

## VDP Ports

| Port | Direction | Meaning |
| ---- | --------- | ------- |
| `>8C00` | write | VDP data write (`VDPWD`) |
| `>8C02` | write | VDP address/control write (`VDPWA`) |
| `>8800` | read | VDP data read (`VDPRD`) |
| `>8802` | read | VDP status register |

A 16-bit VRAM address is written to `>8C02` as two bytes: low byte first, then
the high 6 bits plus a read (0x0000) or write (0x4000) flag in bit 14 (plus
9938/F18A page bits for addresses above 16K). Reads must set the address with a
**read** transaction; writes with a **write** transaction. Consecutive
`vdp_write_byte`/`vdp_read_byte` calls auto-increment the VRAM address.

## Predefined Constants -- `VDP_STATUS`

For interpreting `vdp_status()`:

| Constant | Value | Description |
| -------- | ----- | ----------- |
| `VDP_ST_INT` | 0x80 | Interrupt (v-blank) latched. |
| `VDP_ST_5SP` | 0x40 | More than 4 sprites on one scan line. |
| `VDP_ST_COINC` | 0x20 | Sprite coincidence. |
| `VDP_ST_MASK` | 0x1F | Bits of the fifth-sprite-on-a-line index. |

Reading the status register clears the interrupt latch and the flags.

## Predefined Constants -- `VDP_SCREENMODE`

Legacy screen-mode identifiers matching the Force Command SDK header. New code
should select modes with [Graphics API](gfx.md) `gfx_screen` instead.

| Constant | Value | Layout |
| -------- | ----- | ------ |
| `VDP_SCREENMODE_GRAPHICS` | 0 | 32x24 graphics, 2 colors per 8 characters, sprites. |
| `VDP_SCREENMODE_TEXT` | 1 | 40x24 text, global 2-color pair. |
| `VDP_SCREENMODE_TEXT80` | 2 | 80x24/26 text. |
| `VDP_SCREENMODE_TEXT80X30` | 3 | 80x30 text with per-cell attributes (F18A). |
| `VDP_SCREENMODE_TEXT80X48` | 4 | 80x48 text with per-cell attributes (PICO9918). |
| `VDP_SCREENMODE_TEXT80X60` | 5 | 80x60 text with per-cell attributes (PICO9918). |

## Function Reference

### `vdp_cursor_addr`

```c
int vdp_cursor_addr()
```

Returns the VRAM address of the current text cursor cell.

**Parameters:** none.

**Returns:** the Screen Image Table address computed from the terminal's
software cursor position and the active mode's row width (40 or 80 column
stride) plus the image-table base. Use it to write directly under the cursor
with `vdp_set_address`/`vdp_write_byte`, or as the target for `vdp_setchar`.

**Details:** reflects the *terminal* cursor (moved by `term_gotoxy`,
`tui_gotoxy`, text output), not the separate graphics cursor.

---

### `vdp_read_bytes`

```c
void vdp_read_bytes(int count, char* dst)
```

Reads `count` bytes from VRAM into CPU memory, using the address last set by
`vdp_set_address` (read mode).

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `count` | `int` | Bytes to read. |
| `dst` | `char*` | CPU destination buffer. |

**Returns:** nothing. Each byte auto-increments the VRAM read address.

> **Argument order note:** the count comes **first** in both
> `vdp_read_bytes(int count, char* dst)` and
> `vdp_write_bytes(int count, char* src)` -- opposite of the C-ish order you
> might expect.

---

### `vdp_read_byte`

```c
char vdp_read_byte()
```

Reads a single byte from the current VRAM read address (which must have been
set with a read transaction, `vdp_set_address`).

**Returns:** the byte (0..255). Advances the read pointer by one.

---

### `vdp_set_address`

```c
void vdp_set_address(int address)
```

Sets the VRAM address for subsequent **reads** (and, on the 9938/F18A, the
read/write page bits).

**Parameters:** `address` -- the 16-bit VRAM address (for VRAM beyond 16K on a
9938/F18A you must first select the 16K page via `vdp_set_register(14, page)`).

**Returns:** nothing. Emits the low byte then the high byte with the read flag
(0x4000) into `>8C02`.

---

### `vdp_set_address_write`

```c
void vdp_set_address_write(int address)
```

Sets the VRAM address for subsequent **writes**.

**Parameters:** as `vdp_set_address`; the high byte is written with the write
flag (0x4000 set) so the following `vdp_write_byte`/`vdp_write_bytes` store
into VRAM.

**Returns:** nothing.

---

### `vdp_set_register`

```c
void vdp_set_register(char reg, char value)
```

Writes a VDP control register.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `reg` | `char` | Register number 0..7 (classic) or 0..15/8..63 on 9938/F18A. |
| `value` | `char` | Byte value for the register. |

**Returns:** nothing. Emits `>8C02 <- value`, then `>8C02 <- 0x8000 | reg`.

Register quick reference: R0 flags (bit 2 = bitmap, bit 0 = 16K/80-col), R1
flags (bit 1 = sprites, bit 4 = bitmap 2), R2 = name table, R3 = color table,
R4 = pattern table, R5 = sprite attribute, R6 = sprite pattern, R7 =
color/border, R8 = (9938) mode/row, R9 = (9938/F18A) flags, R14 = (9938) page
select. Changing registers mid-frame causes display glitches; do it during
v-blank (poll `vdp_status()` `VDP_ST_INT`).

---

### `vdp_setchar`

```c
void vdp_setchar(int addr, int ch)
```

Writes one character byte to a specific VRAM address (Force Command dispatch
call wrapping `vdpchar`).

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `addr` | `int` | Target VRAM address. |
| `ch` | `int` | Byte value (TI character-set code) to write. |

**Returns:** nothing. Unlike the builtin `vdp_write_byte`, this sets the write
address itself, so it does not disturb (or depend on) the auto-increment
sequence.

---

### `vdp_status`

```c
char vdp_status()
```

Reads the VDP status register at `>8802`.

**Returns:** the status byte; decode with the `VDP_ST_*` constants above.

**Side effect:** clears the latched interrupt flag -- use it deliberately as
the "wait for v-blank, consume the interrupt" primitive.

---

### `vdp_write_bytes`

```c
void vdp_write_bytes(char* src, int count)
```

Writes `count` bytes from CPU memory into VRAM at the address set by
`vdp_set_address_write`. See the argument-order note under
`vdp_read_bytes` (the Expanse builtin is `(int count, char* src)`).

**Returns:** nothing. The VRAM write address auto-increments per byte -- the
fast way to blit patterns or screen rows.

---

### `vdp_write_byte`

```c
void vdp_write_byte(char value)
```

Writes a single byte to VRAM at the current write address
(`vdp_set_address_write`), advancing the pointer.

**Returns:** nothing.

## Example: paint a screen row

```c
void fill_row(int row, int ch, int width) {
  vdp_set_address_write(row * width);   // into the name table
  int i;
  for (i = 0; i < width; i = i + 1) {
    vdp_write_byte(ch);
  }
}
```

## See Also

- [Graphics API](gfx.md) -- higher-level modes that program these registers for
  you.
- [Terminal API](terminal.md) -- `vdp_cursor_addr` underlies its writes.
- [CRU API](cru.md) -- for cards that share the CRU/VDP control space.
