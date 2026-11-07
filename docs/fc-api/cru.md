# CRU Operations API (`cru_`)

Direct access to the TMS9900 **Communications Register Unit** -- the memory-
mapped control bus used by peripheral cards (disk controllers, RS232, SAMS and anything else hanging off CRU).

These five functions are **Expanse compiler builtins**, not Force Command (FC) API
dispatches: each call is lowered directly into `SBO` / `SBZ` / `TB` / `LDCR` /
`STCR` instructions with the CRU base loaded into R12 around it. They are
therefore often as fast as hand-written assembly and usable even where FC services
are not.

The `bit` argument may be either a compile-time integer constant or a runtime
expression. When constant, the compiler extracts the CRU base address (high bits)
and encodes the offset (low 7 bits, 0-127) directly into the single-bit
instructions. When the bit is a runtime value, the compiler loads the full
address into R12 (with the left-shift required by CRU hardware) and uses
offset 0 in the instruction encoding. The multi-bit `cru_write` and
`cru_read` instructions have no displacement field, so they always load the
full bit address into R12. The `count` argument for `cru_write` and
`cru_read` **must be a compile-time integer constant** (1-16) as it is encoded
directly into the `LDCR`/`STCR` instruction.

## Function Reference

### `cru_clear`

```c
void cru_clear(int bit)
```

Clears (resets low) one CRU bit -- emits `SBZ`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `bit` | `int` | Absolute CRU bit address, 0..4095 (e.g. `0x0F08` for SAMS map-write-disable). May be a compile-time constant or runtime expression. When constant, the high bits become `LI R12, base` and the low 7 bits (0-127) are encoded in the instruction. When runtime, the full address is loaded into R12 and offset 0 is used. |

**Returns:** nothing. R12 is saved and restored automatically.

---

### `cru_read`

```c
int cru_read(int bit, int count)
```

Reads up to 16 consecutive CRU bits into a CPU register -- emits `STCR`.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `bit` | `int` | Absolute CRU address of the first bit. May be constant or runtime. |
| `count` | `int` | **Constant**, 1..16 -- number of bits to read. |

**Returns:** the bits, first bit read in the **most significant** bit of the
result (the TMS9900 LDCR/STCR bit order). Bits outside the transferred field
are zero. Example: `cru_read(0x0980, 8)` returns the 8 bits of a Myarc card's
status latch left-justified in bits 15..8.

---

### `cru_set`

```c
void cru_set(int bit)
```

Sets (latches high) one CRU bit -- emits `SBO`.

**Parameters:** as `cru_clear`.

**Returns:** nothing.

Typical uses: enable a card's ROM (`SBO 0` at its CRU base, e.g.
`cru_set(0x0880)` for a TI floppy controller), toggle SAMS mapper modes,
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
| `bit` | `int` | Absolute CRU address of the first bit. May be constant or runtime. |
| `count` | `int` | **Constant**, 1..16 -- bits to write. |
| `value` | `int` | Runtime value; bits are taken **most-significant-first**, matching LDCR order. For 1-8 bit transfers the value is taken from the **high byte** of the word. |

**Returns:** nothing.

## Hardware Reference Notes

- **Bit address vs R12 state:** TI-99/4A reference material typically expresses CRU
  addresses as the value loaded into R12, which is the bit address left-shifted
  by 1. These APIs accept the **bit address** (0..4095). To convert from an R12
  value, divide by 2. For example, the TI floppy controller's R12 base of
  `>1100` corresponds to bit address `0x0880`.
- **Card enable convention:** most TI peripherals occupy a 256-bit CRU space
  (R12 bases `>1000`..`>1F00`, bit address bases `>0800`..`>0F80`) and CRU bit
  `base+0` is the ROM-enable latch: set it to make the card visible at
  `>4000`-`>5FFF`, clear it afterwards. Leaving a card enabled can shadow other
  devices; Force Command's own DSR calls manage this for standard file
  operations, so prefer the [DSR API](dsr.md) for device I/O and keep raw CRU
  for things FC does not model.

## See Also

- [Video / VDP API](vdp.md) -- VDP register/data-port access.
- [SAMS Memory API](sams.md) -- the SAMS card, commonly driven through these
  primitives.
