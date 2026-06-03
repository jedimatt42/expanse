package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class Tms9900AssemblerTest {
    private final Tms9900Assembler assembler = new Tms9900Assembler();

    @Test
    void encodesAllGeneralAddressPairMnemonicsWithRegisterOperands() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.A,
            Tms9900Assembler.Mnemonic.AB,
            Tms9900Assembler.Mnemonic.S,
            Tms9900Assembler.Mnemonic.SB,
            Tms9900Assembler.Mnemonic.C,
            Tms9900Assembler.Mnemonic.CB,
            Tms9900Assembler.Mnemonic.MOV,
            Tms9900Assembler.Mnemonic.MOVB,
            Tms9900Assembler.Mnemonic.SOC,
            Tms9900Assembler.Mnemonic.SOCB,
            Tms9900Assembler.Mnemonic.SZC,
            Tms9900Assembler.Mnemonic.SZCB
        )) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeGeneralAddressPair(
                mnemonic,
                Tms9900Assembler.register(1),
                Tms9900Assembler.register(2)
            );
            assertEquals(List.of((mnemonic.opcode() | (2 << 6) | 1) & 0xFFFF), instruction.words(), mnemonic.name());
            assertEquals(List.of(), instruction.patches(), mnemonic.name());
        }
    }

    @Test
    void encodesAllRelativeBranchMnemonics() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.JEQ,
            Tms9900Assembler.Mnemonic.JGT,
            Tms9900Assembler.Mnemonic.JHE,
            Tms9900Assembler.Mnemonic.JH,
            Tms9900Assembler.Mnemonic.JL,
            Tms9900Assembler.Mnemonic.JLE,
            Tms9900Assembler.Mnemonic.JLT,
            Tms9900Assembler.Mnemonic.JMP,
            Tms9900Assembler.Mnemonic.JNC,
            Tms9900Assembler.Mnemonic.JNE,
            Tms9900Assembler.Mnemonic.JNO,
            Tms9900Assembler.Mnemonic.JOP,
            Tms9900Assembler.Mnemonic.JOC
        )) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeBranch(mnemonic, 9);
            assertEquals(List.of(mnemonic.opcode() & 0xFF00), instruction.words(), mnemonic.name());
            assertEquals(Tms9900Assembler.PatchKind.RELATIVE_BYTE, instruction.patches().get(0).kind(), mnemonic.name());
            assertEquals(9, instruction.patches().get(0).labelId(), mnemonic.name());
        }
    }

    @Test
    void encodesCruBitMnemonics() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.SBO,
            Tms9900Assembler.Mnemonic.SBZ,
            Tms9900Assembler.Mnemonic.TB
        )) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeCruBit(mnemonic, 7);
            assertEquals(List.of((mnemonic.opcode() | 7) & 0xFFFF), instruction.words(), mnemonic.name());
        }
    }

    @Test
    void encodesSourceRegisterMnemonics() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.COC,
            Tms9900Assembler.Mnemonic.CZC,
            Tms9900Assembler.Mnemonic.XOR,
            Tms9900Assembler.Mnemonic.MPY,
            Tms9900Assembler.Mnemonic.DIV,
            Tms9900Assembler.Mnemonic.XOP
        )) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeSourceRegister(
                mnemonic,
                Tms9900Assembler.register(1),
                2
            );
            assertEquals(List.of((mnemonic.opcode() | (2 << 6) | 1) & 0xFFFF), instruction.words(), mnemonic.name());
        }
    }

    @Test
    void encodesCruMultiBitMnemonics() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(Tms9900Assembler.Mnemonic.LDCR, Tms9900Assembler.Mnemonic.STCR)) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeCruCount(
                mnemonic,
                Tms9900Assembler.register(3),
                5
            );
            assertEquals(List.of((mnemonic.opcode() | (5 << 6) | 3) & 0xFFFF), instruction.words(), mnemonic.name());
        }
    }

    @Test
    void encodesShiftMnemonics() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.SRA,
            Tms9900Assembler.Mnemonic.SRL,
            Tms9900Assembler.Mnemonic.SLA,
            Tms9900Assembler.Mnemonic.SRC
        )) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeShift(mnemonic, 4, 3);
            assertEquals(List.of((mnemonic.opcode() | (3 << 4) | 4) & 0xFFFF), instruction.words(), mnemonic.name());
        }
    }

    @Test
    void encodesAllSingleGeneralAddressMnemonicsWithRegisterOperand() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.ABS,
            Tms9900Assembler.Mnemonic.DEC,
            Tms9900Assembler.Mnemonic.DECT,
            Tms9900Assembler.Mnemonic.INC,
            Tms9900Assembler.Mnemonic.INCT,
            Tms9900Assembler.Mnemonic.NEG,
            Tms9900Assembler.Mnemonic.B,
            Tms9900Assembler.Mnemonic.BL,
            Tms9900Assembler.Mnemonic.BLWP,
            Tms9900Assembler.Mnemonic.X,
            Tms9900Assembler.Mnemonic.SWPB,
            Tms9900Assembler.Mnemonic.INV,
            Tms9900Assembler.Mnemonic.CLR,
            Tms9900Assembler.Mnemonic.SETO
        )) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeSingleGeneralAddress(mnemonic, Tms9900Assembler.register(5));
            assertEquals(List.of((mnemonic.opcode() | 5) & 0xFFFF), instruction.words(), mnemonic.name());
        }
    }

    @Test
    void encodesAllControlMnemonics() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.RTWP,
            Tms9900Assembler.Mnemonic.CKOF,
            Tms9900Assembler.Mnemonic.CKON,
            Tms9900Assembler.Mnemonic.IDLE,
            Tms9900Assembler.Mnemonic.RSET,
            Tms9900Assembler.Mnemonic.LREX
        )) {
            assertEquals(List.of(mnemonic.opcode()), assembler.encodeNoOperand(mnemonic).words(), mnemonic.name());
        }
    }

    @Test
    void encodesAllRegisterImmediateMnemonics() {
        for (Tms9900Assembler.Mnemonic mnemonic : List.of(
            Tms9900Assembler.Mnemonic.AI,
            Tms9900Assembler.Mnemonic.CI,
            Tms9900Assembler.Mnemonic.LI,
            Tms9900Assembler.Mnemonic.ANDI,
            Tms9900Assembler.Mnemonic.ORI
        )) {
            Tms9900Assembler.EncodedInstruction instruction = assembler.encodeRegisterImmediate(mnemonic, 1, 0x1234, null);
            assertEquals(List.of((mnemonic.opcode() | 1) & 0xFFFF, 0x1234), instruction.words(), mnemonic.name());
        }
    }

    @Test
    void encodesRegisterOnlyMnemonics() {
        assertEquals(List.of(0x02C1), assembler.encodeRegister(Tms9900Assembler.Mnemonic.STST, 1).words());
        assertEquals(List.of(0x02A1), assembler.encodeRegister(Tms9900Assembler.Mnemonic.STWP, 1).words());
    }

    @Test
    void encodesImmediateOnlyMnemonics() {
        assertEquals(List.of(0x0300, 0x1234), assembler.encodeImmediate(Tms9900Assembler.Mnemonic.LIMI, 0x1234, null).words());
        assertEquals(List.of(0x02E0, 0x1234), assembler.encodeImmediate(Tms9900Assembler.Mnemonic.LWPI, 0x1234, null).words());
    }

    @Test
    void encodesGeneralAddressVariantsAndPatchOrdering() {
        assertEquals(
            List.of(0xC081),
            assembler.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV, Tms9900Assembler.register(1), Tms9900Assembler.register(2)).words()
        );

        assertEquals(
            List.of(0xC491),
            assembler.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV, Tms9900Assembler.indirect(1), Tms9900Assembler.indirect(2)).words()
        );

        assertEquals(
            List.of(0xC1B5),
            assembler.encodeGeneralAddressPair(Tms9900Assembler.Mnemonic.MOV, Tms9900Assembler.autoIncrement(5), Tms9900Assembler.register(6)).words()
        );

        Tms9900Assembler.EncodedInstruction absolute = assembler.encodeGeneralAddressPair(
            Tms9900Assembler.Mnemonic.MOV,
            Tms9900Assembler.absolute(0x1234),
            Tms9900Assembler.absolute(0x5678)
        );
        assertEquals(List.of(0xC820, 0x1234, 0x5678), absolute.words());

        Tms9900Assembler.EncodedInstruction indexed = assembler.encodeGeneralAddressPair(
            Tms9900Assembler.Mnemonic.MOV,
            Tms9900Assembler.indexed(0x1000, 3),
            Tms9900Assembler.indexed(0x2000, 4)
        );
        assertEquals(List.of(0xC923, 0x1000, 0x2000), indexed.words());

        Tms9900Assembler.EncodedInstruction symbolic = assembler.encodeGeneralAddressPair(
            Tms9900Assembler.Mnemonic.MOV,
            Tms9900Assembler.symbol("SRC"),
            Tms9900Assembler.symbol("DST")
        );
        assertEquals(List.of(0xC820, 0x0000, 0x0000), symbolic.words());
        assertEquals(2, symbolic.patches().size());
        assertEquals(1, symbolic.patches().get(0).wordOffset());
        assertEquals("SRC", symbolic.patches().get(0).symbol());
        assertEquals(2, symbolic.patches().get(1).wordOffset());
        assertEquals("DST", symbolic.patches().get(1).symbol());
    }

    @Test
    void encodesSingleGeneralAddressAbsoluteAndSymbolicOperands() {
        Tms9900Assembler.EncodedInstruction absolute = assembler.encodeSingleGeneralAddress(
            Tms9900Assembler.Mnemonic.BL,
            Tms9900Assembler.absolute(0x2000)
        );
        assertEquals(List.of(0x06A0, 0x2000), absolute.words());

        Tms9900Assembler.EncodedInstruction symbolic = assembler.encodeSingleGeneralAddress(
            Tms9900Assembler.Mnemonic.BL,
            Tms9900Assembler.symbol("TARGET")
        );
        assertEquals(List.of(0x06A0, 0x0000), symbolic.words());
        assertEquals("TARGET", symbolic.patches().get(0).symbol());
    }

    @Test
    void rejectsInvalidRegisterAndFieldValues() {
        assertThrows(IllegalArgumentException.class, () -> assembler.encodeRegister(Tms9900Assembler.Mnemonic.STWP, 16));
        assertThrows(IllegalArgumentException.class, () -> assembler.encodeShift(Tms9900Assembler.Mnemonic.SLA, 1, 16));
        assertThrows(IllegalArgumentException.class, () -> assembler.encodeCruCount(Tms9900Assembler.Mnemonic.LDCR, Tms9900Assembler.register(1), 16));
        assertThrows(IllegalArgumentException.class, () -> assembler.encodeSingleGeneralAddress(Tms9900Assembler.Mnemonic.B, Tms9900Assembler.indexed(0x2000, 0)));
    }
}
