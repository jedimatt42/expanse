package com.jedimatt42.expanse.backend.tms9900;

import java.util.ArrayList;
import java.util.List;

public final class Tms9900Assembler {
    public enum Format {
        GENERAL_ADDRESS_PAIR,
        RELATIVE_BRANCH,
        CRU_BIT,
        SOURCE_AND_REGISTER,
        CRU_MULTI_BIT,
        SHIFT,
        SINGLE_GENERAL_ADDRESS,
        CONTROL,
        REGISTER_IMMEDIATE,
        REGISTER_ONLY,
        IMMEDIATE_ONLY,
        SOURCE_AND_REGISTER_FIELD
    }

    public enum Mnemonic {
        A(0xA000, Format.GENERAL_ADDRESS_PAIR),
        AB(0xB000, Format.GENERAL_ADDRESS_PAIR),
        S(0x6000, Format.GENERAL_ADDRESS_PAIR),
        SB(0x7000, Format.GENERAL_ADDRESS_PAIR),
        C(0x8000, Format.GENERAL_ADDRESS_PAIR),
        CB(0x9000, Format.GENERAL_ADDRESS_PAIR),
        MOV(0xC000, Format.GENERAL_ADDRESS_PAIR),
        MOVB(0xD000, Format.GENERAL_ADDRESS_PAIR),
        SOC(0xE000, Format.GENERAL_ADDRESS_PAIR),
        SOCB(0xF000, Format.GENERAL_ADDRESS_PAIR),
        SZC(0x4000, Format.GENERAL_ADDRESS_PAIR),
        SZCB(0x5000, Format.GENERAL_ADDRESS_PAIR),

        JEQ(0x1300, Format.RELATIVE_BRANCH),
        JGT(0x1500, Format.RELATIVE_BRANCH),
        JHE(0x1400, Format.RELATIVE_BRANCH),
        JH(0x1B00, Format.RELATIVE_BRANCH),
        JL(0x1A00, Format.RELATIVE_BRANCH),
        JLE(0x1200, Format.RELATIVE_BRANCH),
        JLT(0x1100, Format.RELATIVE_BRANCH),
        JMP(0x1000, Format.RELATIVE_BRANCH),
        JNC(0x1700, Format.RELATIVE_BRANCH),
        JNE(0x1600, Format.RELATIVE_BRANCH),
        JNO(0x1900, Format.RELATIVE_BRANCH),
        JOP(0x1C00, Format.RELATIVE_BRANCH),
        JOC(0x1800, Format.RELATIVE_BRANCH),

        SBO(0x1D00, Format.CRU_BIT),
        SBZ(0x1E00, Format.CRU_BIT),
        TB(0x1F00, Format.CRU_BIT),

        COC(0x2000, Format.SOURCE_AND_REGISTER),
        CZC(0x2400, Format.SOURCE_AND_REGISTER),
        XOR(0x2800, Format.SOURCE_AND_REGISTER),

        LDCR(0x3000, Format.CRU_MULTI_BIT),
        STCR(0x3400, Format.CRU_MULTI_BIT),

        SRA(0x0800, Format.SHIFT),
        SRL(0x0900, Format.SHIFT),
        SLA(0x0A00, Format.SHIFT),
        SRC(0x0B00, Format.SHIFT),

        ABS(0x0740, Format.SINGLE_GENERAL_ADDRESS),
        DEC(0x0600, Format.SINGLE_GENERAL_ADDRESS),
        DECT(0x0640, Format.SINGLE_GENERAL_ADDRESS),
        INC(0x0580, Format.SINGLE_GENERAL_ADDRESS),
        INCT(0x05C0, Format.SINGLE_GENERAL_ADDRESS),
        NEG(0x0500, Format.SINGLE_GENERAL_ADDRESS),
        B(0x0440, Format.SINGLE_GENERAL_ADDRESS),
        BL(0x0680, Format.SINGLE_GENERAL_ADDRESS),
        BLWP(0x0400, Format.SINGLE_GENERAL_ADDRESS),
        X(0x0480, Format.SINGLE_GENERAL_ADDRESS),
        SWPB(0x06C0, Format.SINGLE_GENERAL_ADDRESS),
        INV(0x0540, Format.SINGLE_GENERAL_ADDRESS),
        CLR(0x04C0, Format.SINGLE_GENERAL_ADDRESS),
        SETO(0x0700, Format.SINGLE_GENERAL_ADDRESS),

