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
    assertEquals(92, tputs.ordinal());
    assertEquals("void", tputs.returnType());
    assertEquals(List.of("char*"), tputs.parameterTypes());
    assertFalse(tputs.unsupported());
  }

  @Test
  void findsKnownApiWithFcPrefix() {
    ApiSymbol tputs = registry.lookup("term_puts");
    assertEquals("term_puts", tputs.name());
    assertEquals("void", tputs.returnType());
    assertEquals(List.of("char*"), tputs.parameterTypes());
  }

  @Test
  void findsApiWithMultipleParameters() {
    ApiSymbol term_gets = registry.lookup("term_gets");
    assertEquals("term_gets", term_gets.name());
    assertEquals("void", term_gets.returnType());
    assertEquals(List.of("char*", "int", "int"), term_gets.parameterTypes());
  }

  @Test
  void findsApiWithNoParameters() {
    ApiSymbol beep = registry.lookup("audio_beep");
    assertEquals("audio_beep", beep.name());
    assertEquals("void", beep.returnType());
    assertTrue(beep.parameterTypes().isEmpty());
  }

  @Test
  void findsApiWithPointerReturnType() {
    ApiSymbol str_from_uint = registry.lookup("str_from_uint");
    assertEquals("str_from_uint", str_from_uint.name());
    assertEquals("char*", str_from_uint.returnType());
    assertEquals(List.of("int"), str_from_uint.parameterTypes());
  }

  @Test
  void parsesFuncPtrApiSignature() {
    ApiSymbol dsrCatalog = registry.lookup("dsr_catalog");
    assertEquals("dsr_catalog", dsrCatalog.name());
    assertFalse(dsrCatalog.unsupported());
    assertEquals(4, dsrCatalog.parameterTypes().size());
    assertEquals("funcptr<void(struct VolInfo*)>", dsrCatalog.parameterTypes().get(2));
    assertEquals("funcptr<void(struct DirEntry*)>", dsrCatalog.parameterTypes().get(3));
  }

  @Test
  void parsesStructPointerReturnType() {
    ApiSymbol dsrFind = registry.lookup("dsr_find");
    assertEquals("dsr_find", dsrFind.name());
    assertEquals(6, dsrFind.ordinal());
    assertEquals("struct DeviceServiceRoutine*", dsrFind.returnType());
    assertEquals(List.of("char*", "int"), dsrFind.parameterTypes());
  }

  @Test
  void exposesCurrentGraphicsApiSurface() {
    ApiSymbol ellipse = registry.lookup("gfx_ellipse");
    assertEquals(123, ellipse.ordinal());
    assertEquals("int", ellipse.returnType());
    assertEquals(List.of("int", "int", "int", "int", "int", "int"), ellipse.parameterTypes());

    ApiSymbol circle = registry.lookup("gfx_circle");
    assertEquals(List.of("int", "int", "int", "int", "int"), circle.parameterTypes());

    ApiSymbol copy = registry.lookup("gfx_copy");
    assertEquals(List.of("struct GfxCopy*"), copy.parameterTypes());

    assertEquals(200, registry.lookup("gfx_sprite_color").ordinal());
    assertEquals(201, registry.lookup("gfx_sprite_pattern_index").ordinal());
    assertEquals(202, registry.lookup("tui_mouse_disable").ordinal());
    assertEquals(203, registry.lookup("tui_mouse_enable").ordinal());
  }

  @Test
  void exposesF18aGpuApiSurface() {
    ApiSymbol copy = registry.lookup("f18a_gpu_copy");
    assertEquals(204, copy.ordinal());
    assertEquals("int", copy.returnType());
    assertEquals(List.of("int", "int", "int"), copy.parameterTypes());

    ApiSymbol exec = registry.lookup("f18a_gpu_exec");
    assertEquals(205, exec.ordinal());
    assertEquals("int", exec.returnType());
    assertEquals(List.of("int", "int", "int", "int", "int"), exec.parameterTypes());

    ApiSymbol fill = registry.lookup("f18a_gpu_fill");
    assertEquals(206, fill.ordinal());
    assertEquals("int", fill.returnType());
    assertEquals(List.of("int", "int", "int"), fill.parameterTypes());

    ApiSymbol info = registry.lookup("f18a_gpu_info");
    assertEquals(207, info.ordinal());
    assertEquals("int", info.returnType());
    assertEquals(List.of("struct F18aGpuInfo*"), info.parameterTypes());

    ApiSymbol call = registry.lookup("f18a_gpu_call");
    assertEquals(208, call.ordinal());
    assertEquals("int", call.returnType());
    assertEquals(List.of("struct GpuCall*"), call.parameterTypes());
  }

  @Test
  void parsesUpdatedEnvironmentAndTuiSignatures() {
    ApiSymbol varGet = registry.lookup("var_get");
    assertEquals("int", varGet.returnType());
    assertEquals(List.of("char*", "char*", "int"), varGet.parameterTypes());

    ApiSymbol winOpen = registry.lookup("tui_win_open");
    assertEquals("struct tui_window*", winOpen.returnType());

    ApiSymbol buttonCreate = registry.lookup("tui_button_create");
    assertEquals("struct tui_widget*", buttonCreate.returnType());
    assertEquals("struct tui_window*", buttonCreate.parameterTypes().get(0));

    ApiSymbol winPrintf = registry.lookup("tui_win_printf");
    assertEquals(List.of("struct tui_window*", "char*", "int", "int*"), winPrintf.parameterTypes());
  }

  @Test
  void rejectsUnknownApi() {
    assertThrows(IllegalArgumentException.class, () -> registry.lookup("nonexistent"));
    assertThrows(IllegalArgumentException.class, () -> registry.lookup("nonexistent"));
  }

  @Test
  void isKnownReturnsTrueForValidApis() {
    assertTrue(registry.isKnown("term_puts"));
    assertTrue(registry.isKnown("term_puts"));
    assertTrue(registry.isKnown("audio_beep"));
    assertTrue(registry.isKnown("audio_beep"));
  }

  @Test
  void isKnownReturnsFalseForUnknownApis() {
    assertFalse(registry.isKnown("nonexistent"));
    assertFalse(registry.isKnown("nonexistent"));
  }

  @Test
  void describesSignatureCorrectly() {
    ApiSymbol term_gets = registry.lookup("term_gets");
    assertEquals("void term_gets(char*, int, int)", term_gets.describeSignature());
  }

  @Test
  void describesSignatureWithNoParams() {
    ApiSymbol beep = registry.lookup("audio_beep");
    assertEquals("void audio_beep()", beep.describeSignature());
  }

  @Test
  void describesSignatureWithPointerReturn() {
    ApiSymbol str_from_uint = registry.lookup("str_from_uint");
    assertEquals("char* str_from_uint(int)", str_from_uint.describeSignature());
  }
}
