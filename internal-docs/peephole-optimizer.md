# Path B: Post-Generation Peephole Optimizer

A general optimization pass that runs on the `FunctionBuilder`'s decoded instruction sequence
between emission and `finalize()`. Catches patterns missed by emission-time fixes (Path A),
handles arbitrary instruction sequences, and subsumes all previously deferred peephole items
(branch cleanup, redundant move removal, stack adjustment folding, local copy propagation,
common literal reuse).

## Architecture

```
FunctionBuilder
  ├── words: List<Integer>              (raw 16-bit words)
  ├── instructions: List<InstructionSeed>
  ├── labels: Map<Integer, Integer>     (labelId → wordOffset)
  ├── patches: List<Patch>
  │
  └── optimize()  ← NEW pass, called at start of finalize()
         │
         ├─ 1. Decode instructions from words + InstructionSeed metadata
         ├─ 2. Find basic-block boundaries from labels + branches
         ├─ 3. Run dataflow analysis within each block
         ├─ 4. Apply rewrite rules
         └─ 5. Re-encode optimized instructions → new words + adjusted labels
```

## File

New file: `src/main/java/com/jedimatt42/expanse/backend/tms9900/PeepholeOptimizer.java`

Entry point:
```java
public class PeepholeOptimizer {
    public static void optimize(
        List<Integer> words,
        List<InstructionSeed> instructions,
        Map<Integer, Integer> labels,
        List<Patch> patches
    );
}
```

## Stage 1: Instruction Decoding

Reconstruct structured `DecodedInstruction` records from the raw word array using mnemonic
boundaries from `InstructionSeed`.

### `DecodedInstruction` record

```java
record DecodedInstruction(
    int wordIndex,           // starting word index in the words array
    int wordCount,           // number of 16-bit words
    String mnemonic,         // "MOV", "LI", "AI", "C", "JMP", etc.
    OperandType opType1,     // register | immediate | indexed | indirect | absolute | label | none
    int reg1,                // first register (-1 if none)
    int reg2,                // second register (-1 if none)
    int immediate,           // immediate value (-1 if none)
    Integer refLabelId,      // referenced label ID (for branches) or null
    boolean isBranch,        // true if this is a conditional/unconditional branch
    boolean isLabel,         // true if this word position has a label
    int labelId             // -1 if not a label target
) {}
```

### Decoding rules

For each `InstructionSeed` (offset, wordCount, mnemonic, operands):

| Mnemonic                    | Decode                                                                        |
| --------------------------- | ----------------------------------------------------------------------------- |
| MOV                         | opcode bits 4-7 = source register, bits 0-3 = dest register                   |
| LI                          | word 0 bits 8-11 = register, word 1 = immediate                               |
| AI                          | word 0 bits 8-11 = register, word 1 = immediate (signed)                      |
| C                           | opcode bits 4-7 = source register, bits 0-3 = dest register                   |
| INC/DEC/CLR/NEG/INV         | opcode bits 0-3 = register                                                    |
| JEQ/JNE/JLT/JGT/JLE/JHE/JMP | low byte of word 0 = signed displacement; resolve through labels              |
| SLA/SRA/SRL/SRC             | word 0 bits 0-3 = register, bits 4-7 = count                                  |
| ANDI/ORI/CI                 | word 0 bits 8-11 = register, word 1 = immediate                               |
| SBO/SBZ/TB                  | word 0 bits 0-8 = CRU bit offset                                              |
| A/S/ANDI/ORI/XOR            | opcode bits 4-7 = source, bits 0-3 = dest (source can be register or indexed) |
| MOVB                        | same as MOV but byte operation                                                |
| B                           | register in bits 0-3, or symbolic (opcode = 0x0460 + 2-word absolute)         |

Example decoder for `MOV`:
```java
if (mnemonic.equals("MOV")) {
    int opcode = words.get(wordIndex);
    int srcReg = (opcode >> 4) & 0xF;
    int dstReg = opcode & 0xF;
    // ... build DecodedInstruction
}
```

**Label resolution:** `labels` maps `labelId → wordOffset`. If a branch instruction's
displacement points to a label, set `refLabelId`. If the current word offset has a label
entry, set `isLabel = true` and `labelId`.

