# Compiler Plan

## Goal

Build a portable Java cross compiler for the TI-99/4A that emits Force Command compatible executables, targets TMS9900 machine code directly, and produces directly loadable FIAD/TIFILES PROGRAM files.

## TODO — ForceCommand memory/API changes

These items are required after the ForceCommand lower-memory, dictionary, and
FC-CC heap changes.

- [ ] Re-validate `sams_malloc`, `sams_calloc`, and `sams_free` against the
      updated FCMD heap implementation. The heap page layout changed: the
      per-page `free_head` now lives in the first word of each heap page, the
      resident page table stores only `page_id` plus a full-page flag, and the
      unused `free_page_pool` was removed. `MAX_HEAP_PAGES` remains 256. Verify
      the 4-byte handle layout, `__deref_handle` at `0x2036`, the two-window
      `0xE000`/`0xF000` LRU behavior, and the 2-handle-per-FC-API-call limit.

- [x] Rebuild the Expanse exposure of the FCMD API. Some signatures changed,
      notably:
      - `var_get` is now
        `int var_get(const char* name, char* buf, int limit)` and returns
        found/not-found instead of a pointer into FC memory.
      - `var_set` is now
        `int var_set(const char* name, const char* value)` and returns a
        `VAR_*` status instead of printing errors.
      Regenerated `src/main/resources/fc_api_signatures.txt` from the updated
      `../fcmd` API metadata (204 functions), updated the API registry/bindings
      and pre-defined structs/constants, and rewrote `examples/var.xfc` and the
      other callers that assumed the old pointer-returning `var_get` API.
      `./gradlew test compileExamples` passes.

## Version 1 Bring-Up Checklist

### Phase 1: Spec And Front-End Baseline

- [x] Native backend plan, architecture doc, and ABI baseline are written.
- [x] Lexer, parser, semantic analysis, and `ModuleIr` are implemented and covered by tests.
- [x] The active compile pipeline has been migrated off the retired bytecode/runtime path.

### Phase 2: Flat Native Backend Bring-Up

- [x] TMS9900 backend scaffolding, assembler support, and flat-image packing are in place.
- [x] Compiler-generated startup entry, internal calls, scalar locals/globals, control flow, and FC API calls work in the native path.
- [x] The CLI can emit raw Force Command images and TIFILES PROGRAM files.
- [x] `examples/hello.xfc` remains the end-to-end smoke target.

### Phase 3: Finish Version 1 Native Coverage

- [x] Implement native code generation for indexed array access so version 1 arrays are usable end-to-end.
- [x] Expand native code generation beyond the current `+`, `-`, and comparison subset to cover the intended version 1 arithmetic surface.
- [x] Support non-scalar global initializers and broader global data cases needed by the planned version 1 language model.
- [x] Close the remaining ABI documentation gaps still listed as open items in `docs/tms9900-abi.md`.

### Phase 4: Samples And Validation

- [x] Add the remaining planned samples: `args`, `counter`, `globals`, and `execdemo`.
- [x] Add golden/backend validation for startup code, instruction encoding, and produced file structure beyond the current focused tests.
- [x] Run emulator or hardware validation for produced PROGRAM files under Force Command.

### Phase 5: SAMS-Aware Layout And Cross-Bank Calling

- [x] Implement banked text layout for `0xA000-0xBFFF`.
- [x] Support calls and branches across final SAMS layout boundaries.
- [x] Teach the packer to emit SAMS-native executable images.
- [x] Fix data section alignment: bank 0 padded to `BANK_SIZE - HEADER_SIZE` (8184) so the 8-byte FC header doesn't spill into the data area at `0xC000`.
- [x] Fix literal address calculation (`literalBaseOffset = 0`) for the SAMS format where code and data are in separate address ranges.
- [x] Add `--bank <function>:<bankId>` CLI parameter to force specific functions into specific banks (for testing cross-bank trampolines).
- [x] Thread the forced-bank mapping through `CompilerPipeline` → `Tms9900CodeGenerator` → `assignBanks`.
- [x] Add at least one multi-bank test or example that exercises cross-bank trampoline stubs.
- [x] Verify multi-bank example under emulation
- [x] Pack trampoline data into each caller's code bank instead of the data section (avoids wasting data-page space; data is only needed while the caller's bank is mapped)
- [x] Automatic function splitting across SAMS banks: functions exceeding 8 KB are split at instruction boundaries into continuation pieces, each in a separate bank. Continuations are entered via `BL @<cont_name>` through the existing SAMS trampoline mechanism; the tail's epilogue restores the original caller's return address from the frame.

### Phase 6: Banked Data Handling — Paged Heap + Auto-Paged Globals

- [x] Design banked-data proposal in `docs/banked-data.md` (four options, recommend Option 1 then Option 3 with paged heap).
- [x] Implement flat data overflow: allow data section to span multiple 4K SAMS pages beyond 16K.
- [x] Implement `cc_deref_handle` runtime helper (in `b0_fc_cc_runtime.asm`, linked into FC cartridge bank 0 at `0x6000-0x7FFF`, `0xC86` bytes available) with 2-slot LRU ledger at `0x2030-0x2034` (3 words, contiguous in `.data` via `0xFCFC` sentinel init) and function pointer at `0x2036` in FC's always-resident data section. FC's `_start` zeroes ledger after `.data` copy.
- [x] Implement paged heap runtime: `sams_malloc`, `sams_calloc`, `sams_free` in `b0_fc_cc_heap.c`, compiled into FC ROM bank 0. Allocates SAMS pages via FC's `alloc_pages(1)`. Embedded free-list per page with forward coalescing. Function pointers at 0x2038/0x203A/0x203C.
- [x] Implement heap metadata structures (page allocation table, per-page free list) in FC firmware BSS (0x204E+, ~1540 bytes for 256-page pool). Page table: 4 bytes/entry. Embedded free list per page with forward coalescing.
- [x] Add `handle` as a built-in type (parser, sema, codegen). 4-byte value, `*h` emits `cc_deref_handle` call via dispatch at 0x2036. Handle variables return address (like arrays). Handle-to-handle assignment copies 4 bytes.
- [x] Handle FC API calls with heap handles: deref via `__deref_handle` in argument push and pass resident 16-bit address directly (compile-time error if >2 handles in a single API call).
- [x] Teach packer to auto-assign globals and literals to SAMS data page IDs (for the `0xC000` window).
- [x] Emit per-function page-switch stubs for cross-page global data access through `0xC000` (prologue save/restore + inline switches tracked via `currentMappedPage`).
- [x] Update `ExecutablePacker` to emit multiple data pages and track page assignments (requires no change — data layout is flat, pages are metadata in `Tms9900Module.dataPages`).
- [x] Add tests for `malloc`/`free`, handle dereference via `__deref_handle`, and FC API >2 handle arg error.

### Phase 7: Language Feature Completion

- [x] `++`/`--` (pre/post increment and decrement).
- [x] `struct` / `union` type definitions and member access (`.` and `->`).
- [x] `switch` / `case` / `default` with fall-through and `break`.
- [x] `typedef` type aliases.
- [x] `enum` constants.
- [x] `sizeof` operator.
- [x] Explicit casts (`(type)expr`).
- [x] Function pointer types and indirect calls.
- [X] FC API callback adapters: when an Expanse function is passed to an FC API
      as a callback parameter (`dsr_catalog`, `set_identify_hook`), the compiler
      generates a small adapter stub in the data section that saves/restores the
      code window's SAMS mapper state, maps the callback's bank, calls the
      callback, and restores. The adapter's 16-bit address is passed to the FC
      API instead of the raw function address, ensuring the callback works
      regardless of the current SAMS bank mapping. See `docs/funcptr.md`
      "Callback Adapters" section.
- [x] Friendlier FC API access: make supported Force Command APIs available without requiring users to write `extern` declarations in every source file.
- [X] Add better source-level names for FC API functions, using compiler-provided aliases or wrappers while preserving correct binding to the underlying Force Command symbols.
- [X] Expand FC API coverage by importing/supporting the remaining usable API surface from `../fcmd/fcsdk`, including metadata for signatures, aliases, unsupported cases, and tests.
- [x] Example-based language test suite: `examples/langtest.xfc` replaces the 29 ad-hoc examples with 85 language-feature tests (arithmetic, comparisons, logical ops, short-circuit, precedence, inc/dec, compound assignment, if/else/else-if, for/while loops, break/continue, nested loops, arrays, pointers, sizeof, casts, char literals, function calls, globals, locals). Verified under MAME emulation — all tests pass, returns cleanly to Force Command.
- [x] SAMS page save/restore: replaced incorrect STCR/LDCR at CRU 0x4014 with memory-mapped I/O (LI R12,>1E00; SBO 0; MOV @0x4014; SBZ 0) — the 0x4014 address is a CPU memory-mapped register requiring the SAMS mapper be enabled via CRU 0x1E00 first.
- [x] `needsPageSave` narrowed: only triggers for paged globals (page 4+), not resident page 0. Eliminates unnecessary SAMS churn for the common case.
- [x] Long-branch expansion: when JMP/Jxx displacement exceeds ±128 bytes, the compiler expands to B @target (JMP) or inverted-conditional +2 / B @target (Jxx) instead of throwing "Branch target out of range". Handles large loops, nested control flow, and complex expressions.
- [x] Trampoline-aware bank assignment: `assignBanks` now iterates with a per-bank reserve estimated from the actual cross-bank calls (stub code plus the 6-byte trampoline data entry). The reserve grows until placement is stable, so generated trampolines cannot overflow a bank. Bank 0 keeps a 96-byte floor.
- [x] FC API per-section test files: `examples/str.xfc` (30 string API tests), `examples/sams.xfc` (5 SAMS API tests), `examples/term.xfc` (7 terminal API tests) are written and compile.
- [x] CRU built-ins for the TMS9900's separate 4096-bit CRU address space: `cru_set(bit)` → `SBO`, `cru_clear(bit)` → `SBZ`, `cru_test(bit)` → `TB`, `cru_write(bit, count, value)` → `LDCR`, and `cru_read(bit, count)` → `STCR`. Multi-bit `count` arguments should be compile-time constants from 1 to 16.
- [x] Floating-point support via FCMD support routines and TMS9900 ROM routines.
- [x] `examples/var.xfc` — FC environment variable API tests (`var_get`, `var_set`).
- [X] `examples/exec.xfc` — FC command execution API tests (`exec_cmd`).
- [x] `examples/audio.xfc` — FC audio API tests (`audio_beep`, `audio_honk`).
- [x] `examples/vdp.xfc` — FC video/display API tests (`vdp_setchar`, `vdp_cursor_addr`, `term_gotoxy`, `term_drop_down`).
- [x] `examples/time.xfc` — FC time API tests (`time_get`).
- [x] `examples/sys.xfc` — FC system info API tests (`sys_info`, `gfx_get_info`, `sys_sams_info`).
- [X] `examples/speech.xfc` — FC speech synthesis API tests (`speech_reset`, `speech_detect`, `speech_say_vocab`, `speech_say_data`, `speech_start`, `speech_continue`, `speech_wait`). Requires speech hardware.
- [ ] `examples/dsr.xfc` — DSR file API tests.
- [ ] `examples/tcp.xfc` — FC TCP networking API tests (`tcp_connect`, `tcp_close`, `tcp_read_socket`, `tcp_send_chars`). Requires network hardware.
- [ ] `examples/tipi.xfc` — FC TIPI interface API tests (`tipi_on`, `tipi_off`, `tipi_sendmsg`, `tipi_recvmsg`, `tipi_log`). Requires TIPI hardware.
- [ ] `examples/tls.xfc` — FC TLS networking API tests (`tls_connect`, `tls_close`, `tls_read_socket`, `tls_send_chars`). Requires network hardware.
- [ ] `examples/sockbuf.xfc` — FC socket buffer API tests (`sockbuf_init`, `sockbuf_readline`, `sockbuf_readstream`).
- [ ] `examples/mouse.xfc` — FC mouse API tests (`mouse_read`, `mouse_move`, `mouse_show`, `mouse_hide`). Requires mouse hardware.
- [ ] `examples/lvl2.xfc` — FC level-2 device I/O API tests (`lvl2_input`, `lvl2_output`, `lvl2_protect`, `lvl2_rename`, `lvl2_setdir`, `lvl2_mkdir`, `lvl2_rmdir`, `lvl2_sector_read`, `lvl2_sector_write`, `lvl2_format`).
- [ ] `examples/list.xfc` — FC linked-list API tests (`list_init`, `list_push`, `list_pop`, `list_get`).
- [x] Port the `../fcmd/example/gcc` SDK examples into `examples/fcapi/`, covering every supported FC API. `FcApiCoverageTest` enforces full coverage in the normal test run. See `examples/fcapi/README.md`.

### Phase 8: Possible Future Work

- [ ] Variadic function parameters (`...`).
- [ ] Ternary (`? :`) operator.
- [ ] Pointer subtraction.
- [ ] Generic `void*` pointer type.
- [ ] Bitfields.

### Phase 9: Optimization Layer

- [x] Survey generated TMS9900 output for inefficient recurring patterns and rank the highest-impact optimization candidates.
- [x] Add an optimization layer at the backend boundary that can rewrite native instruction sequences before final assembly/packing.
- [x] Optimize function prologues by precomputing register-save stack space, adjusting `R10` once up front, and saving registers into the fixed-offset `MOV` addressing modes instead of repeated push-style updates.
- [x] Optimize function epilogues with the matching precomputed restore layout, restoring registers from fixed stack offsets before releasing the saved stack space.
- [x] Add golden/backend tests that lock down optimized prologue/epilogue output and preserve ABI behavior for normal returns, early returns, page-save functions, and split/banked functions.
- [x] Eliminate the redundant `main` wrapper distinction from the compiled source `main`: emit the user `main` as the FCMD entry path, relying on normal generated callee-save handling for any manipulated `R2-R9`/`R11` registers instead of saving/restoring them unconditional
- [x] Rewrite indexed addressing with zero displacement, such as `>0000(R10)`, to register-indirect addressing, such as `*R10`, so emitted code avoids unnecessary displacement words.
- [x] Identify and implement follow-up peephole optimizations such as redundant move elimination, adjacent stack adjustment folding, constant-load simplification, and avoidable branch cleanup.
- [x] Re-run examples and emulator validation after optimizations to confirm generated PROGRAM files still behave correctly.

### Phase 9: Broader Compiler Optimizations

- [x] Leaf function optimization: if a function makes no calls, avoid saving `R11`; if it has no locals, spills, or page-save needs, consider omitting the frame entirely.
- [x] Frame elision: skip setting up `R9` as a frame pointer for simple functions that only use registers and do not need stack-addressed locals.
- [x] Precise callee-save analysis: compute per-function register usage and save/restore only the actually clobbered registers. R11 skip done for leaf functions. R12-R15 callee-save tracking via `useCalleeSaved()` with pre-scans. R14 pre-scan refined from `containsBinaryExpr` (any binary) to `containsBinaryNeedingTemp` — only registers R14 when the function contains binary expressions that actually go through the R14 path (not logical `&&`/`||`, not `<<`/`>>`, not strength-reduced `*`/`/`/`%`). Fixed a latent bug where `useCalleeSaved(REG_WORK2)` in `emitBinary` was called after prologue emission, meaning R14 would never be saved/restored if the pre-scan missed it; now falls back to stack-based temp saving instead. Single-argument call push/pop elimination: when a call has exactly one argument, the `pushResult`/`popInto(R1)` pairs are skipped entirely since the value is already in R1 — saves 2 instructions (4 bytes) per single-argument call across all internal, external, FC API, and heap intrinsic call paths.
- [x] Constant folding: fold compile-time expressions such as `2 + 3`, `4 * 8`, `x + 0`, `x * 1`, and `x && 0` before code generation.
- [x] Constant propagation: propagate simple known local values, such as `int x = 5; return x + 1;`, into later expressions.
- [x] Unreachable code detection: emit a compile-time error for unreachable statements after `return`, `break`, and `continue` instead of silently removing them.
- [x] Instruction-selection peepholes: `DECT Rn`, `CLR Rn`, `INC`/`DEC`/`INCT` emitted instead of `AI`/`LI` equivalents.
- [x] Expression temporary reduction: avoid stack save/restore when simple expression operands can remain in registers. Binary left operands save to `R14` instead of the stack (with fallback for recursion). Single-argument calls no longer push/pop R1 — the argument is already in the correct register.
- [x] Strength reduction: replace multiply/divide by powers of two with shifts where signedness semantics allow it.
- [x] Compare simplification: avoid materializing boolean values when a branch can consume the comparison directly.
- [x] Cross-bank call cleanup: avoid trampoline setup when final bank assignment shows the caller and callee are in the same bank, and verify whether the current backend already does this.

### Phase 9: R1 Detour Elimination & Peephole Passes

Deferred items from the original Broader Compiler Optimizations phase (branch cleanup, redundant move removal,
stack adjustment folding, local copy propagation, common literal reuse) are now addressed by two new
parallel optimization tracks. See `docs/emission-time-optimizations.md` and `docs/peephole-optimizer.md`
for full design detail.

**Path A — Smarter emission-time fixes** (`docs/emission-time-optimizations.md`)

Targeted, low-risk changes in `Tms9900CodeGenerator.FunctionEmitter` to avoid generating wasteful
R1-through patterns at the source. No new pass — just smarter code emission.

- [x] Binary left-operand R1 detour: when the left operand of a binary expression is a register-allocated
      variable or a simple local/param reference, load it directly to R14 instead of going through
      `REG_RESULT` (R1). Eliminates `MOV R4,R1; MOV R1,R14` → `MOV R4,R14`.
- [x] Comparison left-operand R1 detour: in `emitBranchIfZero`, when the comparison left operand is a
      register-allocated variable, load it directly to R2 instead of R1→stack→R2. Eliminates
      `MOV R4,R1; push; emitRight; pop R2` → `MOV R4,R2; emitRight; C R1,R2`.
- [x] Assignment value detour: in `emitAssignment` for register-allocated targets, skip the R1 round-trip
      when the value is already computed in a register that can be moved directly.
- [x] Postfix inc/dec detour: in postfix `++`/`--` for register-allocated variables, avoid loading to R1
      then saving to stack — load to stack directly.
- [x] Prefix inc/dec detour: in prefix `++`/`--` on register-allocated variables, operate on the register
      directly without going through R1 _(already optimal — no change needed)._
- [x] `Asm.mov` self-move guard: add register-operand identity check to `Asm.mov()` to suppress
      `MOV Rn,Rn` at the source.
- [x] Comparison right-operand load: when the right operand of a `emitBranchIfZero` comparison is a
      register-allocated value, load it into R2 directly without the push/pop pair
      _(covered by comparison left-operand detour — no separate change needed)._

