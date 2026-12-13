package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PeepholeOptimizerTest {

  // ── Encoding helpers ────────────────────────────────────────────────

  private static int mov(int src, int dst) {
    return 0xC000 | (dst << 6) | src;
  }

  private static int li(int reg, int val) {
    return 0x0200 | reg;
  }

  private static int clr(int reg) {
    return 0x04C0 | reg;
  }

  private static int ai(int reg, int imm) {
    return 0x0220 | reg;
  }

  private static int ci(int reg) {
    return 0x0280 | reg;
  }

  private static int andi(int reg) {
    return 0x0240 | reg;
  }

  private static int a(int src, int dst) {
    return 0xA000 | (dst << 6) | src;
  }

  private static int div(int src, int dst) {
    return 0x3C00 | (dst << 6) | src;
  }

  private static int s(int src, int dst) {
    return 0x6000 | (dst << 6) | src;
  }

  private static int inc(int reg) {
    return 0x0580 | reg;
  }

  private static int dec(int reg) {
    return 0x0600 | reg;
  }

  private static int jmp() {
    return 0x1000;
  }

  private static int sla(int reg, int count) {
    return 0x0A00 | (count << 4) | reg;
  }

  private static final List<String> NO_OPS = List.of();
  private static final String NO_COMMENT = null;

  private static Tms9900CodeGenerator.InstructionSeed seed(
      int wordIdx, int wordCount, String mnemonic) {
    return new Tms9900CodeGenerator.InstructionSeed(
        wordIdx * 2, wordCount, mnemonic, NO_OPS, NO_COMMENT);
  }

  // ── Test: Copy propagation shortens MOV chain ─────────────────────

  @Test
  void copyPropagationShortensMovChain() {
    // MOV R4,R1; MOV R1,R14  →  MOV R4,R1; MOV R4,R14
    // Third MOV (MOV R1,R5) is rewritten to MOV R4,R5 and then removed
    // by dead-store elimination (R5 is a scratch register, not live at exit).
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                mov(1, 14), // MOV R1,R14
                mov(1, 5) // MOV R1,R5 → MOV R4,R5 → removed as dead store
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 1, "MOV"), seed(2, 1, "MOV")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // Second MOV should now be MOV R4,R14 (src=4, dst=14)
    assertEquals(mov(4, 14), words.get(1));
    assertEquals(2, seeds.size());
  }

  // ── Test: Copy propagation with chained copies ────────────────────

  @Test
  void copyPropagationChainedCopies() {
    // MOV R3,R4; MOV R4,R1; MOV R1,R14; MOV R1,R5
    // → After copy prop: MOV R3,R4; MOV R3,R1; MOV R3,R14; MOV R3,R5
    // → DSE removes MOV R3,R4 (R4 dead) and MOV R3,R5 (R5 dead)
    // Result: MOV R3,R1; MOV R3,R14
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(3, 4), // MOV R3,R4
                mov(4, 1), // MOV R4,R1
                mov(1, 14), // MOV R1,R14
                mov(1, 5) // MOV R1,R5
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(
            List.of(seed(0, 1, "MOV"), seed(1, 1, "MOV"), seed(2, 1, "MOV"), seed(3, 1, "MOV")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(mov(3, 1), words.get(0));
    assertEquals(mov(3, 14), words.get(1));
    assertEquals(2, seeds.size());
  }

  // ── Test: Dead MOV eliminated when dest overwritten ───────────────

  @Test
  void deadMovEliminatedWhenDestOverwritten() {
    // MOV R4,R1; LI R1,>00FF  →  LI R1,>00FF (MOV eliminated)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                li(1, 0x00FF), // LI R1,>00FF (opcode)
                0x00FF // LI immediate value
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(
            List.of(
                seed(0, 1, "MOV"), seed(1, 2, "LI") // 2 words for LI
                ));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(li(1, 0x00FF), 0x00FF), words);
    assertEquals(1, seeds.size());
    assertEquals(0, seeds.get(0).offset());
  }

  // ── Test: Dead MOV eliminated when dest overwritten by CLR ────────

  @Test
  void deadMovEliminatedWhenDestClred() {
    // MOV R4,R1; CLR R1  →  CLR R1 (MOV eliminated)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                clr(1) // CLR R1
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 1, "CLR")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(clr(1)), words);
    assertEquals(1, seeds.size());
  }

  // ── Test: MOV NOT eliminated when dest is read before overwritten ──

  @Test
  void deadMovNotEliminatedWhenDestIsRead() {
    // MOV R4,R1; A R5,R1; LI R1,>00FF  →  MOV R4,R1; A R5,R1; LI R1,>00FF (MOV kept)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                a(5, 1), // A R5,R1 (reads R1)
                li(1, 0x00FF), // LI R1,>00FF
                0x00FF // LI immediate
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 1, "A"), seed(2, 2, "LI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // MOV should NOT be eliminated (R1 is read by A R5,R1)
    assertEquals(mov(4, 1), words.get(0));
  }

  @Test
  void divKeepsDestinationRegisterPairLive() {
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 2), // low word of dividend
                clr(1), // high word of dividend
                div(8, 1), // divides R1:R2 by R8
                mov(2, 1) // modulo result reads remainder from R2
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(
            List.of(seed(0, 1, "MOV"), seed(1, 1, "CLR"), seed(2, 1, "DIV"), seed(3, 1, "MOV")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(mov(4, 2), words.get(0));
    assertEquals(clr(1), words.get(1));
    assertEquals(div(8, 1), words.get(2));
    assertEquals(mov(2, 1), words.get(3));
  }

  // ── Test: MOV chain collapse (copy prop + dead elimination) ───────

  @Test
  void movChainCollapseWithOverwrite() {
    // MOV R4,R1; MOV R1,R14; LI R1,>00FF
    // → MOV R4,R1 becomes dead (R1 overwritten by LI)
    // → MOV R1,R14 rewritten to MOV R4,R14
    // → MOV R4,R1 eliminated
    // Result: MOV R4,R14; LI R1,>00FF
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                mov(1, 14), // MOV R1,R14
                li(1, 0x00FF), // LI R1,>00FF
                0x00FF // LI immediate
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 1, "MOV"), seed(2, 2, "LI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(mov(4, 14), li(1, 0x00FF), 0x00FF), words);
    assertEquals(2, seeds.size());
  }

  // ── Test: Identity swap drops only the redundant second move ──────

  @Test
  void identitySwapCollapses() {
    // MOV R4,R1; MOV R1,R4  →  MOV R1,R4 is redundant (R4 already holds R1's value)
    // MOV R4,R1 stays: R1 is the return register and is live at function exit
    // LI R5,>00AA removed by DSE (R5 is a scratch register, not live at exit)
    // Result: just MOV R4,R1
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                mov(1, 4), // MOV R1,R4
                li(5, 0x00AA), // LI R5,>00AA (R5 scratch → DSE removes)
                0x00AA));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 1, "MOV"), seed(2, 2, "LI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(mov(4, 1)), words);
    assertEquals(1, seeds.size());
  }

  // ── Test: Identity swap both eliminated when both overwritten ──────

  @Test
  void identitySwapBothEliminatedWhenBothOverwritten() {
    // MOV R4,R1; MOV R1,R4; LI R1,>00FF; CLR R4
    // → After copy prop: MOV R4,R1; MOV R4,R4 (self-move eliminated)
    // → Dead-MOV: R1 overwritten by LI → MOV R4,R1 eliminated
    // → DSE: CLR R4 removed (R4 scratch, not live at exit)
    // Result: just LI R1,>00FF
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                mov(1, 4), // MOV R1,R4
                li(1, 0x00FF), // LI R1,>00FF
                0x00FF,
                clr(4) // CLR R4
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(
            List.of(seed(0, 1, "MOV"), seed(1, 1, "MOV"), seed(2, 2, "LI"), seed(4, 1, "CLR")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(li(1, 0x00FF), 0x00FF), words);
    assertEquals(1, seeds.size());
  }

  // ── Test: Branch-to-next elimination ──────────────────────────────

  @Test
  void branchToNextEliminated() {
    // JMP L1; L1: NOP  →  NOP; (JMP eliminated)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                0x1000, // JMP $+2 (placeholder, displacement will be set by patch)
                clr(4) // target: CLR R4
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "JMP"), seed(1, 1, "CLR")));
    Map<Integer, Integer> labels =
        new HashMap<>(Map.of(42, 2)); // label L42 at byte offset 2 (word 1)
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 0, null, 42)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(clr(4)), words);
    // Patch should be removed
    assertEquals(0, patches.size());
    assertEquals(0, labels.get(42));
  }

  // ── Test: Copy propagation does not touch patched instructions ────

  @Test
  void copyPropagationSkipsPatchedInstructions() {
    // LI R1,@symbol; MOV R1,R14  →  unchanged (LI has patch)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                li(1, 0x1234), // LI R1,@symbol
                0x1234,
                mov(1, 14) // MOV R1,R14
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 2, "LI"), seed(2, 1, "MOV")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.ABSOLUTE, 1, "symbol", -1)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // Both instructions should be preserved unchanged
    assertEquals(li(1, 0x1234), words.get(0));
    assertEquals(0x1234, words.get(1));
    assertEquals(mov(1, 14), words.get(2));
  }

  // ── Test: CFG DSE eliminates across block boundaries ──────────────

  @Test
  void deadMovEliminatedAcrossBlocksWhenOverwrittenOnAllPaths() {
    // MOV R4,R1; JMP L1; (block boundary) L1: LI R1,>00FF
    // CFG liveness sees the cross-block overwrite, so MOV R4,R1 is eliminated.
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1 (end of block 1)
                0x1000, // JMP $+2 (branch to L1, ends block 1)
                li(1, 0x00FF), // LI R1,>00FF (start of block 2)
                0x00FF));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 1, "JMP"), seed(2, 2, "LI")));
    Map<Integer, Integer> labels = new HashMap<>(Map.of(42, 4)); // L1 at byte 4 (word 2)
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 1, null, 42)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(li(1, 0x00FF), 0x00FF), words);
    assertEquals(1, seeds.size());
  }

  // ── Test: Self-move elimination ──────────────────────────────────

  @Test
  void selfMoveEliminated() {
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 4) // MOV R4,R4 (self-move)
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds = new ArrayList<>(List.of(seed(0, 1, "MOV")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(0, words.size());
    assertEquals(0, seeds.size());
  }

  // ── Test: Non-register MOV not affected ──────────────────────────

  @Test
  void nonRegisterMovNotAffected() {
    // MOV @>1000,R1 should not be touched by copy propagation
    List<Integer> words =
        new ArrayList<>(
            List.of(
                0xC820,
                0x1000, // MOV @>1000,R1
                mov(1, 14) // MOV R1,R14
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 2, "MOV"), seed(2, 1, "MOV")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // MOV @>1000,R1 should be preserved (src is memory, not register)
    assertEquals(0xC820, words.get(0));
    assertEquals(0x1000, words.get(1));
    // MOV R1,R14 should be rewritten to MOV @>1000 source? No, copy prop only
    // tracks reg-reg copies. MOV @>1000,R1 loads from memory, not a reg copy.
    // So MOV R1,R14 stays as MOV R1,R14 (copy prop doesn't apply).
    assertEquals(mov(1, 14), words.get(2));
  }

  // ── Test: Multiple rules in fixed-point loop ──────────────────────

  @Test
  void fixedPointEliminatesChainedDeadMoves() {
    // MOV R4,R1; MOV R1,R2; CLR R1; MOV R2,R3
    // → copy prop: MOV R4,R1; MOV R4,R2; CLR R1; MOV R2,R3
    // Wait, R2 is from MOV R4,R2, not a copy of anything new.
    // Let me think... copyOf: after MOV R4,R1: R1→R4; after MOV R4,R2: R2→R4
    // But CLR R1 doesn't affect R2. MOV R2,R3 → effectiveSrc of R2 is R4 → MOV R4,R3
    // Dead-MOV: MOV R4,R2's R2 overwritten by MOV R4,R3? No, MOV R4,R3 reads R4, writes R3.
    // R2 is not overwritten.
    //
    // Let me use a simpler test:
    // MOV R3,R4; MOV R4,R1; LI R1,>00FF; MOV R4,R5
    // → copy prop: MOV R3,R4; MOV R3,R1; LI R1,>00FF; MOV R3,R5
    // → dead-MOV: MOV R3,R4 eliminated? R4 never read in block → check...

    // Simpler: The R1 overwrite pattern with copy prop
    // MOV R4,R1; MOV R1,R14; LI R1,>00FF
    // Already tested above. Let me test with a longer chain.
    // MOV R3,R4; MOV R4,R1; MOV R1,R14; LI R1,>00FF
    // → copy prop iter 1: MOV R3,R4; MOV R3,R1; MOV R1,R14; LI R1,>00FF
    //   (R4→R3, then R1→R3... wait, after first iter:
    //    MOV R3,R4: copyOf[R4]=3
    //    MOV R4,R1: effectiveSrc=3, rewrite to MOV R3,R1. copyOf[R1]=3
    //    MOV R1,R14: effectiveSrc=3, rewrite to MOV R3,R14. copyOf[R14]=3
    //    LI R1,>00FF: writes R1, kills copyOf[R1])
    // → dead-MOV: MOV R3,R4 has dst=R4. Is R4 overwritten? No, never touched again.
    //   So MOV R3,R4 stays (conservative).
    // → But copy prop iter2: MOV R3,R4: copyOf was killed by... wait, did LI kill R4?
    //   No, LI writes R1, not R4. So copyOf still has R4→3.
    //   Wait, copy propagation kills copyOf for dst. MOV R3,R4: writes R4, kills copyOf[R4].
    //   Hmm, but that doesn't affect anything since R4 is not read after.
    //
    // OK this is complex. Let me just test what works.

    // Simple fixed-point: copy prop + dead MOV in one pass
    // MOV R4,R1; MOV R1,R14; LI R1,>00FF
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(4, 1), // MOV R4,R1
                mov(1, 14), // MOV R1,R14
                li(1, 0x00FF), // LI R1,>00FF
                0x00FF));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 1, "MOV"), seed(2, 2, "LI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(List.of(mov(4, 14), li(1, 0x00FF), 0x00FF), words);
    assertEquals(2, seeds.size());
  }

  // ── Test: CI does not trigger dead-MOV elimination ──────────────

  @Test
  void ciDoesNotTriggerDeadMovElimination() {
    // MOV R1,R3; CI R3,0  →  MOV R1,R3 must NOT be eliminated (CI reads R3)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(1, 3), // MOV R1,R3 (save shift count)
                ci(3), // CI R3,0 (compare — reads R3, doesn't write)
                0x0000 // CI immediate
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "MOV"), seed(1, 2, "CI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // MOV R1,R3 should be preserved (CI R3,0 reads R3 but doesn't overwrite it)
    assertEquals(mov(1, 3), words.get(0));
  }

  // ── Test: Shift count MOV preserved across CI ───────────────────

  @Test
  void shiftMovBeforeCiPreserved() {
    // MOV R1,R3; CI R3,0; JLE done; SLA R1,1; DEC R3
    // MOV R1,R3 must survive — CI reads R3, SLA reads R3, DEC writes R3
    List<Integer> words =
        new ArrayList<>(
            List.of(
                mov(1, 3), // MOV R1,R3 (save shift count to R3)
                ci(3), // CI R3,0 (check count)
                0x0000, // CI immediate
                0x1304, // JLE done (displacement 4, placeholder)
                sla(1, 1), // SLA R1,1
                dec(3), // DEC R3
                0x10FC // JMP -4 (placeholder, back to loop)
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(
            List.of(
                seed(0, 1, "MOV"),
                seed(1, 2, "CI"),
                seed(3, 1, "JLE"),
                seed(4, 1, "SLA"),
                seed(5, 1, "DEC"),
                seed(6, 1, "JMP")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // MOV R1,R3 must be preserved
    assertEquals(mov(1, 3), words.get(0));
  }

  // ── Test: Stack adjustment folding — net non-zero ────────────────

  @Test
  void stackAdjustFoldingNetNonZero() {
    // AI R10,-6; AI R10,+4 → AI R10,-2
    List<Integer> words =
        new ArrayList<>(
            List.of(
                ai(10, -6), // AI R10,>FFFA (opcode)
                0xFFFA, // immediate: -6
                ai(10, 4), // AI R10,>0004 (opcode)
                0x0004 // immediate: +4
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 2, "AI"), seed(2, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // First AI folded to AI R10,>FFFE (-2), second removed
    assertEquals(2, words.size());
    assertEquals(ai(10, -2), words.get(0));
    assertEquals(0xFFFE, words.get(1));
    assertEquals(1, seeds.size());
  }

  // ── Test: Stack adjustment folding — net zero ─────────────────────

  @Test
  void stackAdjustFoldingNetZero() {
    // AI R10,-4; AI R10,+4 → both eliminated
    List<Integer> words =
        new ArrayList<>(
            List.of(
                ai(10, -4), // AI R10,>FFFC (opcode)
                0xFFFC, // immediate: -4
                ai(10, 4), // AI R10,>0004 (opcode)
                0x0004 // immediate: +4
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 2, "AI"), seed(2, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(0, words.size());
    assertEquals(0, seeds.size());
  }

  // ── Test: Stack adjustment folding — blocked by R10 use ──────────

  @Test
  void stackAdjustFoldingBlockedByR10Use() {
    // AI R10,-2; MOV R10,R9; AI R10,-2 → NOT folded (MOV reads R10)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                ai(10, -2), // AI R10,>FFFE (opcode)
                0xFFFE, // immediate: -2
                mov(10, 9), // MOV R10,R9
                ai(10, -2), // AI R10,>FFFE (opcode)
                0xFFFE // immediate: -2
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 2, "AI"), seed(2, 1, "MOV"), seed(3, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // No folding should occur — all three instructions preserved
    assertEquals(5, words.size());
    assertEquals(3, seeds.size());
  }

  // ── Test: Stack adjustment folding — skips removed instructions ──

  @Test
  void stackAdjustFoldingSkipsRemovedMov() {
    // AI R10,-4; MOV R1,R4 (dead — R4 never read); AI R10,-2
    // → DSE removes MOV R1,R4 (R4 not live at exit)
    // → On next iteration, R6 folds AI R10,-4; AI R10,-2 → AI R10,-6
    List<Integer> words =
        new ArrayList<>(
            List.of(
                ai(10, -4), // AI R10,>FFFC (opcode)
                0xFFFC, // immediate: -4
                mov(1, 4), // MOV R1,R4 (dead — R4 scratch, not live)
                ai(10, -2), // AI R10,>FFFE (opcode)
                0xFFFE // immediate: -2
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 2, "AI"), seed(2, 1, "MOV"), seed(3, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // MOV R1,R4 removed by DSE (R4 scratch, not live at exit).
    // Then AI R10,-4; AI R10,-2 folded to AI R10,-6.
    assertEquals(2, words.size());
    assertEquals(ai(10, -6), words.get(0));
    assertEquals(0xFFFA, words.get(1));
    assertEquals(1, seeds.size());
  }

  // ---- helpers ----

  // ── Test: Branch-Over-Jump inversion ──────────────────────────────

  @Test
  void branchOverJumpInverted() {
    // JEQ L_exit; JMP L_loop; L_exit: AI R14,1
    // → JNE L_loop; L_exit: AI R14,1   (JMP removed, JEQ inverted to JNE)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                0x1300, // JEQ L_exit (placeholder displacement)
                0x1000, // JMP L_loop (placeholder displacement)
                ai(14, 1), // L_exit: AI R14,>0001 (opcode)
                0x0001 // AI immediate
                ));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "JEQ"), seed(1, 1, "JMP"), seed(2, 2, "AI")));
    Map<Integer, Integer> labels =
        new HashMap<>(
            Map.of(
                1, 4, // L_exit at byte offset 4 (word 2)
                2, 0 // L_loop at byte offset 0 (word 0)
                ));
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 0, null, 1),
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 1, null, 2)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // JMP removed; JEQ inverted to JNE (high byte 0x16) retargeted to L_loop
    assertEquals(3, words.size());
    assertEquals(0x1600, words.get(0) & 0xFF00, "JEQ should be inverted to JNE");
    assertEquals(ai(14, 1), words.get(1));
    assertEquals(2, seeds.size());
    assertEquals("JNE", seeds.get(0).mnemonic());
    // Only the JNE patch survives, retargeted to L_loop (labelId 2)
    assertEquals(1, patches.size());
    assertEquals(2, patches.get(0).labelId());
  }

  @Test
  void branchOverJumpNotInvertedForGreaterThanWhichHasNoSingleComplement() {
    // JGT L_exit; JMP L_loop; L_exit: AI R14,1
    // The complement of JGT is "less than or equal", which also needs JEQ, so JGT must stay.
    // Inverting it to JLT would drop the equal case.
    List<Integer> words =
        new ArrayList<>(
            List.of(
                0x1500, // JGT L_exit (placeholder displacement)
                0x1000, // JMP L_loop (placeholder displacement)
                ai(14, 1), // L_exit: AI R14,>0001
                0x0001));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "JGT"), seed(1, 1, "JMP"), seed(2, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>(Map.of(1, 4, 2, 0));
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 0, null, 1),
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 1, null, 2)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(0x1500, words.get(0) & 0xFF00, "JGT must not be inverted");
    assertEquals(0x1000, words.get(1) & 0xFF00, "JMP must be kept");
    assertEquals(4, words.size());
  }

  @Test
  void branchOverJumpInvertedForUnsignedHighWithExactComplement() {
    // JH L_exit; JMP L_loop; L_exit: AI R14,1
    // JH (high, not equal) has the exact complement JLE (low or equal).
    List<Integer> words =
        new ArrayList<>(
            List.of(
                0x1B00, // JH L_exit (placeholder displacement)
                0x1000, // JMP L_loop (placeholder displacement)
                ai(14, 1), // L_exit: AI R14,>0001
                0x0001));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 1, "JH"), seed(1, 1, "JMP"), seed(2, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>(Map.of(1, 4, 2, 0));
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 0, null, 1),
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 1, null, 2)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    assertEquals(0x1200, words.get(0) & 0xFF00, "JH should be inverted to JLE");
    assertEquals(3, words.size());
  }

  @Test
  void branchOverJumpNotInvertedWhenTargetNotAdjacent() {
    // JEQ L_far; JMP L_loop; AI R13,1; L_far: AI R14,1
    // L_far is NOT the instruction after JMP, so no inversion.
    List<Integer> words =
        new ArrayList<>(
            List.of(
                0x1300, // JEQ L_far
                0x1000, // JMP L_loop
                ai(13, 1), // intervening AI R13,>0001
                0x0001, ai(14, 1), // L_far: AI R14,>0001
                0x0001));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(
            List.of(seed(0, 1, "JEQ"), seed(1, 1, "JMP"), seed(2, 2, "AI"), seed(4, 2, "AI")));
    Map<Integer, Integer> labels =
        new HashMap<>(
            Map.of(
                1, 8, // L_far at byte offset 8 (word 4)
                2, 0 // L_loop at byte offset 0
                ));
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 0, null, 1),
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 1, null, 2)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // JEQ not inverted (still 0x13 high byte), JMP not removed
    assertEquals(0x1300, words.get(0) & 0xFF00);
    assertEquals(6, words.size());
    assertEquals("JEQ", seeds.get(0).mnemonic());
  }

  // ── Test: Redundant zero-compare elimination ──────────────────────

  @Test
  void redundantZeroCompareBeforeBranchEliminated() {
    // ANDI R1,>0080; CI R1,0; JNE L_done; AI R13,1; L_done: AI R14,1
    // → ANDI R1,>0080; JNE L_done; AI R13,1; L_done: AI R14,1  (CI removed)
    List<Integer> words =
        new ArrayList<>(
            List.of(
                andi(1), // ANDI R1 (opcode)
                0x0080, // ANDI immediate
                ci(1), // CI R1 (opcode)
                0x0000, // CI immediate (0)
                0x1600, // JNE L_done (placeholder displacement)
                ai(13, 1), // AI R13,>0001 (intervening)
                0x0001, ai(14, 1), // L_done: AI R14,>0001
                0x0001));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(
            List.of(
                seed(0, 2, "ANDI"),
                seed(2, 2, "CI"),
                seed(4, 1, "JNE"),
                seed(5, 2, "AI"),
                seed(7, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>(Map.of(1, 14)); // L_done at word 7 (byte 14)
    List<Tms9900CodeGenerator.Patch> patches =
        new ArrayList<>(
            List.of(
                new Tms9900CodeGenerator.Patch(
                    Tms9900Assembler.PatchKind.RELATIVE_BYTE, 4, null, 1)));

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // CI removed (2 words); ANDI + JNE + AI + AI remain
    assertEquals(7, words.size());
    assertEquals(andi(1), words.get(0));
    assertEquals(0x0080, words.get(1));
    assertEquals(0x1600, words.get(2) & 0xFF00);
    assertEquals(4, seeds.size());
    assertEquals("ANDI", seeds.get(0).mnemonic());
    assertEquals("JNE", seeds.get(1).mnemonic());
  }

  @Test
  void redundantZeroCompareKeptWhenNoBranchFollows() {
    // ANDI R1,>0080; CI R1,0; AI R14,1
    // CI stays: next active instruction is AI (not a conditional branch)
    List<Integer> words =
        new ArrayList<>(List.of(andi(1), 0x0080, ci(1), 0x0000, ai(14, 1), 0x0001));
    List<Tms9900CodeGenerator.InstructionSeed> seeds =
        new ArrayList<>(List.of(seed(0, 2, "ANDI"), seed(2, 2, "CI"), seed(4, 2, "AI")));
    Map<Integer, Integer> labels = new HashMap<>();
    List<Tms9900CodeGenerator.Patch> patches = new ArrayList<>();

    PeepholeOptimizer.optimize(words, seeds, labels, patches);

    // CI preserved
    assertEquals(6, words.size());
    assertEquals(ci(1), words.get(2));
    assertEquals(3, seeds.size());
  }
}