## Stage 2: Basic-Block Analysis

Compute block boundaries from label positions and branch instructions.

### Algorithm

```java
List<Block> findBlocks(List<DecodedInstruction> decoded, Map<Integer, Integer> labels) {
    // A block boundary exists at:
    // 1. Every label target
    // 2. Every instruction after a branch (JMP, JEQ, JNE, etc.)
    // 3. The first instruction
    // 4. The instruction after the last instruction (end block)
    
    Set<Integer> leaders = new HashSet<>();
    leaders.add(0);  // first instruction is a leader
    
    for (int i = 0; i < decoded.size(); i++) {
        var inst = decoded.get(i);
        if (inst.isLabel()) leaders.add(i);
        if (inst.isBranch()) {
            // Next instruction is a leader (fall-through)
            if (i + 1 < decoded.size()) leaders.add(i + 1);
            // Branch target instruction is a leader
            if (inst.refLabelId() != null) {
                int targetIdx = findInstructionByLabel(decoded, inst.refLabelId());
                if (targetIdx >= 0) leaders.add(targetIdx);
            }
        }
    }
    
    // ... group instructions into blocks spanning leader → next leader
}
```

### Block record

```java
record Block(int startIdx, int endIdx) {
    // startIdx and endIdx are indices into the DecodedInstruction list
    // endIdx is exclusive (block covers [startIdx, endIdx))
}
```

## Stage 3: Local Dataflow Analysis

Run forward and backward passes within each basic block. A block has no internal branches
or labels (guaranteed by the boundary analysis).

### Forward copy propagation

Track register contents as a `Map<Integer, AvailableValue>` that maps `register → source`:

```java
sealed interface AvailableValue {}
record Constant(int value) implements AvailableValue {}
record RegisterCopy(int sourceRegister) implements AvailableValue {}
record Unknown() implements AvailableValue {}
```

Algorithm (per block):
```java
Map<Integer, AvailableValue> state = new HashMap<>();
for (int i = block.startIdx(); i < block.endIdx(); i++) {
    var inst = decoded.get(i);
    
    // Kill state for destination registers
    if (inst.dstReg() >= 0) state.put(inst.dstReg(), new Unknown());
    
    // Record available values
    if (inst.isMov() && inst.isRegisterToRegister()) {
        AvailableValue src = state.getOrDefault(inst.srcReg(), new Unknown());
        state.put(inst.dstReg(), src);  // propagate through MOV
    }
    if (inst.isLi()) {
        state.put(inst.dstReg(), new Constant(inst.immediate()));
    }
    
    // Substitute — change source operands that match available values
    // (e.g., if R2 holds a copy of R4, and inst uses R2, propose changing
    //  inst to use R4 directly)
}
```

**Rewrite rule: copy substitution**

When a `DecodedInstruction` uses register `Rd` and `state` maps `Rd → RegisterCopy(Rs)`:
- Change the instruction's source register from `Rd` to `Rs`.
- This transforms `MOV R4,R1; MOV R1,R14` into `MOV R4,R1; MOV R4,R14` (the first MOV
  can then be eliminated by dead-store elimination — see Stage 4).

### Backward liveness for dead-store elimination

Track which registers are "live" (will be read before being written) going backward
through the block:

```java
Set<Integer> live = new HashSet<>();
for (int i = block.endIdx() - 1; i >= block.startIdx(); i--) {
    var inst = decoded.get(i);
    // inst reads these registers: srcReg, reg1, reg2
    // inst writes these registers: dstReg
    
    // Mark instructions that write a register not in `live` as dead
    if (inst.writesRegister() && !live.contains(inst.dstReg())) {
        // Destination register is dead after this instruction
        // → instruction can be eliminated (if no side effects)
    }
    
    // Update liveness: reads add to live, writes remove from live
    live.remove(inst.dstReg());
    for (int r : inst.readsRegisters()) live.add(r);
}
```

**Important:** Only eliminate instructions with no side effects. Safe to eliminate:
- `MOV Ra, Rb` where Rb is dead after
- `LI Rn, val` where Rn is dead after
- `CLR Rn` where Rn is dead after
- `AI Rn, 0` where Rn is dead after