**Path B — Post-generation peephole optimizer** (`docs/peephole-optimizer.md`)

A general optimization pass that runs on the `FunctionBuilder`'s decoded instruction sequence
between emission and `finalize()`. Catches patterns missed by emission-time fixes, handles
arbitrary instruction sequences, and subsumes all previously deferred peephole items.

- [x] Design and document the peephole pass architecture (instruction decode, basic-block boundaries,
      dataflow state, rewrite rules).
- [x] Implement instruction decoder: reconstruct structured `DecodedInstruction` records from raw word
      arrays using mnemonic boundaries from `InstructionSeed`.
- [x] Implement basic-block analysis: compute block boundaries from label positions and branch
      instructions.
- [x] Implement dead-store elimination: backward-track register liveness, remove stores whose target
      is dead before the next use _(disabled — correct implementation requires inter-block dataflow
      analysis; re-enable after CFG-based liveness propagation)_.
- [x] Implement redundant move elimination: `MOV Ra,Rb; MOV Rb,Rc` → `MOV Ra,Rc` when Rb dies; identity
      swap `MOV Ra,Rb; MOV Rb,Ra` → eliminate both _(forward copy propagation +
      safe overwrite-based dead MOV elimination + self-move removal)_.
- [x] Implement branch cleanup: `JMP L; L:` elimination _(uses in-place JMP $+2 NOP replacement instead
      of word removal to avoid label/patch offset corruption)_.
- [x] Implement stack adjustment folding: combine adjacent `AI R10,-N; AI R10,+M` into single
      `AI R10,N-M` where safe _(re-encoding patched immediate in-place, no word removal)_.
- [x] Implement re-encoding: optimized `DecodedInstruction` list → new `words` array + updated
      `InstructionSeed` list + adjusted label offsets.
- [x] Integration: call `optimize()` in `FunctionBuilder.finalize()` before patch resolution.
- [x] Testing: unit tests in `PeepholeOptimizerTest` for each rewrite rule.
- [x] Emulator validation: verify all examples produce the same output under MAME.

### Phase 10: Extending built-ins and the FC API

 - [x] Add built-in functions to work with the Video Display Processor (VDP). Seven `vdp_*` built-ins emit inline TMS9900 sequences for VDP register/address/data port access: `vdp_set_address`, `vdp_set_address_write`, `vdp_set_register`, `vdp_write_byte`, `vdp_read_byte`, `vdp_write_bytes`, `vdp_read_bytes`.
- [x] Rename the cru operations to follow the naming convention of the FC API: `cru_set`, `cru_clear`, `cru_test`, `cru_write`, `cru_read`.
- [x] Add built-in enums for the sets of constants in fcsdk/kscan.h (KSCAN registers, KSCAN modes, joystick values, and keyboard key codes).
- [x] Add built-in enum for the Vocab constants in fcsdk/vocab.h

### Phase 11: Advanced Optimization Passes

The following passes are needed to lower patterns like `examples/mouse.xfc`'s `vdp_memcpy` to optimal TMS9900. See the 2026-06-15 change-log entry for detailed analysis.

- [x] **VDP address-write idiom recognition.** Add a target-specific lowering rule in `FunctionEmitter` that detects the common VDP register-setup pattern: `addr & 0xFF` → `MOVB` (write LSB), `((addr & 0xFF00) >> 8) | 0x40` → `SWPB`/`MOVB`/`ORI` (write MSB with write flag). This requires either an IR pattern matcher or a custom emission helper that replaces the general `&`/`>>`/`|` expression tree with the fused `SWPB`/`ORI >4000` / `MOVB` / `MOVB` sequence when the target address is `0x8C02` (VDP write-address port).

- [x] **Loop inversion.** Transform `while (cnt-- > 0) { body }` to test-at-bottom form with a guard branch before entry. Currently `emitWhile` generates an unconditional `JMP` back to the top for every iteration. Loop inversion restructures to `if (cnt == 0) goto done; do { body } while (--cnt != 0)` — an IR-to-IR transform or at the `emitWhile` call site when the condition is post-decrement.

- [x] **Re-enable dead store elimination with CFG-based liveness.** The peephole optimizer's DCE pass is disabled because it lacks inter-block dataflow analysis. Implement proper control-flow graph propagation of register liveness across basic blocks, then re-enable dead-store elimination to remove unused local pointer variables like `vdpwa`/`vdpwd`.

- [x] **Fold bitwise AND + shift + OR into single fused `SWPB`/`ORI` sequence.** Even outside the VDP address-write context, patterns like `(x & 0xFF00) >> 8` followed by `x & 0xFF` can be lowered to `SWPB` + `MOVB` on TMS9900. Add an IR combine pass that detects complementary byte-extract patterns and emits the SWPB-based sequence instead of separate AND/shift instructions.

- [x] **Emulator validation for all Phase 11 optimizations.** Verify that `examples/mouse.xfc` and all other examples produce identical output under MAME after the new passes are enabled.

### Phase 12: Full Register Allocation And Registerized Expression Lowering

`build/examples/LANGTEST.dump` shows that the largest remaining code-size opportunity is temporary stack materialization and call-argument staging, not local-variable allocation alone. A full allocator should target short-lived expression and argument lifetimes first, then extend to broader function liveness as needed.

- [x] Compact peephole-removed instructions instead of replacing them with `JMP $+2 ; nop`; remap labels, patches, and instruction seeds so removed instructions actually reduce code size.
- [x] Add direct call-argument placement: evaluate safe scalar arguments directly into ABI registers `R1-R7` instead of pushing to `R10` and immediately popping back into argument registers.
- [x] Add expression temporary allocation for short-lived values so binary-expression operands and call temporaries stay in registers whenever pressure allows.
- [x] Use spill code only when register pressure, nested expressions, double values, indirect calls, or nested calls require it.
- [x] Coalesce temporary moves such as `R1 -> R14 -> R2` when the value can be produced directly in the final register.
- [x] Add backend/golden tests that prove stack traffic and NOP placeholders shrink.
- [x] Re-run examples after the register allocator is enabled.
- [x] Emulator validation after the register allocator is enabled.

### Phase 13: More observable optimizations with registers

- [x] Utilize MOV @variable, R1 when value fits. Currently we see instructions emitted that follow this sequence to load the value of a variable into R1:

```asm
  LI R1, variable
  MOV *R1, R8
  MOV R8, R1
```

This could be written as: 

```asm
  MOV @variable, R1
```

- [x] Use callee preserved register for fc_api address. We are often loading 0x2000 into R8 for the purpose of the BL *R8 dispatch to the fc_api. If R8 was traded for a register known to be preserved by callees, then that state could be reused.

### Phase 14: Code-Page Const Data

Place read-only data (string literals, pattern data, const arrays) in the function's code bank instead of the data section at `0xC000+`. Saves data space, avoids data-page switches, and eliminates runtime copying.

#### Phase 14a: Infer placement for string literals (first pass)

*Inference only — no `const` keyword needed yet.*

- [x] Design complete: inference-based, function-local string literals only, placed at end of bank.
- [x] **Track literal → function ownership.**
  - Extend the scanning phase (`scanBlockForLiterals`) to record which function references each literal.
  - Also track whether a literal is referenced by any global initializer.
  - Data structure: `Map<String, Set<String>> literalFunctionUsers` + `Set<String> literalReferencedByGlobalInit`.
- [x] **Classify literals after scan.** A literal is a code-page candidate iff:
  - Referenced by exactly one function
  - Not referenced by any global initializer (the global-init path writes the literal address into data-section data)
  - All other literals stay in the data section (existing path).
- [x] **Account for literal sizes during bank assignment.** In `assignBanks()`, augment each function's `SizeEntry` to include the total encoded length of its exclusive code-page literals. The bin-packer then reserves room for both code and its associated const data.
- [x] **Emit literals at end of bank.** After all function code + trampoline data for a bank, pack exclusive literals (word-aligned, null-terminated) before the final zero-padding to 8K. Bank layout becomes: `[function code][trampoline data][code-page literals][zero-padding]`.
- [x] **Address resolution.** For code-page literals, resolve `$lit$<hash>` to `bankBaseAddress(bankId) + offsetInBank` (in the `0xA000-0xBFFF` range) instead of `DATA_BASE_ADDRESS + dataOffset`. The existing `PatchKind.ABSOLUTE` mechanism handles this without changes.
- [x] **Fallback for edge cases:**
  - Literal referenced from >1 function in different banks → data section (conservative; avoids replication or circular dependency during bank fitting).
  - Literal referenced from >1 function in same bank → data section for now. Future: emit once in that bank.
  - Bank overflow after adding literals → fall back affected literals to data section.
  - Literal referenced by a global initializer `char* p = "..."` → data section (global init expects address in data space).
  - Literal inlined into `char[]` global initializer → already in the global's data bytes, not in the literal pool at all. No change needed.
- [x] **Update dumper.** `Tms9900ModuleDumper` annotates each string literal with its placement (code bank vs data section) and bank ID.

**Files to modify:**
  - `Tms9900CodeGenerator.java` — literal ownership tracking, classification, bank size accounting, emission, address mapping.
  - `Tms9900ModuleDumper.java` — placement annotation.

**No front-end changes** (lexer/parser/AST/sema/IR) — all inference happens in the backend.

#### Phase 14b: Allow function-local pattern data (follow-up)

- [x] **Parser:** `parseInitializer()` already handles `pattern` keyword in all contexts (global and local) — no restrictions.
- [x] **Semantic analyzer:** `analyzeInitializer()` already handles `PatternInitializer` for all variable declarations — only checks array type.
- [x] **IR/Codegen:** For a local `char sprite[8] = pattern { ... }`, the pattern data is emitted in the code bank and the variable is treated as an address-constant pointing into the bank (same mechanism as Phase 14a string literals).
  - Added `codePagePatternEncoded` / `codePagePatternOwner` maps tracking pattern data.
  - Added `patternLocalNames` set in `FunctionEmitter` to identify read-only pattern locals.
  - `emitStatement()` / `emitForInitializer()` handle `PatternInitializerIr` by registering the data for code-bank emission (no stack allocation or init code).
  - `emitReferenceAddress()` emits `LI R1, $pat$<name>` instead of `R9+offset` for pattern locals.
  - `storeLValue()` / `emitAssignment()` reject writes to pattern locals with a clear error.
  - Pattern data is included in bank size accounting during `assignBanks()`.
  - Pattern bytes are emitted at end of bank (after code-page literals) alongside Phase 14a string literals.
  - All 258 tests pass + 3 new PatternLocalTest tests.

#### Phase 14c: `const` keyword (future)

- [ ] **Lexer:** Add `CONST` token type, recognize `const` keyword.
- [ ] **Parser:** Handle `const` as a type qualifier before the base type.
- [ ] **AST/Sema:** Add const flag to type representation. Reject assignment to const-qualified LHS.
- [ ] **IR:** Pass const qualifier through to `GlobalIr` and `IrType`.
- [ ] **Codegen:** For file-scope `const` globals, keep in data section (semantic checking only). For function-local `const` arrays, apply code-page placement using the same mechanism as Phase 14a.
- [ ] **File-scope const strategy:** For now, `const` at file scope stays in the data section. The benefit is semantic (prevent writes at compile time). A future phase could place file-scope `const` in a dedicated rodata SAMS page or replicate into referencing banks, but cross-bank reference handling (error vs replication) needs design before implementation.

#### Design Summary

| Aspect | Phase 14a | Phase 14b | Phase 14c |
|--------|-----------|-----------|-----------|
| Detection | Inference (string literals) | Inference (pattern data) | Explicit `const` keyword |
| Scope | Function-local only | Function-local only | All scopes |
| Placement | End of code bank | End of code bank | Function-local: code bank; file-scope: data section |
| Addressing | `LI Rn, 0xA000+offset` | `LI Rn, 0xA000+offset` | Same |
| Multi-bank fallback | Data section | Data section | Data section |
| Needs front-end changes | No | Parser only | Lexer, parser, sema, IR |

### Phase 15: compact executables

- [ ] when packing executables, they shouldn't need to be all padded to 12k minimum. Consult the implementation in FCMD for the SAMS based loader, and determine how we can adjust the size. Consider changes to the loader if that would help. Some programs may have no data, as they only use constants and stack with no global variables. In those cases, I wouldn't expect to see anything bigger than 8k. And if there is no data section, I would and the code pages are smaller than 8k, I would expect the loader can handle smaller files. 

### Phase 16: FAIL-Inspired Codegen Refinements

Analysis of `build/examples/FAIL.dump` revealed remaining local optimization opportunities in the TMS9900 backend for register-parameter leaf functions:

- [x] **Register-shuffle elimination for subtraction/comparison.** `S R1,R2` computes `R2 - R1` (dst - src). When function arguments arrive in R1/R2 and the expression is `x - y`, the backend currently shuffles through R4/R5 scratch registers instead of selecting `S R2,R1` directly. Fix: in `emitBinary`, the direct-register path for `-` now loads left operand to `REG_RESULT` (R1) and right operand to `REG_WORK` (R2), then emits `S R2,R1` — no trailing `MOV R2,R1`. Combined with the refined `exitLiveRegisters` in the peephole optimizer (only R1,R9-R15 are live at exit, allowing DSE to remove dead prologue MOVs to scratch registers), all 5 wasteful MOVs are eliminated per subtraction in register-allocated leaf functions. Saves 10 bytes vs the original 26-byte `func` in `examples/fail.xfc`. All 272 unit tests pass. All examples verified under emulation.

- [x] **Leaf frame elimination for all-register parameters.** `hasFrame()` (`Tms9900CodeGenerator.java:2605`) now returns false when a leaf function has all-register-allocated parameters, no locals, no page save, and no callee-saved register usage. The prologue early-return path emits register-allocated parameter moves (incoming→scratch) but skips the AI stack allocation, R9 save/restore, and frame pointer setup. Combined with peephole copy propagation + DSE, the entire function body reduces to just the computation and return — e.g., `func` in `examples/fail.xfc` is now `S R2,R1; B *R11` (4 bytes, down from 26). Saved 10 bytes in LANGTEST bank0 (7584→7574).

- [x] **Peephole R2: Identity swap elimination.** `MOV Ra,Rb; MOV Rb,Ra` → both instructions eliminated. R2 runs before copy propagation in `optimizeBlock()`, detecting adjacent register-to-register MOV pairs where the source of one equals the destination of the other and vice versa. This catches the swap pattern before copy propagation would partially handle it through self-move elimination. The swap is always dead: the second MOV reads Rb after the first has already overwritten it, so both registers end up with Ra's original value — neither MOV produces a useful result.

- [ ] **Peephole R5: Jump-to-jump chain collapsing.** `JMP L1; ... L1: JMP L2` → rewrite all references to L1 as references to L2, then eliminate L1's JMP if no other references remain. Implement as a post-rewrite pass over the decoded instruction list that chases unconditional jumps to their final target. Also handles `JMP L1; ... L1: B @L2` and similar chains. See `internal-docs/peephole-optimizer.md` R5 design.

- [x] **Peephole R6: Stack adjustment folding.** Adjacent `AI R10,-N; AI R10,+M` → single `AI R10,N-M` (or eliminate both when net is zero). Activates the existing `applyStackAdjustFolding()` in `PeepholeOptimizer`, rewritten to scan past removed instructions so it catches pairs created by other optimization passes (copy propagation, dead-MOV elimination, DSE) that remove instructions between two stack adjustments. The safety check ensures no intervening non-removed instruction reads/writes R10 or is a label target. Four new tests: net non-zero fold, net zero elimination, R10-use blocking, and skip-over-removed-instruction folding.

### Phase 17: Language Server And VS Code Integration

The compiler should also be able to run as a Language Server Protocol server for editor integrations, starting with the existing VS Code extension. See `internal-docs/lsp.md` for implementation design and `docs/vscode.md` for user-facing setup and behavior.

- [x] Add `expanse --lsp` as a CLI mode switch that starts a stdio Language Server Protocol server.
- [x] In LSP mode, do not require `--output`, do not emit binaries, do not write dumps, and do not print the banner or compile summaries to stdout.
- [x] Keep stdout reserved for LSP `Content-Length` framed JSON-RPC messages; send logs and unexpected server errors to stderr only.
- [x] Add a reusable language-service layer that validates in-memory `.xfc` documents without invoking packing or TIFILES output.
- [x] Reuse the existing lexer, parser, semantic analyzer, API registry, builtin function signatures, and builtin enum constants for editor features.
- [x] Publish diagnostics for `textDocument/didOpen`, `textDocument/didChange`, `textDocument/didSave`, and clear diagnostics for `textDocument/didClose`.
- [x] Map `LexerException`, `ParserException`, `SemanticException`, and `CompilerDiagnosticException` to LSP diagnostics using existing `SourceLocation` data.
- [x] Ship the first diagnostic implementation as fail-fast, reporting the first frontend/backend diagnostic produced by the current compiler pipeline.
- [x] Add completion support for language keywords, builtin types, compiler built-ins, Force Command API functions, and predefined constants.
- [x] Add hover support for Force Command API signatures and builtin function signatures.
- [x] Add protocol support for `initialize`, `initialized`, `shutdown`, `exit`, text synchronization, completion, and hover.
- [x] Add tests for CLI `--lsp` mode, diagnostic conversion, initialize response, document diagnostics, and completion items.
- [x] Wire `editors/vscode/` to start the compiler with `--lsp` through `vscode-languageclient` while preserving existing syntax highlighting, snippets, and language configuration.
- [x] Add VS Code settings for the compiler executable path and optional server trace/log behavior.
- [x] Document the initial limitations: one diagnostic at a time, no local-symbol go-to-definition yet, and local-variable/type hover deferred until a semantic index exists.

#### LSP Work — Phase 18 (Semantic Index)

- [x] Add a semantic index (`SemanticIndex`) that records declarations (functions, globals, locals, parameters, typedefs, enum constants, aggregates, aggregate members), references (identifier uses resolved to declaration names), and scopes (offset-based with brace-matched extents). Built by walking the analyzed `TranslationUnit` post-analysis without modifying `SemanticAnalyzer` internals.
- [x] Use the semantic index for local-symbol completion: `ExpanseLanguageService.completions(text, line, character)` merges static completions with scope-aware declarations visible at the cursor position.
- [x] Add hover for user-defined symbols: the language service checks the semantic index (by name, then by position) after the static hover map, showing fenced type descriptions for user functions, variables, parameters, typedefs, and enum constants.
- [x] Add go-to-definition: `textDocument/definition` handler resolves the identifier at the cursor position to its declaration via the reference index.
- [x] Add document symbols: `textDocument/documentSymbol` handler returns functions, globals, aggregates, typedefs, and enum constants from the declaration index.
- [x] Wire new capabilities (`definitionProvider`, `documentSymbolProvider`) in the LSP initialize response.

#### Future LSP Work

