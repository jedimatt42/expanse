# Register Usage Plan — Scope A + Scope B

## Motivation

Recent investigation of `../fcmd/trampoline.asm`, `../fcmd/api.asm`, and GCC
documentation confirmed that GCC-generated FC API functions treat
`R12`–`R15` as general-purpose callee-saved registers.  If a GCC function
clobbers any of them, it saves and restores them before returning.  This means:

- Our generated code can use `R12`–`R15` freely.
- GCC functions preserve them across external (`extern`) calls — no save
  needed at the call site.
- If our generated functions use them, they must be saved/restored at function
  entry/exit (standard callee-save convention).

This document plans two scopes of work:

- **Scope A** – fix a latent bug in the CRU built-in code (uses `R13` as a
  throw-away temp, clobbering a callee-saved register).
- **Scope B** – add `R14`/`R15` as available general-purpose working registers,
  with proper callee-save prologue/epilogue support.

---

## Scope A: Fix the CRU `R13` Clobber

**Problem**

`emitCruWithR12Setup` at `Tms9900CodeGenerator.java:3785` saves `R12` into
`R13` as a temp, then restores it:

```java
builder.emit(Asm.mov(Asm.r(12), Asm.r(13)), "save R12");
builder.emit(Asm.li(12, cruBase), "set CRU base for bit " + bit);
cruInstruction.run();
builder.emit(Asm.mov(Asm.r(13), Asm.r(12)), "restore R12");
```

Per the new ABI, `R13` is callee-saved.  If the calling function — or the
caller — has a value in `R13`, the CRU operation silently destroys it.
Currently harmless because no other code uses `R13`, but it is a latent
correctness bug.

**Fix**

Replace `R13` with stack push/pop:

```java
pushRegister(12);
builder.emit(Asm.li(12, cruBase), "set CRU base for bit " + bit);
cruInstruction.run();
popInto(12);
```

The `cruBase == 0` fast path (no CRU base change) is unchanged — it never
touches `R13` or the stack.

**Impact**

- Zero changes to frame layout, prologue, epilogue, or any other code.
- All existing CRU tests pass unchanged — they assert mnemonics (`SBO`, `SBZ`,
  `TB`, `LDCR`, `STCR`), not the save mechanism.
- ~3 lines changed in one method.

**Effort:** Trivial (one file, ~10 lines touched).

---

## Scope B: Add `R14`/`R15` as Callee-Saved Working Registers

### Goal

Give the backend two additional general-purpose registers (`R14`, `R15`) that:

- Survive FC API dispatch (GCC preserves them across `BL @>2000`).
- Are preserved across internal function calls (callee-saved in our convention).
- Require **no extra save/restore at external call sites** — only at function
  entry/exit.

---

### B1. New Register Constants

**File:** `Tms9900CodeGenerator.java` near line 95

```java
private static final int REG_WORK2 = 14;
private static final int REG_WORK3 = 15;
```

Deliberately generic names — they are available for any temporary purpose:
address computation, holding values across `extern` calls, loop invariants,
etc.

---

### B2. Track Which Callee-Saved Registers a Function Uses

Add fields to `FunctionEmitter` (after line 1672):

```java
private final Set<Integer> calleeSavedUsed;           // R12–R15 used by this function
private final Map<Integer, Integer> calleeSavedOffsets;  // reg → offset from R8
```

Add a registration method:

```java
private void useCalleeSaved(int reg) {
    if (reg >= 12 && reg <= 15) {
        calleeSavedUsed.add(reg);
    }
}
```

Calls to `useCalleeSaved` are placed at every emission site that references
`R12`–`R15`:

- `useCalleeSaved(REG_SAMS)` if `needsPageSave` is true (prologue does CRU
  with R12).
- `useCalleeSaved(REG_WORK2/3)` when code is emitted that reads or writes
  `R14`/`R15`.

Compute offsets after frame-size computation (constructor, after line 1724):

```java
int fpOffset = 2;
for (int reg : calleeSavedUsed.stream().sorted().toList()) {
    calleeSavedOffsets.put(reg, fpOffset);
    fpOffset += 2;
}
```

Sorted order ensures deterministic layout.  `R12` first (if used), then `R13`,
then `R14`, then `R15`.

---

### B3. Update Frame Layout Computation

**File:** Constructor, line 1701

Before:
```java
int offset = 2;  // Start after saved FP slot
```

After:
```java
int savedRegsSize = calleeSavedUsed.size() * 2;
int offset = 2 + savedRegsSize;  // After saved FP + extra callee-saved regs
```