NOT safe to eliminate:
- Any store to memory (`MOV R1, *R10`, `MOV R1, @offset(R9)`)
- CRU operations (`SBO`, `SBZ`, `LDCR`, `STCR`)
- Branches (`JMP`, `JEQ`, etc.)
- Any instruction that could fault or have side effects

**Rewrite rule: dead-store removal → eliminate**

If an instruction is determined to be dead, mark it for removal. During re-encoding
(Stage 5), skip it entirely.

## Stage 4: Rewrite Rules

### Rule R1: Redundant move chain collapse

```
MOV Ra, Rb     →   MOV Ra, Rb    (keep, or eliminate if dead)
MOV Rb, Rc     →   MOV Ra, Rc    (substitute Ra for Rb)
```
When Rb is dead after the second MOV (no other reads of Rb between the two):
1. Copy propagation (Stage 3 forward pass) changes `MOV Rb,Rc` to `MOV Ra,Rc`.
2. Dead-store elimination (Stage 3 backward pass) marks `MOV Ra,Rb` as dead.
3. Result: two instructions become one: `MOV Ra, Rc`.

### Rule R2: Identity swap elimination

```
MOV Ra, Rb
MOV Rb, Ra
```
When both are register-to-register moves and no other instructions read/write
Ra or Rb between them: both instructions are dead. Neither value survives.

Detection: if `state.get(Ra) == RegisterCopy(Rb)` and `state.get(Rb) == RegisterCopy(Ra)`
at the point after both moves, and no intervening uses, both are dead.

### Rule R3: Self-move elimination

```
MOV Rn, Rn     →   (eliminate)
```
Already caught by Path A Optimization #6, but as a safety net in the peephole
optimizer: any `MOV` with equal source and destination registers is eliminated.

### Rule R4: Branch-to-next elimination

```
JMP L        →   (eliminate, fall through to L)
L: ...
```
When a branch target is the immediately following instruction, the branch is redundant.

Detection: if `JMP L` is at index `i` and `L` labels the instruction at index `i+1`.

For conditional branches (`JEQ L`, `JNE L`, etc.) with the target at `i+1`:
- The branch is a no-op (if the condition is true, we fall through; if false, we also fall through).
- Eliminate the conditional branch entirely.

### Rule R5: Jump-to-jump chain collapsing

```
JMP L1       →   JMP L2
...
L1: JMP L2
```
Change the first `JMP` to directly target `L2`, then (if `L1` has no other references)
eliminate the `L1` label and the `JMP L2` stub.

Detection: find all `JMP` instructions that target a label immediately before another
`JMP`. Walk the chain to the final non-`JMP` target.

### Rule R6: Stack adjustment folding

```
AI R10, -N       →   AI R10, -(N-M)    (net adjustment)
AI R10, +M       →   (if N==M, eliminate both)
```

Detection: two adjacent `AI R10,` instructions with no intervening label, no intervening
instruction that reads R10 (e.g., `MOV *R10+`), and no intervening instruction that depends
on exact stack position.

Combine the two adjustments into one: `AI R10, -(N-M)` (with sign handling).

Also fold with `DECT R10` or `INCT R10`:
```
DECT R10         →   AI R10, -(2+M)
AI R10, +M
```
But `DECT`/`INCT` are single-word, so folding may expand code size. Only fold when
the result is a single instruction (i.e., when N and M cancel or produce a net
adjustment of 1, 2, or -2 that can use `INC`/`INC`/`DECT`/`INCT`).

### Rule R7: Constant load simplification

```
LI  Rn, >0000   →   CLR Rn
```
Already handled by `Asm.li()` (`docs/tms9900-abi.md` mentions this). Redundant here
but worth noting as a safety net.

```
AI  Rn, >0000   →   (eliminate)
```

### Rule R8: Dead `MOV` after `LI`/`AI`

```
LI  Rn, val     →   LI  Rn, val    (keep)
MOV Rn, R1      →   (eliminate if dest is dead)
```
If `R1` is immediately overwritten (e.g., by the next instruction `LI R1, ...`),
the `MOV Rn, R1` is dead. Combined with R1-through-pattern detection:

```
MOV R4, R1      →   (eliminate — R1 is dead before use)
LI  R1, >00FF   →   LI R1, >00FF   (keep)
```

