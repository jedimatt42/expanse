package com.jedimatt42.expanse.sema;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class KscanConstants {
    private static final Map<String, Integer> BUILTIN = new HashMap<>();

    static {
        BUILTIN.put("KSCAN_MODE", 0x8374);
        BUILTIN.put("KSCAN_KEY", 0x8375);
        BUILTIN.put("KSCAN_JOYY", 0x8376);
        BUILTIN.put("KSCAN_JOYX", 0x8377);
        BUILTIN.put("KSCAN_STATUS", 0x837C);
        BUILTIN.put("KSCAN_MASK", 0x20);

        BUILTIN.put("KSCAN_MODE_LAST", 0);
        BUILTIN.put("KSCAN_MODE_LEFT", 1);
        BUILTIN.put("KSCAN_MODE_RIGHT", 2);
        BUILTIN.put("KSCAN_MODE_994", 3);
        BUILTIN.put("KSCAN_MODE_PASCAL", 4);
        BUILTIN.put("KSCAN_MODE_BASIC", 5);

        BUILTIN.put("JOY_LEFT", 0xFC);
        BUILTIN.put("JOY_RIGHT", 0x04);
        BUILTIN.put("JOY_UP", 0x04);
        BUILTIN.put("JOY_DOWN", 0xFC);

        BUILTIN.put("KEY_FCTN_A", 124);
        BUILTIN.put("KEY_FCTN_B", 190);
        BUILTIN.put("KEY_FCTN_C", 96);
        BUILTIN.put("KEY_FCTN_D", 9);
        BUILTIN.put("KEY_FCTN_E", 11);
        BUILTIN.put("KEY_FCTN_F", 123);
        BUILTIN.put("KEY_FCTN_G", 125);
        BUILTIN.put("KEY_FCTN_H", 192);
        BUILTIN.put("KEY_FCTN_I", 63);
        BUILTIN.put("KEY_FCTN_J", 192);
        BUILTIN.put("KEY_FCTN_K", 193);
        BUILTIN.put("KEY_FCTN_L", 194);
        BUILTIN.put("KEY_FCTN_M", 195);
        BUILTIN.put("KEY_FCTN_N", 196);
        BUILTIN.put("KEY_FCTN_O", 39);
        BUILTIN.put("KEY_FCTN_P", 34);
        BUILTIN.put("KEY_FCTN_Q", 197);
        BUILTIN.put("KEY_FCTN_R", 91);
        BUILTIN.put("KEY_FCTN_S", 8);
        BUILTIN.put("KEY_FCTN_T", 93);
        BUILTIN.put("KEY_FCTN_U", 95);
        BUILTIN.put("KEY_FCTN_V", 127);
        BUILTIN.put("KEY_FCTN_W", 126);
        BUILTIN.put("KEY_FCTN_X", 10);
        BUILTIN.put("KEY_FCTN_Y", 198);
        BUILTIN.put("KEY_FCTN_Z", 92);
        BUILTIN.put("KEY_CTRL_A", 129);
        BUILTIN.put("KEY_CTRL_B", 130);
        BUILTIN.put("KEY_CTRL_C", 131);
        BUILTIN.put("KEY_CTRL_D", 132);
        BUILTIN.put("KEY_CTRL_E", 133);
        BUILTIN.put("KEY_CTRL_F", 134);
        BUILTIN.put("KEY_CTRL_G", 135);
        BUILTIN.put("KEY_CTRL_H", 136);
        BUILTIN.put("KEY_CTRL_I", 137);
        BUILTIN.put("KEY_CTRL_J", 138);
        BUILTIN.put("KEY_CTRL_K", 139);
        BUILTIN.put("KEY_CTRL_L", 140);
        BUILTIN.put("KEY_CTRL_M", 141);
        BUILTIN.put("KEY_CTRL_N", 142);
        BUILTIN.put("KEY_CTRL_O", 143);
        BUILTIN.put("KEY_CTRL_P", 144);
        BUILTIN.put("KEY_CTRL_Q", 145);
        BUILTIN.put("KEY_CTRL_R", 146);
        BUILTIN.put("KEY_CTRL_S", 147);
        BUILTIN.put("KEY_CTRL_T", 148);
        BUILTIN.put("KEY_CTRL_U", 149);
        BUILTIN.put("KEY_CTRL_V", 150);
        BUILTIN.put("KEY_CTRL_W", 151);
        BUILTIN.put("KEY_CTRL_X", 152);
        BUILTIN.put("KEY_CTRL_Y", 153);
        BUILTIN.put("KEY_CTRL_Z", 154);
        BUILTIN.put("KEY_LEFT", 8);
        BUILTIN.put("KEY_RIGHT", 9);
        BUILTIN.put("KEY_DOWN", 10);
        BUILTIN.put("KEY_UP", 11);
        BUILTIN.put("KEY_DELETE", 3);
        BUILTIN.put("KEY_INSERT", 4);
        BUILTIN.put("KEY_ERASE", 7);
        BUILTIN.put("KEY_BEGIN", 14);
        BUILTIN.put("KEY_PROCD", 12);
        BUILTIN.put("KEY_AID", 1);
        BUILTIN.put("KEY_REDO", 6);
        BUILTIN.put("KEY_BACK", 15);
        BUILTIN.put("KEY_SPACE", 0x20);
        BUILTIN.put("KEY_TILDE", 0x7E);
        BUILTIN.put("KEY_ENTER", 13);
        BUILTIN.put("KEY_QUIT", 145);
        BUILTIN.put("KEY_TAB", 137);
        BUILTIN.put("KEY_ESC", 15);
    }

    public static Map<String, Integer> getConstants() {
        return Collections.unmodifiableMap(BUILTIN);
    }

    private KscanConstants() {}
}
