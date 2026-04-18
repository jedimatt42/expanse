package com.ti994a.compiler.bytecode;

public enum Opcode {
    NOP(0x00),
    PUSH_I16(0x01),
    PUSH_TRUE(0x03),
    PUSH_FALSE(0x04),
    PUSH_NULL(0x05),
    LOAD_LOCAL(0x10),
    STORE_LOCAL(0x11),
    LOAD_ARG(0x12),
    STORE_ARG(0x13),
    ADDR_LOCAL(0x14),
    ADDR_ARG(0x15),
    LOAD_GLOBAL_I16(0x20),
    STORE_GLOBAL_I16(0x21),
    LOAD_GLOBAL_U8(0x22),
    STORE_GLOBAL_U8(0x23),
    ADDR_GLOBAL(0x24),
    ADDR_LITERAL(0x28),
    LOAD_I16(0x30),
    STORE_I16(0x31),
    LOAD_U8(0x32),
    STORE_U8(0x33),
    POP(0x40),
    DUP(0x41),
    SWAP(0x42),
    ADD_I16(0x50),
    SUB_I16(0x51),
    MUL_I16(0x52),
    DIV_I16(0x53),
    MOD_I16(0x54),
    NEG_I16(0x55),
    NOT(0x60),
    EQ_I16(0x61),
    NE_I16(0x62),
    LT_I16(0x63),
    LE_I16(0x64),
    GT_I16(0x65),
    GE_I16(0x66),
    JMP(0x70),
    JZ(0x71),
    JNZ(0x72),
    CALL(0x80),
    CALL_IMPORT(0x81),
    RET(0x82),
    RET_VAL(0x83),
    ADD_PTR_I16(0x90),
    INDEX_ADDR(0x91),
    MEMCPY(0xA0),
    MEMSET(0xA1),
    HALT(0xAF);

    private final int code;

    Opcode(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
