# Execplan: `@gpu` annotation → F18A GPU blob

Status: complete (v1), validated on js99er
Date: 2026-12-17 (updated 2026-12-18)

## Goal

Add a `@gpu` annotation to the Expanse compiler. A `@gpu`-annotated function's
body is raw F18A GPU assembly (TMS9900-family dialect) instead of Expanse or
CPU `@asm` code. The compiler assembles all `@gpu` routines into a single
position-independent GPU blob and links it into the executable using the
extended FC header format supported by the `../fcmd` executable loader
(`fcmd/src/handleExecutable.c`, documented in
`fcmd/internal-docs/f18a-gpu.md`).

## Semantics

```cfc
@gpu void blkcpy_demo(int src, int dst, int len) {
    ; F18A GPU assembly (TMS9900-family dialect)
    ; reads mailbox args >3F02-0D, writes data via @label(R14)
}
```

- CPU code calls `blkcpy_demo(src, dst, len)` normally; the compiler emits a
  wrapper that packs a `GpuCall`, calls `f18a_gpu_call`, and returns the GPU
  routine's status byte (0 = OK) — or the transport error if `f18a_gpu_call`
  itself fails.
- Function ID = declaration order (0-based).
- Loader contract respected (fcmd f18a-gpu.md): one blob per executable, app
  entry at blob offset 0, dispatch on `>3F01`, status-before-done ordering,
  `R14` = blob base, `R15` = GPU stack (`>47FE`).

## Design decisions (settled)

| Decision | Choice |
| --- | --- |
| Routine count / dispatch | Multiple `@gpu` functions allowed; compiler emits an auto dispatcher at blob offset 0 switching on `>3F01`; function ID = declaration order |
| Data in GPU bodies | Blob-relative symbols: `@label` for labels defined in the body emits as `@offset(R14)` |
| CPU-side call path | Auto-generated wrapper per `@gpu` function; returns GPU status byte on success, transport error on failure |
| Assembler | Reuse existing `AsmTextParser` + TMS9900 encoder with GPU-specific rules |
| `--raw` output | Includes the GPU blob; `--raw` vs normal output differ only by the TIFILES header (already the case — both derive from `ExecutablePacker.pack()`) |

## Changes

### 1. Parser — `parser/Parser.java`

- `parseAnnotations()`: recognize `@gpu` (no arguments); extend the
  `Annotations` record to `(bankId, asm, gpu)`.
- Validation: `@gpu` only on function definitions; `@gpu` + `@asm` → error;
  `@bank` + `@gpu` → error.
- `@gpu` bodies captured with the existing `captureAsmBody()`;
  `FunctionDefinition` gains a `gpuText` field alongside `asmText`.

### 2. Sema — `sema/SemanticAnalyzer.java`

- `@gpu` functions skip normal body lowering (same branch as `asmText != null`).
- Rules: ≤ 6 parameters (mailbox limit), return type `int` or `void`, no
  `@bank`. Calls from CPU code resolve normally — they bind to the generated
  wrapper.

### 3. IR — `ir/ModuleIr.java`, `ir/IrLowerer.java`, `ir/ConstantFolder.java`

- `FunctionIr` gains `gpuText` (nullable); `IrLowerer` and both `ConstantFolder`
  reconstruction sites carry it through.

### 4. Codegen — `backend/tms9900/`