        RTWP(0x0380, Format.CONTROL),
        CKOF(0x03C0, Format.CONTROL),
        CKON(0x03A0, Format.CONTROL),
        IDLE(0x0340, Format.CONTROL),
        RSET(0x0360, Format.CONTROL),
        LREX(0x03E0, Format.CONTROL),

        AI(0x0220, Format.REGISTER_IMMEDIATE),
        CI(0x0280, Format.REGISTER_IMMEDIATE),
        LI(0x0200, Format.REGISTER_IMMEDIATE),
        ANDI(0x0240, Format.REGISTER_IMMEDIATE),
        ORI(0x0260, Format.REGISTER_IMMEDIATE),

        STST(0x02C0, Format.REGISTER_ONLY),
        STWP(0x02A0, Format.REGISTER_ONLY),

        LIMI(0x0300, Format.IMMEDIATE_ONLY),
        LWPI(0x02E0, Format.IMMEDIATE_ONLY),

        DIV(0x3C00, Format.SOURCE_AND_REGISTER_FIELD),
        MPY(0x3800, Format.SOURCE_AND_REGISTER_FIELD),
        XOP(0x2C00, Format.SOURCE_AND_REGISTER_FIELD);

        private final int opcode;
        private final Format format;

        Mnemonic(int opcode, Format format) {
            this.opcode = opcode;
            this.format = format;
        }

        public int opcode() {
            return opcode;
        }

        public Format format() {
            return format;
        }
    }

    public EncodedInstruction encodeGeneralAddressPair(Mnemonic mnemonic, Operand source, Operand destination) {
        requireFormat(mnemonic, Format.GENERAL_ADDRESS_PAIR);
        OperandEncoding src = encodeOperand(source);
        OperandEncoding dst = encodeOperand(destination);
        int firstWord = (mnemonic.opcode() | (dst.type << 10) | (dst.register << 6) | (src.type << 4) | src.register) & 0xFFFF;
        int dstExtraWordOffset = 1 + (src.extraWord == null ? 0 : 1);
        return new EncodedInstruction(
            words(firstWord, src.extraWord, dst.extraWord),
            mergePatches(patchesFor(src, 1), patchesFor(dst, dstExtraWordOffset))
        );
    }

    public EncodedInstruction encodeSingleGeneralAddress(Mnemonic mnemonic, Operand operand) {
        requireFormat(mnemonic, Format.SINGLE_GENERAL_ADDRESS);
        OperandEncoding encoding = encodeOperand(operand);
        int firstWord = (mnemonic.opcode() | (encoding.type << 4) | encoding.register) & 0xFFFF;
        return new EncodedInstruction(words(firstWord, encoding.extraWord), patchesFor(encoding, 1));
    }

    public EncodedInstruction encodeBranch(Mnemonic mnemonic, int labelId) {
        requireFormat(mnemonic, Format.RELATIVE_BRANCH);
        return new EncodedInstruction(List.of(mnemonic.opcode() & 0xFF00), List.of(Patch.relativeByte(0, labelId)));
    }

    public EncodedInstruction encodeCruBit(Mnemonic mnemonic, int bitOffset) {
        requireFormat(mnemonic, Format.CRU_BIT);
        validateNineBitField(bitOffset, "CRU bit offset");
        return new EncodedInstruction(List.of((mnemonic.opcode() | (bitOffset & 0x1FF)) & 0xFFFF), List.of());
    }

    public EncodedInstruction encodeSourceRegister(Mnemonic mnemonic, Operand source, int register) {
        requireOneOfFormats(mnemonic, Format.SOURCE_AND_REGISTER, Format.SOURCE_AND_REGISTER_FIELD);
        validateRegister(register);
        OperandEncoding src = encodeOperand(source);
        int firstWord = (mnemonic.opcode() | (register << 6) | (src.type << 4) | src.register) & 0xFFFF;
        return new EncodedInstruction(words(firstWord, src.extraWord), patchesFor(src, 1));
    }