The existing `baseFrameSize = Math.max(2, align(offset, 2))` already accounts
for the larger offset.

**Updated memory layout** (leaf, `frameSize=N`, `K` extra regs):

```
R8/R10 → [saved R8]       offset 0
          [saved reg 1]   offset 2
          …
          [saved reg K]   offset 2K
          [params+locals]  offset 2+2K up to N
```

**Updated layout** (non-leaf, `frameSize=N`, `K` extra regs):

```
R8/R10 → [saved R8]       offset 0
          [saved reg 1]   offset 2
          …
          [saved reg K]   offset 2K
          [params+locals]
          [saved R11]      offset N  (unchanged relative to R8)
```

`R11` is still at `frameSize(R8)` — always past everything.  Total non-leaf
allocation remains `frameSize + 2`.

---

### B4. Update `hasFrame()`

**File:** `Tms9900CodeGenerator.java`, line 1914

A function that uses any callee-saved register must have a frame to save them
in:

```java
private boolean hasFrame() {
    for (ParameterIr p : function.parameters()) {
        if (referencedParams.contains(p.name())) return true;
    }
    return !function.locals().isEmpty() || needsPageSave || !calleeSavedUsed.isEmpty();
}
```

This ensures that a leaf with no params, no locals, but using `R14` still gets
a frame.

---

### B5. Update Prologue

**Leaf path** (after `AI R10, -frameSize`, before `MOV R8, *R10`):

```java
for (int reg : calleeSavedUsed.stream().sorted().toList()) {
    builder.emit(Asm.mov(Asm.r(reg),
        Asm.idx(calleeSavedOffsets.get(reg), REG_STACK)), null);
}
builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.ind(REG_STACK)), null);
builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_FRAME)), null);
```

**Non-leaf path** (after `AI R10, -(frameSize + 2)`, before `MOV R11,…`):

```java
for (int reg : calleeSavedUsed.stream().sorted().toList()) {
    builder.emit(Asm.mov(Asm.r(reg),
        Asm.idx(calleeSavedOffsets.get(reg), REG_STACK)), null);
}
builder.emit(Asm.mov(Asm.r(REG_RETURN), Asm.idx(frameSize, REG_STACK)), null);
builder.emit(Asm.mov(Asm.r(REG_FRAME), Asm.ind(REG_STACK)), null);
builder.emit(Asm.mov(Asm.r(REG_STACK), Asm.r(REG_FRAME)), null);
```

---

### B6. Update Epilogue

**Both leaf and non-leaf** (before `MOV R8, R10`):

```java
var sorted = calleeSavedOffsets.keySet().stream()
    .sorted(Comparator.reverseOrder()).toList();
for (int reg : sorted) {
    builder.emit(Asm.mov(
        Asm.idx(calleeSavedOffsets.get(reg), REG_FRAME), Asm.r(reg)), null);
}
```

Reverse order (highest register number first) is correct for any potential
register overlap.  The existing teardown — `MOV R8,R10`, `MOV *R10+,R8`,
`AI R10, frameSize-2`, `MOV *R10+,R11`, `B *R11` — is unchanged.

---

### B7. Update ABI Documentation

**File:** `docs/tms9900-abi.md`, Register Save Policy (line 52)

Before:
```
- Generated internal calls treat `R1-R7` and `R9` as caller-saved.
- Generated functions preserve `R8` as the frame pointer, restore `R10`
  to the caller-visible stack position, and preserve `R11` as the link
  register.
```

After:
```
- Generated internal calls treat `R1-R7` and `R9` as caller-saved.
- Generated functions preserve `R8` as the frame pointer, restore `R10`
  to the caller-visible stack position, and preserve `R11` as the link
  register.
- Generated functions treat `R12-R15` as callee-saved.  They are saved
  in the prologue and restored in the epilogue if the function uses them.
```

---

### B8. (Optional) Start Using R14/R15 in Expression Emission

This is where the optimization payoff comes.  Current register pressure:
- `REG_WORK` (R2) — 72 use sites, heavily used for comparisons, address math,
  funcptr handling, pointer arithmetic.
- `REG_TEMP` (R3) — 32 use sites, multiply/divide, funcptr data copy.
- `REG_SCRATCH` (R9) — also used as arg slot 7.

All three are caller-saved, so any value in them is lost across an FC API
dispatch.  This forces repeated reloads of constants (global addresses,
string literal pointers) after every `extern` call.