- [x] Add parser recovery and diagnostic accumulation: `Parser.parseWithRecovery(tokens, errors)` uses panic-mode recovery at both declaration and statement levels; `ExpanseLanguageService.diagnostics()` accumulates lexer, parser (multiple), and semantic analyzer errors into one diagnostic list.
- [x] Add find-references: `SemanticIndex.referencesTo(name)` returns all indexed references; `textDocument/references` handler resolves cursor position to declaration name, returns locations including the declaration site when `context.includeDeclaration` is true.
- [x] Add rename support: `SemanticIndex.renameLocations(name)` returns declaration + reference ranges; `SemanticIndex.canRename(position)` returns `RenameInfo` (name + range) for prepareRename; `textDocument/rename` returns `WorkspaceEdit` with `TextEdit` per location; `prepareProvider: true` advertised in capabilities.
- [ ] Add incremental text sync (`change: 2`) for better performance on large files.

## Confirmed Decisions

- The compiler itself should be written in Java.
- The project should use Gradle with the Groovy DSL.
- Version 1 should target a minimal C subset.
- Version 1 should emit a directly loadable FIAD/TIFILES PROGRAM file.
- Version 1 may assume SAMS is present.
- The compiler should target native TMS9900 machine code, not a VM bytecode.
- The project should not depend on a bundled runtime or interpreter.
- The compiler should emit machine code itself in Java rather than requiring an external TI assembler or linker at end-user compile time.
- `ModuleIr` should remain the machine-neutral handoff between the front end and the native backend.
- Treat `execplan-compiler.md` as the living plan, decision log, and change log for the project.

## Current Status

- Repository bootstrap is complete.
- Gradle Groovy build files and Gradle wrapper are present.
- Java 17 and Gradle are installed locally through SDKMAN on this machine.
- Language grammar and architecture documentation exist under `docs/`.
- The lexer is implemented for the version 1 token set and covered by focused unit tests.
- The parser is implemented for the current version 1 subset and covered by focused unit tests.
- The semantic analyzer is implemented for symbol resolution, scoping, basic type checking, and control-flow validation.
- The compiler-oriented IR and AST-to-IR lowering are implemented and covered by focused unit tests.
- The main compile pipeline, packer integration, and CLI now use the native TMS9900 backend.
- The retired bytecode package and its tests have been removed from the active codebase.
- `docs/bytecode-spec.md` and the TI runtime assets have been removed as part of the native-code pivot.
- `docs/architecture.md` now describes the direct TMS9900 code-generation architecture.
- `docs/tms9900-abi.md` now records the native ABI baseline, including register-save policy, frame layout, startup wrapper preservation, `R10` as stack pointer, `R1-R7` internal argument passing, and `R1` 16-bit return values. `R12-R15` are documented as callee-saved registers — GCC preserves them across FC API dispatch, and the compiler saves/restores them in prologue/epilogue when used.
- The native backend now supports indexed array access, pointer arithmetic, `*`, `/`, `%`, logical `&&` and `||`, compound assignments, and non-scalar global initializers for arrays and `char` strings.
- `examples/langtest.xfc` replaces the 29 ad-hoc example files with a comprehensive 76-test language feature suite. Each test prints a test number and title, with PASS/FAIL state. Tests cover arithmetic, comparisons, logical operators (including short-circuit), precedence, inc/dec, compound assignment, if/else/else-if, while/for loops, break/continue, nested loops, arrays, pointers, sizeof, casts, char, function calls, globals, and locals.
- Per-API-section test files: `examples/str.xfc` (30 string API tests), `examples/sams.xfc` (5 SAMS memory API tests), `examples/term.xfc` (7 terminal/display API tests).
- Golden validation tests cover FC header structure, TIFILES metadata, startup stub register discipline, main prologue/epilogue, control flow branching, logical short-circuit operators, external call register preservation, and global data initializers.
- Phase 5 is complete. SAMS-aware native layout is the default output mode. The compiler produces SAMS-native executables with banked code in 8K banks at `0xA000-0xBFFF` and data at `0xC000+`. Cross-bank calls use the FC SAMS trampoline (`>2004`). Forced function-to-bank assignment via `--bank <function>:<bankId>` CLI flag enables testing of cross-bank trampolines. Functions exceeding 8 KB are automatically split at instruction boundaries into continuation pieces that span multiple banks, linked by `LI R9, <cont>; B *R9`. Added `--not-screen-safe` CLI flag to control the screen-safe header word (default `0xFCFC` = screen-safe; `--not-screen-safe` writes `0x0000`).
- `++`/`--` (pre/post increment and decrement) are now implemented across the full pipeline: lexer, parser, AST, sema, IR, and TMS9900 code generation. Prefix uses `UnaryIr` (existing node), postfix uses a new `PostfixIr` node. The backend emits `INC`/`DEC` instructions and handles postfix value preservation via stack save/restore.
- `struct`/`union` definitions and member access are now implemented across the full pipeline. The parser accepts file-scope aggregate definitions, `.` and `->`, aggregate-typed locals/globals, and typed heap handles via `handle<struct Name>` / `handle<union Name>`. Semantic analysis validates aggregate references and member names, allows member access through aggregate lvalues, pointers, and typed handles, and still rejects aggregate pass/return-by-value. `ModuleIr` now carries aggregate definitions and member-access expressions, and the TMS9900 backend computes aggregate size, alignment, and member offsets for pointer and handle-based field access.
- `switch`/`case`/`default` are now implemented across the full pipeline. The lexer recognizes the new keywords and `:` labels, the parser builds `SwitchStatement`/`CaseStatement`/`DefaultStatement`, semantic analysis validates numeric switch expressions, integer constant case values, duplicate-case/default errors, and `break` inside switches, `ModuleIr` carries lowered `SwitchIr`/`CaseIr`/`DefaultIr`, and the TMS9900 backend emits compare-and-branch dispatch plus labeled fall-through blocks.
- Automatic function splitting across SAMS banks: single functions exceeding 8 KB are split at instruction boundaries into continuation pieces, each in a separate bank, entered via `BL @<cont_name>` through the existing SAMS trampoline mechanism.
- Fixed a comparison operator bug in `Tms9900CodeGenerator.emitBinaryOperation`: the `<`, `<=`, `>`, `>=` dispatch entries used the wrong TMS9900 branch mnemonics. Because `C R1,R2` computes `right - left` (R1=right, R2=left from `emitBinary`), `JLT` tests `right < left`, but `<` needs `left < right`. Fixed by swapping to the correct opposite condition: `<` → `JGT`, `<=` → `JHE`, `>` → `JLT`, `>=` → `JLE`.
- Phase 10 is complete. Seven `vdp_*` built-in VDP functions emit inline TMS9900 sequences. CRU built-ins renamed to `cru_*` to follow the FC API naming convention. All kscan.h constants are available as built-in enum constants. All 243 tests pass.
- Phase 12 registerized expression/call lowering is implemented for safe scalar call arguments and simple binary operands. Peephole removals now compact instruction streams instead of leaving `JMP $+2` placeholders.
- Phase 14a is complete. Function-local string literals referenced by a single function are inferred as code-page data and placed in the function's code bank at `0xA000-0xBFFF` instead of the data section at `0xC000+`. Literals shared across functions or referenced by global initializers stay in the data section.
- Code-page literal escape fix: a literal stays in its owner's code bank only if every use is a direct argument to an external (FC API) call. A literal used anywhere else (passed to an Expanse function, stored in a variable, returned, or used as a function-pointer argument) is placed in the data section, which is mapped from every bank. Previously `draw_message("...")` in one bank could receive a pointer into another bank's code page, which read the wrong bytes after a bank switch.
- Phase 14b is complete. Function-local `pattern` initializers emit their data in the code bank (same mechanism as Phase 14a). Pattern locals are read-only at compile time — writes are rejected. The front-end (parser, sema, IR) already supported pattern initializers in all contexts; only the code generator needed changes. All 261 tests pass.
- Phase 17 language-server support is implemented. `expanse --lsp` runs a stdio LSP server with document diagnostics, API/builtin completions, and signature hover. The VS Code extension starts the server through `vscode-languageclient` and exposes `expanse.server.path` / `expanse.server.trace` settings.
- `@gpu` F18A GPU functions are implemented end to end: `@gpu` bodies are assembled as F18A GPU assembly (`GpuBlobBuilder`) into one position-independent blob with an auto dispatcher at offset 0, linked through the extended FC header (`>FC03` magic + `FCH_EXT`) that `fcmd`'s loader stages into GRAM. CPU wrappers call `f18a_gpu_call` (FC API 208) via the SAMS trampoline and return the GPU status byte. `examples/gpu.xfc` demonstrates mailbox argument passing, result reporting, and GPU-callable BLKCPY (`BL @>4014`).

## Working Agreement

- Keep this document current as the implementation changes.
- Record architecture and process decisions in the decision log before or alongside code changes that depend on them.
- Record notable repository changes in the change log with a short explanation of why each change was made.
- Prefer the smallest native backend design that can produce verifiable executable images before expanding language or memory-model scope.

## Decision Log

### 2026-06-25

- **The compiler will own its language server.** `expanse --lsp` will start a stdio Language Server Protocol server from the same executable as the batch compiler. This keeps VS Code and other editors aligned with the actual compiler frontend and Force Command API metadata.
- **LSP mode must be protocol-clean.** When running as a language server, stdout is reserved exclusively for LSP JSON-RPC frames. The compiler must skip the banner, compile summaries, binary output, and dump output. Diagnostics and responses are sent through LSP; incidental logs go to stderr.
- **The first language-server feature set is diagnostics, completions, and hover.** Diagnostics reuse existing source locations from lexer/parser/sema/compiler diagnostic exceptions. Completion and hover initially come from keywords, builtin types, Force Command API metadata, compiler built-ins, and builtin constants. Local-symbol navigation and richer hover require a semantic index and are deferred.
- **Fail-fast diagnostics are acceptable for the first implementation.** The current frontend throws on the first lexer/parser/sema error. The LSP should publish that single diagnostic first, then improve later through parser recovery or diagnostic accumulation.

### 2026-06-20

- **Pattern initializer uses raw source scanning in the parser.** The `pattern { ... }` block is parsed by reading the source text directly (character by character) between the braces, not via the token stream. This avoids the lexer tokenizing each `.` as a separate `SYMBOL` token and each sequence of `X` characters as an `IDENTIFIER` token. The pattern content is validated at parse time and pre-computed into a `byte[]` that flows through the pipeline as `PatternInitializer` → `PatternInitializerIr`.

- **Quadrant ordering: Q1, Q3, Q2, Q4 (column-major).** For 16-wide high-res sprites, the 16×16 visual grid maps to the byte array in column-major quadrant order: top-left (bytes 0–7), bottom-left (bytes 8–15), top-right (bytes 16–23), bottom-right (bytes 24–31). This matches the TI-99/4A high-resolution sprite pattern format and is what the example mouse pointer data requires.

### 2026-06-18

- `build/examples/LANGTEST.dump` shows the largest remaining code-size opportunity is temporary stack materialization, not local-variable allocation alone: 440 `DECT R10`, 456 stack push stores, 471 stack pop loads, and 121 `check_eq` call sites where arguments are pushed then immediately popped into `R1-R3`. Prioritize registerized expression/call lowering before a broad local-only graph-coloring allocator.

### 2026-05-04

- Replace the bytecode-plus-runtime architecture with direct TMS9900 machine-code generation.
- Remove the bundled TI interpreter/runtime from the repository and stop treating it as part of the product architecture.
- Keep the front end target-independent through semantic analysis and `ModuleIr`, then introduce a TMS9900-specific backend after that boundary.
- Have the compiler own startup code, frame layout, machine-code emission, relocation handling, and final executable layout.
- Use native 16-bit CPU addresses for version 1 pointers instead of a VM logical-pointer model.
- Defer far-pointer semantics and SAMS-paged data access until after the first native backend is working.
- Bind Force Command APIs as native external calls using compiler-side metadata derived from `fc_api_signatures.txt`.
- Keep source-level entry as `main`, but make the executable entry point a compiler-emitted startup stub that prepares the process state and then calls `main`.
- Match the existing FC/GCC native call baseline by treating `R10` as the stack pointer, `R1-R7` as the primary argument registers, and `R1` as the version 1 scalar return register.
- Keep version 1 integer semantics intentionally 16-bit and defer 32-bit integer support to a later backend pass.
- Plan eventual floating-point support around the high-speed ROM routines already available through Force Command.
- Prefer a simple backend with fixed register/workspace conventions and stack-based spills over a full register allocator in version 1.
- Bring up native code generation in a flat executable first if that shortens time to first runnable program, then add SAMS-aware banked text layout without changing the source language.

### 2026-04-18

- Use Java for the host compiler so the toolchain stays portable across development environments.
- Use Gradle with the Groovy DSL for the Java project definition to keep the initial bootstrap simple.
- Target a minimal C-like language subset for version 1 instead of broader C compatibility.
- Emit a directly loadable FIAD/TIFILES PROGRAM file in version 1 rather than requiring an external packer.
- Use SDKMAN-managed Java and Gradle locally, but also commit the Gradle wrapper so builds remain reproducible without relying on host setup.
- Scaffold the Java source tree around the planned host pipeline: CLI, lexer, parser, AST, semantic analysis, IR, backend, API metadata, executable packing, and TIFILES writing.
- Keep the version 1 lexer intentionally simple: skip whitespace and comments, preserve raw lexeme text, and classify punctuation/operators under a generic `SYMBOL` token type.
- Have lexer failures throw a lexer-specific exception for now instead of introducing a broader diagnostics pipeline before the parser exists.
- Use a recursive-descent parser over the current lexer token stream, with dedicated AST nodes for declarations, statements, expressions, and initializers.
- Preserve declarator-list commas by parsing scalar initializers with assignment-expression precedence instead of full comma-expression parsing in `=` initializers.
- Make semantic analysis a distinct phase before IR generation, responsible for symbol collection, scope checking, control-flow validation, lvalue checks, and a minimal compatibility model for numeric and pointer types.
- Keep the first semantic type system intentionally small: base type name, pointer depth, and array extents are enough for current parser output and IR planning.
- Keep the first IR structured rather than flattening directly into target instructions too early, so semantic validation and backend work stay decoupled.

## Change Log

### 2026-12-18

  - **Added `@gpu` F18A GPU function support (plan: `execplan-gpublobs.md`).** A
    `@gpu` function body is F18A GPU assembly (TMS9900-family dialect, `;`
    comments). All `@gpu` bodies are assembled into one position-independent
    GPU blob, linked through the extended FC header that `fcmd`'s loader
    already supports, and dispatched at run time by the F18A GPU mailbox
    protocol. Front end: parser recognizes `@gpu` (exclusive with `@asm` /
    `@bank`, function-definitions only, no duplicates); sema skips body
    analysis and validates the GPU contract (scalar `int`/`char`/`bool`
    params ≤ 6, non-pointer `int`/`void` return); `GpuCall` / `F18aGpuInfo`
    struct defs and the `f18a_gpu_call` import are available.

    Backend: new `GpuBlobBuilder` assembles the blob — dispatcher prologue
    (`LI R15,>47FE`; blob base `>3F1E/1F` → `R14`; `CLR R3` + `MOVB @>3F01`
    so `CI R3,n<<8` is exact), per-function ID = declaration order, auto
    epilogue (`done=>FF`, `IDLE`, status left for the host), blob-relative
    `@offset(R14)` rewrites for label branches/absolute symbol patches,
    long-branch expansion, ≤ 256 functions, ≤ 1732 bytes. CPU wrappers
    build a 26-byte `GpuCall` struct on a standard non-leaf frame (caller
    R9/R13/R11 saved), zero it, fill func id + args from R1..R6, and call
    `f18a_gpu_call` (FC API 208) through the SAMS trampoline, returning
    its status in R1. `Tms9900Module` carries the blob (11th record
    component); bank-0 base/limits shift by the header size (8 legacy,
    12 extended); dumper gains a GPU blob section.

    Packer: `ExecutablePacker` now writes the extended header
    (`>FC03` magic, `FCH_EXT` flag, blob block + length words) and appends
    the 256-byte-padded blob after the CPU image; `--raw` output includes
    the blob automatically (only the TIFILES wrapper differs).

    Also: LSP validates `@gpu` bodies (syntax-only, empty param aliases);
    `examples/gpu.xfc` added (mailbox add + result reporting, GPU-callable
    BLKCPY via `BL @>4014`); docs updated (grammar, AGENTS.md). Known
    v1 limitation: result-mailbox values are read by `f18a_gpu_call` into
    the call struct but not yet surfaced to Expanse callers — wrappers
    return the status byte only.

  - **`@gpu` review fixes (plan: `execplan-gpublobs.md`, Outcome section).**
    The packer pads the CPU image including the 12-byte header before placing
    the GPU blob, and rejects blobs over the loader limit. Body labels are
    scoped per routine (`gpu_add.loop`); dispatcher labels stay global. `--dump`
    prints a blob-relative GPU disassembly through a `GpuListing` module
    component. LSP offers `gpu` completion and validates `@gpu` bodies.
    `examples/gpu.xfc` fixes the BLKCPY flag collision (`>3F01` must be zero
    for copy) and verifies its results on-target in js99er.
  - **`@gpu` enforces the F18A instruction set.** Bodies assemble with an F18A
    dialect of `AsmTextParser`: `RET`, `CALL`, `PUSH`, `POP`, `SLC`, and `PIX`
    (= `XOP`) are added. Rejected in `@gpu`, because the F18A lacks or changes
    them: `BLWP`, `LWPI`, `STWP`, `LIMI`, `RTWP`, `LDCR`, `STCR`, `CKON`, `CKOF`
    (ignored by the PICO9918). `CKON` and `CKOF` are also rejected in `@asm`
    bodies and removed from the TMS9900 encoder, since they have no use on the
    TI-99/4A CPU. Rules and
    encodings were checked against the PICO9918 Programmer's Reference and
    xdt99's `xas99 -18` table. `@asm` rejects the GPU-only mnemonics. The
    example's `gpu_shift2x` routine exercises `CALL`/`RET`/`SLC` and passes
    on-target.

