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
    }

    public static Map<String, Integer> getConstants() {
        return Collections.unmodifiableMap(BUILTIN);
    }

    private KscanConstants() {}
}