This specifically catches the pattern the user reported, in cases where it arises
from complex expression nesting (not caught by Path A).

### Rule priority

Rules are applied in order within a fixed-point loop:
1. Self-move elimination (R3)
2. Branch-to-next elimination (R4)
3. Copy propagation (R1 applied via forward pass)
4. Dead-store elimination (R2, R8 applied via backward pass)
5. Jump chain collapsing (R5)
6. Stack adjustment folding (R6)
7. Constant load simplification (R7)

Continue iterating until no rules fire or a maximum iteration count (e.g., 10) is reached.

## Stage 5: Re-encoding

After rules have been applied to the `DecodedInstruction` list, rebuild the `words` array:

```java
void reencode(
    List<DecodedInstruction> optimized,
    List<Integer> words,
    List<InstructionSeed> instructions,
    Map<Integer, Integer> labels,
    List<Patch> patches
) {
    words.clear();
    instructions.clear();
    Map<Integer, Integer> oldToNewLabelOffset = new HashMap<>();  // labelId → new byte offset
    Map<Integer, Integer> newLabelId = new HashMap<>();           // old wordIdx → new wordIdx
    
    for (var inst : optimized) {
        if (inst.isRemoved()) continue;
        
        int startWord = words.size();
        // Re-encode the instruction from its fields
        encodeInstruction(inst, words, patches);
        int wordCount = words.size() - startWord;
        instructions.add(new InstructionSeed(startWord * 2, wordCount,
            inst.mnemonic(), inst.operandStrings(), inst.comment()));
    }
    
    // Recompute label positions: for each label, find its instruction's new word offset
    labels.clear();
    for (var entry : oldLabelOffsets.entrySet()) {
        int labelId = entry.getKey();
        int oldWordIdx = entry.getValue() / 2;
        // Find the instruction that sits at oldWordIdx
        int newIdx = findNewIndex(oldWordIdx, optimized);
        if (newIdx >= 0) {
            labels.put(labelId, newIdx * 2);
        }
    }
    
    // Re-resolve branch patches (displacements changed due to instruction removal)
    for (Patch patch : patches) {
        if (patch.kind() == RELATIVE_BYTE) {
            // Recompute displacement based on new positions
        }
    }
}
```

The `encodeInstruction()` method is the inverse of the decoder from Stage 1 —
it writes the appropriate opcode and operand words based on the decoded instruction fields.

**Alternative approach (simpler):** Instead of re-encoding from scratch, the optimizer
can work in-place on the `words` list by marking removed instructions and letting
`finalize()` skip them during expansion. This avoids the complexity of re-encoding
and lets the existing `Patch` resolution logic handle branch displacement recomputation.

The in-place approach works as follows:
1. The optimizer identifies sequences of words to remove.
2. Rather than physically removing them (which shifts all subsequent indices), the
   optimizer adds entries to a `Set<Integer> deadWordIndices` in `FunctionBuilder`.
3. `finalize()` skips dead words during the expansion pass, similar to how it skips
   the old branch words when inserting expanded long-branch sequences.
4. Label positions are adjusted to account for dead words before them.

This is simpler but adds complexity to `finalize()`. The re-encoding approach is
cleaner architecturally.

## Integration

### `FunctionBuilder.finalize()` changes

```java
private FinalizedFunction finalize(Map<String, Integer> symbolAddresses) {
    // NEW: Run peephole optimizer before resolving patches
    if (optimizationEnabled) {
        PeepholeOptimizer.optimize(words, instructions, labels, patches);
    }
    
    // ... existing patch resolution and branch expansion logic ...
}
```

Add an `optimizationEnabled` flag (default `true`, settable via CLI for debugging):

```java
private final boolean optimizationEnabled;

private FunctionBuilder(String name, int parameterCount, int localCount, boolean enableOpt) {
    this.name = name;
    this.parameterCount = parameterCount;
    this.localCount = localCount;
    this.optimizationEnabled = enableOpt;
}
```

Thread the flag through `Tms9900CodeGenerator.generate()` → `lowerFunction()` → `FunctionBuilder`.

### CLI option

Add `--no-optimize` to disable the peephole pass for comparison/testing:

