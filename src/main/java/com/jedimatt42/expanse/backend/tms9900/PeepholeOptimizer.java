package com.jedimatt42.expanse.backend.tms9900;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Post-generation peephole optimizer that runs on the FunctionBuilder's decoded
 * instruction sequence between emission and finalize().
 *
 * Applies local rewrite rules within basic blocks: copy propagation,
 * dead-store elimination, redundant move removal, branch-to-next cleanup,
 * and stack adjustment folding.
 */
public final class PeepholeOptimizer {

    private PeepholeOptimizer() {}

    // ── Decoded instruction model ──────────────────────────────────────

    private record DecodedInstruction(
        int wordIndex,
        int wordCount,
        String mnemonic,
        int srcReg,
        int dstReg,
        int immediate,
        boolean isRegReg,
        boolean isStore,
        boolean isLoad,
        boolean isBranch,
        boolean hasPatch,
        int labelId,         // -1 if not a label target
        Integer labelRef,    // referenced label ID (branches) or null
        boolean removed,
        List<String> operands, // original operand strings from InstructionSeed
        String comment
    ) {
        boolean isSideEffectFree() {
            return isRegReg || mnemonic.equals("LI") || mnemonic.equals("CLR")
                || (mnemonic.equals("AI") && immediate == 0);
        }
    }

    // ── Available value tracking (reserved for future copy propagation) ─

    private sealed interface AvailableValue {}
    private record Constant(int value) implements AvailableValue {}
    private record RegisterCopy(int sourceRegister) implements AvailableValue {}
    private record Unknown() implements AvailableValue {}

    // ── Basic block ────────────────────────────────────────────────────

    private record Block(int startIdx, int endIdx) {}

    // ── Public entry point ─────────────────────────────────────────────

    public static void optimize(
        List<Integer> words,
        List<Tms9900CodeGenerator.InstructionSeed> instructions,
        Map<Integer, Integer> labels,
        List<Tms9900CodeGenerator.Patch> patches
    ) {
        if (words.isEmpty()) return;

        List<DecodedInstruction> decoded = decode(words, instructions, labels, patches);
        if (decoded.isEmpty()) return;

        List<Block> blocks = findBlocks(decoded);
        if (blocks.isEmpty()) return;

        boolean changed;
        int iterations = 0;
        do {
            changed = false;
            for (Block block : blocks) {
                changed |= optimizeBlock(decoded, block, words);
            }
        } while (changed && ++iterations < 10);

        applyPatches(decoded, words, instructions, labels, patches);
    }

    // ── Stage 1: Instruction decoding ──────────────────────────────────

