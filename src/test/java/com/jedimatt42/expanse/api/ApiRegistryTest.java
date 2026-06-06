package com.jedimatt42.expanse.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ApiRegistryTest {
    private final ApiRegistry registry = new ApiRegistry();

    @Test
    void loadsAllSymbolsFromSignaturesFile() {
        List<ApiSymbol> symbols = registry.symbols();
        assertFalse(symbols.isEmpty());
    }

    @Test
    void findsKnownApiByCanonicalName() {
        ApiSymbol tputs = registry.lookup("tputs");
        assertEquals("tputs", tputs.name());
        assertEquals(1, tputs.ordinal());
        assertEquals("void", tputs.returnType());
        assertEquals(List.of("char*"), tputs.parameterTypes());
        assertFalse(tputs.unsupported());
    }

    @Test
    void findsKnownApiWithFcPrefix() {
        ApiSymbol tputs = registry.lookup("fc_tputs");
        assertEquals("tputs", tputs.name());
        assertEquals("void", tputs.returnType());
        assertEquals(List.of("char*"), tputs.parameterTypes());
    }

    @Test
    void findsApiWithMultipleParameters() {
        ApiSymbol getstr = registry.lookup("fc_getstr");
        assertEquals("getstr", getstr.name());
        assertEquals("void", getstr.returnType());
        assertEquals(List.of("char*", "int", "int"), getstr.parameterTypes());
    }

    @Test
    void findsApiWithNoParameters() {
        ApiSymbol beep = registry.lookup("fc_beep");
        assertEquals("beep", beep.name());
        assertEquals("void", beep.returnType());
        assertTrue(beep.parameterTypes().isEmpty());
    }

    @Test
    void findsApiWithPointerReturnType() {
        ApiSymbol uint2str = registry.lookup("fc_uint2str");
        assertEquals("uint2str", uint2str.name());
        assertEquals("char*", uint2str.returnType());
        assertEquals(List.of("int"), uint2str.parameterTypes());
    }

    @Test
    void parsesFuncPtrApiSignature() {
        ApiSymbol dsrCatalog = registry.lookup("fc_dsr_catalog");
        assertEquals("dsr_catalog", dsrCatalog.name());
        assertFalse(dsrCatalog.unsupported());
        assertEquals(4, dsrCatalog.parameterTypes().size());
        assertEquals("funcptr<void(struct VolInfo*)>", dsrCatalog.parameterTypes().get(2));
        assertEquals("funcptr<void(struct DirEntry*)>", dsrCatalog.parameterTypes().get(3));
    }

    @Test
    void rejectsUnknownApi() {
        assertThrows(IllegalArgumentException.class, () -> registry.lookup("fc_nonexistent"));
        assertThrows(IllegalArgumentException.class, () -> registry.lookup("nonexistent"));
    }

    @Test
    void isKnownReturnsTrueForValidApis() {
        assertTrue(registry.isKnown("tputs"));
        assertTrue(registry.isKnown("fc_tputs"));
        assertTrue(registry.isKnown("beep"));
        assertTrue(registry.isKnown("fc_beep"));
    }

    @Test
    void isKnownReturnsFalseForUnknownApis() {
        assertFalse(registry.isKnown("nonexistent"));
        assertFalse(registry.isKnown("fc_nonexistent"));
    }

    @Test
    void describesSignatureCorrectly() {
        ApiSymbol getstr = registry.lookup("fc_getstr");
        assertEquals("void getstr(char*, int, int)", getstr.describeSignature());
    }

    @Test
    void describesSignatureWithNoParams() {
        ApiSymbol beep = registry.lookup("fc_beep");
        assertEquals("void beep()", beep.describeSignature());
    }

    @Test
    void describesSignatureWithPointerReturn() {
        ApiSymbol uint2str = registry.lookup("fc_uint2str");
        assertEquals("char* uint2str(int)", uint2str.describeSignature());
    }
}