    public EncodedInstruction encodeCruCount(Mnemonic mnemonic, Operand source, int count) {
        requireFormat(mnemonic, Format.CRU_MULTI_BIT);
        validateNibbleField(count, "CRU count");
        OperandEncoding src = encodeOperand(source);
        int firstWord = (mnemonic.opcode() | (count << 6) | (src.type << 4) | src.register) & 0xFFFF;
        return new EncodedInstruction(words(firstWord, src.extraWord), patchesFor(src, 1));
    }

    public EncodedInstruction encodeShift(Mnemonic mnemonic, int register, int count) {
        requireFormat(mnemonic, Format.SHIFT);
        validateRegister(register);
        validateNibbleField(count, "Shift count");
        return new EncodedInstruction(List.of((mnemonic.opcode() | (count << 4) | register) & 0xFFFF), List.of());
    }

    public EncodedInstruction encodeRegisterImmediate(Mnemonic mnemonic, int register, int value, String symbol) {
        requireFormat(mnemonic, Format.REGISTER_IMMEDIATE);
        validateRegister(register);
        List<Integer> words = List.of((mnemonic.opcode() | register) & 0xFFFF, value & 0xFFFF);
        List<Patch> patches = symbol == null
            ? List.of()
            : List.of(Patch.absolute(1, symbol));
        return new EncodedInstruction(words, patches);
    }

    public EncodedInstruction encodeRegister(Mnemonic mnemonic, int register) {
        requireFormat(mnemonic, Format.REGISTER_ONLY);
        validateRegister(register);
        return new EncodedInstruction(List.of((mnemonic.opcode() | register) & 0xFFFF), List.of());
    }

    public EncodedInstruction encodeImmediate(Mnemonic mnemonic, int value, String symbol) {
        requireFormat(mnemonic, Format.IMMEDIATE_ONLY);
        List<Integer> words = List.of(mnemonic.opcode() & 0xFFFF, value & 0xFFFF);
        List<Patch> patches = symbol == null
            ? List.of()
            : List.of(Patch.absolute(1, symbol));
        return new EncodedInstruction(words, patches);
    }

    public EncodedInstruction encodeNoOperand(Mnemonic mnemonic) {
        requireFormat(mnemonic, Format.CONTROL);
        return new EncodedInstruction(List.of(mnemonic.opcode() & 0xFFFF), List.of());
    }

    public static RegisterOperand register(int register) {
        return new RegisterOperand(register);
    }

    public static IndirectOperand indirect(int register) {
        return new IndirectOperand(register);
    }

    public static AutoIncrementOperand autoIncrement(int register) {
        return new AutoIncrementOperand(register);
    }

    public static SymbolOperand symbol(String symbol) {
        return new SymbolOperand(symbol);
    }

    public static AbsoluteOperand absolute(int address) {
        return new AbsoluteOperand(address);
    }

    public static IndexedOperand indexed(int offset, int register) {
        return new IndexedOperand(offset, register);
    }

    private static void requireFormat(Mnemonic mnemonic, Format expected) {
        if (mnemonic.format() != expected) {
            throw new IllegalArgumentException("Mnemonic " + mnemonic + " uses format " + mnemonic.format() + ", not " + expected);
        }
    }

    private static void requireOneOfFormats(Mnemonic mnemonic, Format first, Format second) {
        if (mnemonic.format() != first && mnemonic.format() != second) {
            throw new IllegalArgumentException("Mnemonic " + mnemonic + " uses unsupported format " + mnemonic.format());
        }
    }

