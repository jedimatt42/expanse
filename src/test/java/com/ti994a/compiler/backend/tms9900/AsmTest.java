package com.ti994a.compiler.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class AsmTest {
    @Test
    void readableAsmFacadeBuildsMoveInstruction() {
        Asm.Statement statement = Asm.mov(Asm.r(1), Asm.ind(2));

        assertEquals("MOV", statement.mnemonic());
        assertEquals(java.util.List.of("R1", "*R2"), statement.operands());
        assertEquals(java.util.List.of(0xC481), statement.encoded().words());
    }

    @Test
    void readableAsmFacadeBuildsImmediateAndBranchForms() {
        Asm.Statement li = Asm.li(1, 0x1234);
        Asm.Statement jeq = Asm.jeq(7);

        assertEquals("LI", li.mnemonic());
        assertEquals(java.util.List.of(0x0201, 0x1234), li.encoded().words());

        assertEquals("JEQ", jeq.mnemonic());
        assertEquals(java.util.List.of(0x1300), jeq.encoded().words());
        assertEquals(7, jeq.encoded().patches().get(0).labelId());
    }
}
