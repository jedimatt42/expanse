# F18A GPU API (`f18a_gpu_`)

The F18A firmware ships a small set of routines in the GPU's private 2 KB
GRAM at `>4000`. Force Command wraps the block-copy and dispatcher calls in a
public API so programs can move and fill VRAM on the GPU without programming
it directly.

All four functions return `GFX_OK` (0) on success or a negative `GFX_ERR_*`
status code. They report `GFX_ERR_UNSUPPORTED` when the active VDP is not an
F18A and `GFX_ERR_WRONG_MODE` unless the current mode is Force Command's
managed 80x30 text mode (`GFX_MODE_F18A_TEXT80X30`) -- the mode that leaves the
F18A unlocked and initialized.

`gfx_get_info()` reports `GFX_CAP_F18A_GPU` in that mode, which is the
supported way to detect the public GPU block-copy API before calling it.

## GPU Routine Vectors

The built-in vectors live in a table in GPU GRAM:

| Constant | Value | Routine | Purpose |
| -------- | ----- | ------- | ------- |
| `F18A_GPU_BLKCPY` | 0 | `BLKCPY` | Block copy or block fill. |
| `F18A_GPU_FONTLD` | 1 | `FONTLD` | Load a font from the F18A flash catalog. |
| `F18A_GPU_GETINF` | 2 | `GETINF` | Return catalog version, free memory, and vector addresses. |
| `F18A_GPU_GETIDX` | 3 | `GETIDX` | Return a catalog index entry. |
| `F18A_GPU_BLOBLD` | 4 | `BLOBLD` | Load a catalog data blob. |

`f18a_gpu_exec()` accepts only these vector indices through the public API.
The catalog operations still need extra parameter-block fields and a 10-byte
name buffer that the public interface does not expose.

## The GPU-Routine Parameter Block

Force Command stages a parameter block in normal VRAM at `>3F00`:

| Address | Contents |
| ------- | -------- |
| `>3F00` | vector index (high byte) |
| `>3F01` | routine-specific flags |
| `>3F02-03` | source address |
| `>3F04-05` | destination address |
| `>3F06-07` | byte count |
| `>3F10` | scratch byte used by the block-fill helper |

`BLKCPY` copies `len` bytes from `src` to `dst`. When `flags` is zero the
source address increments and the data is copied. When `flags` is nonzero the
source is read once and that byte is written to every destination byte -- a
block fill. `f18a_gpu_copy()` and `f18a_gpu_fill()` wrap these two modes.

## The `F18aGpuInfo` Structure

`struct F18aGpuInfo` is pre-declared by the compiler with the ABI-fixed layout
below, so you can declare an instance and pass its address without defining the
struct yourself:

```c
struct F18aGpuInfo {
  int version;              // catalog format version
  int free_addr;            // (unsigned) first free GPU GRAM address
  int vector_table;         // (unsigned) built-in vector table address
  int user_vector_table;    // (unsigned) user vector table address
};
```

**Size:** 8 bytes (4 ints), **Alignment:** 2

The `unsigned int` fields are stored as 16-bit Expanse `int` values. Use them
where a GPU/VRAM address is expected; values live in the 16-bit address space.

## Function Reference

### `f18a_gpu_copy`

```c
int f18a_gpu_copy(int src, int dst, int len)
```

Copies `len` bytes of VRAM from `src` to `dst` using the GPU's `BLKCPY`
routine.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `src` | `int` | (unsigned) source VRAM address. |
| `dst` | `int` | (unsigned) destination VRAM address. |
| `len` | `int` | (unsigned) byte count; must be > 0. |

**Returns:** `GFX_OK`, `GFX_ERR_UNSUPPORTED` (no F18A),
`GFX_ERR_WRONG_MODE` (not the managed 80x30 text mode), or `GFX_ERR_RANGE`.

**Details:** both ranges must lie entirely inside the normal 16 KB VRAM range
(`>0000`..`>3FFF`); zero-length and ranges that cross `>3FFF` are rejected.
The copy runs synchronously -- the call waits for the GPU to go idle before
returning.

---

### `f18a_gpu_fill`

```c
int f18a_gpu_fill(int dst, int value, int len)
```

Fills `len` bytes of VRAM with one byte value using `BLKCPY` fill mode.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `dst` | `int` | (unsigned) destination VRAM address. |
| `value` | `int` | Fill byte, 0..255. |
| `len` | `int` | (unsigned) byte count; must be > 0. |

**Returns:** `GFX_OK`, `GFX_ERR_UNSUPPORTED`, `GFX_ERR_WRONG_MODE`, or
`GFX_ERR_RANGE` (value outside 0..255, or a range outside normal VRAM).

---

### `f18a_gpu_exec`

```c
int f18a_gpu_exec(int vector, int flags, int src, int dst, int len)
```

Stages the standard parameter block and runs a built-in GPU vector.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `vector` | `int` | One of the `F18A_GPU_*` vector constants (0..4). |
| `flags` | `int` | Routine-specific flags; for `BLKCPY`, 0 = copy and nonzero = fill. |
| `src` | `int` | (unsigned) source VRAM address. |
| `dst` | `int` | (unsigned) destination VRAM address. |
| `len` | `int` | (unsigned) byte count. |

**Returns:** `GFX_OK`, `GFX_ERR_INVALID` (vector outside 0..4),
`GFX_ERR_UNSUPPORTED`, `GFX_ERR_WRONG_MODE`, or `GFX_ERR_RANGE`.

**Details:** for `F18A_GPU_BLKCPY` the source and destination ranges are
validated exactly as in `f18a_gpu_copy()`; other vectors are passed through.
This call is primarily useful for `BLKCPY` and the by-index forms of `FONTLD`,
`GETINF`, and `GETIDX`. The simple interface does not provide the extra
parameter-block fields or the 10-byte name buffer needed by some catalog
operations -- use `f18a_gpu_info()` for the common `GETINF` case.

---

### `f18a_gpu_info`

```c
int f18a_gpu_info(struct F18aGpuInfo* info)
```

Runs `GETINF` and fills the caller's structure with the catalog version, first
free GPU GRAM address, built-in vector table address, and user vector table
address.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `info` | `struct F18aGpuInfo*` | Destination record (see the layout above). |

**Returns:** `GFX_OK`, `GFX_ERR_INVALID` (null `info`), `GFX_ERR_UNSUPPORTED`,
or `GFX_ERR_WRONG_MODE`.

## Gotchas

- The public GPU calls work only in Force Command's managed 80x30 text mode.
  Other modes -- including F18A-enhanced graphics modes -- return
  `GFX_ERR_WRONG_MODE` even though the chip has the built-in routines.
- GPU routines address only the normal 16 KB of VRAM. `>4000` and above is
  GPU GRAM, not accessible through `f18a_gpu_copy()`/`f18a_gpu_fill()`.
- The calls are synchronous: Force Command triggers the dispatcher and polls
  for GPU idle before returning, so they consume CPU time proportional to the
  byte count.
- There is no clipping or wrap-around: a copy/fill range that would run past
  `>3FFF` is rejected rather than truncated.

## See Also

- [Graphics API](gfx.md) for `gfx_get_info()`, `GFX_CAP_F18A_GPU`, and the
  drawing calls that operate in the same F18A mode.
- [Video / VDP API](vdp.md) for register-level VRAM access on non-F18A
  hardware.