    private static List<DecodedInstruction> decode(
        List<Integer> words,
        List<Tms9900CodeGenerator.InstructionSeed> seeds,
        Map<Integer, Integer> labels,
        List<Tms9900CodeGenerator.Patch> patches
    ) {
        // Build a set of word indices that have patches referencing them
        Set<Integer> patchedWords = new HashSet<>();
        for (Tms9900CodeGenerator.Patch p : patches) {
            patchedWords.add(p.wordIndex());
        }

        // labels: labelId → byteOffset. Invert to get wordIndex → labelId.
        Map<Integer, Integer> wordToLabel = new HashMap<>();
        for (var entry : labels.entrySet()) {
            wordToLabel.put(entry.getValue() / 2, entry.getKey());
        }

        // Map word index → referenced label ID for branch patches
        Map<Integer, Integer> wordToLabelRef = new HashMap<>();
        for (Tms9900CodeGenerator.Patch p : patches) {
            if (p.kind() == Tms9900Assembler.PatchKind.RELATIVE_BYTE) {
                wordToLabelRef.put(p.wordIndex(), p.labelId());
            }
        }

        List<DecodedInstruction> result = new ArrayList<>();
        for (Tms9900CodeGenerator.InstructionSeed seed : seeds) {
            int wi = seed.offset() / 2;
            int wc = seed.wordCount();
            String mnem = seed.mnemonic();
            int opcode = words.get(wi);
            boolean hasPatch = false;
            for (int w = wi; w < wi + wc; w++) {
                if (patchedWords.contains(w)) {
                    hasPatch = true;
                    break;
                }
            }
            int labelId = wordToLabel.getOrDefault(wi, -1);
            Integer labelRef = wordToLabelRef.get(wi);
            boolean isBranch = mnem.equals("JMP") || mnem.equals("JEQ") || mnem.equals("JNE")
                || mnem.equals("JLT") || mnem.equals("JGT") || mnem.equals("JLE")
                || mnem.equals("JHE") || mnem.equals("JH") || mnem.equals("JL")
                || mnem.equals("JNC") || mnem.equals("JNO") || mnem.equals("JOC")
                || mnem.equals("JOP");

            int srcReg = -1, dstReg = -1, imm = 0;
            boolean isRegReg = false, isStore = false, isLoad = false;

            if (mnem.equals("MOV") || mnem.equals("MOVB")) {
                int srcType = (opcode >> 4) & 0x3;
                int srcRegVal = opcode & 0xF;
                int dstType = (opcode >> 10) & 0x3;
                int dstRegVal = (opcode >> 6) & 0xF;
                srcReg = srcRegVal;
                dstReg = dstRegVal;
                isRegReg = (srcType == 0 && dstType == 0);
                isStore = (dstType != 0);
                isLoad = (srcType != 0 && dstType == 0);
            } else if (mnem.equals("LI")) {
                dstReg = opcode & 0xF;
                if (wc > 1 && !hasPatch) {
                    imm = words.get(wi + 1);
                }
            } else if (mnem.equals("AI") || mnem.equals("CI")
                    || mnem.equals("ANDI") || mnem.equals("ORI")) {
                dstReg = opcode & 0xF;
                if (wc > 1 && !hasPatch) {
                    imm = words.get(wi + 1);
                }
            } else if (mnem.equals("A") || mnem.equals("S") || mnem.equals("C")
                    || mnem.equals("CB") || mnem.equals("AB") || mnem.equals("SB")
                    || mnem.equals("SOC") || mnem.equals("SOCB")
                    || mnem.equals("SZC") || mnem.equals("SZCB")) {
                int srcType = (opcode >> 4) & 0x3;
                int srcRegVal = opcode & 0xF;
                int dstRegVal = (opcode >> 6) & 0xF;
                srcReg = srcRegVal;
                dstReg = dstRegVal;
                isLoad = (srcType != 0);
            } else if (mnem.equals("INC") || mnem.equals("DEC")
                    || mnem.equals("INCT") || mnem.equals("DECT")
                    || mnem.equals("CLR") || mnem.equals("NEG")
                    || mnem.equals("INV") || mnem.equals("SWPB")
                    || mnem.equals("SETO") || mnem.equals("ABS")) {
                int type = (opcode >> 4) & 0x3;
                dstReg = opcode & 0xF;
                isStore = (type != 0);
                isLoad = (type != 0);
            } else if (mnem.equals("B") || mnem.equals("BL")) {
                srcReg = opcode & 0xF;
            } else if (mnem.equals("SLA") || mnem.equals("SRA")
                    || mnem.equals("SRL") || mnem.equals("SRC")) {
                dstReg = opcode & 0xF;
                imm = (opcode >> 4) & 0xF;
            } else if (mnem.equals("XOR") || mnem.equals("COC")
                    || mnem.equals("CZC")) {
                srcReg = opcode & 0xF;
                dstReg = (opcode >> 6) & 0xF;
            } else if (mnem.equals("LDCR") || mnem.equals("STCR")) {
                srcReg = opcode & 0xF;
                isStore = mnem.equals("STCR");
                isLoad = mnem.equals("LDCR");
            } else if (mnem.equals("MPY") || mnem.equals("DIV")
                    || mnem.equals("XOP")) {
                srcReg = opcode & 0xF;
                dstReg = (opcode >> 6) & 0xF;
            } else if (mnem.equals("STST") || mnem.equals("STWP")) {
                dstReg = opcode & 0xF;
            }
            // SBO, SBZ, TB, LIMI, LWPI, RTWP, IDLE, RSET, CKOF, CKON, LREX:
            // no register tracking needed

            result.add(new DecodedInstruction(
                wi, wc, mnem, srcReg, dstReg, imm,
                isRegReg, isStore, isLoad, isBranch, hasPatch,
                labelId, labelRef, false, seed.operands(), seed.comment()
            ));
        }
        return result;
    }