**Candidate pattern:** hold a frequently-used global address in `R14` across
a sequence of extern calls:

```assembly
; Before (global_addr loaded into R2 each time, gets clobbered by dispatch):
LI   R2, $$global_addr     ; before call 1
BL   @>2000                ; call — clobbers R2
LI   R2, $$global_addr     ; reload
BL   @>2000                ; call — clobbers R2

; After (R14 lives across the dispatch):
LI   R14, $$global_addr    ; load once
…                           ; use R14 however needed
BL   @>2000                ; call — R14 preserved
…                           ; still have $$global_addr in R14
BL   @>2000                ; call — R14 preserved
```

This is not required for the initial infrastructure commit.  It is a
follow-up task that picks specific emission sites where a value demonstrably
needs to survive an external call.

---

### Testing Impact

**Tests that must be updated** (their expected instruction sequences shift or
grow when `calleeSavedUsed` is non-empty):

| Test                                          | File                        | Lines   | Change                                                                                         |
| --------------------------------------------- | --------------------------- | ------- | ---------------------------------------------------------------------------------------------- |
| `generatesNativeEntryCallAndLiteralData`      | `CodeGeneratorTest.java`    | 44–65   | Frame size changes from `>FFFA` when R14/R15 used; new save/restore MOVs in prologue/epilogue. |
| `preservesReturnRegisterAcrossInternalCalls`  | same                        | 137–156 | Frame sizes for `helper` and `main` change; prologue/epilogue sequences may grow.              |
| `passesEighthExternalArgumentInR8`            | same                        | 166–181 | Unchanged — caller-side R8 save/restore around dispatch is independent.                        |
| `mainPrologueSetsUpFrameAndSavesLinkRegister` | `GoldenValidationTest.java` | 99–112  | Instruction-index-based assertions shift when prologue grows.                                  |
| `mainEpilogueRestoresFrameAndReturns`         | same                        | 115–135 | `size-N` offsets shift when epilogue grows.                                                    |

**Tests that should NOT change:**

- All CRU tests — they assert `SBO`/`SBZ`/`TB`/`LDCR`/`STCR` mnemonics, not
  the save mechanism.
- Internal-call `BL` instruction tests — the call instruction itself is
  unaffected.
- External call site tests — the `R8` save/restore pattern around `@>2000`
  dispatch is unchanged.
- All semantic/syntax tests.

**Strategy:** Land steps B1–B6 first with `calleeSavedUsed` always empty
(run all tests — they should all pass with zero delta).  Then introduce
`useCalleeSaved` calls in B8 one emission site at a time, updating the
specific test that covers that function.

---

### Recommended Implementation Order

| Step | Description                                      | Tests pass after?             |
| ---- | ------------------------------------------------ | ----------------------------- |
| A    | Fix `emitCruWithR12Setup` to use stack, not R13  | Yes (same output)             |
| B1   | Add `REG_WORK2`/`REG_WORK3` constants            | Yes (unused)                  |
| B2   | Add `calleeSavedUsed` + `useCalleeSaved()`       | Yes (empty set)               |
| B3   | Change `offset = 2 → 2 + savedRegsSize`          | Yes (empty set → same size)   |
| B4   | Update `hasFrame()` to include `calleeSavedUsed` | Yes (empty set → same result) |
| B5   | Add save loop in prologue                        | Yes (empty loop → no-op)      |
| B6   | Add restore loop in epilogue                     | Yes (empty loop → no-op)      |
| B7   | Update `docs/tms9900-abi.md`                     | N/A (docs only)               |
| —    | **All tests green**                              | —                             |
| B8   | Wire `useCalleeSaved` at specific emission sites | Update tests per site         |

The infrastructure steps (B1–B7) are a safe refactoring: zero behavior change
when committed independently.  Step B8 is where real optimization begins.

---

## Open Questions

1. **R12 in the save set when `needsPageSave` is true.**  The SAMS
   page-switch prologue sets `R12 = SAMS_CRU_BASE` and performs CRU
   operations without saving the caller's `R12`.  If a GCC caller had a value
   in `R12`, it is silently lost.  Should Scope B add `useCalleeSaved(R12)` to
   fix this?  Doing so would change frame sizes for all data-page-switching
   functions.

2. **Immediate B8 optimisations or infrastructure-only first?**  The
   infrastructure lands safely with zero test changes.  Actual optimisation
   (holding values in R14/R15 across extern calls) can be done incrementally
   in follow-up changes.
