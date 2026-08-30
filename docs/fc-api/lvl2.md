# Level 2 I/O API (`lvl2_`)

The Level 2 API wraps the TI Disk Memory Manager's "level 2" subprograms -- the
low-degree routines every mass-storage DSR exports through its BASIC call list.
These bypass PABs and record semantics entirely: files are treated as chains of
256-byte blocks, and whole volumes can be read, written, formatted, renamed,
protected, and navigated directory-by-directory.

Force Command builds the required Level-2 Parameter Block (LPEB) in scratchpad
RAM, locates the named subprogram on the card, and invokes it with the correct
workspace and CRU conventions.

## Core Concepts

### Parameters shared by all calls

| Parameter | Meaning |
| --------- | ------- |
| `crubase` | CRU base of the controller card (from `struct DeviceServiceRoutine.crubase` -- see [DSR API](dsr.md)). |
| `iocode` | 16-bit device descriptor produced by `path_to_iocode`: high byte = unit number (plus `>80` CPU-buffer flag, handled internally), low byte = family operation set (`>10` floppy/WDS-style, `>20` Myarc/SCSI, `>80` IDE, `>90` HDX). |
| `filename` | **Bare 10-character TI name only** -- no device prefix, no directory. Left-justified; the API pads it **in place with spaces** (buffers must be at least 11 bytes and writable). The directory must already be selected with `lvl2_setdir`. |

### AddInfo (file metadata block)

`lvl2_input*` and `lvl2_output*` exchange file metadata through the
pre-defined structure:

```c
struct AddInfo {
  int  buffer;        // data buffer address (CPU; VDP-assigned for non-CPU variants)
  int  first_sector;  // 0-based block index within the file (in); total block count (out on info query)
  char flags;         // TI FDR attribute byte: bit0 program, bit1 internal, bit3 protected, bit7 variable
  char recs_per_sec;  // records per sector
  char eof_offset;    // byte offset of EOF within the last sector
  char rec_length;    // logical record length
  int  records;       // total record count -- BYTE-SWAPPED ("swizzled") TI FDR field
};
```

Two hard requirements:

1. The structure **must live in scratchpad RAM** (`>8300`-`>83FF`) -- FC passes
   it to the device as a one-byte offset from `>8300`. In practice, use a
   variable you have placed at a scratchpad address; FC's own callers use
   `>8320`. A pointer outside scratchpad silently corrupts the transfer.
2. It **may not be NULL** -- the calls read and write it unconditionally.

`records` mirrors the on-disk FDR word and is stored byte-swapped; apply a
word swap (`(x >> 8) | (x << 8)`) before using it. (The Expanse backend may
already present it in CPU order on your toolchain version -- verify with a
test file.)

### Return values

Every call returns a status byte: `0` = success. Non-zero values follow the
device family's conventions; the HFDC/Myarc/TIPI-style bits are:

| Bit | Value | Meaning |
| --- | ----- | ------- |
| 0 | `>0001` | no directory entry available (create failed, dir full) |
| 1 | `>0002` | file already exists |
| 2 | `>0004` | write protected |
| 3 | `>0008` | not found |
| 4 | `>0010` | file protected (attribute) |
| 5 | `>0020` | damaged file / CRC |
| 6 | `>0040` | end of file / beyond end |
| 7 | `>0080` | error (master bit) |

FC-injected codes to watch for: `0xFF` = operation not supported by the card
(no such level-2 subprogram) or insufficient VDP staging space; `0xFE` = path
too long for `lvl2_setdir` (> 39 characters).

### VDP vs CPU buffer variants

Devices that support the CPU-buffer convention (bit 7 of the unit byte --
TIPI, IDE, Myarc, Geneva, Horizon RAMDISK) transfer data directly between CPU
memory and the controller. On classic devices, the `_cpu` functions fall back
transparently: data is staged through FC's VDP file buffer (`>2400`, capacity
4352 bytes = 17 blocks) and copied for you. Plain `lvl2_input`/`lvl2_output`
**always** use the VDP buffer, and FC overwrites `addInfo->buffer` with the
VDP address; a block count greater than the staging capacity returns `0xFF`
without touching the device.

## Function Reference

### `lvl2_format`

```c
int lvl2_format(int crubase, int iocode, int tracks, int density, int sides, int interleave)
```

Formats (initializes) a volume.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `crubase` | `int` | Card CRU base. |
| `iocode` | `int` | Device/unit code from `path_to_iocode`. |
| `tracks` | `int` | Track count (35 or 40 typical). |
| `density` | `int` | Density level 0/1/2 (0 = single, 2 = double-density; bit 1 also feeds the DD flag). |
| `sides` | `int` | 1 or 2. |
| `interleave` | `int` | Sector interleave; 0 = device default. |

**Returns:** **unique among this family** -- returns the sector-count word
written by the device (> ~280 for a real disk), **not** the error byte. Errors
leave the status in a scratchpad byte FC does not read back, so treat a
suspiciously small return as failure and re-probe the volume afterwards.

**Warning:** this destroys data on the target volume.

---

### `lvl2_input`

```c
int lvl2_input(int crubase, int iocode, char* filename, int blockcount, struct AddInfo* addInfo)
```

