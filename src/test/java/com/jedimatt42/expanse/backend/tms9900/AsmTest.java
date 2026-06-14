package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class AsmTest {
    @Test
    void encodesAllGeneralAddressPairInstructions() {
        // A R1,R2
        assertAsm(Asm.a(Asm.r(1), Asm.r(2)), "A", List.of("R1", "R2"), 0xA081);

        // AB R1,R2
        assertAsm(Asm.ab(Asm.r(1), Asm.r(2)), "AB", List.of("R1", "R2"), 0xB081);

        // S R1,R2
        assertAsm(Asm.s(Asm.r(1), Asm.r(2)), "S", List.of("R1", "R2"), 0x6081);

        // SB R1,R2
        assertAsm(Asm.sb(Asm.r(1), Asm.r(2)), "SB", List.of("R1", "R2"), 0x7081);

        // C R1,R2
        assertAsm(Asm.c(Asm.r(1), Asm.r(2)), "C", List.of("R1", "R2"), 0x8081);

        // CB R1,R2
        assertAsm(Asm.cb(Asm.r(1), Asm.r(2)), "CB", List.of("R1", "R2"), 0x9081);

        // MOV R1,R2
        assertAsm(Asm.mov(Asm.r(1), Asm.r(2)), "MOV", List.of("R1", "R2"), 0xC081);

        // MOVB R1,R2
        assertAsm(Asm.movb(Asm.r(1), Asm.r(2)), "MOVB", List.of("R1", "R2"), 0xD081);

        // SOC R1,R2
        assertAsm(Asm.soc(Asm.r(1), Asm.r(2)), "SOC", List.of("R1", "R2"), 0xE081);

        // SOCB R1,R2
        assertAsm(Asm.socb(Asm.r(1), Asm.r(2)), "SOCB", List.of("R1", "R2"), 0xF081);

        // SZC R1,R2
        assertAsm(Asm.szc(Asm.r(1), Asm.r(2)), "SZC", List.of("R1", "R2"), 0x4081);

        // SZCB R1,R2
        assertAsm(Asm.szcb(Asm.r(1), Asm.r(2)), "SZCB", List.of("R1", "R2"), 0x5081);
    }

    @Test
    void encodesGeneralAddressPairOperandVariants() {
        // MOV *R1,*R2
        assertAsm(Asm.mov(Asm.ind(1), Asm.ind(2)), "MOV", List.of("*R1", "*R2"), 0xC491);

        // MOV *R5+,R6
        assertAsm(Asm.mov(Asm.auto(5), Asm.r(6)), "MOV", List.of("*R5+", "R6"), 0xC1B5);

        // MOV @>1234,@>5678
        assertAsm(Asm.mov(Asm.absAddr(0x1234), Asm.absAddr(0x5678)), "MOV", List.of("@>1234", "@>5678"), 0xC820, 0x1234, 0x5678);

        // MOV @>1000(R3),@>2000(R4)
        assertAsm(Asm.mov(Asm.idx(0x1000, 3), Asm.idx(0x2000, 4)), "MOV", List.of("@>1000(R3)", "@>2000(R4)"), 0xC923, 0x1000, 0x2000);

        // MOV @SRC,@DST
        assertAsmWithPatches(
            Asm.mov(Asm.sym("SRC"), Asm.sym("DST")),
            "MOV",
            List.of("@SRC", "@DST"),
            List.of(0xC820, 0x0000, 0x0000),
            List.of(
                new PatchExpectation(Tms9900Assembler.PatchKind.ABSOLUTE, 1, "SRC", -1),
                new PatchExpectation(Tms9900Assembler.PatchKind.ABSOLUTE, 2, "DST", -1)
            )
        );
    }

    @Test
    void encodesAllRelativeBranchInstructions() {
        // JEQ LABEL
        assertBranch(Asm.jeq(7), "JEQ", 0x1300, 7);

        // JGT LABEL
        assertBranch(Asm.jgt(7), "JGT", 0x1500, 7);

        // JHE LABEL
        assertBranch(Asm.jhe(7), "JHE", 0x1400, 7);

        // JH LABEL
        assertBranch(Asm.jh(7), "JH", 0x1B00, 7);

        // JL LABEL
        assertBranch(Asm.jl(7), "JL", 0x1A00, 7);

        // JLE LABEL
        assertBranch(Asm.jle(7), "JLE", 0x1200, 7);

        // JLT LABEL
        assertBranch(Asm.jlt(7), "JLT", 0x1100, 7);

        // JMP LABEL
        assertBranch(Asm.jmp(7), "JMP", 0x1000, 7);

        // JNC LABEL
        assertBranch(Asm.jnc(7), "JNC", 0x1700, 7);

        // JNE LABEL
        assertBranch(Asm.jne(7), "JNE", 0x1600, 7);

        // JNO LABEL
        assertBranch(Asm.jno(7), "JNO", 0x1900, 7);

        // JOP LABEL
        assertBranch(Asm.jop(7), "JOP", 0x1C00, 7);

        // JOC LABEL
        assertBranch(Asm.joc(7), "JOC", 0x1800, 7);
    }

    @Test
    void encodesAllCruBitInstructions() {
        // SBO 7
        assertAsm(Asm.sbo(7), "SBO", List.of("7"), 0x1D07);

        // SBZ 7
        assertAsm(Asm.sbz(7), "SBZ", List.of("7"), 0x1E07);

        // TB 7
        assertAsm(Asm.tb(7), "TB", List.of("7"), 0x1F07);
    }

    @Test
    void encodesAllSourceRegisterInstructions() {
        // COC R1,R2
        assertAsm(Asm.coc(Asm.r(1), 2), "COC", List.of("R1", "R2"), 0x2081);

        // CZC R1,R2
        assertAsm(Asm.czc(Asm.r(1), 2), "CZC", List.of("R1", "R2"), 0x2481);

        // XOR R1,R2
        assertAsm(Asm.xor(Asm.r(1), 2), "XOR", List.of("R1", "R2"), 0x2881);

        // MPY R1,R2
        assertAsm(Asm.mpy(Asm.r(1), 2), "MPY", List.of("R1", "R2"), 0x3881);

        // DIV R1,R2
        assertAsm(Asm.div(Asm.r(1), 2), "DIV", List.of("R1", "R2"), 0x3C81);

        // XOP R1,R2
        assertAsm(Asm.xop(Asm.r(1), 2), "XOP", List.of("R1", "R2"), 0x2C81);

        // XOR @>2000,R3
        assertAsm(Asm.xor(Asm.absAddr(0x2000), 3), "XOR", List.of("@>2000", "R3"), 0x28E0, 0x2000);

        // XOP @TARGET,R4
        assertAsmWithPatches(
            Asm.xop(Asm.sym("TARGET"), 4),
            "XOP",
            List.of("@TARGET", "R4"),
            List.of(0x2D20, 0x0000),
            List.of(new PatchExpectation(Tms9900Assembler.PatchKind.ABSOLUTE, 1, "TARGET", -1))
        );
    }

    @Test
    void encodesAllCruMultiBitInstructions() {
        // LDCR R3,5
        assertAsm(Asm.ldcr(Asm.r(3), 5), "LDCR", List.of("R3", "5"), 0x3143);

        // STCR @>2000,5
        assertAsm(Asm.stcr(Asm.absAddr(0x2000), 5), "STCR", List.of("@>2000", "5"), 0x3560, 0x2000);
    }

    @Test
    void encodesAllShiftInstructions() {
        // SRA R4,3
        assertAsm(Asm.sra(4, 3), "SRA", List.of("R4", "3"), 0x0834);

        // SRL R4,3
        assertAsm(Asm.srl(4, 3), "SRL", List.of("R4", "3"), 0x0934);

        // SLA R4,3
        assertAsm(Asm.sla(4, 3), "SLA", List.of("R4", "3"), 0x0A34);

        // SRC R4,3
        assertAsm(Asm.src(4, 3), "SRC", List.of("R4", "3"), 0x0B34);
    }

    @Test
    void encodesAllSingleGeneralAddressInstructions() {
        // ABS R5
        assertAsm(Asm.abs(Asm.r(5)), "ABS", List.of("R5"), 0x0745);

        // DEC R5
        assertAsm(Asm.dec(Asm.r(5)), "DEC", List.of("R5"), 0x0605);

        // DECT R5
        assertAsm(Asm.dect(Asm.r(5)), "DECT", List.of("R5"), 0x0645);

        // INC R5
        assertAsm(Asm.inc(Asm.r(5)), "INC", List.of("R5"), 0x0585);

        // INCT R5
        assertAsm(Asm.inct(Asm.r(5)), "INCT", List.of("R5"), 0x05C5);

        // NEG R5
        assertAsm(Asm.neg(Asm.r(5)), "NEG", List.of("R5"), 0x0505);

        // B R5
        assertAsm(Asm.b(Asm.r(5)), "B", List.of("R5"), 0x0445);

        // BL R5
        assertAsm(Asm.bl(Asm.r(5)), "BL", List.of("R5"), 0x0685);

        // BLWP R5
        assertAsm(Asm.blwp(Asm.r(5)), "BLWP", List.of("R5"), 0x0405);

        // X R5
        assertAsm(Asm.x(Asm.r(5)), "X", List.of("R5"), 0x0485);

        // SWPB R5
        assertAsm(Asm.swpb(Asm.r(5)), "SWPB", List.of("R5"), 0x06C5);

        // INV R5
        assertAsm(Asm.inv(Asm.r(5)), "INV", List.of("R5"), 0x0545);

        // CLR R5
        assertAsm(Asm.clr(Asm.r(5)), "CLR", List.of("R5"), 0x04C5);

        // SETO R5
        assertAsm(Asm.seto(Asm.r(5)), "SETO", List.of("R5"), 0x0705);
    }

    @Test
    void encodesSingleGeneralAddressOperandVariants() {
        // BL *R5
        assertAsm(Asm.bl(Asm.ind(5)), "BL", List.of("*R5"), 0x0695);

        // BL *R5+
        assertAsm(Asm.bl(Asm.auto(5)), "BL", List.of("*R5+"), 0x06B5);

        // BL @>2000
        assertAsm(Asm.bl(Asm.absAddr(0x2000)), "BL", List.of("@>2000"), 0x06A0, 0x2000);

        // BL @>2000(R4)
        assertAsm(Asm.bl(Asm.idx(0x2000, 4)), "BL", List.of("@>2000(R4)"), 0x06A4, 0x2000);

        // BL @TARGET
        assertAsmWithPatches(
            Asm.bl(Asm.sym("TARGET")),
            "BL",
            List.of("@TARGET"),
            List.of(0x06A0, 0x0000),
            List.of(new PatchExpectation(Tms9900Assembler.PatchKind.ABSOLUTE, 1, "TARGET", -1))
        );
    }

    @Test
    void encodesAllControlInstructions() {
        // RTWP
        assertAsm(Asm.rtwp(), "RTWP", List.of(), 0x0380);

        // CKOF
        assertAsm(Asm.ckof(), "CKOF", List.of(), 0x03C0);

        // CKON
        assertAsm(Asm.ckon(), "CKON", List.of(), 0x03A0);

        // IDLE
        assertAsm(Asm.idle(), "IDLE", List.of(), 0x0340);

        // RSET
        assertAsm(Asm.rset(), "RSET", List.of(), 0x0360);

        // LREX
        assertAsm(Asm.lrex(), "LREX", List.of(), 0x03E0);
    }

    @Test
    void encodesAllRegisterImmediateInstructions() {
        // AI R1,>1234
        assertAsm(Asm.ai(1, 0x1234), "AI", List.of("R1", ">1234"), 0x0221, 0x1234);

        // CI R1,>1234
        assertAsm(Asm.ci(1, 0x1234), "CI", List.of("R1", ">1234"), 0x0281, 0x1234);

        // LI R1,>1234
        assertAsm(Asm.li(1, 0x1234), "LI", List.of("R1", ">1234"), 0x0201, 0x1234);

        // LI R1,TARGET
        assertAsmWithPatches(
            Asm.li(1, "TARGET"),
            "LI",
            List.of("R1", "TARGET"),
            List.of(0x0201, 0x0000),
            List.of(new PatchExpectation(Tms9900Assembler.PatchKind.ABSOLUTE, 1, "TARGET", -1))
        );

        // ANDI R1,>1234
        assertAsm(Asm.andi(1, 0x1234), "ANDI", List.of("R1", ">1234"), 0x0241, 0x1234);

        // ORI R1,>1234
        assertAsm(Asm.ori(1, 0x1234), "ORI", List.of("R1", ">1234"), 0x0261, 0x1234);
    }

    @Test
    void encodesRegisterOnlyInstructions() {
        // STST R1
        assertAsm(Asm.stst(1), "STST", List.of("R1"), 0x02C1);

        // STWP R1
        assertAsm(Asm.stwp(1), "STWP", List.of("R1"), 0x02A1);
    }

    @Test
    void encodesImmediateOnlyInstructions() {
        // LIMI >1234
        assertAsm(Asm.limi(0x1234), "LIMI", List.of(">1234"), 0x0300, 0x1234);

        // LWPI >1234
        assertAsm(Asm.lwpi(0x1234), "LWPI", List.of(">1234"), 0x02E0, 0x1234);
    }

    @Test
    void aiMinus2BecomesDect() {
        assertAsm(Asm.ai(1, -2), "DECT", List.of("R1"), 0x0641);
    }

    @Test
    void aiFFFEBecomesDect() {
        assertAsm(Asm.ai(1, 0xFFFE), "DECT", List.of("R1"), 0x0641);
    }

    @Test
    void aiOtherValuesStayAi() {
        assertAsm(Asm.ai(1, 0x1234), "AI", List.of("R1", ">1234"), 0x0221, 0x1234);
        assertAsm(Asm.ai(1, 2), "INCT", List.of("R1"), 0x05C1);
    }

    @Test
    void movZeroOffsetIndexedBecomesIndirect() {
        assertAsm(Asm.mov(Asm.r(8), Asm.idx(0, 10)), "MOV", List.of("R8", "*R10"), 0xC688);
        assertAsm(Asm.mov(Asm.idx(0, 10), Asm.r(8)), "MOV", List.of("*R10", "R8"), 0xC21A);
    }

    @Test
    void singleZeroOffsetIndexedBecomesIndirect() {
        assertAsm(Asm.bl(Asm.idx(0, 8)), "BL", List.of("*R8"), 0x0698);
    }

    @Test
    void movNonZeroOffsetIndexedStaysIndexed() {
        assertAsm(Asm.mov(Asm.idx(0x1000, 3), Asm.idx(0x2000, 4)), "MOV", List.of("@>1000(R3)", "@>2000(R4)"), 0xC923, 0x1000, 0x2000);
    }

    private static void assertBranch(Asm.Statement statement, String mnemonic, int expectedWord, int labelId) {
        assertEquals(mnemonic, statement.mnemonic());
        assertEquals(List.of("L" + labelId), statement.operands());
        assertEquals(List.of(expectedWord), statement.encoded().words());
        assertEquals(1, statement.encoded().patches().size());
        assertEquals(Tms9900Assembler.PatchKind.RELATIVE_BYTE, statement.encoded().patches().get(0).kind());
        assertEquals(labelId, statement.encoded().patches().get(0).labelId());
    }

    private static void assertAsm(Asm.Statement statement, String mnemonic, List<String> operands, int... words) {
        assertAsmWithPatches(statement, mnemonic, operands, java.util.Arrays.stream(words).boxed().toList(), List.of());
    }

    private static void assertAsmWithPatches(
        Asm.Statement statement,
        String mnemonic,
        List<String> operands,
        List<Integer> words,
        List<PatchExpectation> patches
    ) {
        assertEquals(mnemonic, statement.mnemonic());
        assertEquals(operands, statement.operands());
        assertEquals(words, statement.encoded().words());
        assertEquals(patches.size(), statement.encoded().patches().size());
        for (int i = 0; i < patches.size(); i++) {
            PatchExpectation expected = patches.get(i);
            Tms9900Assembler.Patch actual = statement.encoded().patches().get(i);
            assertEquals(expected.kind, actual.kind());
            assertEquals(expected.wordOffset, actual.wordOffset());
            assertEquals(expected.symbol, actual.symbol());
            assertEquals(expected.labelId, actual.labelId());
        }
    }

    private record PatchExpectation(Tms9900Assembler.PatchKind kind, int wordOffset, String symbol, int labelId) {
    }

    @Test
    void selfMoveReturnsEmptyStatement() {
        Asm.Statement stmt = Asm.mov(Asm.r(4), Asm.r(4));
        assertTrue(stmt.encoded().words().isEmpty(), "MOV R4,R4 should produce empty instruction");
    }

    @Test
    void movSameRegisterButDifferentOperandTypesEmitsInstruction() {
        // MOV *R4,R4 is a valid instruction (memory-to-register) and should NOT be elided
        Asm.Statement stmt = Asm.mov(Asm.ind(4), Asm.r(4));
        assertFalse(stmt.encoded().words().isEmpty(), "MOV *R4,R4 should emit an instruction");
    }
}