    // ── Stage 2: Basic-block analysis ─────────────────────────────────

    private static List<Block> findBlocks(List<DecodedInstruction> decoded) {
        Set<Integer> leaders = new HashSet<>();
        leaders.add(0);

        for (int i = 0; i < decoded.size(); i++) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.labelId() >= 0) {
                leaders.add(i);
            }
            if (inst.isBranch()) {
                if (i + 1 < decoded.size()) {
                    leaders.add(i + 1);
                }
                if (inst.labelRef() != null) {
                    int targetIdx = findInstructionByLabel(decoded, inst.labelRef());
                    if (targetIdx >= 0) {
                        leaders.add(targetIdx);
                    }
                }
            }
        }

        List<Integer> sortedLeaders = new ArrayList<>(leaders);
        java.util.Collections.sort(sortedLeaders);

        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < sortedLeaders.size() - 1; i++) {
            int start = sortedLeaders.get(i);
            int end = sortedLeaders.get(i + 1);
            if (end > start) {
                blocks.add(new Block(start, end));
            }
        }
        return blocks;
    }

    private static int findInstructionByLabel(List<DecodedInstruction> decoded, int labelId) {
        for (int i = 0; i < decoded.size(); i++) {
            if (decoded.get(i).labelId() == labelId) {
                return i;
            }
        }
        return -1;
    }

    // ── Stage 3+4: Dataflow + rewrite within a basic block ────────────

    private static boolean optimizeBlock(
        List<DecodedInstruction> decoded, Block block, List<Integer> words
    ) {
        boolean changed = false;
        changed |= applyBranchToNext(decoded, block);
        // Stack folding disabled — being debugged for LANGTEST crash
        // changed |= applyStackAdjustFolding(decoded, block, words);
        return changed;
    }

    // ── Rule R4: Branch-to-next elimination ───────────────────────────

    private static boolean applyBranchToNext(List<DecodedInstruction> decoded, Block block) {
        boolean changed = false;
        for (int i = block.startIdx(); i < block.endIdx(); i++) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed() || !inst.isBranch() || inst.labelRef() == null) continue;
            // Don't remove a branch that is itself a jump target
            if (inst.labelId() >= 0) continue;

            int targetIdx = findInstructionByLabel(decoded, inst.labelRef());
            if (targetIdx < 0) continue;

            if (targetIdx == i + 1) {
                decoded.set(i, markRemoved(inst));
                changed = true;
            }
        }
        return changed;
    }

    // ── Rules R1, R3, R8: Copy propagation + dead-store elimination ───

    // ── Dead-store elimination (disabled, kept for reference) ─────────

    private static boolean applyDeadStoreElimination(
        List<DecodedInstruction> decoded, Block block
    ) {
        Set<Integer> live = new HashSet<>();
        // The frame pointer (R9) and stack pointer (R10) are always live —
        // they may be used by frame-relative accesses in other blocks.
        live.add(9);
        live.add(10);
        boolean changed = false;

        for (int i = block.endIdx() - 1; i >= block.startIdx(); i--) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed()) continue;

            // Determine which registers this instruction reads and writes.
            boolean writesDst = inst.dstReg() >= 0 && !inst.isStore()
                && !inst.mnemonic().equals("C") && !inst.mnemonic().equals("CB");
            boolean readsDst = inst.dstReg() >= 0 && (inst.isStore()
                || inst.mnemonic().equals("C") || inst.mnemonic().equals("CB")
                // Shift instructions read their destination (read-modify-write)
                || inst.mnemonic().equals("SRA") || inst.mnemonic().equals("SRL")
                || inst.mnemonic().equals("SLA") || inst.mnemonic().equals("SRC")
                // Single-operand ALU ops read their destination
                || inst.mnemonic().equals("INC") || inst.mnemonic().equals("DEC")
                || inst.mnemonic().equals("NEG") || inst.mnemonic().equals("INV")
                || inst.mnemonic().equals("INCT") || inst.mnemonic().equals("DECT")
                || inst.mnemonic().equals("SWPB"));

            // If destination register is dead after this instruction,
            // and the instruction has no side effects, remove it.
            if (inst.dstReg() >= 0 && writesDst && !live.contains(inst.dstReg())
                && inst.isSideEffectFree() && inst.labelId() < 0) {
                decoded.set(i, markRemoved(inst));
                changed = true;
                continue;
            }

            // Update liveness going backward:
            // 1. Kill the value this instruction writes
            if (writesDst) {
                live.remove(inst.dstReg());
            }
            // 2. Registers read by this instruction must be live BEFORE it
            if (readsDst) {
                live.add(inst.dstReg());
            }
            // 3. Source register is always read
            if (inst.srcReg() >= 0) {
                live.add(inst.srcReg());
            }
            // 4. Register-immediate instructions read their destination
            if (inst.mnemonic().equals("LI") || inst.mnemonic().equals("AI")
                || inst.mnemonic().equals("CI") || inst.mnemonic().equals("ANDI")
                || inst.mnemonic().equals("ORI")) {
                live.add(inst.dstReg());
            }
            // 5. B *R11 is a function return: R1 is the return value
            if (inst.mnemonic().equals("B") && (inst.srcReg() == 11 || inst.dstReg() == 11)) {
                live.add(1);
            }
        }
        return changed;
    }

    // ── Rule R6: Stack adjustment folding ─────────────────────────────

    private static boolean applyStackAdjustFolding(
        List<DecodedInstruction> decoded, Block block, List<Integer> words
    ) {
        boolean changed = false;
        for (int i = block.startIdx(); i < block.endIdx() - 1; i++) {
            DecodedInstruction a = decoded.get(i);
            DecodedInstruction b = decoded.get(i + 1);
            if (a.removed() || b.removed()) continue;

            // AI R10,N; AI R10,M → AI R10,N+M
            if (a.mnemonic().equals("AI") && a.dstReg() == 10 && !a.hasPatch()
                && b.mnemonic().equals("AI") && b.dstReg() == 10 && !b.hasPatch()) {
                if (!isStackAdjustSafe(decoded, block, i, i + 1)) continue;

                int total = extendSign16(a.immediate()) + extendSign16(b.immediate());
                if (total == 0) {
                    decoded.set(i, markRemoved(a));
                    decoded.set(i + 1, markRemoved(b));
                    changed = true;
                } else {
                    decoded.set(i, foldedAi(a, total & 0xFFFF));
                    decoded.set(i + 1, markRemoved(b));
                    changed = true;
                }
                continue;
            }

            // DECT R10; AI R10,M and AI R10,N; DECT R10:
            // Disabled — requires wordCount changes that complicate re-encoding.
        }
        return changed;
    }

    private static boolean isStackAdjustSafe(
        List<DecodedInstruction> decoded, Block block, int idxA, int idxB
    ) {
        // Never fold across or at label boundaries
        if (decoded.get(idxA).labelId() >= 0 || decoded.get(idxB).labelId() >= 0) {
            return false;
        }
        // Check no instruction between A and B reads or writes R10
        for (int i = idxA + 1; i < idxB; i++) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed()) continue;
            if (inst.dstReg() == 10 || inst.srcReg() == 10) return false;
            // Also reject if there's a label between them
            if (inst.labelId() >= 0) return false;
        }
        return true;
    }

    private static int extendSign16(int value) {
        return (short)(value & 0xFFFF);
    }

    // ── Helper: mark instruction as removed ───────────────────────────

    private static DecodedInstruction markRemoved(DecodedInstruction inst) {
        return new DecodedInstruction(
            inst.wordIndex(), inst.wordCount(), inst.mnemonic(),
            inst.srcReg(), inst.dstReg(), inst.immediate(),
            inst.isRegReg(), inst.isStore(), inst.isLoad(),
            inst.isBranch(), inst.hasPatch(), inst.labelId(),
            inst.labelRef(), true, inst.operands(), inst.comment()
        );
    }

    /** Build a folded AI instruction after stack adjustment merging. */
    private static DecodedInstruction foldedAi(DecodedInstruction template, int total) {
        List<String> ops = List.of("R10", String.format(">%04X", total & 0xFFFF));
        return new DecodedInstruction(
            template.wordIndex(), 2, "AI",
            -1, 10, total & 0xFFFF,
            false, false, false, false, false, -1, null,
            false, ops, "folded"
        );
    }

    // ── Stage 5: Re-encoding ──────────────────────────────────────────

    // ── Stage 5: In-place patching (no word removal) ─────────────────

    /** Apply changes to the words/instructions/patches in place without
     *  removing words from the array. Branch-to-next replaces the branch
     *  word with JMP $+2 (a single-word NOP equivalent) and removes the
     *  branch's patch. Stack folding modifies AI immediate words in place. */
    private static void applyPatches(
        List<DecodedInstruction> decoded,
        List<Integer> words,
        List<Tms9900CodeGenerator.InstructionSeed> instructions,
        Map<Integer, Integer> labels,
        List<Tms9900CodeGenerator.Patch> patches
    ) {
        // Collect which instruction indices were removed/modified
        Set<Integer> removedSeeds = new HashSet<>();
        Map<Integer, String> newMnemonics = new HashMap<>();
        Map<Integer, List<String>> newOperands = new HashMap<>();

        for (DecodedInstruction inst : decoded) {
            if (inst.removed()) {
                // Replace this instruction's seed with a NOP marker
                removedSeeds.add(inst.wordIndex());
                // On TMS9900, JMP $+2 (opcode 0x1000, displacement 0)
                // is the standard single-word no-op.
                for (int w = inst.wordIndex(); w < inst.wordIndex() + inst.wordCount(); w++) {
                    if (w < words.size()) {
                        words.set(w, 0x1000); // JMP $+2
                    }
                }
                // Remove any patches for this instruction's range
                patches.removeIf(p -> p.wordIndex() >= inst.wordIndex()
                    && p.wordIndex() < inst.wordIndex() + inst.wordCount());
                continue;
            }

            // Stack folding: rewrite AI immediate
            if (inst.mnemonic().equals("AI") && "folded".equals(inst.comment())) {
                int immWordIdx = inst.wordIndex() + 1;
                if (immWordIdx < words.size()) {
                    words.set(immWordIdx, inst.immediate() & 0xFFFF);
                }
            }
        }

        // Update InstructionSeed entries to match
        List<Tms9900CodeGenerator.InstructionSeed> newSeeds = new ArrayList<>();
        for (Tms9900CodeGenerator.InstructionSeed seed : instructions) {
            int wi = seed.offset() / 2;
            if (removedSeeds.contains(wi)) {
                // Replace with NOP seed
                newSeeds.add(new Tms9900CodeGenerator.InstructionSeed(
                    seed.offset(), 1, "JMP", List.of("$+2"), "nop"
                ));
            } else {
                newSeeds.add(seed);
            }
        }
        instructions.clear();
        instructions.addAll(newSeeds);
    }
}