```java
// In Main.java / CompilerCli.java
boolean optimize = !args.contains("--no-optimize");
```

## Testing

### Unit tests in `PeepholeOptimizerTest`

Test each rewrite rule in isolation with synthetic instruction sequences:

```java
@Test void redundantMoveChainCollapse() {
    var words = new ArrayList<>(List.of(
        encodeMov(4, 1),   // MOV R4, R1
        encodeMov(1, 14),  // MOV R1, R14
        encodeLi(1, 0x00FF) // LI R1, >00FF
    ));
    var instructions = buildSeeds(words);
    var labels = new HashMap<Integer, Integer>();
    var patches = new ArrayList<Patch>();
    
    PeepholeOptimizer.optimize(words, instructions, labels, patches);
    
    // Expected: MOV R4, R14; LI R1, >00FF
    assertThat(words).containsExactly(
        encodeMov(4, 14),
        encodeLi(1, 0x00FF)
    );
}
```

```java
@Test void stackAdjustFolding() {
    var words = new ArrayList<>(List.of(
        encodeAi(10, -8),    // AI R10, -8
        encodeAi(10, 4)      // AI R10, 4
    ));
    // ... expected: AI R10, -4
}
```

### Integration tests in `Tms9900CodeGeneratorTest`

Use the existing `generate()` helper to compile `.xfc` fragments and verify:

```java
@Test void peepholeRemovesR1DetourInNestedExpression() {
    var module = generate("""
        int f(int a, int b, int c) {
            return (a + b) + c;
        }
    """);
    var func = module.nativeFunctions().get("f");
    // The inner (a + b) must still left→R14; the outer should not
    // contain MOV Rn,R1 immediately followed by MOV R1,R14.
    assertDoesNotContainSequence(func, "MOV R4, R1", "MOV R1, R14");
}
```

### Golden tests

Update existing golden test expectations in `GoldenValidationTest` to match the
smaller output sizes. Run all example compilations and verify correct behavior
under MAME emulation.

## Impact Analysis

### Code size reduction estimates

| Pattern                           | Instructions saved per occurrence | Occurrences in a typical function |
| --------------------------------- | --------------------------------- | --------------------------------- |
| R1 detour via MOV chain collapse  | 1 (2 bytes)                       | 1-3 per binary expression         |
| Dead store from overwritten value | 1 (2 bytes)                       | 0-2 per binary expression         |
| Stack adjustment folding          | 1 (2-4 bytes)                     | 0-1 per function                  |
| Branch-to-next                    | 1 (2 bytes)                       | 0-2 per switch/if-else            |
| Jump chain collapsing             | 0-1 (0-2 bytes)                   | Rare                              |

Expected total savings: 5-15% additional code size reduction on top of Path A,
depending on expression density.

### Correctness analysis

The peephole optimizer must be conservative:
- Never eliminate store instructions (`MOV R1, *R10`, `MOV R1, @addr`)
- Never eliminate instructions with implicit side effects (CRU, branches)
- Preserve all label positions and branch targets
- Handle patches (symbol references) as opaque — never eliminate or modify a `LI R1, @symbol`
  because the symbol address is resolved after the optimizer runs

The simplest safe approach: **only optimize within register-to-register moves and integer
immediate loads**. Leave memory operations, branches, labels, and symbolic references alone.
This already covers the majority of waste patterns.

## Relationship to Other Phases

- **Phase 9 / Path A** (`docs/emission-time-optimizations.md`): Path A prevents the most
  common R1-through patterns at emission time. Path B catches remaining cases from nested
  expressions, indirect paths, and function calls.

- **Phase 9 / Branch cleanup** (deferred from `execplan-compiler.md`): Subsumed by Rules R4-R5.
  Mark as complete when this pass is implemented.

- **Phase 9 / Redundant move removal** (deferred): Subsumed by Rules R1-R3, R8.

- **Phase 9 / Stack adjustment folding** (deferred): Subsumed by Rule R6.

- **Phase 9 / Local copy propagation** (deferred): Subsumed by Rules R1, R8.

- **Phase 9 / Common literal/global address reuse** (deferred): Not directly addressed by
  this peephole pass. Would require a separate analysis to identify frequently-used literals
  and pin them to a callee-saved register. Deferred further.