### 2026-12-05

  - **Fixed local char-array initialization from string literals.** A local
    declaration like `char src[7] = "abcdef";` was lowered through the generic
    scalar-initializer path, which stored the string literal's *address* in the
    first word of the array instead of copying its characters. Code that then
    used the array (for example `str_ncopy(buf, src, 3)` or `str_token(text, ',')`)
    read address bytes rather than text, producing wrong results and, for the
    tokenizer functions, out-of-bounds scans that corrupted memory. The code
    generator now emits byte stores (`LI` + `MOVB`) for each character plus the
    NUL terminator, zero-filling any remaining array storage. The byte is placed
    in the high byte of the register because TMS9900 `MOVB` transfers the high
    byte.

    While validating this, found and fixed a related latent bug: `emitStoreToFrame`
    stored `char` values with a bare `MOVB` without the `SWPB` pair required to
    move the low-byte value into the high byte. Char locals and frame-stored char
    parameters in non-leaf functions therefore stored zeros. It now emits the
    standard `SWPB`/`MOVB`/`SWPB` store sequence used by `emitStoreToAddress`.

    Added `Tms9900CodeGeneratorTest.localCharArrayInitializedByStringLiteralCopiesBytes`
    and `localCharAssignmentStoresHighByteInFrame`. This fixes the `STRTEST` FC API
    test failures.

  - **Fixed undersized string buffers in two ported FC API tests.** `strtest`
    declared `char text[17] = "alpha,beta,,gamma";`, but the literal is 17
    characters and needs 18 bytes to include the NUL, so the final `gamma` token
    ran into the following local array. The original C uses `char text[]`; Expanse
    does not yet support an unsized array bound, so the port now uses `text[18]`.
    `vartest` had the same issue with `char name[10] = "ZZAPITEST9";` (now
    `name[11]`).

  - **Fixed function entry offsets when long branches are expanded.** Functions
    containing a branch whose target is out of range for a one-word relative
    branch are expanded during finalization (a `JMP` grows by one word, a
    conditional grows by two). Function entry offsets were computed from the
    pre-expansion size, so every function after an expanded branch in the same
    bank got an entry address that was too small. `DSRCAT` hit this: the header
    jumped to the final `B *R11` of the previous function, which returned
    immediately with garbage in R1 (`error result: 9325`) and never ran `main`.
    `byteLength()` now accounts for the same expansion that `finalize()`
    performs, via a shared `collectLongBranchFixups()` helper.

    Added `Tms9900CodeGeneratorTest.longBranchExpansionKeepsSubsequentEntryOffsetsAccurate`.

  - **Fixed FC callback adapters.** Callback adapter stubs (used when passing a
    function to an FC API `funcptr<...>` parameter, e.g. `dsr_catalog` or
    `term_set_identify_hook`) reserved only 64 bytes, but the generated stub is
    102 bytes. The stub was truncated before its mapper-restore/return sequence,
    so the first callback fell into the next adapter and the program hung. The
    adapter also clobbered R1 while saving the SAMS page registers, losing the
    callback's incoming argument (for `dsr_catalog` this passed a page number
    instead of the `VolInfo*`/`DirEntry*`).

    Adapter slots are now 128 bytes and the generator rejects a stub that does
    not fit. The incoming R1 argument is saved on the stack and restored just
    before the callback is invoked. The computed SAMS page is shifted into the
    high byte (`SWPB`) before writing the mapper, matching `stramp.asm` and the
    hardware layout. Added
    `Tms9900CodeGeneratorTest.callbackAdaptersPreserveArgumentAndReturn`.

  - **Fixed relative branch displacements across long-branch expansions.**
    When `finalize()` expanded an out-of-range branch it inserted extra words
    and shifted subsequent instructions/labels, but other relative branches that
    crossed the expansion kept their pre-expansion displacement. In
    `name_equals()` the loop-exit `JEQ L1` jumped into the middle of an expanded
    `B @L0`, skipping the compare setup so `name[i]` was read from address `i`
    (ROM byte `>E0`). This produced the layout-sensitive wrong results and hangs
    observed in DSRCAT. `finalize()` now recomputes every non-expanded relative
    branch from the post-expansion positions.

    Added
    `Tms9900CodeGeneratorTest.relativeBranchesCrossingLongBranchExpansionTargetLabels`.
    The original `name_equals()`-based DSRCAT test is restored and passes 7/7 in
    the JS99'er emulator, including the callback API checks.

  - **Fixed expanded-branch target addresses.** A related bug surfaced in
    `SYSTEST`: when a conditional branch was expanded to `inverted-Jcc` + `B
    @target`, the `B @` target used the pre-expansion label offset. In
    `test_hex_from_uint`, `JLT/JEQ L2` targeted `A8C8` instead of the shifted
    `A8D2`, producing an infinite loop. Expanded branch targets now use the
    post-expansion label position. Finalized instruction metadata also includes
    the inserted `B @` words, so dumps/disassemblers show the full expansion.

    Added
    `Tms9900CodeGeneratorTest.expandedBranchTargetsPointToLabelsAfterExpansion`.
    `SYSTEST` now passes 36/0 in the JS99'er emulator.

### 2026-12-04

  - **Force Command API re-synced with `../fcmd`.** Added `f18a_gpu_call`
    (ordinal 208) and the `GpuCall` pre-defined struct
    (`func`, `status`, `arg[6]`, `result[6]`). The compiler now accepts
    `struct GpuCall*` arguments and the `arg`/`result` arrays in semantic
    analysis and IR lowering.

    **API changes matched:**
    - Added `VDP_PICO9918` (`0xF198`). PICO9918 is F18A-compatible but reports
      its own type; examples now test both identities.
    - Added `VDP_SCREENMODE_TEXT80X48` (4) and `VDP_SCREENMODE_TEXT80X60` (5).
    - Added report-only `GFX_MODE_F18A_TEXT80X24` (14),
      `GFX_MODE_F18A_TEXT80X48` (15), and `GFX_MODE_F18A_TEXT80X60` (16).
    - Reduced `F18A_GPU_VECTOR` to `F18A_GPU_BLKCPY`; the catalog vectors
      (`FONTLD`, `GETINF`, `GETIDX`, `BLOBLD`) are no longer part of the FC
      GPU base.
    - Added `SystemInformation.vdp_type`.
    - Documented the new `>FC01` base magic, the `>4006` host BLKCPY entry,
      and the compiled-routine mailbox used by `f18a_gpu_call`.
    - Restored `void*` for `list_init` (`addr`, `ceiling`) and `tui_init`
      (`pool`) instead of the earlier `char*` workaround. Expanse accepts
      `void*` for object pointers, so `char` buffers and SAMS handles can be
      passed without inventing `int*` or function-pointer mappings. Fixed
      casts to `void*` (e.g. `(void*)0`) while keeping plain `(void)` casts an
      error.

    **Behavior notes synced:** documented `term_gets`' new `limit` semantics
    (maximum content length; buffer needs `limit + 1` bytes), and updated the
    mouse/TUI notes for PICO9918 40/80-column text rendering and the 48/60-row
    character-cell height.

    **Docs/examples/tests:** rewrote `docs/fc-api/f18a-gpu.md`, updated the
    graphics, terminal, mouse, TUI, VDP, system-info, data-type, and API index
    pages, extended `examples/fcapi/f18agpu.xfc` and `examples/fcapi/sysinfo.xfc`,
    and adjusted API/sema tests. The example suite now references all 209
    supported API names.

### 2026-11-07

  - **Force Command example suite ported to Expanse.** Added `examples/fcapi/`,
    one self-contained Expanse program per SDK example under
    `../fcmd/example/gcc` (47 ports plus an `f18agpu` companion). Together they
    reference all 208 supported FC API names. `FcApiCoverageTest` reads
    `fc_api_signatures.txt` and fails the normal test run if coverage regresses.

    **Compiler fixes found while porting:**
    - `looksLikeCast()` now accepts `(struct Name*)` / `(union Name*)` casts
      (the old offset handling rejected them).
    - String literals used in `case`/`default` bodies and in `switch`
      expressions are now collected by the literal scanner, so
      `case 1: return "text";` no longer fails with `Unknown symbol $lit$...`.
    - Pointer-vs-integer comparisons are accepted, allowing the common
      `if (ptr == 0)` null check.
    - The predefined `struct ListEntry` now has its flexible `data` member, so
      `list_get()` results can be inspected.
    - `list_init` and `tui_init` take `char*` instead of `void*` (temporary;
      restored to `void*` on 2026-12-04).

    **Build/docs:** recursive example discovery, `FCAPI_*` output names,
    `examples/fcapi/README.md`, coverage notes in `docs/force-command-api.md`,
    and parser/sema/backend regression tests.

### 2026-11-06

  - **F18A GPU API added.** Synced `fc_api_signatures.txt` with the four new
    `../fcmd` entries at ordinals 204-207 (`f18a_gpu_copy`, `f18a_gpu_exec`,
    `f18a_gpu_fill`, `f18a_gpu_info`) and wired them through the compiler.

    **Changes:** Added the `F18aGpuInfo` pre-defined struct
    (`version`, `free_addr`, `vector_table`, `user_vector_table`), the
    `GFX_CAP_F18A_GPU` capability bit, and the `F18A_GPU_VECTOR` constants
    (`F18A_GPU_BLKCPY`, `F18A_GPU_FONTLD`, `F18A_GPU_GETINF`,
    `F18A_GPU_GETIDX`, `F18A_GPU_BLOBLD`). Signed `unsigned int` parameters and
    fields use the compiler's 16-bit `int` mapping, matching the existing API
    metadata.

    **Files:** `fc_api_signatures.txt`, `SemanticAnalyzer.java`, `IrLowerer.java`,
    `BuiltinEnumDefinitions.java`, new `docs/fc-api/f18a-gpu.md`,
    `docs/force-command-api.md`, `docs/fc-api/gfx.md`,
    `internal-docs/api-datatypes.md`, tests, and the regenerated VS Code snippets.

  - **Interactive VDP example.** `examples/vdp.xfc` now explains the expected
    screen contents for each visual step and pauses for a key press between
    steps, with a final combined screen and exit prompt so the results can be
    observed before Force Command resets the display.

    **Files:** `examples/vdp.xfc`.

  - **CRU runtime test and codegen corrections.** Reworked
    `examples/cru-runtime.xfc` to use the TMS9901's spare P0/P1 pins (CRU bits
    16/17) for readback tests instead of arbitrary card-space bits, which are
    not guaranteed to be readable. The test now exercises both constant and
    runtime bit addressing plus two-bit `cru_write`/`cru_read` transfers.

    **Fixes:** `cru_test` now branches on JNE so a set bit returns 1 (TB sets
    EQ for a 1 bit), `cru_write`/`cru_read` now load the full constant bit
    address into R12 (LDCR/STCR have no displacement field), the runtime
    `cru_write` path no longer clobbers the caller's R12, and `cru_read`
    clears R1 before STCR so bits outside the transferred field are zero.

    **Files:** `Tms9900CodeGenerator.java`, `Tms9900CodeGeneratorTest.java`,
    `examples/cru-runtime.xfc`, `docs/fc-api/cru.md`.

### 2026-11-05

  - **FC API sync with current `../fcmd`.** Regenerated `fc_api_signatures.txt`
    from `fcsdk/fc_api.h` (204 entries) and updated the compiler bindings.

    **Changes:** Updated API dispatch to write the ordinal to the fixed
    `FC_API_INDEX` word at `>2002` before every call (the current FC ABI no
    longer reads it from `R0`). Added `gfx_ellipse`, `gfx_sprite_color`, and
    `gfx_sprite_pattern_index`; changed `gfx_circle` to five arguments and
    `gfx_copy` to take `struct GfxCopy*`; changed `var_get` to
    `int var_get(char*, char*, int)`; replaced the TUI `handle` types with
    `struct tui_widget*`/`struct tui_window*` and the `struct tui_event*` event
    APIs; added `tui_mouse_enable`/`tui_mouse_disable` and the `MP_*`/`GFX_SCREEN_LOAD_FONT`
    constants. Added the `GfxCopy`, `tui_widget`, `tui_window`, and `tui_event`
    pre-defined structs, removed the obsolete `DisplayInformation` type, and
    taught the type checker to allow object pointers to/from `void*`.

    **Files:** `fc_api_signatures.txt`, `ApiRegistry.java`, `SemanticAnalyzer.java`,
    `IrLowerer.java`, `BuiltinEnumDefinitions.java`, API docs under `docs/fc-api/`,
    examples, tests, and the regenerated VS Code snippets (which now use the
    current unprefixed API names).

