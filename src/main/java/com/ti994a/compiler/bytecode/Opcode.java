package com.ti994a.compiler.bytecode;

public enum Opcode {
    NOP,
    PUSH_I16,
    LOAD_LOCAL,
    STORE_LOCAL,
    CALL,
    RET,
    RET_VAL,
    HALT
}
