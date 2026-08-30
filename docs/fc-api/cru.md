# CRU Operations API (`cru_`)

Direct access to the TMS9900 **Communications Register Unit** -- the memory-
mapped control bus used by peripheral cards (disk controllers, RS232, SAMS,
F18A, and anything else hanging off CRU).

These five functions are **Expanse compiler builtins**, not Force Command API
dispatches: each call is lowered directly into `SBO` / `SBZ` / `TB` / `LDCR` /
`STCR` instructions with the CRU base loaded into R12 around it. They are
therefore as fast as hand-written assembly and usable even where FC services
are not.

Because the CRU instruction encoding carries the offset inside the opcode,
the `bit` (and `count` where present) arguments **must be compile-time
integer constants**; the compiler rejects calls with variable CRU addresses.

## Function Reference

### `cru_clear`

```c
void cru_clear(int bit)
```

Clears (resets low) one CRU bit -- emits `SBZ`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `bit` | `int` | **Constant** absolute CRU bit address, 0..4095 (e.g. `0x1E10` for SAMS map-write-disable, `0x1E02` for the wait-state control). The high bits become `LI R12, base`, the low 9 bits are encoded in the instruction. |

**Returns:** nothing. R12 is saved and restored automatically when a base is
needed.

---

### `cru_read`

```c
int cru_read(int bit, int count)
```

Reads up to 16 consecutive CRU bits into a CPU register -- emits `STCR`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `bit` | `int` | Constant absolute CRU address of the first bit. |
| `count` | `int` | Constant, 1..16 -- number of bits to read. |

**Returns:** the bits, first bit read in the **most significant** bit of the
result (the TMS9900 LDCR/STCR bit order). Example: `cru_read(0x1300, 8)`
returns the 8 bits of a Myarc card's status latch left-justified in bits
15..8.

---

### `cru_set`

```c
void cru_set(int bit)
```

Sets (latches high) one CRU bit -- emits `SBO`.

**Parameters:** as `cru_clear`.

**Returns:** nothing.

Typical uses: enable a card's ROM (`SBO 0` at its CRU base, e.g.
`cru_set(0x1100)` for a TI floppy controller), toggle SAMS mapper modes,
control peripheral latch lines.

---

### `cru_test`

```c
bool cru_test(int bit)
```

Tests one CRU bit -- emits `TB` and materializes the result.

**Parameters:** as `cru_clear`.

**Returns:** `true` (1) when the bit is set, `false` (0) otherwise.

---

### `cru_write`

```c
void cru_write(int bit, int count, int value)
```

Writes a run of CRU bits from a register value -- emits `LDCR`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `bit` | `int` | Constant absolute CRU address of the first bit. |
| `count` | `int` | Constant, 1..16 -- bits to write. |
| `value` | `int` | Runtime value; bits are taken **most-significant-first**, matching LDCR order. |

**Returns:** nothing.

## Hardware Reference Notes

- **Card enable convention:** most TI peripherals occupy a 256-byte CRU space
  (`>1000`..`>1F00` bases) and CRU bit `base+0` is the ROM-enable latch: set it
  to make the card visible at `>4000`-`>7FFF`, clear it afterwards. Leaving a
  card enabled can shadow other devices; Force Command's own DSR calls manage
  this for standard file operations, so prefer the [DSR API](dsr.md) for
  device I/O and keep raw CRU for things FC does not model.
- **SAMS** lives at `>1E00` (see [SAMS API](sams.md)); the F18A is at `>1E10`
  on systems that use the shared GROM-out CRU convention.
- CRU accesses of 1..8 bits move one byte per instruction group internally;
  the 16-bit `LDCR`/`STCR` encodings used here write/read the bits starting at
  the address in `bit`, advancing through adjacent bytes in TI's
  byte-swapped CRU order.

## See Also

- [Video / VDP API](vdp.md) -- VDP register/data-port access.
- [SAMS Memory API](sams.md) -- the SAMS card, commonly driven through these
  primitives.