### 2026-09-06

  - **Build: `releaseZip` task added.** `./gradlew releaseZip` (also wired into `assemble`) produces `build/distributions/expanse-<version>.zip` containing the `nativeCompile` executable under `bin/`, the Sphinx HTML docs under `docs/`, the example sources plus their built TIFILES executables (no `.dump` files) under `examples/`, and the VS Code extension `.vsix` under `editors/`.

    **Changes:** Added `releaseZip` Zip task to `build.gradle` depending on `nativeCompile`, `compileExamples`, `renderDocs`, and the new `buildVsix` task; added it to `assemble`. Added `vscodeNpmInstall` and `buildVsix` Exec tasks that run `npm install` and `npx vsce package` in `editors/vscode` (with `@vscode/vsce` added to the extension's devDependencies), outputting `build/vsix/expanse-language-<extVersion>.vsix`. Docs no longer include page sources: set `html_show_sourcelink = False` and `html_copy_source = False` in `docs/conf.py`, and the zip excludes `.doctrees`, `.buildinfo`, and `_sources`.

    **Files:** `build.gradle`, `docs/conf.py`, `editors/vscode/package.json`, `editors/vscode/package-lock.json`, `README.md`, `AGENTS.md`.

### 2026-07-18

  - **CLI: `--quiet` option added.** Suppresses banner, output path messages, and function/import summary for automated builds.

    **Changes:** Added `quiet` boolean in `CompilerCli.compile()`, `--quiet` argument parsing case, conditional guards around `Version.printBanner()`, output-path messages, and summary lines.

    **Files:** `CompilerCli.java`, `AGENTS.md`.

### 2026-06-25

  - **Phase 17: executable Language Server Protocol mode implemented.** Added `expanse --lsp`, which starts a stdio LSP server without requiring `--output`, printing the banner, writing binaries, or producing dumps.

    **Changes:** Added `com.jedimatt42.expanse.lsp` with `LanguageServerMain`, `LspServer`, and `ExpanseLanguageService`. The server supports `initialize`, `initialized`, `shutdown`, `exit`, full-document text synchronization, `textDocument/publishDiagnostics`, `textDocument/completion`, and `textDocument/hover`. The language service validates in-memory documents through the existing lexer, parser, and semantic analyzer, maps compiler diagnostics to LSP ranges, and provides completions/hover for keywords, builtin types, compiler built-ins, Force Command API functions, and builtin constants. Added Gson for compact JSON-RPC handling.

    **Tests:** Added LSP language-service tests, protocol initialize/diagnostic tests, and CLI tests proving `--lsp` does not require `--output` or print the banner. Full Gradle test suite passes.

    **Files:** `build.gradle`, `CompilerCli.java`, `src/main/java/com/jedimatt42/expanse/lsp/*`, `src/test/java/com/jedimatt42/expanse/lsp/*`, `CompilerCliTest.java`, docs and plan files.

  - **VS Code extension language-client integration implemented.** Added a TypeScript extension entry point that activates on Expanse documents, starts `expanse --lsp` through `vscode-languageclient`, and restarts the client when `expanse.server.path` or `expanse.server.trace` changes.

    **Changes:** Added `main`, activation events, build scripts, `vscode-languageclient`, TypeScript dev dependencies, contributed settings, `tsconfig.json`, and `src/extension.ts` under `editors/vscode/`. Existing TextMate grammar, snippets, and language configuration remain unchanged.

    **Verification:** `npm install` and `npm run compile` pass in `editors/vscode/`.

### 2026-06-21

  - **Phase 14a: Code-page string literal inference implemented.** Function-local string literals that are referenced by exactly one function (and not referenced by any global initializer) are now placed in the function's code bank instead of the data section at `0xC000+`.

    **Changes (inference-based, no front-end changes):**
    - Added `literalFunctionUsers` and `literalReferencedByGlobalInit` tracking fields to `Tms9900CodeGenerator`.
    - Modified the literal scan chain to record which function references each `StringLiteralIr`, and whether a literal appears in a global initializer.
    - After scanning, literals are classified: code-page candidate iff single-function AND not global-init-referenced.
    - `assignBanks()` now accounts for per-function code-page literal size, preventing bank overflow.
    - Code-page literals are excluded from the data section `LiteralLayout`/`literalBytes`. They are emitted at the end of the bank after function code + trampoline data in a first pass, with `symbolAddresses` set to `bankBaseAddress + offsetInBank` (the `0xA000-0xBFFF` range) before `FunctionBuilder.finalize()` runs.
    - Bank assembly appends literal bytes and adds metadata to `stringLiterals` for the dumper.
    - `Tms9900Module.StringLiteral` extended with `codePageBankId` (-1 = data section, >=0 = code bank).
    - Dumper annotates literals: `(data)` or `bank=N (code)`.
    - Fallback: multi-bank literals and global-init-referenced literals stay in the data section.

    **Test updates:** Three tests updated to account for code-page placement (`stringLiteralsAreEncodedInDataSection` uses global `char*` initializer to force data-section placement; `placesDoubleLiteralsAfterStringLiteralsInData` handles both placements; `generatesNativeEntryCallAndLiteralData` relaxed data section size assertion).

    **Results:** All 258 tests pass, all 14 examples compile. Code-page literals now appear at `0xA000-0xBFFF` addresses in disassembly, annotated by bank in the dump output.

    **Files:** `Tms9900CodeGenerator.java`, `Tms9900Module.java`, `Tms9900ModuleDumper.java`, test files.

  - **Phase 14b: Function-local pattern data implemented.** Local `char a[N] = pattern { ... }` declarations now emit pattern data in the code bank (same Phase 14a mechanism) and treat the variable as an address-constant. Writes to pattern locals are rejected at compile time.

    **Changes:** Extended the Phase 14a mechanism with `codePagePatternEncoded`/`codePagePatternOwner` maps and `patternLocalNames` tracking in `FunctionEmitter`. `emitStatement()` and `emitForInitializer()` handle `PatternInitializerIr` by registering bytes for code-bank emission instead of allocating stack space. `emitReferenceAddress()` emits `LI R1, $pat$<name>` for pattern locals. `storeLValue()` and `emitAssignment()` reject writes with `"Cannot assign to pattern-initialized local (read-only)"`. Pattern data is included in bank size accounting during `assignBanks()` and emitted at end of bank after code-page literals. Three new `PatternLocalTest` tests cover compilation, data-section exclusion, and write rejection.

    **Files:** `Tms9900CodeGenerator.java`, `PatternLocalTest.java` (new test).

  - **Phase 14 plan: Code-page const data.** Replaced the one-line Phase 14 placeholder with a three-sub-phase plan for placing read-only data in code banks:
    - **Phase 14a (immediate):** Infer placement for function-local string literals — no `const` keyword needed. Track literal→function ownership during scanning, classify literals as code-page candidates (single-function, not global-init-referenced), account for literal sizes during bank fitting, emit at end of bank after trampoline data, resolve addresses in the `0xA000-0xBFFF` range. Multi-bank and global-init-referenced literals fall back to the data section.
    - **Phase 14b (follow-up):** Allow `pattern { ... }` initializers in local variable declarations (parser change), emit pattern data in code banks using the same mechanism.
    - **Phase 14c (future):** Add `const` keyword for explicit user control, with file-scope `const` staying in the data section for now.

  - **Phase 13: `pattern` keyword for visual bitmap initializers.** Added a new `pattern` initializer syntax for declaring sprite and character pattern data as ASCII art:

    **Syntax:** `char name[size] = pattern { <rows-of-.and-X> };`

    **Lexer:** Added `"pattern"` to the keyword set.

    **Parser:** When `pattern` is seen after `=` in an initializer, the parser reads raw source content between `{` and `}` to extract visual rows of `.` (0 bit) and `X` (1 bit) characters. Row width is either 8 (1 byte per row) or 16 (2 bytes per row, 32-byte output). Bytes are stored MSB-first.

    **16-wide quadrant ordering:** The 16×16 visual grid is divided into four 8×8 quadrants. Bytes are stored in column-major quadrant order (Q1/top-left, Q3/bottom-left, Q2/top-right, Q4/bottom-right), matching the TI-99/4A high-resolution sprite pattern format.

    **AST/IR/CodeGen:** Added `PatternInitializer` (AST), `PatternInitializerIr` (IR), and handling in the constant folder and code generator's `writeGlobalInitializer`. Pattern data is pre-computed at parse time and emitted as raw bytes in the data section.

    **Files:** `Lexer.java`, `Initializer.java`, `PatternInitializer.java` (new), `Parser.java`, `ModuleIr.java`, `IrLowerer.java`, `SemanticAnalyzer.java`, `Tms9900CodeGenerator.java`

    **Example:** `examples/mouse.xfc` migrated from hex-initialized `normal_pointer_white[32]` and `normal_pointer_black[32]` to the new `pattern` syntax. All 258 tests pass.

### 2026-06-18

  - **Phase 12: Registerized expression/call lowering and real peephole compaction.** Implemented three backend code-size improvements:

    **Peephole compaction:** `PeepholeOptimizer.applyPatches()` now physically removes optimized-away instructions, rebuilds the word stream, remaps labels and patches, and rewrites `InstructionSeed` offsets. Removed instructions no longer survive as `JMP $+2 ; nop` placeholders.

    **Direct call-argument placement:** Safe scalar call arguments (literals, strings, and simple local/parameter references) are evaluated directly into ABI registers `R1-R7` for FC API, heap intrinsic, and internal non-double calls. Complex expressions, handles, double values, indirect calls, callbacks, and 8-argument FC API cases keep the existing stack staging fallback.

    **Simple binary temporary allocation:** Binary expressions with simple scalar operands now load the left operand directly into `R2` and the right operand into `R1`, avoiding the previous `R14` temporary path and `R14 -> R2` move when no spill is needed.

    Impact on `build/examples/LANGTEST.dump`: bank0 text size shrank from 7624 to 6242 bytes; `DECT R10` count dropped 440 → 219; stack push stores 456 → 235; stack pop loads 471 → 250; `JMP $+2 ; nop` placeholders dropped to 0. Validation: `./gradlew test` and `./gradlew compileExamples` pass. Emulator validation remains pending.

  - **Phase 11: Advanced optimization passes.** Implemented four backend optimizations:

    **VDP address-write idiom recognition:** `FunctionEmitter` now recognizes expression-statement assignments to `*((char*)0x8C02)` and local constant pointer aliases such as `char* vdpwa = (char*)0x8C02; *vdpwa = ...`. It fuses `addr & 0xFF` into `SWPB` + `MOVB @>8C02`, and `((addr & 0xFF00) >> 8) | 0x40` into `ORI >4000` + `MOVB @>8C02`. This avoids the generic `&`/`>>`/`|` expression tree for hand-written VDP address port setup while preserving the existing `vdp_set_address_write` built-in path.

    **Byte-extract combine:** High-byte extraction expressions such as `((x & 0xFF00) >> 8) | 0x40` now lower to `SWPB` + `ANDI >00FF` + `ORI`, and low-byte masks `x & 0xFF` lower directly to `ANDI >00FF`. The R14 callee-save pre-scan recognizes these fused expressions so it does not reserve/save R14 for byte-extract-only functions.

    **Loop inversion:** `while (cnt-- > 0) { ... }` now emits a guard test followed by a bottom-test loop (`JGT` backedge), avoiding the unconditional `JMP` generated by the generic top-test while lowering. The transform preserves post-decrement side effects by evaluating the same post-decrement condition at the guard and bottom test.

    **CFG-based peephole DSE:** The peephole optimizer now computes basic-block successors and propagates register liveness across the CFG before removing side-effect-free register writes that are overwritten on all paths before being read. The pass tracks status flags as a pseudo-live value so it does not delete compares/loads whose flags feed conditional branches, and treats all registers as live at function exit to keep the optimization conservative.

    Added backend tests for VDP idiom fusion, high-byte `SWPB` lowering, post-decrement loop inversion, and cross-block DSE. Validation: `./gradlew test` and `./gradlew compileExamples` both pass. Emulator validation remains pending.

### 2026-06-17

  - **Phase 10: Extended built-ins and FC API.** Three additions:

    **VDP built-in functions:** Seven `vdp_*` functions emit inline TMS9900 instructions instead of making FC API calls:
    - `vdp_set_address(addr)` sets the VDP address for reading (LSB then MSB written to `0x8C02`).
    - `vdp_set_address_write(addr)` sets the VDP address for writing (LSB then MSB|0x40 written to `0x8C02`).
    - `vdp_set_register(reg, val)` sets a VDP write-only register (writes `val` then `reg|0x80` to `0x8C02`).
    - `vdp_write_byte(val)` writes a byte to the VDP write-data port (`0x8C00`).
    - `vdp_read_byte()` reads a byte from the VDP read-data port (`0x8800`) into the return register.
    - `vdp_write_bytes(count, src)` writes `count` bytes from `src` to VDPWD via an inlined `MOVB *R2+,@0x8C00` + `DEC R1` / `JNE` loop.
    - `vdp_read_bytes(count, dst)` reads `count` bytes from VDPRD into `dst` via an inlined `MOVB @0x8800,R3` + `MOVB R3,*R2+` + `DEC R1` / `JNE` loop.
    - Registered as built-in functions in `SemanticAnalyzer`, `IrLowerer`, and `Tms9900CodeGenerator`. Uses `SWPB`/`MOVB`/`ORI` sequences matching the TMS9900 `MOVB` semantics (high-byte source for writes, low-byte + zero-extend for reads).

    **CRU rename:** `cru_set`, `cru_clear`, `cru_test`, `cru_write`, `cru_read` renamed to `cru_set`, `cru_clear`, `cru_test`, `cru_write`, `cru_read` to follow the `*` naming convention. All references updated in SemanticAnalyzer, IrLowerer, Tms9900CodeGenerator, and tests.

    **kscan.h built-in enums:** New `KscanConstants.java` registers 80+ keyboard scan constants as compile-time enum values, covering KSCAN register addresses, scan modes, joystick values, and all KEY_* and KEY_FCTN_*/KEY_CTRL_* key codes from `fcsdk/kscan.h`.

    All 236 tests pass.

### 2026-06-11

  - **Phase 9: Optimization layer implemented.** Two categories of optimization added:

    **Instruction-selection peepholes in `Asm.java`:**
    - `AI Rx, 1` → `INC Rx`: replaces `>0220, >0001` (2 words) with `>05C0|Rx` (1 word).
    - `AI Rx, -1` → `DEC Rx`: replaces `>0220, >FFFF` (2 words) with `>0600|Rx` (1 word).
    - `AI Rx, 2` → `INCT Rx`: replaces `>0220, >0002` (2 words) with `>05C0|Rx` (1 word).
    - `LI Rx, 0` → `CLR Rx`: replaces `>0200, >0000` (2 words) with `>04C0|Rx` (1 word).
    - All additions follow the same emission-time pattern as the existing `DECT` peephole.

    **Prologue rewrite in `Tms9900CodeGenerator.emitPrologue()`:**
    - Old: `DECT R10; MOV R11,*R10; AI R10,-frameSize; MOV R8,*R10; MOV R10,R8`
    - New: `AI R10,-(frameSize+2); MOV R11,@frameSize(R10); MOV R8,*R10; MOV R10,R8`
    - Single stack allocation at function entry with fixed-offset register save.
    - Epilogue unchanged — stack layout is identical (R11 at `R8+frameSize`, saved R8 at `R8+0`), so the existing auto-increment pop epilogue works without modification.

    All 179 tests pass.

### 2026-06-12

  - **Phase 9: Leaf function optimization and frame elision.** Two IR scan passes added to `FunctionEmitter`:
    - **Leaf detection (`containsCalls`):** Walks the function IR body for `CallIr`/`IndirectCallIr`. Leaf functions skip R11 save/restore.
    - **Parameter usage scan (`collectReferencedParams`):** Walks for `ReferenceIr(PARAMETER)`. Unused params skip frame allocation and register-to-frame store.
    - Combined optimization: leaf functions with no used params, no locals, and no page-save needs emit no prologue/epilogue at all — just `B *R11`.
    - Example: `int main(char* args) { return 1; }` now emits `LI R1, >0001; B *R11` (was 11 instructions / 22 bytes, now 2 instructions / 4 bytes).
    - Three code paths handled: leaf+no-frame (emit nothing), leaf+frame (R8 save only, no R11), non-leaf (full prologue/epilogue unchanged).
    - All 182 tests pass.

### 2026-06-12 (continued)

  - **Phase 9: Compare simplification.** When a comparison expression (`==`, `!=`, `<`, `<=`, `>`, `>=`) is used directly as a condition in `if`/`while`/`for`, `emitBranchIfZero` now emits the comparison operands and branches directly on the inverted TMS9900 condition instead of materializing a 0/1 boolean and re-checking it with `CI R1, 0; JEQ`.
    - `==`/`!=` need a single inverted branch (JNE/JEQ).
    - `<`/`>` require two instructions (JLT+JEQ / JGT+JEQ) because the false state covers two TMS9900 flag states.
    - `<=`/`>=` need a single inverted branch (JLT/JGT).
    - Savings: 4-5 instructions (8-10 bytes) per comparison-in-condition versus the old 7-instruction materialization.
    - Example: `while (i < 5)` now emits `C R1,R2; JLT L1; JEQ L1` instead of `C R1,R2; JGT Ltrue; CLR R1; JMP Lend; Ltrue: LI R1,1; Lend: CI R1,0; JEQ L1`.
    - Compound conditions (`&&`/`||` short-circuit) still materialize inner comparisons — a follow-up will extend the optimization into `emitLogicalBinary`.
    - All 182 tests pass.

  - **Cross-bank call cleanup verified.** The existing trampoline assignment in `generate()` already redirects cross-bank calls only when `calleeBank != callerBank`. Same-bank calls use direct `BL @func` without trampoline stubs.

  - **Unreachable code detection.** `SemanticAnalyzer.analyzeCompoundStatement` now tracks a `reachable` flag per compound statement. After `return`/`break`/`continue`, subsequent sibling statements are flagged as unreachable (compile-time error). `case`/`default` labels reset reachability since they are jump targets. The check is intentionally simple — it only flags immediately-unreachable siblings, not indirectly-unreachable code after if/else with both-terminating branches (deferred for a future refinement).

  - **Constant folding.** New `ir/ConstantFolder.java` — an IR-to-IR transform that walks all function bodies and folds compile-time constant expressions:
    - Arithmetic: `2 + 3` → `5`, `4 * 8` → `32`, `10 / 2` → `5`, `-(-5)` → `5`
    - Comparisons: `3 < 5` → `1`, `2 == 2` → `1`, `4 != 4` → `0`
    - Unary: `-5`, `~5`, `!0`
    - Boolean `&&`/`||` with short-circuit-safe constant left operands (`0 && x` → `0`, `1 || x` → `1`)
    - Identity simplification: `x + 0` → `x`, `0 + x` → `x`, `x - 0` → `x`, `x * 1` → `x`, `1 * x` → `x`, `x / 1` → `x`, `+x` → `x`
    - Division by zero preserves the dividend (safe fallback, not evaluated).
    - Integrated into `CompilerPipeline.buildNativeModule` and `Tms9900CodeGeneratorTest.generate`.
    - All 182 tests pass.

### 2026-06-13

  - **Phase 9: Register allocation for leaf-function locals/parameters.** Replaced the load-from-frame/store-to-frame pattern for every variable access with proper register allocation in leaf functions (no calls → no spill/restore overhead):

    **Allocation strategy:** Scalar locals/params (int, char, bool, pointer) in leaf functions are assigned to registers from a pool {R4, R5, R6, R7, R3}. Variables whose address is taken (`&var`) are excluded. Non-leaf functions keep the frame-only approach (no spill/restore cost at call sites).

    **Prologue:** Params are moved from their incoming argument registers to allocated registers (e.g., `MOV R1, R4`). Locals are loaded from the frame. Frame saves for register-allocated params are skipped entirely.

    **Reference loading:** `MOV Rvar, R1` replaces `MOV @offset(R9), R1` — no frame access.

    **Assignment/store:** `MOV R1, Rvar` replaces `MOV R1, @offset(R9)` — no frame access.

    **Increment/decrement (postfix and prefix):** `INC/DEC Rvar` operates directly on the register. No frame load or store needed. Postfix saves the old value to the stack (necessary for semantics).

    **Spill/restore helpers** (`spillRegisterVars`/`restoreRegisterVars`) at call sites are present but unused in the current implementation (only leaf functions get registers).

    Impact: `vdp_memcpy` in `examples/mouse.xfc` shrank from 282 bytes to 208 bytes (26% further, 60% total from original 526 bytes). The hot loop body now keeps `cnt` in R6 (`DEC R6`), `src` in R5 (`INC R5`), and `vdpwd` in R3 — zero frame traffic for loop-carried variables. All 205 tests pass, all 14 examples compile.

  - **Phase 9: Indexed frame addressing for local/parameter access.** Replaced the 4-instruction address-compute-and-dereference sequence (`MOV R9,R1; AI R1,offset; MOV R1,R8; MOV *R8,R1`) with single-instruction TMS9900 indexed addressing (`MOV @offset(R9), R1`) for all local/parameter variable access. Applied to five code paths:

    **`emitReferenceValue`** — reads of local/param values now emit `MOV @offset(R9), R1` (or `MOVB` + `SRL` for `char`) instead of computing the address in a scratch register. Saves 3 instructions (6 bytes) per scalar local/param read.

    **`storeLValue`** — writes to local/param targets now emit `MOV R1, @offset(R9)` (or `MOVB` for `char`) via `emitStoreToFrame`. Saves 4 instructions (8 bytes) per scalar local/param write by eliminating pushResult/emitAddress/popInto/emitStoreToAddress.

    **`emitAssignment`** — simple assignment `x = value` for local/param targets now bypasses address computation entirely, emitting `emitExpression(value)` + `emitStoreToFrame`. Saves 3 instructions (6 bytes).

    **PostfixIr `++`/`--`** — postfix increment/decrement now detects local/param operands and uses `loadFromFrame` + `emitStoreToFrame` directly. Saves 4 instructions (8 bytes) per postfix operation.

    **UnaryIr prefix `++`/`--`** — prefix increment/decrement uses the same direct frame access pattern. Saves 4 instructions (8 bytes) per prefix operation.

    New helper `loadFromFrame(IrType, int offset)` mirrors the existing `emitStoreToFrame` with the TMS9900 `@offset(R9)` indexed addressing mode. Handles `char` (byte), `int`/pointer (word), and `double` (4-word) types.

    Impact: `vdp_memcpy` in `examples/mouse.xfc` shrank from 338 bytes to 282 bytes (17% further, 46% total) — the loop body now loads/stores `cnt` and `src` via single indexed instructions. All 209 tests pass.

  - **Phase 9: Strength reduction for multiply/divide/modulo by powers of two.** Three optimization passes added to `Tms9900CodeGenerator.FunctionEmitter`:

    **`tryEmitStrengthReducedBinary`** — checked in `emitBinary()` before the normal operand evaluation path. For `x * 2^k`, emits `SLA Rx, k` instead of the full `MPY` + sign-fixup sequence (~6 instructions → 1). For `x / 2^k` on unsigned types, emits `SRL Rx, k`; on signed int, emits the branchless correction `(x + ((x>>15) & (2^k-1))) >> k` (~25 instructions → 5). For `x % 2^k` on unsigned types, emits `ANDI Rx, mask`; on signed int, emits a branch with `ANDI` + conditional adjustment (~25 instructions → 8).

    **`emitMultiplyRegisterByConstant`** — optimized to use `SLA R, log2(factor)` for power-of-two pointer scaling sizes (2, 4, 8, etc.) instead of repeated addition.

    **`ConstantFolder.foldBinary`** — added `x * 0 → 0` and `x % 1 → 0` constant folding.

    Impact: `vdp_memcpy` in `examples/mouse.xfc` shrank from 526 bytes to 338 bytes (36% smaller) by replacing two `addr / 256` DIV sequences and two `* 256` MPY sequences. All 209 tests pass.

  - **ABI clarification: R12-R15 are callee-saved general-purpose registers.** Investigation of `../fcmd/trampoline.asm`, `../fcmd/api.asm`, and GCC docs confirmed that GCC treats `R12-R15` as general-purpose callee-saved registers — if a GCC function uses them it saves and restores them before returning. Updated `docs/tms9900-abi.md` across all sections to reflect this (lines 14, 18, 54-55, 87).

  - **Scope A: CRU R13 clobber fixed.** `emitCruWithR12Setup` was using `R13` as a throw-away temp to save/restore `R12` across CRU operations, but `R13` is a callee-saved register. Changed to use stack push/pop instead, removing a latent register-corruption bug.

  - **Scope B: R14/R15 callee-save infrastructure.** Added `REG_WORK2` (R14), `REG_WORK3` (R15) constants, `calleeSavedUsed` / `calleeSavedOffsets` tracking, `useCalleeSaved()` registration, and prologue/epilogue save/restore loops for callee-saved registers. `R12` is auto-registered when `needsPageSave` is true. Frame layout accounts for extra saved-register space. `hasFrame()` triggers when callee-saved registers are used.

  - **B8: R14 used as binary left-operand register.** `emitBinary` now saves the left operand to `R14` instead of the stack (via `DECT R10; MOV R1, *R10`). A pre-scan in the constructor detects binary expressions in the function body and registers `R14` as callee-saved at construction time, so the prologue allocates save space. A depth counter (`calleeSavedDepth14`) handles recursive binary expressions by falling back to the stack. Saves 2 bytes per binary expression and eliminates stack traffic. All 197 tests pass, 14 examples compile, emulator validation confirms correct behavior.

  - **Phase 9: Constant propagation implemented.** New `ConstantFolder.propagateConstants()` pass runs after folding: tracks local variables initialized or assigned to literal values and substitutes the constant at each reference site. Runs in a fixed-point loop with folding (2 rounds) to handle chained propagation. Key behaviors:
    - Propagates from declaration: `int x = 5; return x;` → `return 5;`
    - Propagates through expressions: `int x = 5; return x + 3;` → `return 8;`
    - Propagates chained: `int a = 3; int b = a + 1; return b + 2;` → `return 6;`
    - Tracks reassigned constants: `int x = 5; x = 10; return x;` → `return 10;`
    - Does not propagate through function calls (conservative clear).
    - Does not propagate through `++`/`--` (lvalue context) or `&` (address-of).
    - Does not propagate globals or parameters (only locals).
    - Branches (if/while/for/switch) reset variables modified in any branch.
    - 15 new focused tests. All 197 tests pass.

### 2026-06-15

  - **Optimization algorithm analysis for `vdp_memcpy`-style patterns.** Reviewed what compiler passes are needed to lower a `while`-loop VDP register-setup function like `examples/mouse.xfc`'s `vdp_memcpy` to optimal TMS9900. The required pass pipeline:

    1. **Constant propagation + folding** — `0x8C02`/`0x8C00` resolve to immediate addresses, eliminating the `vdpwa`/`vdpwd` pointer variables entirely.
    2. **Dead store elimination** — `vdpwa`/`vdpwd` locals are stored but never read → removed.
    3. **Tree pattern matching (instruction selection)** — match `(addr & 0xFF)` → `MOVB R1,@mem` (high byte of R1 to memory), `((addr & 0xFF00) >> 8)` → `SWPB` + `MOVB` + `ORI >4000` fused as a combined VDP address-write idiom. The hardest pass — requires a machine-description-driven instruction selector (LLVM TableGen or GCC MD pattern style) that knows the `MOVB *Rx+,@mem` addressing mode, the `SWPB`/`ORI >4000` sequence, and TMS9900 `MOVB` semantics (source is register high byte).
    4. **Loop inversion** — `while (cnt-- > 0)` lowered to `MOV; JEQ guard; LOOP: MOVB; DEC; JNE LOOP` with the exit test before entry.
    5. **Register allocation** — assigns incoming args directly to R1/R2/R3 per ABI, no frame loads.
    6. **Callee-save analysis** — leaf function, R1-R7 are volatile → no stack saves.

    VDP address-write idiom recognition (`addr → SWPB/MOVB/SWPB/ORI/MOVB` sequence) is a **target-specific combine** that requires a pattern database or custom lowering pass, not a general optimization found in typical `-O2` pipelines. A single peephole pass cannot synthesize this — it needs a multi-pass optimizing backend or an explicitly hand-written lowering rule.

### 2026-06-14

  - **Bitwise operators implemented.** Added `&` (AND), `|` (OR), `^` (XOR), `<<` (shift left), `>>` (shift right), and `~` (bitwise NOT) across the full pipeline: lexer, parser, semantic analysis, IR, and TMS9900 code generation. Compound assignments `&=`, `|=`, `^=`, `<<=`, `>>=` are also supported.

    **Lexer:** Added 3-char symbol support for `<<=`/`>>=`, 2-char tokens `<<`/`>>`/`&=`/`|=`/`^=`, and `~` to the 1-char symbol set.

    **Parser:** Added C-precedence expression levels: `parseShiftExpression` (`<<`/`>>`), `parseBitwiseAndExpression` (`&`), `parseBitwiseXorExpression` (`^`), `parseBitwiseOrExpression` (`|`). Unary `~` added to `parseUnaryExpression`. Compound assignment operators added to `parseAssignmentExpression`.

    **Semantic analyzer:** Type checking (numeric operands → `int` result), constant evaluation, case value evaluation, and compound assignment validation for all bitwise operators.

    **IR layer:** Constant folding for `~`, `&`, `|`, `^`, `<<`, `>>` in enum constants, case values, and global initializers.

    **TMS9900 backend:** Codegen uses `INV`+`SZC` (AND), `SOC` (OR), `XOR` (XOR), `SLA`/`SRA` (constant shifts), variable-shift loops (runtime shifts), and `INV` (NOT). Both direct and compound-assignment code paths covered. `valueType` switch entries added for all new operators. Global initializer constant evaluator updated.

    All existing tests and examples continue to pass.

  - **Void return cleanup:** Removed unnecessary `CLR R1` from both void-function return paths — the implicit fall-through at the end of `emitFunction()` and the explicit `return;` statement in `emitStatement()`. R1 is the return-value register, but void functions have no return value, so clearing it wastes 2 bytes per void return. All tests pass.

  - **Phase 9: Precise callee-save analysis.** Three improvements to reduce redundant register save/restore:

    **R14 pre-scan refined (`containsBinaryNeedingTemp`):** The old `containsBinaryExpr` registered R14 as callee-saved for any binary expression, even those that don't use R14 (logical `&&`/`||`, shifts `<<`/`>>`, and strength-reduced `*`/`/`/`%` by power-of-two constants). Functions with only these expression types now skip the 2-word R14 save/restore in prologue/epilogue.

    **`emitBinary` R14 safety-net bugfix:** The `useCalleeSaved(REG_WORK2)` call in `emitBinary` ran after prologue emission, meaning if the pre-scan missed a binary expression, R14 would be registered but never have a frame save/restore slot. Fixed by checking `calleeSavedUsed.contains(REG_WORK2)` at emit time and falling back to the stack-based temp when R14 wasn't pre-registered.

    **Single-argument call push/pop elimination:** For function calls with exactly one argument, the `pushResult()`/`popInto(R1)` pair was redundant — the argument is already in R1 and that's where it belongs. All three call paths (internal/external, FC API, heap intrinsics) now skip the save/restore when `argc == 1`. Saves 2 instructions (4 bytes) per single-argument call.

    All 200+ tests pass.

### 2026-06-14 (continued)

  - **Phase 9: R1 Detour Elimination & Peephole Passes planned.** Two parallel optimization tracks
    designed to eliminate wasteful R1-through patterns in the code generator and add a general
    post-generation peephole optimizer. Deferred items (branch cleanup, redundant move removal,
    stack adjustment folding, local copy propagation, common literal reuse) are subsumed by the
    two-path approach. Full design docs at `docs/emission-time-optimizations.md` and
    `docs/peephole-optimizer.md`.

    **Path A — Smarter emission-time fixes:** Targeted changes in `FunctionEmitter` to avoid
    generating wasteful `MOV R4,R1; MOV R1,R14` patterns at the source. Covers binary left-operand
    loads, comparison operand setup, assignment value moves, postfix/prefix inc/dec, and self-move
    suppression in `Asm.mov()`.

    **Path B — Post-generation peephole optimizer:** A general pass running on the decoded
    instruction sequence between emission and `finalize()`. Implements instruction decoding,
    basic-block analysis, local copy propagation, dead-store elimination, redundant move removal,
    branch cleanup, and stack adjustment folding.

  - **Path A (Emission-Time Optimizations) implemented.** Five emission-time fixes applied
    to `FunctionEmitter` and `Asm.java`:

    **Binary left-operand R1 detour** (`emitBinary`): When the left operand is a register-allocated
    variable, an integer/boolean literal, or a frame-based local/param, load it directly to R14
    instead of going through R1. Eliminates `MOV R4,R1; MOV R1,R14` → `MOV R4,R14`.

    **Comparison left-operand R2 detour** (`emitBranchIfZero`): When the comparison left operand
    is a register-allocated variable or frame-based local/param, load it directly to R2 instead
    of R1→stack→R2. Eliminates the push/pop pair (2 instructions, 4 bytes) per comparison.

    **Assignment value detour** (`emitAssignment`): When the right-hand side of a simple assignment
    (`=`) is a register-allocated variable and the target is also register-allocated, emit `MOV Rsrc,Rdst`
    directly instead of `MOV Rsrc,R1; MOV R1,Rdst`. Handles the same-register case via the self-move
    guard (no-op).

    **Postfix inc/dec detour** (`PostfixIr`): Changed from `MOV Rreg,R1; pushResult()` to
    `pushRegister(reg)` — saves the old value directly from the register to the stack, eliminating
    the `MOV Rreg,R1` detour. Saves 1 instruction (2 bytes) per postfix inc/dec on register-allocated
    variables.

    **Self-move guard** (`Asm.mov`): Added `if (src instanceof RegisterOperand && dst instanceof RegisterOperand && same register) return empty()`. The `empty()` statement has zero encoded words,
    and `FunctionBuilder.emit()` skips it. `FunctionBuilder.emit()` updated with an empty-word guard.

    All 220+ tests pass.

  - **Path B (Post-Generation Peephole Optimizer) implemented.** New `PeepholeOptimizer.java`
    pass runs inside `FunctionBuilder.finalize()` before patch resolution. Rewrites the
    instruction word array in place through decode → block analysis → rewrite → re-encode.

    **Instruction decoder:** Reconstructs `DecodedInstruction` records from raw 16-bit words
    using `InstructionSeed` metadata (mnemonic, word offset/count). Handles all TMS9900
    instruction formats: general-address pair, register-immediate, single-operand, shift,
    relative branch, CRU, etc. Tracks operand types (register, indirect, indexed, symbolic)
    to distinguish value registers from address registers.

    **Basic-block analysis:** Computes block boundaries from label positions and branch
    instructions. Treats every branch target and fall-through point as a block leader.

    **Dead-store elimination:** Backward liveness pass originally implemented but disabled
    at runtime — correct implementation requires inter-block dataflow analysis (a register
    defined in one block may be used in another, and per-block liveness incorrectly marks
    it dead). The infrastructure (liveness tracking, `isSideEffectFree`, register-read/write
    classification) remains in place for re-enabling once CFG-based liveness propagation
    is added.

    **Branch-to-next elimination (R4):** Removes `JMP L` / `JEQ L` / etc. when the target
    is the immediately following instruction (the branch is a no-op). Uses in-place `JMP $+2`
    NOP replacement (`0x1000`) instead of word removal, preserving all label/patch offsets.

    **Stack adjustment folding (R6):** Combines adjacent `AI R10,N; AI R10,M` into
    `AI R10,N+M` (including total=0 → eliminate both). Patches the immediate word in-place.

    **In-place patching (instead of re-encoding):** The initial implementation rebuilt the
    `words` array by skipping removed instruction words and adjusting all subsequent label
    and patch offsets. This caused label/patch offset corruption that manifested as crashes
    in LANGTEST. Replaced with `applyPatches()` which overwrites removed branch words with
    `JMP $+2` (`0x1000`) and patches AI immediates in-place — no word removal, no offset
    shifting. Stack folding works by modifying the immediate word of the first AI and
    replacing the second AI with a NOP.

    **Safety:** Never removes or modifies instructions that are jump targets (have labels),
    have unresolved patches (symbolic references), or have memory side effects.

    **Known limitation:** Dead-store elimination and copy propagation are disabled.
    DCE needs inter-block dataflow (CFG-based liveness propagation) to correctly
    handle registers defined in one block and used in another. Copy propagation
    introduces subtle aliasing issues across instructions that modify the source
    register. The remaining rules (branch-to-next, stack folding) are provably safe
    within basic blocks.

    All 220+ tests pass.

### 2026-06-14 (continued)

  - **Redundant move elimination implemented.** Three passes added to `PeepholeOptimizer`:

    **Forward copy propagation:** Tracks register-to-register copies (`copyOf[dst] = src`) within each
    basic block. When `MOV Rb,Rc` is encountered and Rb is tracked as a copy of Ra, rewrites the
    instruction to `MOV Ra,Rc` by patching the opcode word in-place in `words[]`. Self-moves
    (`MOV Rn,Rn`) detected either directly or after a rewrite (e.g., `MOV Rb,Rc` where Rb is a copy
    of Rc → `MOV Rc,Rc`) are eliminated immediately. Copy state is killed when the written register
    is modified.

    **Safe dead-MOV elimination:** Forward scan within each basic block removes `MOV Ra,Rb` when Rb
    is overwritten by a subsequent instruction before any read of Rb. Only uses the "overwritten"
    criterion (not liveness-based) to guarantee safety without inter-block dataflow analysis.
    `readsRegister()` correctly classifies read-modify-write instructions (`A`, `S`, `SOC`, `SZC`,
    `AI`, `ANDI`, `ORI`, shifts, single-operand ALU ops) so a MOV is kept when the overwriting
    instruction reads the register first.

    **Self-move elimination:** `MOV Rn,Rn` removed — handled by copy propagation's `src==dst` check.

    Combined effect:
    - `MOV R4,R1; MOV R1,R14; LI R1,>00FF` → `MOV R4,R14; LI R1,>00FF` (chain collapse + dead elim)
    - `MOV R4,R1; MOV R1,R4` → `MOV R4,R1` (swap collapsed, self-move eliminated)
    - `MOV R9,R10` in function epilogues eliminated when R9 was set from R10 in the prologue and
      neither R9 nor R10 was modified in between.
    - `MOV R1,R4` prologue copies that feed `MOV R4,R1` in the body are collapsed to self-moves
      and eliminated.

    **Integration:** `PeepholeOptimizer.optimize()` is now called at the start of
    `FunctionBuilder.finalize()`, before any patch resolution or branch expansion. The optimizer
    modifies `words[]` and `InstructionSeed[]` in-place, replacing removed instructions with
    `JMP $+2` NOPs to preserve all label/patch offsets.

    **Tests:** 14 focused tests in new `PeepholeOptimizerTest` covering copy propagation, chain
    collapse, identity swap elimination, dead-MOV elimination, self-move removal, branch-to-next
    elimination, patched-instruction safety, and cross-block safety. 4 golden/codegen tests updated
    to account for eliminated epilogue MOV R9,R10. All 226 tests pass.

  - **Bug fix: CI (compare immediate) misclassified in peephole optimizer.** `writesRegister()`
    incorrectly returned `true` for `CI` (it doesn't write its register), and `readsRegister()`
    didn't include `CI` at all. This caused dead-MOV elimination to remove `MOV R1,R3` before
    `CI R3,0` in shift/variable-shift code, corrupting the shift count and causing LANGTEST
    failures for `cmpd *=`, `/=`, `%=`, `bw <<=`, `bw >>=`. Fixed by adding `CI` to both the
    write-exclusion list and the read-inclusion list. All 228 tests pass.

### 2026-06-13

  - **Frame pointer migration: R8→R9.** Investigation of GCC assembly output (`../fcmd/objects/*.s`) confirmed that `tms9900-gcc` treats R0–R8 as caller-saved (volatile) and R9–R15 as callee-saved. Since the FC API dispatch (GCC-compiled code) may clobber any volatile register, the old frame pointer in R8 required 4 bytes of save/restore around every external call. Migrating the frame pointer to R9 (callee-saved in GCC) eliminates that overhead — R9 survives FC API dispatch without intervention.

    Changes:
    - `REG_FRAME = 9`, `REG_SCRATCH = 8` (swapped).
    - `EXTERNAL_CALL_SAVED_REGISTERS` removed. No register save/restore needed at external call sites — GCC preserves R9, and R8 is scratch.
    - `argSlotToRegister` maps slots 0-7 → R1-R8 (was skipping R8 for frame pointer).
    - 8-argument FC API calls load arg 8 directly into R8, using R9 for dispatch with save/restore (rare path).
    - `saveRegisters`/`restoreRegisters` helpers removed (no longer used).

    Benefit: 4 bytes saved per FC API call (the most common operation in FC API-heavy programs). Simpler calling convention — R1-R8 are contiguous argument registers matching the documented FC ABI. Frame pointer lives in a register GCC guarantees to preserve. All 198 tests pass.

### 2026-06-08

  - **Fixed byte load/store for `char` values in `emitLoadFromAddress`/`emitStoreToAddress`.** On the TMS9900, `MOVB` places the byte in bits 8–15 (high byte of the register), leaving the low byte (bits 0–7) unchanged unless CLR precedes it. The old load pattern `CLR Ry` + `MOVB *Rx, Ry` gave `byte << 8` (e.g. month=6 became 1536 = 0x0600). Fixed: load uses `MOVB *Rx, Ry` + `SRL Ry, 8` to shift the byte into the low half, store uses `SWPB Ry` + `MOVB Ry, *Rx` + `SWPB Ry` to place the byte in the high half before storing and then restore Ry. All 179 unit tests pass.

  - **Added `examples/time.xfc`** — 9 FC `time_get` API tests using `struct DateTime`, exercising all 8 fields with range checks. Validated under MAME emulation.

  - **Added `examples/var.xfc`** — 5 FC `var_get`/`var_set` API tests. Validated under MAME emulation.

  - **Added `examples/audio.xfc`** — 3 FC `audio_beep`/`audio_honk` API tests. Validated under MAME emulation.

### 2026-06-07

  - **Two instruction-selection optimizations implemented in `Asm.java`:**
    - `AI Rn, >FFFE` → `DECT Rn`: emission-time check in `Asm.ai()` converts `-2` immediate adds to the single-word `DECT` instruction (saves 1 word per push). Applied to 4 push sites in the code generator (prologue, external call register saves, `pushRegister`, trampoline stub) plus the callback adapter stub in `buildCallbackAdapter`. 10+ occurrences optimized per function.
    - `@>0000(Rx)` → `*Rx`: an `optimizeOperand` helper in `Asm` converts any `IndexedOperand` with offset 0 to `IndirectOperand` before encoding. Applied in `dual()`, `single()`, `sourceRegister()`, and `cruCount()` so all instructions benefit. The frame pointer save in the prologue (`MOV R8, @>0000(R10)` → `MOV R8, *R10`) saves 1 word immediately; future `idx(0, ...)` calls also benefit.
    - 6 new `AsmTest` cases covering both optimizations. 11 test expectations in `Tms9900CodeGeneratorTest` and 3 in `GoldenValidationTest` updated. All 179 tests pass.

### 2026-06-06

  - **Example files replaced with test suite.** All 29 ad-hoc example `.xfc` files removed and replaced with:
    - `examples/langtest.xfc` — 76 numbered language-feature tests (TMS9900 branch-range limited to ~80 tests per 8K bank). Each test prints `T<num> <title> FAIL (exp=X got=Y)` on failure; passing tests are silent. Summary at end. Returns failure count.
    - `examples/str.xfc` — 30 FC string API tests (`str_from_uint`, `hex_from_uint`, `str_to_int`, `hex_to_int`, `str_len`, `str_cmp`, `str_cmp_icase`, `str_copy`, `str_ncopy`, `str_cat`, `str_index_of`, `str_startswith`, `str_endswith`, `str_set`).
    - `examples/sams.xfc` — 5 FC SAMS memory API tests (`sams_alloc_pages`, `sams_map_page`, `sams_free_pages`).
    - `examples/term.xfc` — 7 FC terminal/display API tests (`term_puts`, `term_putc`, `term_gotoxy`, `vdp_cursor_addr`, `vdp_setchar`, `audio_beep`, `term_set_text_color`).
  - Removed `compileExampleCrossbankForce` Gradle task (crossbank.xfc no longer exists).
  - Updated `CompilerPipelineTest.splitContinuationRestoresTrampolineStackFrame` → `compilesLangtestExample` (reads `langtest.xfc` instead of `operators.xfc`).
  - All 174 tests pass. Test helper functions use early-return-on-success pattern to keep per-function code size within TMS9900 short-branch range.

### 2026-06-03

  - **Phase 7 item 8 complete** — Function pointer types and indirect calls implemented across the full pipeline.
  - **Type system:** `funcptr<retType(params)>` syntax, following the `handle<struct>` generic-style pattern. `funcptr` is a 4-byte value `{bank, address}` (2 words). Bare `funcptr` ≡ `funcptr<void(void)>`. Added `isFuncPtr()`, size=4, alignment=2, `isPointerLike`, `returnsAddressAsValue`, `isScalar`, and `sameBase` comparison.
  - **Lexer:** `funcptr` keyword added.
  - **Parser:** `funcptr<retType(params)>` type parsing, cast lookahead, and type specifier recognition.
  - **Semantic analysis:** Funcptr type resolution, indirect call validation (callee expression with funcptr type), function-to-pointer decay (function name in value context produces funcptr type), full `requireAssignable` compatibility between typed and bare funcptrs.
  - **IR:** `IndirectCallIr(ExpressionIr callee, List<ExpressionIr> args)` node for indirect calls, `FuncPtrLiteralIr(String functionName)` for function-to-pointer decay values. `IrType` carries `funcptrReturnType` and `funcptrParamTypes`.
  - **Backend:** `emitIndirectCall()` builds trampoline data on the stack and calls the SAMS trampoline at `>2004` (cross-bank indirect calls). Funcptr values are 2-word loads (bank + address). `storeLValue` copies 4 bytes for funcptr assignment.
  - **API signatures:** `parseApiType`/`parseApiIrType` extended to handle `funcptr<retType(params)>` in `fc_api_signatures.txt`. `dsr_catalog` and `set_identify_hook` unmarked with proper funcptr parameter types.
  - **Deferred:** FC API callback adapter stubs (data section code for async callback bank switching) — tracked in `docs/funcptr.md`.
  - Tests: 174 pass. `docs/language-grammar.md` updated.
  - Full design documented in `docs/funcptr.md`.

### 2026-05-29

- **Phase 7 item 7 complete** — `extern` keyword removed from the language. All FC APIs from `fc_api_signatures.txt` are now automatically available without requiring users to write `extern` declarations. Lexer: removed `extern` from keywords. AST: removed `isExtern` field from `FunctionDeclaration` and `VariableDeclaration`. Parser: removed extern parsing. SemanticAnalyzer: auto-declares all supported FC APIs at analysis start; rejects user declarations that match FC API names. IrLowerer: auto-creates external `FunctionIr` entries for all FC APIs. All example `.xfc` files updated to remove extern declarations. All tests updated. `docs/language-grammar.md` updated to remove extern from keywords and grammar.

- **Phase 7 item 13 complete** — CRU built-in functions added for TMS9900 CRU address space access. Five built-ins: `cru_set(bit)` → `SBO`, `cru_clear(bit)` → `SBZ`, `cru_test(bit)` → `TB` (returns bool), `cru_write(bit, count, value)` → `LDCR`, `cru_read(bit, count)` → `STCR` (returns int). Bit offset must be compile-time constant 0-255. Count must be compile-time constant 1-16. SemanticAnalyzer validates constant arguments and ranges. Code generator emits native CRU instructions directly. Heap runtime functions (`sams_malloc`, `sams_calloc`, `sams_free`) also declared as built-ins. Added sema validation tests and codegen tests for all five CRU functions.

### 2026-05-27

- **Phase 7 item 6 complete** — explicit cast expressions `(type)expr` implemented across lexer, parser, AST, semantic analysis, IR, and TMS9900 code generation. New `CastExpression` AST node and `CastIr` IR node. Parser detects cast vs grouped expression via lookahead in `parseUnaryExpression()` — checks if `( type )` pattern matches a type specifier followed by `)`. Semantic analysis validates target type (rejects void and array casts), analyzes inner expression, and returns target type. IR lowerer converts `TypeName` to `IrType` and recursively lowers operand. TMS9900 backend emits type-conversion instructions: `char→int` zero-extends via `SRL R1,8`, `int→char` truncates via `SWPB+SRL`, `int/char→bool` compares with zero via `CI+JEQ/LI`, `bool→int/char` is no-op, `int↔pointer` is no-op. Casts are usable in constant expressions (enum constants, case labels, global initializers). Added cast tests to `examples/operators.fc`. `docs/language-grammar.md` updated with cast grammar and semantics, removed casts from "Not In Version 1".

### 2026-05-26

- **Phase 7 item 4 complete** — `enum` constants implemented across lexer, parser, AST, semantic analysis, IR, and TMS9900 code generation. Added `enum` keyword to lexer. New `EnumDefinition` and `EnumConstant` AST nodes. Parser accepts `enum Name { A, B = expr, C };` syntax with auto-increment values (first = 0, subsequent = previous + 1) and explicit constant expressions. Semantic analysis validates constant expressions, detects duplicate enum constant names, and enforces namespace conflicts with globals/functions. IR lowerer resolves enum constant identifiers to `IntegerLiteralIr` at compile time — no storage allocated, constants emit as immediate values (`LI` instructions). Enum constants are usable in expressions, initializers, and `case` labels. Added focused tests at all pipeline layers. `docs/language-grammar.md` updated with enum grammar and semantics.

### 2026-05-25

- **Planning: Phase 8 added** — optimization layer work is now tracked after language feature completion. Initial targets include surveying generated TMS9900 output, adding a backend optimization pass, and replacing inefficient per-register prologue/epilogue stack updates with precomputed stack reservation plus fixed-offset `MOV` saves/restores.

- **Phase 7 item 3 complete** — `switch`/`case`/`default` implemented across lexer, parser, AST, semantic analysis, IR, and TMS9900 code generation. Added `:` tokenization plus the new keywords, `SwitchStatement`/`CaseStatement`/`DefaultStatement` AST nodes, semantic validation for numeric switch expressions, integer constant case labels, duplicate-case/default rejection, and `break` inside switches. `ModuleIr` now carries `SwitchIr`/`CaseIr`/`DefaultIr`, and the backend emits `CI`/`JEQ` dispatch branches into labeled case blocks so fall-through works naturally. Added focused lexer/parser/sema/IR/codegen tests.

### 2026-05-24

- **Phase 7 item 2 complete** — `struct`/`union` type definitions and member access (`.` / `->`) implemented across lexer, parser, AST, sema, IR, and TMS9900 code generation. Added file-scope aggregate definitions, aggregate-aware type metadata, typed heap handles (`handle<struct Foo>` / `handle<union Foo>`), `MemberAccessExpression`/`MemberAccessIr`, semantic member validation, and backend aggregate layout computation (size, alignment, member offsets). Added lexer/parser/sema/IR/codegen tests for aggregate syntax and pointer/handle member access. Full test suite passes.

### 2026-05-24

- **New: Automatic function splitting across SAMS banks.** When a function exceeds the available code space in a single SAMS bank (8 KB), the compiler now automatically splits it into head+continuation pieces. Each non-last piece ends with `BL @<cont_name>`, which the existing cross-bank trampoline mechanism converts to a stub: the stub switches SAMS banks via the FC SAMS trampoline at `>2004` and jumps to the continuation. The tail piece shares the same frame layout (saved by the head's prologue), so its epilogue restores the **original caller's** return address from the frame and returns directly to the caller — not through the stub. This correctly handles SAMS bank switching for both the forward jump and the eventual return. Split points are chosen at instruction boundaries with no cross-boundary branches. Continuation functions use `$$cont`-suffixed names. `main` is always placed first in bank 0 to guarantee space. Added test `splitsOversizedMainIntoContinuationFunctions` verifying multi-bank output and continuation jump. All 130 tests pass.

### 2026-05-24

- **Phase 7 item 1 complete** — `++`/`--` (pre/post increment and decrement) implemented across all pipeline stages. Lexer: `++`/`--` added to `TWO_CHAR_SYMBOLS`. AST: new `PostfixExpression` node for `x++`/`x--`. Parser: prefix `++`/`--` in `parseUnaryExpression`, postfix `++`/`--` in `parsePostfixExpression`. Sema: validates operand is assignable and numeric. IR: `PostfixIr` node for postfix, `UnaryIr` for prefix (existing). Backend: emits `INC`/`DEC` on TMS9900 for both forms; postfix saves the old value via stack before incrementing. Tests at all pipeline layers: lexer tokenization, parser AST shape, sema validation (lvalue/numeric errors), IR lowering (UnaryIr vs PostfixIr), codegen (INC/DEC instructions). 128 tests pass.

### 2026-05-24

- **Phase 6 items 57-59 complete** — auto-assigned SAMS data page IDs, per-function page-switch stubs, and page tracking.
- **Bug fix: Epilogue page restore clobbered return value (R1).** `emitEpilogue` used `REG_RESULT` (R1) for the LDCR page restore, but R1 is the return value register and had already been loaded by `return` expressions. The saved CRU page number (whatever STCR read at program startup) was returned instead of the correct value. Fixed by using `REG_SCRATCH` (R9) instead — R9 is about to be loaded with the old frame pointer anyway, so the LDCR complete before the clobber.
- **New:** `DataPageInfo` record in `Tms9900Module`, `dataPageId` on `NativeGlobal` and `StringLiteral`, `dataPages` list.
- **New:** `partitionDataPages()` and `DataPageScanVisitor` in `Tms9900CodeGenerator` — scans each function's IR for global/literal references, partitions flat data into 4K SAMS pages, assigns per-function `primaryDataPageId`.
- **New:** Per-function page-switch save/restore in prologue/epilogue via STCR/LDCR (CRU `0x4014`, 8-bit page IDs). Frame grows by 2 bytes when page save is needed.
- **Bug fix: Cross-call page mapping corruption.** Functions accessing page 0 globals previously didn't save/restore the SAMS page, so a caller with a paged page mapped at `0xC000` would cause page 0 reads to read wrong data. Fixed by adding `needsPageSave` detection: functions needing page 0 OR pages 4+ get prologue save/restore.
- **Bug fix: Missing inline switch-back after cross-page access.** When a function with primary page 4 accessed a global on page 5, the inline switch to page 5 left page 5 mapped. A subsequent access to the primary page (4) would then read page 5's data. Fixed by tracking `currentMappedPage` in `FunctionEmitter` and only switching when the needed page differs.
- **Guard added:** `FunctionDataPageInfo` throws `UnsupportedOperationException` if a function references both resident (pages 0-3) and paged (pages 4+) globals — this mixed case isn't supported in v1.
- **Packer unchanged** — data layout remains flat; page assignments are metadata in `Tms9900Module.dataPages`.
- **Phase 6 item 60 complete** — added four codegen tests for the remaining Phase 6 test surface: `emitsHandleDerefForUnaryStar` (verifies `*h` produces `MOV @>2036, R2` / `BL *R2`), `emitsHeapDispatchForMalloc` (`@>2038`), `emitsHeapDispatchForCalloc` (`@>203C`), and `emitsHeapDispatchForFree` (`@>203A`). The `rejectsMoreThanTwoHandleArgsToApiCall` test was already present from Phase 6 implementation.
- All 115 tests pass.

### 2026-05-16

- **Phase 5 complete** — all checklist items done. Multi-bank example (CROSSBNKF) confirmed working under MAME emulation.
- **Bug fix: Trampoline data must be word-aligned.** The `$$td_b0_helper` data structure (target_bank, return_bank, func_addr — three 16-bit words) was placed at data offset 23 (odd) because string literals totaled 23 bytes with no alignment padding. The TMS9900 requires word accesses to be at even addresses; the FC SAMS trampoline's `MOV` instructions would fault or read garbage from an odd base. Fixed by aligning `globalOffset` and `trampolineDataBase` to 2-byte boundaries in `Tms9900CodeGenerator.generate()`. All data constants and function addresses should follow the general rule: 16-bit values and pointers must be at even addresses.
- **Added `--bank <function>:<bankId>` CLI parameter** (repeatable) to force specific functions into specific SAMS banks for testing cross-bank calls. The forced-bank mapping is threaded through `CompilerPipeline` → `Tms9900CodeGenerator.generate()` → `assignBanks()`. Functions not mentioned in `--bank` are packed by the greedy first-fit algorithm as before. Invalid bank IDs and unknown function names produce clear error messages.
- **Multi-bank test** (`CompilerPipelineTest.forcedBankAssignmentCreatesCrossBankTrampolineStubs`) compiles a source with `helper` forced to bank 1, then verifies: `samsPageCount = 4` (2 banks), `helper` is in bank 1, a `$$stub_b0_helper` trampoline stub exists in bank 0, and the binary has 2 banks in the output.
- Additional tests: `forcedBankToZeroWithEntryWrapperInZero` (forcing to bank 0 works), `unknownFunctionBankForceThrows` (unknown function name gives `IllegalArgumentException`).
- Added `compileExampleCrossbankForce` Gradle task to build `crossbank.fc` with `--bank helper:1` as a convenience.
- **Bug fix: Cross-bank trampoline bank encoding was wrong.** The trampoline data words used `0x6000 | (bankId << 1)` (e.g., bank 1 → `0x6002`) instead of plain bank integers (`0`, `1`). The FC SAMS trampoline at `>2004` expects the 3-word data structure `{target_bank, return_bank, func_addr}` with plain bank IDs, matching the `FC_SAMS_VOIDBANKED` macro convention in `fcmd/fcsdk/api.h`. Fixed by removing the `0x6000 | (bankId << 1)` encoding and writing raw bank IDs. This caused CROSSBNK to fail at runtime — bank switching would map incorrect SAMS pages, so `helper`'s `tputs` call was never reached.
- All 109 tests pass.

- **Phase 4 complete.** All five samples (`hello`, `args`, `counter`, `globals`, `execdemo`) have been compiled and validated under Force Command in MAME emulation.
- Fixed comparison operator bug in `Tms9900CodeGenerator.emitBinaryOperation` (lines 908-911) where `<`, `<=`, `>`, `>=` used the wrong TMS9900 branch mnemonics due to the R1=right/R2=left register assignment from `emitBinary`. The dispatch table entries for `<` and `<=` used `JLT`/`JLE` (which test `right < left`/`right <= left`) instead of `JGT`/`JHE` (`right > left`/`right >= left` = `left < right`/`left <= right`). Fixed `>` and `>=` as well. All tests pass.
Reason: MAME emulation of `counter.fc` showed R1=0 at the return point instead of the expected 5.

### 2026-05-10

- Replaced `api.lst` with `fc_api_signatures.txt` as the FC API metadata source. The new format includes ordinal, return type, function name, parameter types, and an `UNSUPPORTED` flag for APIs that use structs or function pointers not yet available in the language.
Reason: the compiler now validates extern declarations against known FC API signatures, catching return type mismatches, wrong parameter types, and wrong parameter counts at compile time.

- Added `ApiRegistry.isKnown()` for non-throwing API name checks and updated `ApiSymbol` to carry return type, parameter types, and unsupported status.
Reason: semantic analysis needs to distinguish known FC APIs from arbitrary extern declarations and reject APIs that use unsupported types.

- Added semantic validation of extern function declarations against known FC API signatures. The compiler now emits errors for return type mismatches, parameter type mismatches, parameter count mismatches, and use of unsupported FC APIs.
Reason: previously the compiler accepted any extern declaration verbatim, which could produce silent ABI mismatches at runtime if the user's declaration differed from the actual FC API.

- Added `ApiRegistryTest` with focused tests for signature loading, name lookup (with and without `` prefix), unsupported API detection, and signature description formatting. Added semantic analyzer tests for FC API validation error messages and acceptance of correct declarations.
Reason: the new validation surface needs explicit test coverage for each error path.

- Updated all existing tests and example programs to use correct FC API signatures (e.g. `extern void tputs(char*)` instead of `extern int tputs(char*)`).
Reason: the new validation catches these mismatches, so the test suite and examples must match the actual FC API contract.

- Added test-only API entry `eight_args` to `fc_api_signatures.txt` for the 8-argument code generation test.
Reason: the backend test for 8th argument passing in R8 needs a known FC API entry with 8 parameters.

### 2026-05-09

- Added a phased version 1 bring-up checklist near the top of `execplan-compiler.md` and marked the completed native-backend milestones.
Reason: the repository now has enough implemented native functionality that the remaining version 1 work is easier to track as an explicit checklist.

- Completed the phase 3 native-backend bring-up items and updated the ABI and grammar docs to match the implementation.
Reason: version 1 native coverage now includes indexed arrays, broader arithmetic/codegen, richer global initializers, and documented frame/register rules.

### 2026-05-04

- Removed `docs/bytecode-spec.md`.
Reason: the VM module format is no longer part of the product architecture.

- Removed `runtime/ti99/` interpreter sources and bundled runtime binaries under `src/main/resources/runtime/ti99/`.
Reason: the new plan compiles directly to native TMS9900 code and no longer embeds a runtime.

- Rewrote `docs/architecture.md` around direct TMS9900 code generation.
Reason: the old host/runtime split no longer matched the intended backend design.

- Added `docs/tms9900-abi.md` with the initial FC-compatible native calling-convention baseline.
Reason: backend work needs an explicit ABI contract, and the current environment already establishes `R10` as stack pointer, `R1-R7` argument passing, and `R1` as the version 1 scalar return register, while wider scalars remain deferred.

- Removed the old `bytecode/` Java package, its tests, and the obsolete `RuntimeImage` helper.
Reason: the native backend now owns the active compiler path, so the VM-era implementation surface was dead code and a maintenance hazard.

- Rewrote `execplan-compiler.md` for a native-code backend plan.
Reason: the previous plan was organized around a bytecode VM, which is now a retired direction.

### 2026-04-18 to 2026-04-21

- Bootstrapped the Gradle project, implemented the lexer, parser, semantic analysis, IR lowering, CLI compile flow, sample program, and supporting tests.
Reason: these front-end and workflow pieces remain valuable and form the base of the native-code migration.

- Implemented a bytecode backend, runtime embedding path, and interpreter-oriented packing flow.
Reason: this work validated parts of the pipeline and target constraints, but it is now historical context rather than the forward plan.

## Facts From Existing `fcmd`

### Executable ABI

Force Command executable images begin at `0xA000` with a 4-word header:

- `0xA000`: `0xFC03` magic
- `0xA002`: SAMS page count
- `0xA004`: screen-safe flag
- `0xA006`: entry address

Relevant files:

- `../fcmd/b11_handleExecutable.c`
- `../fcmd/example/gcc/hello/_header.asm`
- `../fcmd/example/gcc/samshello/_header.asm`

### Loader Behavior

Flat executable:

- `header.sams == 0`
- loaded contiguously into `0xA000-0xFFFF`
- truncated at 24K by the current loader

SAMS executable:

- `header.sams != 0`
- requires SAMS
- first `header.sams` pages are banked code pages for `0xA000-0xBFFF`
- remaining file content is loaded into `0xC000-0xFFFF` and extra SAMS pages

Relevant files:

- `../fcmd/b11_handleExecutable.c`
- `../fcmd/example/gcc/samshello/linkfile`
- `../fcmd/example/gcc/samshello/README.md`

### Memory Already Reserved By Force Command

Do not use `0x2000-0x3FFF` as general program RAM.

Important ABI locations:

- `0x2000`: FC API dispatcher pointer
- `0x2002`: FC SAMS trampoline data pointer
- `0x2004`: FC SAMS trampoline entry
- `0x2008-0x202C`: GCC runtime branch stubs
- `0xA006`: entry vector used by `bk_runExecutable`

Relevant files:

- `../fcmd/example/gcc/fcsdk/api.h`
- `../fcmd/example/gcc/fcsdk/fc.ld`
- `../fcmd/b0_runext.c`
- `../fcmd/b0_fc_api.c`
- `../fcmd/api_data.c`

### SAMS Model

SAMS maps 4K pages into:

- `0x2000-0x3FFF`
- `0xA000-0xFFFF`

The existing `fcmd` code already treats the upper mapping as the program execution area and models one logical 8K code bank as two 4K SAMS pages.

Relevant files:

- `../fcmd/b0_sams.c`
- `../fcmd/b0_sams.h`
- `../fcmd/b0_sams_tramp.asm`
- `../fcmd/example/gcc/samshello/README.md`

### Native Call Baseline

When running under the Force Command environment:

- `R10` is the current stack pointer
- `R0` is not typically used for parameters because some instructions restrict how it can be used
- function calls typically use `R1-R7` for parameter passing
- `R1` holds scalar return values
- this matches the native pattern already used by GCC in the same environment

This should be treated as the version 1 ABI baseline unless a specific FC integration point requires a documented exception.

## Recommended Overall Architecture

Split the project into three parts:

- Java host front end
- TMS9900 native backend
- executable packer and TIFILES writer

### Why This Split

- The compiler stays portable and self-contained in Java.
- The front end remains insulated from target-specific instruction and memory details.
- The TMS9900-specific complexity is explicit in one backend instead of hidden behind a runtime.
- Executable layout stays a separate concern from parsing, semantics, and instruction selection.

## Migration Strategy

- Preserve the lexer, parser, semantic analysis, IR, grammar document, and sample programs.
- Remove or replace bytecode- and runtime-specific classes incrementally instead of trying to rewrite the entire repository in one change.
- Reuse the existing knowledge of FC header encoding, API metadata generation, and TIFILES output.
- Introduce the native backend in parallel with the current front end, then delete the retired bytecode path once the new end-to-end compile flow works.
- Keep tests passing at each layer as the backend boundary moves.

## Recommended v1 Native Execution Model

### Bring-Up Sequence

Bring up the native backend in this order:

1. Generate a flat native executable that fits inside the fixed loader window.
2. Prove startup, function calls, locals, globals, branches, and at least one FC API call.
3. Move code layout to SAMS-aware banked text once the core backend is stable.

This keeps the first runnable target small while still preserving the final SAMS-aware direction.

### Core Native Model

- `int` is 16-bit.
- `char` is 8-bit.
- `bool` is 16-bit with `0` or `1`.
- Near pointers (always-resident `0xC000-0xDFFF`) are native 16-bit CPU addresses.
- Heap pointers are 32-bit handles `{offset:12, pad:4}` + `{page_id:16}`, dereferenced via `__deref_handle`.
- Version 1 arithmetic should stay 16-bit.
- 32-bit integer support is deferred to a later backend pass.
- The compiler statically distinguishes near and heap pointers — globals/resident data are near, `malloc` return values are heap handles.
- Floating-point support is deferred and should eventually use the high-speed ROM routines exposed by Force Command.

### Backend Style

Use a two-step backend:

- lower `ModuleIr` into a TMS9900-oriented backend IR or pseudo-assembly with explicit labels, stack slots, symbols, and addressing modes
- encode that backend form into final machine-code bytes plus relocation records

Version 1 should avoid a full register allocator. Start with:

- one documented workspace/register convention for all generated functions
- `R10` as the stack pointer throughout generated code
- `R1-R7` as the primary argument registers, matching the FC/GCC convention
- `R1` as the primary word-sized return register
- fixed scratch registers chosen from the non-argument, non-return register set where practical
- stack slots for locals, spills, and overflow arguments addressed from the `R10` stack convention
- simple branch and call lowering with fixups resolved after layout

### Function And Startup Model

- Source code should continue to define `main`.
- The executable entry address in the FC header should point at a compiler-emitted startup stub in bank 0.
- The startup stub should preserve a valid `R10` stack, prepare the argument pointer for `main`, pass it using the documented native calling convention, and return cleanly to Force Command after `main` completes.
- Prefer a fully materialized load image in version 1 so initialized data already exists in memory when execution begins.
- Keep file-scope initialization simple enough that the startup stub does not need a general-purpose constructor system.

## Non-Goals (Permanently Out Of Scope)

The following features will never be implemented. Public documentation should
not reference them.

- preprocessor / macros
- `goto` and labels
- 32-bit integer arithmetic and wider scalar ABI support
- non-constant file-scope initializers requiring startup constructor execution
- full C compatibility

## Possible Future Work

These features are not implemented but could be added later.

- variadic functions (`...`)
- ternary (`? :`) operator
- pointer subtraction
- generic `void*` pointer type
- bitfields

### Recommended Source Entry Model

Use source-level:

```c
int main(char* args)
```

Allow `int main(void)` later if needed, but keep one canonical source entry shape during bring-up.

The compiler-generated startup stub owns the loader-facing ABI. User code stays focused on `main` rather than on Force Command entry mechanics.

## FC API Integration

Do not try to parse `../fcmd/example/gcc/fcsdk/api.h` in version 1.

Instead:

- treat `src/main/resources/fc_api_signatures.txt` as the source of truth
- generate compiler-side API metadata from that list
- keep accepting both bare API names like `tputs` and source-level names like `tputs`
- lower `extern` calls to native external-call sites or compiler-generated call veneers

Why:

- `api.h` is macro-heavy and tied to the GCC/native environment
- `fc_api_signatures.txt` is much easier to consume deterministically and includes full type metadata
- the list order already acts as the ABI source in the surrounding toolchain

### API Coverage Plan

Version 1 supports first:

- terminal output
- string functions
- numeric conversion helpers
- environment variable helpers
- `exec`

Later add:

- file APIs
- directory APIs
- socket and TIPI APIs
- struct-heavy APIs

### Pointer Passing Rule

- Pass native 16-bit addresses directly to FC APIs for always-resident data (`0xC000-0xDFFF`).
- For heap handles (32-bit), the compiler calls `__deref_handle` in the argument push sequence and passes the resident 16-bit address directly. Compile-time error if a single FC API call receives >2 handle arguments (enforced by the 2-window LRU limit).
- The compiler statically knows which pointers are always-resident (globals, stack addresses) and which are heap handles (`malloc`/`calloc` return values).
- Lower API call arguments through `R1-R7` first, with stack overflow arguments handled by the compiler ABI once that part of the call sequence is finalized.
- The explicit far-data helper `cc_deref_handle` handles paging transparently. The compiler emits `MOV @0x2036, R2; BL *R2` before accessing any heap pointer (loading the helper address from FC's fixed data pointer at 0x2036).

## Executable Format Produced By The Compiler

The compiler should emit one TIFILES PROGRAM file containing:

- FC header
- native text and data image

### FC Header

- magic = `0xFC03`
- SAMS page count = `0` for flat bring-up or the banked-text page count for SAMS-native output
- screen-safe flag = `0xFCFC` by default (screen-safe). Pass `--not-screen-safe` to write `0x0000` (FCMD will reset screen on return).
- entry = compiler-emitted startup entry address in bank 0

### Native Image Layout

For flat bring-up:

- one contiguous executable image loaded into `0xA000-0xFFFF`
- code, literals, and globals kept within the fixed loader window

For SAMS-aware output:

- first `header.sams` pages hold banked text for `0xA000-0xBFFF`
- remaining payload holds fixed text, literals, globals, and other directly addressable data in `0xC000-0xFFFF`
- banked text entry code stays in bank 0

The compiler's internal object model should track at least:

- named sections for text, rodata, and data
- symbols for functions, globals, literals, externs, and entry points
- relocations for absolute addresses, branches, and calls

Prefer a fully laid out memory image in version 1, even if that means explicitly emitting zero-filled storage instead of optimizing a separate `bss` concept at first.

## Direct TIFILES / FIAD Output

Version 1 should write a 128-byte TIFILES header in Java.

For PROGRAM files:

- header starts with `0x07` plus `TIFILES`
- file type flag should indicate PROGRAM
- sectors = payload size rounded up to 256-byte sectors
- EOF offset = bytes used in last sector
- record fields = zero for PROGRAM
- filename = derived from output name, uppercased and truncated to TI limits

The Force Command loader only cares about the PROGRAM file payload, but direct TIFILES output matches the requested workflow and current examples.

Reference material:

- `../fcmd/example/gcc/virgil/tifiles.h`
- `../fcmd/example/gcc/hello/README.md`
- external TIFILES documentation used during planning

## Java Compiler Structure

Recommended package split after migration:

```text
compiler/
  cli/
  lexer/
  parser/
  ast/
  sema/
  ir/
  backend/
    tms9900/
  api/
  pack/
  tifiles/
  util/
```

The current `bytecode/` package is legacy implementation surface and should be removed or renamed once the native backend replaces it.

### Host-Side Pipeline

- tokenize source
- parse to AST
- resolve symbols and types
- lower to `ModuleIr`
- lower `ModuleIr` to a TMS9900-oriented backend form
- lay out frames, stack slots, sections, and symbols
- encode machine code and data
- resolve relocations during final layout
- build FC executable image
- write TIFILES PROGRAM file

### Parser Choice

Use:

- recursive-descent for declarations and statements
- Pratt parsing for expressions

Do not use a parser generator in version 1.

### Dependency Strategy

Prefer:

- Java 17 LTS
- no runtime dependencies beyond the JDK for version 1

This keeps the compiler portable and easy to build.

## Build System

The Java compiler project should continue using Gradle with the Groovy DSL.

Current baseline:

- `settings.gradle`
- `build.gradle`
- Gradle wrapper committed in `gradlew`, `gradlew.bat`, and `gradle/wrapper/*`
- Java toolchain set to 17
- main class `com.jedimatt42.expanse.Main`

## Specs To Maintain

Create and maintain these design docs alongside the implementation:

- `docs/language-grammar.md`
- `docs/architecture.md`
- `docs/tms9900-abi.md`
- `docs/tms9900.md`

The compiler implementation should follow these documents unless the target ABI changes, in which case the docs must be updated first or in the same change.

## Suggested Milestones

### Phase 1: Native Backend Spec

Deliverables:

- native backend plan in `execplan-compiler.md`
- updated architecture document
- initial `docs/tms9900-abi.md`
- documented pointer model and source entry model
- documented use of `R10` as stack pointer, `R1-R7` as argument registers, and `R1` as the version 1 return register
- documented flat-image and SAMS-image packing strategy

Success criteria:

- there is one written backend contract that code generation and packing can both target

### Phase 2: Front-End Migration Boundary

Deliverables:

- keep lexer, parser, semantic analysis, and `ModuleIr` green
- isolate or remove bytecode-specific dependencies from orchestration code
- identify what can be reused from API metadata and packer code

Success criteria:

- the front end can produce a stable machine-neutral IR without depending on the retired VM design

### Phase 3: Backend Foundation

Deliverables:

- TMS9900 backend package scaffolding
- backend IR or pseudo-assembly model
- frame-layout logic around the `R10` stack convention
- symbol and relocation model
- instruction encoder for the first required subset

Success criteria:

- the compiler can encode straight-line arithmetic, local loads and stores, branches, and returns into deterministic machine-code bytes

### Phase 4: Startup, Calls, And Globals

Deliverables:

- compiler-generated startup stub
- source `main` lowering
- function call convention for generated code
- string literal and global data layout
- `extern` FC API call support

Success criteria:

- a compiled `hello` program can call `tputs` and return cleanly to Force Command

### Phase 5: Executable Packer Migration

Deliverables:

- native-section input to `ExecutablePacker`
- native entry-point handling in the FC header
- TIFILES output wired to the new backend
- optional flat-image bring-up mode if it shortens validation time

Success criteria:

- the compiler emits a loadable FC image and PROGRAM file without any runtime payload

### Phase 6: SAMS-Aware Native Layout

Deliverables:

- banked text layout for `0xA000-0xBFFF`
- call and branch support across final layout boundaries
- packer support for SAMS-native images

Success criteria:

- the compiler can grow beyond the flat loader window without changing the source language or front-end pipeline

### Phase 7: Samples And Validation

Deliverables:

- `hello`, `args`, `counter`, `globals`, `execdemo` (original smoke tests)
- `langtest.xfc` — comprehensive language feature test with 76 numbered test cases
- `str.xfc` — FC string API tests
- `sams.xfc` — FC SAMS memory API tests
- `term.xfc` — FC terminal/display API tests
- `dsr.xfc` — FC DSR file API tests (deferred — needs source-level struct declarations for PAB/DSR metadata)

Success criteria:

- the examples load under Force Command
- they produce expected output under emulator or hardware testing
- disassembly and map output are stable enough to debug regressions quickly
- each API test file exercises its section's FC entry points and validates return values or side effects

## Validation Plan

### Unit Tests

- lexer tokens
- parser precedence
- semantic errors
- IR lowering shape
- frame layout
- instruction encoding
- relocation fixing
- FC header generation
- TIFILES header generation

### Golden Tests

- expected machine-code bytes for tiny functions
- expected startup stub bytes or disassembly for hello-world
- expected FC outer header bytes
- expected TIFILES metadata bytes
- expected symbol and relocation tables from the internal object model

### Integration Tests

- compile hello-world
- compile loop and math sample
- compile API-call sample
- verify produced file structure and entry address
- manually or emulator-test under Force Command

### Compiler Diagnostics

Add host-side debug outputs instead of runtime tracing:

- backend listing or disassembly dump
- symbol map dump
- relocation dump
- frame-layout dump

These diagnostics should make backend bring-up visible without depending on a separate runtime.
When practical, keep generated assembly listings and disassembly output easy to compare against `/home/matthew/toolchains/xdt99-3.6.5/xas99.py` and `/home/matthew/toolchains/xdt99-3.6.5/xda99.py` behavior.

## Main Risks

### Backend Bring-Up Risk

Risk:

- direct native code generation is a larger first step than emitting VM instructions

Mitigation:

- keep the backend small and explicit
- start with flat images and a minimal instruction subset
- add banked text only after the basic ABI works

### Calling Convention Risk

Risk:

- the TMS9900 workspace and call discipline can become inconsistent across generated code, startup code, and FC API calls

Mitigation:

- define one compiler-owned ABI early in `docs/tms9900-abi.md`
- align the first ABI pass with the observed FC/GCC baseline of `R10` stack, `R1-R7` argument registers, and `R1` 16-bit return values
- generate all startup and call stubs from that ABI
- add golden tests for prologues, epilogues, and call sequences

### Code Size And Banking Risk

Risk:

- native code may outgrow the flat loader window sooner than expected

Mitigation:

- treat flat output as a bring-up step, not the final architecture
- keep hot code small and monitor text size from the start
- add SAMS banked text once the fixed-region backend is stable

### Pointer And Memory-Model Risk — 32-Bit Handle Overhead

Risk:

- 32-bit heap handles break the simple 16-bit native pointer model, requiring a runtime helper for every dereference
- FC API calls expecting 16-bit pointers need handle deref in argument push; limited to 2 handles per call (2-window LRU limit)
- The `__deref_handle` helper must fit in the `0x6000-0x7FFF` cartridge ROM area

Mitigation:

- Emit only 2 instructions (`LI R1, handle_addr; BL @__deref_handle`) per dereference — the overhead is constant regardless of fast/slow path
- Always-resident pointers (`0xC000-0xDFFF`) pass directly to FC APIs with no overhead
- Handle args are deref'd to resident addresses in the argument push sequence; no bounce-buffer copy needed
- Compile-time check rejects >2 handle arguments in a single FC API call, enforced by the 2-window LRU limit
- The 2-slot LRU ledger keeps the common case fast: 2 concurrent resident pages are enough for most working-set patterns
- Allocate the helper into FC cartridge ROM space (`0x6000-0x7FFF`) via the packer, linking it as a known-address intrinsic

### ABI Drift Risk

Risk:

- `fc_api_signatures.txt` changes and invalidates generated API bindings

Mitigation:

- generate compiler-side API metadata from the same source list
- stamp or validate an API metadata version in the build when practical

## Recommended First Demo Programs

- `hello`: print text via `tputs`
- `args`: echo the command-line string
- `counter`: integer math and loops
- `globals`: read and write file-scope storage
- `execdemo`: call `exec`

## Immediate Next Step

Phase 5 is complete. Next: Phase 6 (banked data via far pointers).

## References Used For This Plan

Local codebase:

- `../fcmd/b11_handleExecutable.c`
- `../fcmd/b0_sams.c`
- `../fcmd/b0_sams.h`
- `../fcmd/b0_runext.c`
- `../fcmd/b0_fc_api.c`
- `../fcmd/b0_sams_tramp.asm`
- `../fcmd/api_data.c`
- `src/main/resources/fc_api_signatures.txt`
- `../fcmd/example/gcc/hello/README.md`
- `../fcmd/example/gcc/samshello/README.md`
- `../fcmd/example/gcc/samshello/linkfile`
- `../fcmd/example/gcc/fcsdk/api.h`
- `../fcmd/example/gcc/fcsdk/fc.ld`
- `../fcmd/example/gcc/virgil/tifiles.h`

External references used during planning:

- TI-99/4A memory map summaries
- TMS9900 architecture manuals
- SuperAMS technical notes
- TIFILES format documentation
- `/home/matthew/toolchains/xdt99-3.6.5/xas99.py` assembler
- `/home/matthew/toolchains/xdt99-3.6.5/xda99.py` disassembler
