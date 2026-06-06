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
        ApiSymbol tputs = registry.lookup("term_puts");
        assertEquals("term_puts", tputs.name());
        assertEquals(1, tputs.ordinal());
        assertEquals("void", tputs.returnType());
        assertEquals(List.of("char*"), tputs.parameterTypes());
        assertFalse(tputs.unsupported());
    }

    @Test
    void findsKnownApiWithFcPrefix() {
        ApiSymbol tputs = registry.lookup("fc_term_puts");
        assertEquals("term_puts", tputs.name());
        assertEquals("void", tputs.returnType());
        assertEquals(List.of("char*"), tputs.parameterTypes());
    }

    @Test
    void findsApiWithMultipleParameters() {
        ApiSymbol term_gets = registry.lookup("fc_term_gets");
        assertEquals("term_gets", term_gets.name());
        assertEquals("void", term_gets.returnType());
        assertEquals(List.of("char*", "int", "int"), term_gets.parameterTypes());
    }

    @Test
    void findsApiWithNoParameters() {
        ApiSymbol beep = registry.lookup("fc_audio_beep");
        assertEquals("audio_beep", beep.name());
        assertEquals("void", beep.returnType());
        assertTrue(beep.parameterTypes().isEmpty());
    }

    @Test
    void findsApiWithPointerReturnType() {
        ApiSymbol str_from_uint = registry.lookup("fc_str_from_uint");
        assertEquals("str_from_uint", str_from_uint.name());
        assertEquals("char*", str_from_uint.returnType());
        assertEquals(List.of("int"), str_from_uint.parameterTypes());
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
        assertTrue(registry.isKnown("term_puts"));
        assertTrue(registry.isKnown("fc_term_puts"));
        assertTrue(registry.isKnown("audio_beep"));
        assertTrue(registry.isKnown("fc_audio_beep"));
    }

    @Test
    void isKnownReturnsFalseForUnknownApis() {
        assertFalse(registry.isKnown("nonexistent"));
        assertFalse(registry.isKnown("fc_nonexistent"));
    }

    @Test
    void describesSignatureCorrectly() {
        ApiSymbol term_gets = registry.lookup("fc_term_gets");
        assertEquals("void term_gets(char*, int, int)", term_gets.describeSignature());
    }

    @Test
    void describesSignatureWithNoParams() {
        ApiSymbol beep = registry.lookup("fc_audio_beep");
        assertEquals("void audio_beep()", beep.describeSignature());
    }

    @Test
    void describesSignatureWithPointerReturn() {
        ApiSymbol str_from_uint = registry.lookup("fc_str_from_uint");
        assertEquals("char* str_from_uint(int)", str_from_uint.describeSignature());
    }
}