    private OperandEncoding encodeOperand(Operand operand) {
        if (operand instanceof RegisterOperand registerOperand) {
            validateRegister(registerOperand.register);
            return new OperandEncoding(0, registerOperand.register, null, null);
        }
        if (operand instanceof IndirectOperand indirectOperand) {
            validateRegister(indirectOperand.register);
            return new OperandEncoding(1, indirectOperand.register, null, null);
        }
        if (operand instanceof SymbolOperand symbolOperand) {
            return new OperandEncoding(2, 0, 0, symbolOperand.symbol);
        }
        if (operand instanceof IndexedOperand indexedOperand) {
            validateRegister(indexedOperand.register);
            if (indexedOperand.register == 0) {
                throw new IllegalArgumentException("R0 cannot be used as an index register");
            }
            return new OperandEncoding(2, indexedOperand.register, indexedOperand.offset & 0xFFFF, null);
        }
        if (operand instanceof AutoIncrementOperand autoIncrementOperand) {
            validateRegister(autoIncrementOperand.register);
            return new OperandEncoding(3, autoIncrementOperand.register, null, null);
        }
        AbsoluteOperand absoluteOperand = (AbsoluteOperand) operand;
        return new OperandEncoding(2, 0, absoluteOperand.address & 0xFFFF, null);
    }

    private static void validateRegister(int register) {
        if (register < 0 || register > 15) {
            throw new IllegalArgumentException("Register out of range: R" + register);
        }
    }

    private static void validateNibbleField(int value, String name) {
        if (value < 0 || value > 15) {
            throw new IllegalArgumentException(name + " out of range: " + value);
        }
    }

    private static void validateByteField(int value, String name) {
        if (value < -128 || value > 255) {
            throw new IllegalArgumentException(name + " out of range: " + value);
        }
    }

    private static void validateNineBitField(int value, String name) {
        if (value < 0 || value > 511) {
            throw new IllegalArgumentException(name + " out of range: " + value);
        }
    }

    private static List<Integer> words(int firstWord, Integer... extras) {
        ArrayList<Integer> words = new ArrayList<>();
        words.add(firstWord & 0xFFFF);
        for (Integer extra : extras) {
            if (extra != null) {
                words.add(extra & 0xFFFF);
            }
        }
        return List.copyOf(words);
    }

    private static List<Patch> patchesFor(OperandEncoding encoding, int extraWordOffset) {
        if (encoding.symbol == null) {
            return List.of();
        }
        return List.of(Patch.absolute(extraWordOffset, encoding.symbol));
    }

    private static List<Patch> mergePatches(List<Patch> first, List<Patch> second) {
        if (first.isEmpty()) {
            return second;
        }
        if (second.isEmpty()) {
            return first;
        }
        ArrayList<Patch> merged = new ArrayList<>(first.size() + second.size());
        merged.addAll(first);
        merged.addAll(second);
        return List.copyOf(merged);
    }

    public record EncodedInstruction(List<Integer> words, List<Patch> patches) {
        public EncodedInstruction {
            words = List.copyOf(words);
            patches = List.copyOf(patches);
        }
    }

    public enum PatchKind {
        ABSOLUTE,
        RELATIVE_BYTE
    }

    public record Patch(PatchKind kind, int wordOffset, String symbol, int labelId) {
        public static Patch absolute(int wordOffset, String symbol) {
            return new Patch(PatchKind.ABSOLUTE, wordOffset, symbol, -1);
        }

        public static Patch relativeByte(int wordOffset, int labelId) {
            return new Patch(PatchKind.RELATIVE_BYTE, wordOffset, null, labelId);
        }
    }

    public sealed interface Operand permits RegisterOperand, IndirectOperand, SymbolOperand, IndexedOperand, AutoIncrementOperand, AbsoluteOperand {
        String render();
    }

    public record RegisterOperand(int register) implements Operand {
        @Override
        public String render() {
            return "R" + register;
        }
    }

    public record IndirectOperand(int register) implements Operand {
        @Override
        public String render() {
            return "*R" + register;
        }
    }

    public record AutoIncrementOperand(int register) implements Operand {
        @Override
        public String render() {
            return "*R" + register + "+";
        }
    }

    public record SymbolOperand(String symbol) implements Operand {
        @Override
        public String render() {
            return "@" + symbol;
        }
    }

    public record AbsoluteOperand(int address) implements Operand {
        @Override
        public String render() {
            return String.format("@>%04X", address & 0xFFFF);
        }
    }

    public record IndexedOperand(int offset, int register) implements Operand {
        @Override
        public String render() {
            return String.format("@>%04X(R%d)", offset & 0xFFFF, register);
        }
    }

    private record OperandEncoding(int type, int register, Integer extraWord, String symbol) {
    }
}
