package com.jedimatt42.expanse.backend.tms9900;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PeepholeOptimizer {
    private static final int STATUS_FLAGS = 16;

    private PeepholeOptimizer() {}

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
        int labelId,
        Integer labelRef,
        boolean removed,
        List<String> operands,
        String comment
    ) {
        boolean isSideEffectFree() {
            return isRegReg || mnemonic.equals("LI") || mnemonic.equals("CLR")
                || mnemonic.equals("AI") || mnemonic.equals("ANDI") || mnemonic.equals("ORI");
        }

        boolean writesRegister(int reg) {
            if ((mnemonic.equals("MPY") || mnemonic.equals("DIV"))
                && dstReg() >= 0 && (reg == dstReg() || reg == dstReg() + 1)) {
                return true;
            }
            if (dstReg() != reg) return false;
            if (isStore()) return false;
            if (mnemonic.equals("C") || mnemonic.equals("CB") || mnemonic.equals("CI")) return false;
            return true;
        }

        boolean readsRegister(int reg) {
            if (mnemonic.equals("DIV") && dstReg() >= 0 && (reg == dstReg() || reg == dstReg() + 1)) {
                return true;
            }
            if (mnemonic.equals("MPY") && dstReg() == reg) {
                return true;
            }
            if (srcReg() == reg && srcReg() >= 0) return true;
            if (dstReg() == reg && (
                isStore() || mnemonic.equals("C") || mnemonic.equals("CB") || mnemonic.equals("CI")
                || mnemonic.equals("SRA") || mnemonic.equals("SRL")
                || mnemonic.equals("SLA") || mnemonic.equals("SRC")
                || mnemonic.equals("INC") || mnemonic.equals("DEC")
                || mnemonic.equals("NEG") || mnemonic.equals("INV")
                || mnemonic.equals("INCT") || mnemonic.equals("DECT")
                || mnemonic.equals("SWPB")
                || mnemonic.equals("A") || mnemonic.equals("S")
                || mnemonic.equals("AB") || mnemonic.equals("SB")
                || mnemonic.equals("SOC") || mnemonic.equals("SOCB")
                || mnemonic.equals("SZC") || mnemonic.equals("SZCB")
                || mnemonic.equals("XOR") || mnemonic.equals("COC")
                || mnemonic.equals("CZC")
                // Register-immediate ALU ops read their destination (read-modify-write),
                // except LI which overwrites the register entirely
                || mnemonic.equals("AI") || mnemonic.equals("ANDI")
                || mnemonic.equals("ORI"))) return true;
            if ((mnemonic.equals("BL") || mnemonic.equals("BLWP") || mnemonic.equals("XOP"))
                && reg >= 0 && reg <= 8) return true;
            return false;
        }
    }

    private sealed interface AvailableValue {}
    private record Constant(int value) implements AvailableValue {}
    private record RegisterCopy(int sourceRegister) implements AvailableValue {}
    private record Unknown() implements AvailableValue {}

    private record Block(int startIdx, int endIdx) {}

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
            changed |= applyBranchOverJump(decoded, words, instructions, patches);
            changed |= applyCfgDeadStoreElimination(decoded, blocks);
        } while (changed && ++iterations < 10);

        applyPatches(decoded, words, instructions, labels, patches);
    }

    private static List<DecodedInstruction> decode(
        List<Integer> words,
        List<Tms9900CodeGenerator.InstructionSeed> seeds,
        Map<Integer, Integer> labels,
        List<Tms9900CodeGenerator.Patch> patches
    ) {
        Set<Integer> patchedWords = new HashSet<>();
        for (Tms9900CodeGenerator.Patch p : patches) {
            patchedWords.add(p.wordIndex());
        }

        Map<Integer, Integer> wordToLabel = new HashMap<>();
        for (var entry : labels.entrySet()) {
            wordToLabel.put(entry.getValue() / 2, entry.getKey());
        }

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

            result.add(new DecodedInstruction(
                wi, wc, mnem, srcReg, dstReg, imm,
                isRegReg, isStore, isLoad, isBranch, hasPatch,
                labelId, labelRef, false, seed.operands(), seed.comment()
            ));
        }
        return result;
    }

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
        if (!sortedLeaders.isEmpty()) {
            int start = sortedLeaders.get(sortedLeaders.size() - 1);
            if (start < decoded.size()) {
                blocks.add(new Block(start, decoded.size()));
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

    private static boolean optimizeBlock(
        List<DecodedInstruction> decoded, Block block, List<Integer> words
    ) {
        boolean changed = false;
        changed |= applyIdentitySwapElimination(decoded, block);
        changed |= applyStackAdjustFolding(decoded, block, words);
        changed |= applyBranchToNext(decoded, block);
        changed |= applyCopyPropagation(decoded, block, words);
        changed |= applyDeadMovElimination(decoded, block);
        changed |= applyRedundantZeroCompareElimination(decoded, block);
        return changed;
    }

    // ── CFG-based register dead-store elimination ─────────────────────

    private static boolean applyCfgDeadStoreElimination(
        List<DecodedInstruction> decoded, List<Block> blocks
    ) {
        if (blocks.isEmpty()) return false;

        List<List<Integer>> successors = computeSuccessors(decoded, blocks);
        List<Set<Integer>> liveIn = new ArrayList<>();
        List<Set<Integer>> liveOut = new ArrayList<>();
        for (int i = 0; i < blocks.size(); i++) {
            liveIn.add(new HashSet<>());
            liveOut.add(new HashSet<>());
        }

        boolean changed;
        do {
            changed = false;
            for (int b = blocks.size() - 1; b >= 0; b--) {
                Set<Integer> out = new HashSet<>();
                if (successors.get(b).isEmpty()) {
                    out.addAll(exitLiveRegisters());
                } else {
                    for (int succ : successors.get(b)) {
                        out.addAll(liveIn.get(succ));
                    }
                }

                Set<Integer> in = transferBlock(decoded, blocks.get(b), out, false);
                if (!out.equals(liveOut.get(b))) {
                    liveOut.set(b, out);
                    changed = true;
                }
                if (!in.equals(liveIn.get(b))) {
                    liveIn.set(b, in);
                    changed = true;
                }
            }
        } while (changed);

        boolean removed = false;
        for (int b = blocks.size() - 1; b >= 0; b--) {
            Set<Integer> live = new HashSet<>(liveOut.get(b));
            Block block = blocks.get(b);
            for (int i = block.endIdx() - 1; i >= block.startIdx(); i--) {
                DecodedInstruction inst = decoded.get(i);
                if (inst.removed()) continue;

                Set<Integer> writes = writeRegisters(inst);
                Set<Integer> reads = readRegisters(inst);
                boolean writesStatus = writesStatus(inst);
                if (canRemoveDeadStore(inst, writes, live, writesStatus)) {
                    decoded.set(i, markRemoved(inst));
                    removed = true;
                    continue;
                }

                live.removeAll(writes);
                if (writesStatus) {
                    live.remove(STATUS_FLAGS);
                }
                live.addAll(reads);
            }
        }
        return removed;
    }

    private static Set<Integer> transferBlock(
        List<DecodedInstruction> decoded, Block block, Set<Integer> liveAfter, boolean remove
    ) {
        Set<Integer> live = new HashSet<>(liveAfter);
        for (int i = block.endIdx() - 1; i >= block.startIdx(); i--) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed()) continue;

            Set<Integer> writes = writeRegisters(inst);
            Set<Integer> reads = readRegisters(inst);
            boolean writesStatus = writesStatus(inst);
            if (remove && canRemoveDeadStore(inst, writes, live, writesStatus)) {
                continue;
            }

            live.removeAll(writes);
            if (writesStatus) {
                live.remove(STATUS_FLAGS);
            }
            live.addAll(reads);
        }
        return live;
    }

    private static List<List<Integer>> computeSuccessors(List<DecodedInstruction> decoded, List<Block> blocks) {
        Map<Integer, Integer> indexToBlock = new HashMap<>();
        for (int b = 0; b < blocks.size(); b++) {
            for (int i = blocks.get(b).startIdx(); i < blocks.get(b).endIdx(); i++) {
                indexToBlock.put(i, b);
            }
        }

        List<List<Integer>> successors = new ArrayList<>();
        for (int b = 0; b < blocks.size(); b++) {
            Block block = blocks.get(b);
            List<Integer> blockSuccessors = new ArrayList<>();
            int last = lastActiveInstruction(decoded, block);
            if (last < 0) {
                addFallthroughSuccessor(blockSuccessors, blocks, b);
                successors.add(blockSuccessors);
                continue;
            }

            DecodedInstruction inst = decoded.get(last);
            if (inst.isBranch()) {
                if (inst.labelRef() != null) {
                    int targetIdx = findInstructionByLabel(decoded, inst.labelRef());
                    Integer targetBlock = indexToBlock.get(targetIdx);
                    if (targetBlock != null && !blockSuccessors.contains(targetBlock)) {
                        blockSuccessors.add(targetBlock);
                    }
                }
                if (!inst.mnemonic().equals("JMP")) {
                    addFallthroughSuccessor(blockSuccessors, blocks, b);
                }
            } else if (!inst.mnemonic().equals("B")) {
                addFallthroughSuccessor(blockSuccessors, blocks, b);
            }
            successors.add(blockSuccessors);
        }
        return successors;
    }

    private static void addFallthroughSuccessor(List<Integer> successors, List<Block> blocks, int blockIndex) {
        if (blockIndex + 1 < blocks.size() && !successors.contains(blockIndex + 1)) {
            successors.add(blockIndex + 1);
        }
    }

    private static int lastActiveInstruction(List<DecodedInstruction> decoded, Block block) {
        for (int i = block.endIdx() - 1; i >= block.startIdx(); i--) {
            if (!decoded.get(i).removed()) return i;
        }
        return -1;
    }

    private static Set<Integer> exitLiveRegisters() {
        Set<Integer> live = new HashSet<>();
        // Only callee-saved registers (R9-R15) and the return-value register
        // (R1) are implicitly live at function exit. Scratch registers R0-R8
        // (except R1) are caller-saved per the ABI — the caller does not
        // expect them preserved, so dead stores to them can be eliminated.
        live.add(1);  // R1 = return value
        for (int reg = 9; reg <= 15; reg++) {
            live.add(reg);
        }
        return live;
    }

    private static boolean canRemoveDeadStore(
        DecodedInstruction inst, Set<Integer> writes, Set<Integer> live, boolean writesStatus
    ) {
        if (writes.isEmpty() || !inst.isSideEffectFree() || inst.hasPatch() || inst.labelId() >= 0) {
            return false;
        }
        for (int reg : writes) {
            if (live.contains(reg)) return false;
        }
        return !writesStatus || !live.contains(STATUS_FLAGS);
    }

    private static Set<Integer> readRegisters(DecodedInstruction inst) {
        Set<Integer> reads = new HashSet<>();
        for (int reg = 0; reg <= 15; reg++) {
            if (inst.readsRegister(reg)) {
                reads.add(reg);
            }
        }
        if (isConditionalBranch(inst.mnemonic())) {
            reads.add(STATUS_FLAGS);
        }
        if (inst.mnemonic().equals("BL") || inst.mnemonic().equals("BLWP") || inst.mnemonic().equals("XOP")) {
            reads.add(0);
            for (int reg = 1; reg <= 8; reg++) {
                reads.add(reg);
            }
            reads.add(11);
        }
        return reads;
    }

    private static Set<Integer> writeRegisters(DecodedInstruction inst) {
        Set<Integer> writes = new HashSet<>();
        for (int reg = 0; reg <= 15; reg++) {
            if (inst.writesRegister(reg)) {
                writes.add(reg);
            }
        }
        if (inst.mnemonic().equals("BL") || inst.mnemonic().equals("BLWP")) {
            writes.add(11);
        } else if (inst.mnemonic().equals("MPY") || inst.mnemonic().equals("DIV")) {
            if (inst.dstReg() >= 0 && inst.dstReg() < 15) {
                writes.add(inst.dstReg());
                writes.add(inst.dstReg() + 1);
            }
        }
        return writes;
    }

    private static boolean isConditionalBranch(String mnemonic) {
        return mnemonic.equals("JEQ") || mnemonic.equals("JNE")
            || mnemonic.equals("JLT") || mnemonic.equals("JGT")
            || mnemonic.equals("JLE") || mnemonic.equals("JHE")
            || mnemonic.equals("JH") || mnemonic.equals("JL")
            || mnemonic.equals("JNC") || mnemonic.equals("JNO")
            || mnemonic.equals("JOC") || mnemonic.equals("JOP");
    }

    private static boolean writesStatus(DecodedInstruction inst) {
        // Per the TMS9900 datasheet, CLR, SETO, and SWPB do NOT affect any
        // status bits. Treating them as status writers would let
        // applyRedundantZeroCompareElimination drop a CI Rx,0 that is still
        // needed to set the Equal flag for a following JEQ/JNE.
        return inst.mnemonic().equals("MOV") || inst.mnemonic().equals("MOVB")
            || inst.mnemonic().equals("LI") || inst.mnemonic().equals("AI")
            || inst.mnemonic().equals("ANDI") || inst.mnemonic().equals("ORI")
            || inst.mnemonic().equals("INC") || inst.mnemonic().equals("DEC")
            || inst.mnemonic().equals("INCT") || inst.mnemonic().equals("DECT")
            || inst.mnemonic().equals("NEG") || inst.mnemonic().equals("INV")
            || inst.mnemonic().equals("A")
            || inst.mnemonic().equals("S") || inst.mnemonic().equals("AB")
            || inst.mnemonic().equals("SB") || inst.mnemonic().equals("SOC")
            || inst.mnemonic().equals("SOCB") || inst.mnemonic().equals("SZC")
            || inst.mnemonic().equals("SZCB") || inst.mnemonic().equals("XOR")
            || inst.mnemonic().equals("C") || inst.mnemonic().equals("CB")
            || inst.mnemonic().equals("CI") || inst.mnemonic().equals("COC")
            || inst.mnemonic().equals("CZC");
    }

    // ── Rule R2: Identity swap elimination ─────────────────────────────

    private static boolean applyIdentitySwapElimination(
        List<DecodedInstruction> decoded, Block block
    ) {
        boolean changed = false;
        for (int i = block.startIdx(); i < block.endIdx() - 1; i++) {
            DecodedInstruction a = decoded.get(i);
            DecodedInstruction b = decoded.get(i + 1);
            if (a.removed() || b.removed()) continue;
            if (!a.mnemonic().equals("MOV") || !b.mnemonic().equals("MOV")) continue;
            if (!a.isRegReg() || !b.isRegReg()) continue;
            if (a.hasPatch() || b.hasPatch()) continue;
            if (a.dstReg() != b.srcReg() || a.srcReg() != b.dstReg()) continue;
            if (a.srcReg() == a.dstReg()) continue;
            // MOV Ra,Rb; MOV Rb,Ra — both instructions are dead
            decoded.set(i, markRemoved(a));
            decoded.set(i + 1, markRemoved(b));
            changed = true;
        }
        return changed;
    }

    // ── Rule R4: Branch-to-next elimination ───────────────────────────

    private static boolean applyBranchToNext(List<DecodedInstruction> decoded, Block block) {
        boolean changed = false;
        for (int i = block.startIdx(); i < block.endIdx(); i++) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed() || !inst.isBranch() || inst.labelRef() == null) continue;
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

    // ── Rule R1: Copy propagation (forward) ──────────────────────────

    private static boolean applyCopyPropagation(
        List<DecodedInstruction> decoded, Block block, List<Integer> words
    ) {
        Map<Integer, Integer> copyOf = new HashMap<>();
        boolean changed = false;

        for (int i = block.startIdx(); i < block.endIdx(); i++) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed()) continue;

            // Phase 1: Use current copyOf state for this instruction
            if ((inst.mnemonic().equals("MOV") || inst.mnemonic().equals("MOVB"))
                    && inst.isRegReg() && !inst.hasPatch()) {
                int src = inst.srcReg();
                int dst = inst.dstReg();

                if (src == dst) {
                    decoded.set(i, markRemoved(inst));
                    changed = true;
                    continue;
                }

                Integer effectiveSrcObj = copyOf.get(src);
                int effectiveSrc = (effectiveSrcObj != null) ? effectiveSrcObj : src;

                if (effectiveSrc != src) {
                    if (effectiveSrc == dst) {
                        // MOV Rb,Rc where Rb is a copy of Rc → self-move → eliminate
                        decoded.set(i, markRemoved(inst));
                        changed = true;
                        continue;
                    }

                    // Rewrite MOV Rb,Rc → MOV Ra,Rc
                    // MOV encoding: bits 3-0 = source register, bits 9-6 = dest register
                    int wordIdx = inst.wordIndex();
                    int word = words.get(wordIdx);
                    int newWord = (word & 0xFFF0) | effectiveSrc;
                    words.set(wordIdx, newWord);

                    decoded.set(i, new DecodedInstruction(
                        wordIdx, inst.wordCount(), inst.mnemonic(),
                        effectiveSrc, dst, inst.immediate(),
                        true, false, false,
                        false, false, inst.labelId(), null,
                        false, inst.operands(), inst.comment()
                    ));
                    changed = true;
                    inst = decoded.get(i);
                }
            }

            // Phase 2: Kill copy tracking for registers this instruction writes.
            // MPY/DIV write a register pair, so use the decoded write set rather than dstReg alone.
            for (int killReg : writeRegisters(inst)) {
                copyOf.remove(killReg);
                copyOf.values().removeIf(v -> v == killReg);
            }

            // Phase 3: Track new copies created by this instruction
            if ((inst.mnemonic().equals("MOV") || inst.mnemonic().equals("MOVB"))
                    && inst.isRegReg() && !inst.removed()
                    && inst.dstReg() != inst.srcReg()) {
                copyOf.put(inst.dstReg(), inst.srcReg());
            }
        }

        return changed;
    }

    // ── Dead MOV elimination (forward, overwrite-based) ──────────────

    private static boolean applyDeadMovElimination(
        List<DecodedInstruction> decoded, Block block
    ) {
        boolean changed = false;

        for (int i = block.startIdx(); i < block.endIdx(); i++) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed()) continue;
            if (!inst.mnemonic().equals("MOV") && !inst.mnemonic().equals("MOVB")) continue;
            if (!inst.isRegReg() || inst.hasPatch()) continue;
            if (inst.srcReg() == inst.dstReg()) continue;

            int dst = inst.dstReg();
            if (dst < 0) continue;

            // Scan forward within the block to see if dst is overwritten before being read
            for (int j = i + 1; j < block.endIdx(); j++) {
                DecodedInstruction next = decoded.get(j);
                if (next.removed()) continue;

                if (next.readsRegister(dst)) {
                    break;
                }
                if (next.writesRegister(dst)) {
                    decoded.set(i, markRemoved(inst));
                    changed = true;
                    break;
                }
            }
        }

        return changed;
    }

    // ── Rule R4: Branch-to-next elimination ───────────────────────────

    private static boolean applyDeadStoreElimination(
        List<DecodedInstruction> decoded, Block block
    ) {
        Set<Integer> live = new HashSet<>();
        live.add(9);
        live.add(10);
        boolean changed = false;

        for (int i = block.endIdx() - 1; i >= block.startIdx(); i--) {
            DecodedInstruction inst = decoded.get(i);
            if (inst.removed()) continue;

            boolean writesDst = inst.dstReg() >= 0 && !inst.isStore()
                && !inst.mnemonic().equals("C") && !inst.mnemonic().equals("CB");
            boolean readsDst = inst.dstReg() >= 0 && (inst.isStore()
                || inst.mnemonic().equals("C") || inst.mnemonic().equals("CB")
                || inst.mnemonic().equals("SRA") || inst.mnemonic().equals("SRL")
                || inst.mnemonic().equals("SLA") || inst.mnemonic().equals("SRC")
                || inst.mnemonic().equals("INC") || inst.mnemonic().equals("DEC")
                || inst.mnemonic().equals("NEG") || inst.mnemonic().equals("INV")
                || inst.mnemonic().equals("INCT") || inst.mnemonic().equals("DECT")
                || inst.mnemonic().equals("SWPB"));

            if (inst.dstReg() >= 0 && writesDst && !live.contains(inst.dstReg())
                && inst.isSideEffectFree() && inst.labelId() < 0) {
                decoded.set(i, markRemoved(inst));
                changed = true;
                continue;
            }

            if (writesDst) {
                live.remove(inst.dstReg());
            }
            if (readsDst) {
                live.add(inst.dstReg());
            }
            if (inst.srcReg() >= 0) {
                live.add(inst.srcReg());
            }
            if (inst.mnemonic().equals("LI") || inst.mnemonic().equals("AI")
                || inst.mnemonic().equals("CI") || inst.mnemonic().equals("ANDI")
                || inst.mnemonic().equals("ORI")) {
                live.add(inst.dstReg());
            }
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
        for (int i = block.startIdx(); i < block.endIdx(); i++) {
            DecodedInstruction a = decoded.get(i);
            if (a.removed()) continue;
            if (!a.mnemonic().equals("AI") || a.dstReg() != 10 || a.hasPatch()) continue;
            if (a.labelId() >= 0) continue;

            // Scan ahead past removed instructions for the next non-removed AI R10
            for (int j = i + 1; j < block.endIdx(); j++) {
                DecodedInstruction b = decoded.get(j);
                if (b.removed()) continue;
                if (!b.mnemonic().equals("AI") || b.dstReg() != 10 || b.hasPatch()) break;
                if (b.labelId() >= 0) break;

                // Check that no intervening instruction reads/writes R10 or is a label target
                boolean safe = true;
                for (int k = i + 1; k < j; k++) {
                    DecodedInstruction mid = decoded.get(k);
                    if (mid.removed()) continue;
                    if (mid.dstReg() == 10 || mid.srcReg() == 10 || mid.labelId() >= 0) {
                        safe = false;
                        break;
                    }
                }
                if (!safe) break;

                int total = extendSign16(a.immediate()) + extendSign16(b.immediate());
                if (total == 0) {
                    decoded.set(i, markRemoved(a));
                    decoded.set(j, markRemoved(b));
                } else {
                    decoded.set(i, foldedAi(a, total & 0xFFFF));
                    decoded.set(j, markRemoved(b));
                }
                changed = true;
                break;
            }
        }
        return changed;
    }

    private static int extendSign16(int value) {
        return (short)(value & 0xFFFF);
    }

    private static final Map<String, String> BRANCH_INVERSIONS = Map.ofEntries(
        Map.entry("JEQ", "JNE"),
        Map.entry("JNE", "JEQ"),
        Map.entry("JGT", "JLT"),
        Map.entry("JLT", "JGT"),
        Map.entry("JHE", "JLE"),
        Map.entry("JLE", "JHE"),
        Map.entry("JH",  "JL"),
        Map.entry("JL",  "JH"),
        Map.entry("JNC", "JOC"),
        Map.entry("JOC", "JNC"),
        Map.entry("JNO", "JOP"),
        Map.entry("JOP", "JNO")
    );

    private static boolean applyBranchOverJump(
        List<DecodedInstruction> decoded, List<Integer> words,
        List<Tms9900CodeGenerator.InstructionSeed> instructions,
        List<Tms9900CodeGenerator.Patch> patches
    ) {
        boolean changed = false;
        for (int i = 0; i < decoded.size(); i++) {
            DecodedInstruction jcc = decoded.get(i);
            if (jcc.removed() || !jcc.isBranch() || jcc.labelRef() == null) continue;
            if (jcc.mnemonic().equals("JMP")) continue;

            int jccNext = nextActiveIndex(decoded, i);
            if (jccNext < 0) continue;
            DecodedInstruction jmp = decoded.get(jccNext);
            if (!jmp.mnemonic().equals("JMP") || jmp.removed() || jmp.labelRef() == null) continue;

            int jccTargetIdx = findInstructionByLabel(decoded, jcc.labelRef());
            if (jccTargetIdx < 0) continue;
            int jmpNext = nextActiveIndex(decoded, jccNext);
            if (jmpNext < 0 || jmpNext != jccTargetIdx) continue;

            String inverted = BRANCH_INVERSIONS.get(jcc.mnemonic());
            if (inverted == null) continue;
            int invertedOpcode = mnemonicHighByte(inverted);
            if (invertedOpcode < 0) continue;

            int jccWordIdx = jcc.wordIndex();
            words.set(jccWordIdx, (invertedOpcode << 8) | (words.get(jccWordIdx) & 0xFF));

            retargetPatch(patches, jccWordIdx, jmp.labelRef());

            replaceSeed(instructions, jccWordIdx, inverted);

            decoded.set(i, withBranch(jcc, inverted, jmp.labelRef()));
            decoded.set(jccNext, markRemoved(jmp));
            changed = true;
        }
        return changed;
    }

    private static int nextActiveIndex(List<DecodedInstruction> decoded, int from) {
        for (int j = from + 1; j < decoded.size(); j++) {
            if (!decoded.get(j).removed()) return j;
        }
        return -1;
    }

    private static int mnemonicHighByte(String mnemonic) {
        try {
            Tms9900Assembler.Mnemonic m = Tms9900Assembler.Mnemonic.valueOf(mnemonic);
            return (m.opcode() >> 8) & 0xFF;
        } catch (IllegalArgumentException e) {
            return -1;
        }
    }

    private static void retargetPatch(List<Tms9900CodeGenerator.Patch> patches, int wordIndex, int newLabelId) {
        for (int i = 0; i < patches.size(); i++) {
            Tms9900CodeGenerator.Patch p = patches.get(i);
            if (p.wordIndex() == wordIndex && p.kind() == Tms9900Assembler.PatchKind.RELATIVE_BYTE) {
                patches.set(i, new Tms9900CodeGenerator.Patch(p.kind(), p.wordIndex(), p.symbol(), newLabelId));
                return;
            }
        }
    }

    private static void replaceSeed(List<Tms9900CodeGenerator.InstructionSeed> instructions, int wordIndex, String newMnemonic) {
        for (int i = 0; i < instructions.size(); i++) {
            Tms9900CodeGenerator.InstructionSeed s = instructions.get(i);
            if (s.offset() / 2 == wordIndex) {
                instructions.set(i, new Tms9900CodeGenerator.InstructionSeed(
                    s.offset(), s.wordCount(), newMnemonic, s.operands(), s.comment()));
                return;
            }
        }
    }

    private static DecodedInstruction withBranch(DecodedInstruction inst, String newMnemonic, Integer newLabelRef) {
        return new DecodedInstruction(
            inst.wordIndex(), inst.wordCount(), newMnemonic,
            inst.srcReg(), inst.dstReg(), inst.immediate(),
            inst.isRegReg(), inst.isStore(), inst.isLoad(),
            inst.isBranch(), inst.hasPatch(), inst.labelId(),
            newLabelRef, false, inst.operands(), inst.comment()
        );
    }

    // ── Rule: Redundant zero-compare elimination ──────────────────────

    private static boolean applyRedundantZeroCompareElimination(
        List<DecodedInstruction> decoded, Block block
    ) {
        boolean changed = false;
        for (int i = block.startIdx(); i < block.endIdx(); i++) {
            DecodedInstruction ci = decoded.get(i);
            if (ci.removed()) continue;
            if (!ci.mnemonic().equals("CI")) continue;
            if (ci.labelId() >= 0) continue;
            if (ci.hasPatch()) continue;
            if (ci.immediate() != 0) continue;
            int reg = ci.dstReg();
            if (reg < 0) continue;

            DecodedInstruction prev = null;
            for (int j = i - 1; j >= block.startIdx(); j--) {
                if (!decoded.get(j).removed()) {
                    prev = decoded.get(j);
                    break;
                }
            }
            if (prev == null) continue;
            if (!writesStatus(prev)) continue;
            if (!writeRegisters(prev).contains(reg)) continue;

            DecodedInstruction next = null;
            for (int j = i + 1; j < block.endIdx(); j++) {
                if (!decoded.get(j).removed()) {
                    next = decoded.get(j);
                    break;
                }
            }
            if (next == null || !next.isBranch() || next.mnemonic().equals("JMP")) continue;

            decoded.set(i, markRemoved(ci));
            changed = true;
        }
        return changed;
    }

    private static DecodedInstruction markRemoved(DecodedInstruction inst) {
        return new DecodedInstruction(
            inst.wordIndex(), inst.wordCount(), inst.mnemonic(),
            inst.srcReg(), inst.dstReg(), inst.immediate(),
            inst.isRegReg(), inst.isStore(), inst.isLoad(),
            inst.isBranch(), inst.hasPatch(), inst.labelId(),
            inst.labelRef(), true, inst.operands(), inst.comment()
        );
    }

    private static DecodedInstruction foldedAi(DecodedInstruction template, int total) {
        List<String> ops = List.of("R10", String.format(">%04X", total & 0xFFFF));
        return new DecodedInstruction(
            template.wordIndex(), 2, "AI",
            -1, 10, total & 0xFFFF,
            false, false, false, false, false, -1, null,
            false, ops, "folded"
        );
    }

    private static void applyPatches(
        List<DecodedInstruction> decoded,
        List<Integer> words,
        List<Tms9900CodeGenerator.InstructionSeed> instructions,
        Map<Integer, Integer> labels,
        List<Tms9900CodeGenerator.Patch> patches
    ) {
        boolean[] removedWords = new boolean[words.size()];
        for (DecodedInstruction inst : decoded) {
            if (inst.removed()) {
                for (int w = inst.wordIndex(); w < inst.wordIndex() + inst.wordCount(); w++) {
                    if (w < words.size()) {
                        removedWords[w] = true;
                    }
                }
                continue;
            }

            if (inst.mnemonic().equals("AI") && "folded".equals(inst.comment())) {
                int immWordIdx = inst.wordIndex() + 1;
                if (immWordIdx < words.size()) {
                    words.set(immWordIdx, inst.immediate() & 0xFFFF);
                }
            }
        }

        int[] wordMap = new int[words.size() + 1];
        List<Integer> compactedWords = new ArrayList<>();
        for (int oldWord = 0; oldWord < words.size(); oldWord++) {
            wordMap[oldWord] = compactedWords.size();
            if (!removedWords[oldWord]) {
                compactedWords.add(words.get(oldWord));
            }
        }
        wordMap[words.size()] = compactedWords.size();

        List<Tms9900CodeGenerator.InstructionSeed> newSeeds = new ArrayList<>();
        for (Tms9900CodeGenerator.InstructionSeed seed : instructions) {
            int wi = seed.offset() / 2;
            int keptWords = 0;
            for (int w = wi; w < wi + seed.wordCount() && w < removedWords.length; w++) {
                if (!removedWords[w]) keptWords++;
            }
            if (keptWords > 0) {
                newSeeds.add(new Tms9900CodeGenerator.InstructionSeed(
                    wordMap[wi] * 2, keptWords, seed.mnemonic(), seed.operands(), seed.comment()
                ));
            }
        }

        Map<Integer, Integer> remappedLabels = new HashMap<>();
        for (Map.Entry<Integer, Integer> entry : labels.entrySet()) {
            int oldWord = entry.getValue() / 2;
            remappedLabels.put(entry.getKey(), wordMap[Math.min(oldWord, wordMap.length - 1)] * 2);
        }

        List<Tms9900CodeGenerator.Patch> remappedPatches = new ArrayList<>();
        for (Tms9900CodeGenerator.Patch patch : patches) {
            if (patch.wordIndex() >= removedWords.length || removedWords[patch.wordIndex()]) {
                continue;
            }
            remappedPatches.add(new Tms9900CodeGenerator.Patch(
                patch.kind(), wordMap[patch.wordIndex()], patch.symbol(), patch.labelId()
            ));
        }

        words.clear();
        words.addAll(compactedWords);
        instructions.clear();
        instructions.addAll(newSeeds);
        labels.clear();
        labels.putAll(remappedLabels);
        patches.clear();
        patches.addAll(remappedPatches);
    }
}