Reads blocks of a file into FC's VDP file buffer.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `filename` | `char*` | 10-char name (padded in place). |
| `blockcount` | `int` | 256-byte blocks to read, starting at `addInfo->first_sector`. **0 means "metadata query"**: no data is read; instead `first_sector` (total blocks), `flags`, `recs_per_sec`, `eof_offset`, `rec_length`, and `records` are filled from the file's directory record. |
| `addInfo` | `struct AddInfo*` | Scratchpad-resident metadata block (in/out). |

**Returns:** status byte.

**Data lands at VDP `>2400`** (also written into `addInfo->buffer`). Pull it
into RAM with the [VDP API](vdp.md). To stream a large file, loop: set
`first_sector` to the next block index, call again (<= 17 blocks per call).

---

### `lvl2_input_cpu`

```c
int lvl2_input_cpu(int crubase, int iocode, char* filename, int blockcount, struct AddInfo* addInfo)
```

Same as `lvl2_input`, except the read data is delivered into the **CPU buffer
whose address you left in `addInfo->buffer`** (FC keeps it there on CPU-capable
devices, and copies VDP -> your buffer afterwards on classic devices).

**Returns:** status byte. After the call `addInfo->buffer` again holds your CPU
address.

---

### `lvl2_mkdir`

```c
int lvl2_mkdir(int crubase, int iocode, char* dirname)
```

Creates a subdirectory in the currently selected directory.

**Parameters:** `dirname` -- 10-char name, padded in place.

**Returns:** status byte (expect `>0001`-style codes when the directory is
full, `>0002` when it exists).

---

### `lvl2_output`

```c
int lvl2_output(int crubase, int iocode, char* filename, int blockcount, struct AddInfo* addInfo)
```

Writes blocks to a file from FC's VDP file buffer.

**Parameters:** as `lvl2_input`. Put your write data at VDP `>2400`
(`addInfo->buffer`) first. **`blockcount == 0` creates or truncates the file**,
using the AddInfo metadata (`flags`, `recs_per_sec`, `rec_length`) as the new
directory record.

**Returns:** status byte (`>0002` = already exists on create).

---

### `lvl2_output_cpu`

```c
int lvl2_output_cpu(int crubase, int iocode, char* filename, int blockcount, struct AddInfo* addInfo)
```

CPU-buffer counterpart: read the bytes to write from the CPU address in
`addInfo->buffer` (FC stages them into VDP first on classic devices).

---

### `lvl2_protect`

```c
int lvl2_protect(int crubase, int iocode, char* filename, int protect)
```

Sets or clears a file's protected attribute.

**Parameters:** `protect` non-zero protects, zero unprotects.

**Returns:** status byte.

---

### `lvl2_rename`

```c
int lvl2_rename(int crubase, int iocode, char* oldname, char* newname)
```

Renames a file in the current directory. Both names are 10-char, padded in
place. The device does **not** validate the new name.

**Returns:** status byte.

---

### `lvl2_rendir`

```c
int lvl2_rendir(int crubase, int iocode, char* oldname, char* newname)
```

Renames a directory. Same conventions as `lvl2_rename`.

---

### `lvl2_rmdir`

```c
int lvl2_rmdir(int crubase, int iocode, char* dirname)
```

Deletes a directory; fails (device-defined bit) when it is not empty.

---

### `lvl2_sector_read`

```c
int lvl2_sector_read(int crubase, int iocode, int sector, char* bufaddr)
```

Reads one raw 256-byte sector (allocation unit) from the volume into a CPU
buffer.

**Parameters:** `sector` absolute sector/AU number on the volume; `bufaddr`
256-byte CPU destination.

**Returns:** status byte. No filename or metadata involved -- this reads
whatever lives at that sector, including directory and VIB areas.

---

### `lvl2_sector_write`

```c
int lvl2_sector_write(int crubase, int iocode, int sector, char* bufaddr)
```

Writes one raw 256-byte sector from a CPU buffer. **Destructive**; returns the
status byte.

---

### `lvl2_setdir`

```c
int lvl2_setdir(int crubase, int iocode, char* path)
```

Selects the current directory for subsequent file-name operations on this
device/unit.

**Parameters:** `path` -- a fully-qualified device directory string in
FC/BASIC style, dot separated and dot terminated: `"DSK1."`,
`"TIPI.GAMES.ADVENTURES."`. Maximum 39 characters (returns `0xFE` if longer).
The path is copied to VDP (or passed as a CPU length-prefixed string on
capable devices); your buffer is not modified.

**Returns:** status byte. Affects only the device identified by
`crubase`/`iocode`.

## Worked Example Shape

Copy a file with metadata fidelity:

```
dsr  = dsr_find("DSK1", 0);  ioc = path_to_iocode("DSK1.");
lvl2_setdir(dsr->crubase, ioc, "DSK1.SRC.");
ai = scratchpad AddInfo;  zero fields;
lvl2_input_cpu(dsr->crubase, ioc, name10, 0, ai);   // query size -> ai->first_sector
for each batch of <=17 blocks:
    ai->first_sector = n; ai->buffer = cpuBuf;
    lvl2_input_cpu(..., batch, ai);
lvl2_setdir(dsr->crubase, ioc2, "DSK1.DST.");
ai->first_sector = 0; lvl2_output_cpu(..., 0, ai);  // create with metadata
for each batch: ai->first_sector = n; lvl2_output_cpu(..., batch, ai);
```

## See Also

- [DSR API](dsr.md) -- `path_parse`, `path_to_iocode`, device discovery.
- [VDP API](vdp.md) -- draining the VDP staging buffer.