- **GPU blob assembly**: new path reusing `AsmTextParser` + the existing
  TMS9900 encoder, assembling into a standalone position-independent image
  (base = 0):
  - Local labels/branches resolve blob-relative.
  - `@label` for a body-defined label → emitted `@offset(R14)`.
  - `@name` referencing CPU globals/other functions → diagnostic ("GPU code
    cannot reference CPU data").
  - Fixed addresses (`@>3F0E`, `BL @>4014`) work as today.
- **Dispatcher** auto-emitted at blob offset 0: sets `R15 = >47FE`,
  `R14 = blob base` from `@>3F1E`, compares `>3F01` against each function ID
  (`CIB`/`JEQ` chain), branches to the routine; unknown ID → error status +
  done. Each routine gets an auto-appended epilogue: write done (`>FF` to
  `>3F0E` via `MOVB`) then `IDLE` — status is left for the routine to set
  (host pre-clears both bytes).
- **CPU wrappers**: for each `@gpu` function, emit a normal CPU function
  (default bank) that builds a `GpuCall` (struct already exists in sema/IR),
  calls `f18a_gpu_call` (ordinal 208), and returns status/transport result.
- `Tms9900Module` gains `byte[] gpuBlob` (empty when no `@gpu` functions).
- **Header coupling**: when a blob exists, bank-0 code shifts from `0xA008` to
  `0xA00C` (12-byte header). Codegen's absolute bank-0 address math must use
  the extended layout; codegen knows whether GPU functions exist and selects
  the base itself; the packer shares the same constants.

### 5. Packer — `pack/ExecutablePacker.java`

- When `gpuBlob` is non-empty: sams word `| 0x8000` (`FCH_EXT`), 12-byte
  header with `gpu_blob_block` / `gpu_blob_length`, entry word
  `0xA000 + 12 + entryOffset`. Bank-0 padding becomes `BANK_SIZE - 12`,
  keeping the CPU image 256-aligned so the blob lands exactly on a block
  boundary (`gpu_blob_block = imageLen / 256`).
- Blob appended, padded to a 256-byte multiple. Validate against loader limits
  (`GPU_MAX_BLOB` = `>4700 - >403C` = 1732 bytes, ≤ 255 blocks) with a clear
  diagnostic.
- No blob → unchanged 8-byte legacy header (old executables keep working).
- `--raw` writes `ExecutableImage` bytes, which include the blob; TIFILES
  wraps the same bytes. The two outputs differ only by the TIFILES header.

### 6. Supporting

- `lsp/ExpanseLanguageService.java`: add `gpu` to the annotation list.
- `internal-docs/language-grammar.md` annotation section; `AGENTS.md` language
  scope; `execplan-compiler.md` decision log entry.
- `examples/gpu.xfc` smoke test.
- CLI: `--dump` gains a GPU blob disassembly section (GPU dialect).

### 7. Tests

- `ParserTest`: `@gpu` accepted; `@gpu`+`@asm`, `@gpu`+`@bank`, `@gpu` on
  non-functions rejected.
- `SemanticAnalyzerTest`: param limit, return types, CPU call resolution.
- Codegen tests: dispatcher at offset 0, routine placement, `@label(R14)` data
  refs, epilogue, wrapper stub, extended bank-0 base.
- `ExecutablePackerTest`: extended header words, blob block/length,
  256-alignment, oversize diagnostic, legacy header when no blob.
- CLI/pipeline: end-to-end `gpu.xfc`; `--raw` == TIFILES payload minus wrapper;
  raw file contains the blob at the recorded block.

## Verification

- `./gradlew test`
- `./gradlew compileExamples`
- On-target: compile `examples/gpu.xfc`, load via js99er + fcmd (GPU support),
  exercise `f18a_gpu_call` end-to-end.

## Outcome (2026-12-18)

Implemented as planned, with these corrections and additions found while
checking the change set against this plan:

- **Packer block placement.** `gpu_blob_block` was derived from the payload
  length without the 12-byte header, which only came out right because bank 0
  is padded. The packer now pads the whole CPU image (header included) to a
  256-byte boundary, derives the block from that, and rejects blobs over
  `GPU_MAX_BLOB` with a diagnostic.
- **BLKCPY flag collision.** BLKCPY reads its copy/fill flag from `>3F01`,
  which still holds the routine's function id, so a nonzero id ran BLKCPY in
  fill mode. `gpu_blkcpy` in `examples/gpu.xfc` now clears `>3F01` before
  `BL @>4014`.
- **Body label scope.** Labels in each `@gpu` body are scoped to the routine
  (`gpu_add.loop`), so routines can reuse label names. Dispatcher labels
  `gpu_func_N` stay global.
- **`--dump`.** The GPU blob section is a blob-relative disassembly with label
  names (previously a hex dump). `Tms9900Module` carries the listing as a
  `GpuListing` component.
- **LSP.** `gpu` is offered as an annotation completion, and `@gpu` bodies get
  the same syntax diagnostics as `@asm`.
- **Example.** `examples/gpu.xfc` checks the GPU result (`>3F20`, read back
  over VDP) and a VRAM block copy (`>3800` to `>3900`), and exits early with a
  message when the F18A GPU is not active.
- **Known limitation (unchanged).** Result-mailbox values are read into the
  `GpuCall` struct but wrappers return only the status byte.

- **Instruction set.** `@gpu` bodies assemble with `AsmTextParser.Dialect.F18A_GPU`.
  The F18A extensions `RET`, `CALL`, `PUSH`, `POP`, `SLC`, and `PIX` (= `XOP`) are
  added. Rejected in `@gpu`: `BLWP`, `LWPI`, `STWP`, `LIMI` (F18A does not
  implement them), `RTWP`, `LDCR`, `STCR`, `CKON`, `CKOF` (the PICO9918 ignores
  them). `CKON` and `CKOF` are also rejected in `@asm` bodies and removed from
  the TMS9900 encoder. Sources: encodings match xdt99's
  `xas99 -18` table (`opcodes_f18a`); the rejection rules come from the PICO9918
  Programmer's Reference, "GPU" and "Differences from the F18A" sections
  (github.com/visrealm/pico9918/wiki/F18A-Programmers-Reference). `@asm` bodies
  keep the TMS9900 set and reject the GPU-only mnemonics. The parser also accepts
  a numeric count for `XOP`/`PIX`.

### Verification

- `./gradlew test`: 431 tests, all passing. New or extended coverage:
  `GpuBlobBuilderTest` (per-case dispatch targets), `ExecutablePackerTest`
  (block index with no bank 0, oversize rejection), `SemanticAnalyzerTest`
  (non-scalar return types, CPU call resolution), `ParserTest`,
  `CompilerPipelineTest` (label reuse across routines), `CompilerCliTest`
  (end-to-end `examples/gpu.xfc`: `--output`, `--raw`, `--dump`, TIFILES
  payload equals the raw image), and `ExpanseLanguageServiceTest`.
- `./gradlew compileExamples`: passes.
- On-target (js99er, F18A, SAMS 1M, TIPI FULL): `GPU` runs under ForceCommand
  after `f18a` and prints `gpu_add ok: 20+22=42`,
  `gpu_blkcpy ok: 16 bytes copied`, `gpu demo passed`.
- Both GPU calls first returned `GFX_ERR_UNSUPPORTED`. ForceCommand does not
  auto-detect an F18A: `vdp_type` was `0x9918` until the shell's `f18a`
  command was run (then `0xF18A`, with the GPU base at `>403C`). The
  program's guard now reports this case and exits without touching VRAM.
- The cartridge was rebuilt from fcmd sources newer than the shipped
  `FCMD3.RPK` (`make -B build_0x6000`, because make's timestamps said nothing
  needed rebuilding). The rebuilt RPK was loaded from its build path.
  The shipped js99er copy was left unchanged. I did not test the old RPK
  with `f18a` enabled, so whether it also works is unverified.

