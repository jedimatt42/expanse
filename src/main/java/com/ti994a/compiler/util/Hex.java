package com.ti994a.compiler.util;

public final class Hex {
    private Hex() {
    }

    public static String u16(int value) {
        return String.format("0x%04X", value & 0xFFFF);
    }
}
