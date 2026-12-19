# Expanse TODO

## Direct SAMS mapper writes leave ForceCommand's `sams_map_shadow` stale

Expanse-generated code writes the SAMS mapper registers (`0x4014` for `>A000`,
`0x4016` for `>B000`) directly, without going through ForceCommand's
`sams_map_page()`. Those writes do not update `sams_map_shadow[6]` in
`fcmd/src/sams.c`, so the shadow can name a page that is no longer mapped.

Where this happens in `src/main/java/com/jedimatt42/expanse/backend/tms9900/Tms9900CodeGenerator.java`:

- The callback adapter emitter, which switches to the callback's code bank and
  restores the previous pages around each call from ForceCommand into Expanse.
- The data-page switch in `emitReferenceAddress` (`GLOBAL` case), and the
  save/restore of the primary data page around function bodies. These write
  `SAMS_MAPPER_BOT`, which is the `>A000` slot, while the surrounding comments
  describe the `0xC000` window. Verify which slot is intended.

Cross-bank calls are not affected by this item. They go through ForceCommand's
`stramp` (`fcmd/src/sams_tramp.asm`), which is ForceCommand's own code.

Why it matters: ForceCommand snapshots `sams_map_shadow` when a child
executable starts and restores it when the child exits (`handleExecutable.c`).
A stale shadow restores the wrong pages into the caller.

Current workaround: ForceCommand's `snapshotSAMS` reads the mapper registers
directly instead of the shadow. This is in the ForceCommand working tree and
is not committed yet. The shadow itself is still stale, so any other reader of
it (for example `sams_read_page()`) still sees the stale value.

Open questions:

- Should Expanse's mapper writes go through a ForceCommand-visible path that
  keeps the shadow current, or should ForceCommand stop using the shadow?
- Is the data-page switch's `0x4014` target a bug (see above)?

Found while debugging CATMAN's child-executable return path
(`../catman`, `MODECHG` and `MORE /v`).
