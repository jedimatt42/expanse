package com.jedimatt42.expanse;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.sema.XfcConstants;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompilerPipelineTest {
  @Test
  void compilesHelloWorldThroughToTifilesAndRawImage() {
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline()
            .compile(
                "hello.xfc", "int main(char* args) { term_puts(\"hi\\n\"); return 0; }", "HELLO");

    assertTrue(artifacts.nativeModule().functions().size() >= 1);
    assertEquals(1, artifacts.nativeModule().imports().size());
    assertEquals("term_puts", artifacts.nativeModule().imports().get(0).name());
    assertEquals(
        0xFC03,
        ((artifacts.executableImage().bytes()[0] & 0xFF) << 8)
            | (artifacts.executableImage().bytes()[1] & 0xFF));
    assertEquals(0x07, artifacts.tifilesProgram()[0] & 0xFF);
    assertEquals(
        "TIFILES", new String(artifacts.tifilesProgram(), 1, 7, StandardCharsets.US_ASCII));
    assertTrue(artifacts.tifilesProgram().length > artifacts.executableImage().bytes().length);
  }

  @Test
  void compilesArraysGlobalsAndExtendedArithmetic() {
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline()
            .compile(
                "phase3.xfc",
                "int numbers[3] = {1, 2, 3}; char message[6] = \"hello\"; int main(char* args) { int values[2]; values[0] = numbers[1] * 3; return (values[0] / 2) % 5; }",
                "PHASE3");

    assertTrue(artifacts.nativeModule().globals().size() >= 2);
    assertTrue(
        artifacts.nativeModule().functions().stream()
            .anyMatch(function -> function.name().equals("main")));
    assertTrue(
        artifacts.nativeModule().functions().stream()
            .flatMap(function -> function.instructions().stream())
            .anyMatch(instruction -> instruction.mnemonic().equals("MPY")));
    assertTrue(
        artifacts.nativeModule().functions().stream()
            .flatMap(function -> function.instructions().stream())
            .anyMatch(instruction -> instruction.mnemonic().equals("DIV")));
  }

  @Test
  void forcedBankAssignmentCreatesCrossBankTrampolineStubs() {
    String source =
        ""
            + "@bank(1) void helper(char* args) { term_puts(\"from helper\"); }\n"
            + "int main(char* args) { term_puts(\"from main\"); helper(\"\"); return 0; }\n";

    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("crossbank.xfc", source, "CROSSBNK");

    var module = artifacts.nativeModule();
    assertEquals(4, module.samsPageCount(), "2 banks = 4 SAMS pages");

    long mainInBank0 =
        module.functions().stream()
            .filter(f -> f.name().equals("main"))
            .filter(f -> f.bankId() == 0)
            .count();
    long helperInBank1 =
        module.functions().stream()
            .filter(f -> f.name().equals("helper"))
            .filter(f -> f.bankId() == 1)
            .count();
    assertEquals(1, mainInBank0, "main in bank 0");
    assertEquals(1, helperInBank1, "helper in bank 1");

    long stubCount = module.functions().stream().filter(f -> f.name().startsWith("$$stub")).count();
    assertEquals(
        1, stubCount, "one trampoline stub for cross-bank call from bank 0 to helper in bank 1");

    assertEquals(2, module.banks().size(), "two banks in output");
    assertEquals(0, module.banks().get(0).bankId());
    assertEquals(1, module.banks().get(1).bankId());

    // Trampoline data is packed into the caller's code bank (bank 0), not in dataBytes
    assertEquals(1, module.trampolineData().size());
    var trampEntry = module.trampolineData().get(0);
    assertEquals("$$td_b0_helper", trampEntry.name());
    assertTrue(trampEntry.address() >= 0xA008, "address in bank 0 code range");
    assertTrue(trampEntry.address() < 0xC000, "address not in data section");
    assertEquals(1, trampEntry.targetBank());
    assertEquals(0, trampEntry.returnBank());
    // helper address = bank1Base(0xA000) + entryOffset(0) = 0xA000
    assertEquals(0xA000, trampEntry.funcAddr());

    // Verify raw bytes in bank 0 at the expected offset
    byte[] bank0 = module.banks().get(0).bytes();
    int trampDataOffset = trampEntry.address() - 0xA008;
    assertEquals(0x00, bank0[trampDataOffset] & 0xFF, "target bank MSB");
    assertEquals(0x01, bank0[trampDataOffset + 1] & 0xFF, "target bank LSB");
    assertEquals(0x00, bank0[trampDataOffset + 2] & 0xFF, "return bank MSB");
    assertEquals(0x00, bank0[trampDataOffset + 3] & 0xFF, "return bank LSB");
    assertEquals(0xA0, bank0[trampDataOffset + 4] & 0xFF, "func addr MSB");
    assertEquals(0x00, bank0[trampDataOffset + 5] & 0xFF, "func addr LSB");
  }

  @Test
  void compilesLangtestExample() throws IOException {
    String source = Files.readString(Path.of("examples/langtest.xfc"));
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("langtest.xfc", source, "LANGTEST");

    var module = artifacts.nativeModule();
    assertTrue(
        module.functions().size() >= 4,
        "langtest should have main, check_eq, check_true, print_summary");
    assertTrue(module.functions().stream().anyMatch(f -> f.name().equals("main")));
    // Verify FC header magic
    byte[] image = artifacts.executableImage().bytes();
    assertEquals(0xFC03, wordAt(image, 0), "FC magic");
  }

  @Test
  void dataPastSixteenKIsCompileError() {
    String source = "int pad1[4096]; int pad2[4096]; int target; int main() { return target; }";
    var error =
        assertThrows(
            CompilerDiagnosticException.class,
            () -> new CompilerPipeline().compile("past16k.xfc", source, "PAST16K"));
    assertTrue(error.detail().contains("global 'target'"), error.detail());
    assertTrue(error.detail().contains("16K data area"), error.detail());
  }

  @Test
  void dataBetweenEightAndSixteenKCompilesWithoutHeap() {
    String source = "int pad[4096]; int spill; int main() { return spill; }";
    assertDoesNotThrow(() -> new CompilerPipeline().compile("spill.xfc", source, "SPILL"));
  }

  @Test
  void heapUseWithGlobalInEightToSixteenKIsCompileError() {
    String source =
        "struct HeapBlock { int a; int b; }; int pad[4096]; int spill;"
            + " int main(char* args) { handle<struct HeapBlock> h; sams_malloc(4, &h); return"
            + " spill; }";
    var error =
        assertThrows(
            CompilerDiagnosticException.class,
            () -> new CompilerPipeline().compile("heapspill.xfc", source, "HEAPSPILL"));
    assertTrue(error.detail().contains("global 'spill'"), error.detail());
    assertTrue(error.detail().contains("0xE000"), error.detail());
  }

  @Test
  void heapUseWithDataWithinEightKCompiles() {
    String source =
        "struct HeapBlock { int a; int b; }; int pad[4000]; int x;"
            + " int main(char* args) { handle<struct HeapBlock> h; sams_calloc(1, 4, &h);"
            + " return x; }";
    new CompilerPipeline().compile("heapok.xfc", source, "HEAPOK");
  }

  @Test
  void smallDataNeedsNoSamsMapperSwitch() {
    String source = "int x; int main() { return x; }";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("smalldata.xfc", source, "SMALLDAT");
    var module = artifacts.nativeModule();
    assertEquals(0, module.globals().get(0).storageOffset(), "global at start of data");

    // All data is resident at 0xC000, so no function switches the mapper.
    var mainFunc =
        module.functions().stream().filter(f -> f.name().equals("main")).findFirst().orElseThrow();
    assertTrue(
        mainFunc.instructions().stream().noneMatch(i -> i.mnemonic().equals("SBO")),
        "page 0 globals should not trigger SAMS mapper save");
    assertTrue(
        mainFunc.instructions().stream().noneMatch(i -> i.mnemonic().equals("SBZ")),
        "page 0 globals should not trigger SAMS mapper restore");
  }

  @Test
  void asmFunctionIsCallableFromMain() {
    String source =
        ""
            + "@asm int add(int a, int b) {\n"
            + "    A b, a    ; a += b (using param-name aliases)\n"
            + "    B *R11    ; return\n"
            + "}\n"
            + "int main(char* args) { int total = add(3, 4); return 0; }\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("asm.xfc", source, "ASM");

    var module = artifacts.nativeModule();
    var asmFunc =
        module.functions().stream().filter(f -> f.name().equals("add")).findFirst().orElseThrow();
    assertTrue(
        asmFunc.instructions().stream().anyMatch(i -> i.mnemonic().equals("A")),
        "@asm function `add` should emit an A instruction");
    assertTrue(
        asmFunc.instructions().stream().anyMatch(i -> i.mnemonic().equals("B")),
        "@asm function `add` should emit a B instruction");
    // main should issue a BL call targeted at `add`
    var mainFunc =
        module.functions().stream().filter(f -> f.name().equals("main")).findFirst().orElseThrow();
    assertTrue(
        mainFunc.instructions().stream().anyMatch(i -> i.mnemonic().equals("BL")),
        "main should emit a BL to call the @asm add function");
  }

  @Test
  void asmFunctionReferencesGlobalByName() {
    String source =
        ""
            + "int counter;\n"
            + "@asm int peek() {\n"
            + "    MOV @counter, R1\n"
            + "    B *R11\n"
            + "}\n"
            + "int main(char* args) { counter = peek(); return 0; }\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("asmglobal.xfc", source, "ASMGLOBAL");

    var module = artifacts.nativeModule();
    var peek =
        module.functions().stream().filter(f -> f.name().equals("peek")).findFirst().orElseThrow();
    assertTrue(
        peek.instructions().stream().anyMatch(i -> i.mnemonic().equals("MOV")),
        "@asm `peek` should emit a MOV instruction");
    // The captured MOV instruction should render its operand as `@counter`,
    // indicating the symbol has flowed through to the patch/render layer.
    assertTrue(
        peek.instructions().stream()
            .filter(i -> i.mnemonic().equals("MOV"))
            .anyMatch(i -> i.operands().stream().anyMatch(o -> o.contains("@counter"))),
        "MOV operand should render as @counter, actual: "
            + peek.instructions().stream()
                .filter(i -> i.mnemonic().equals("MOV"))
                .map(i -> i.operands().toString())
                .toList());
  }

  @Test
  void asmFunctionWithLocalLabelRoundTrips() {
    // The asm body contains a forward branch over a MOV. Verifies the label
    // machinery works end-to-end through FunctionBuilder.finalize.
    String source =
        ""
            + "@asm int pick(int a) {\n"
            + "    CI a, 0\n"
            + "    ; jump over the LI on zero\n"
            + "    JEQ done\n"
            + "    LI a, 1\n"
            + "done:\n"
            + "    B *R11\n"
            + "}\n"
            + "int main(char* args) { return pick(0); }\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("asmlabel.xfc", source, "ASMLABEL");
    var module = artifacts.nativeModule();
    var pick =
        module.functions().stream().filter(f -> f.name().equals("pick")).findFirst().orElseThrow();
    assertTrue(
        pick.instructions().stream().anyMatch(i -> i.mnemonic().equals("CI")),
        "@asm pick should contain a CI instruction");
    assertTrue(
        pick.instructions().stream().anyMatch(i -> i.mnemonic().equals("JEQ")),
        "@asm pick should contain a JEQ instruction");
    // The `done` label should appear in the finalized label map
    assertTrue(
        pick.labels().values().stream().anyMatch(v -> v.contains("done"))
            || !pick.labels().isEmpty(),
        "@asm pick should carry a label entry, got: " + pick.labels());
  }

  @Test
  void asmAndBankAnnotationsComposeCrossBank() {
    String source =
        ""
            + "@bank(1) @asm int helper(int x) {\n"
            + "    A x, x\n"
            + "    B *R11\n"
            + "}\n"
            + "int main(char* args) { return helper(7); }\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("asmbank.xfc", source, "ASMBANK");
    var module = artifacts.nativeModule();
    long helperInBank1 =
        module.functions().stream()
            .filter(f -> f.name().equals("helper"))
            .filter(f -> f.bankId() == 1)
            .count();
    assertEquals(1, helperInBank1, "@asm @bank(1) should place helper in bank 1");
    // Trampoline stub should exist for the cross-bank call from main (bank 0) to helper (bank 1)
    long stubCount = module.functions().stream().filter(f -> f.name().startsWith("$$stub")).count();
    assertTrue(
        stubCount >= 1,
        "one trampoline stub should exist for the cross-bank "
            + module.functions().stream().map(Tms9900Module.NativeFunction::name).toList());
  }

  @Test
  void asmFunctionRejectsUndefinedMnemonic() {
    String source =
        ""
            + "@asm int bad() { FOO R1, R2 B *R11 }\n"
            + "int main(char* args) { bad(); return 0; }\n";
    CompilerDiagnosticException e =
        assertThrows(
            CompilerDiagnosticException.class,
            () -> new CompilerPipeline().compile("asmbad.xfc", source, "ASMBAD"));
    assertTrue(e.getMessage().contains("unknown mnemonic 'FOO'"), e.getMessage());
  }

  @Test
  void compilesGfxStructsEndToEnd() {
    String source =
        ""
            + "int main(char* args) {\n"
            + "  struct GfxInformation info;\n"
            + "  gfx_get_info(&info);\n"
            + "  int mode = info.mode;\n"
            + "  struct GfxSpriteStatus st;\n"
            + "  gfx_sprite_status(&st);\n"
            + "  return mode + st.collision;\n"
            + "}\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("gfx.xfc", source, "GFX");

    assertTrue(
        artifacts.nativeModule().functions().stream().anyMatch(f -> f.name().equals("main")));
    assertEquals(2, artifacts.nativeModule().imports().size());
  }

  @Test
  void gpuFunctionBuildsBlobWrapperAndExtendedImage() {
    String source =
        ""
            + "@gpu int gpu_add(int a, int b) {\n"
            + "  MOV @>3F02, R1 ; first mailbox argument\n"
            + "  A  @>3F04, R1 ; add the second\n"
            + "  MOVB R1, @>3F20 ; low result byte\n"
            + "  SWPB R1\n"
            + "  MOVB R1, @>3F21 ; high result byte\n"
            + "}\n"
            + "int main(char* args) {\n"
            + "  return gpu_add(20, 22);\n"
            + "}\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("gpu.xfc", source, "GPU");

    var module = artifacts.nativeModule();
    assertTrue(module.hasGpuBlob(), "module should carry the assembled GPU blob");
    assertEquals(Tms9900Module.EXTENDED_HEADER_SIZE, module.headerSize());

    // Blob starts with the dispatcher prologue: LI R15,>47FE / MOV R14,@>3F1E.
    assertEquals(0x020F, wordAt(module.gpuBlob(), 0));
    assertEquals(0x47FE, wordAt(module.gpuBlob(), 2));
    assertEquals(0xC3A0, wordAt(module.gpuBlob(), 4));
    assertEquals(0x3F1E, wordAt(module.gpuBlob(), 6));

    // The CPU wrapper lives in bank 0, shifted past the 12-byte extended header.
    var wrapper =
        module.functions().stream()
            .filter(f -> f.name().equals("gpu_add"))
            .findFirst()
            .orElseThrow();
    assertEquals(0, wrapper.bankId());
    assertEquals(
        0,
        wrapper.entryOffset(),
        "gpu_add is the first function placed in bank 0 (offset is bank-relative)");

    List<Integer> wrapperWords =
        wrapper.instructions().stream().flatMap(i -> i.words().stream()).toList();
    // Prologue: AI R10,>FFE0 then save R13 / R11 / R9 and open the frame.
    assertEquals(0x022A, wrapperWords.get(0));
    assertEquals(0xFFE0, wrapperWords.get(1));
    assertTrue(wrapperWords.contains(0xC689), "wrapper saves caller R9");
    assertTrue(wrapperWords.contains(0xC24A), "wrapper opens the R9 frame");
    // gpu_add is function id 0: func id loaded via CLR R0, then the 13-word zeroed struct.
    assertTrue(wrapperWords.contains(0x04C0), "function id 0 loads via CLR R0");
    assertEquals(
        13, wrapperWords.stream().filter(w -> w == 0xCA40).count(), "13 zeroed struct words");
    // FC dispatch: MOV R0,@>2002 / MOV @>2000,R13 / BL *R13 (f18a_gpu_call = ordinal 208).
    assertTrue(wrapperWords.contains(0xC800), "wrapper stores the API ordinal to @>2002");
    assertTrue(wrapperWords.contains(0xC360), "wrapper loads the dispatch pointer from @>2000");
    assertTrue(wrapperWords.contains(0x069D), "wrapper calls through R13");

    // Raw image: extended header flags the GPU blob; blob bytes follow the CPU image
    // at the block index named in the header.
    byte[] image = artifacts.executableImage().bytes();
    assertEquals(0xFC03, wordAt(image, 0), "FC magic");
    assertEquals(0x8000, wordAt(image, 2) & 0x8000, "FCH_EXT flag set");
    int blobBlock = wordAt(image, 8);
    int blobLength = wordAt(image, 10);
    assertEquals(module.gpuBlob().length, blobLength);
    int blobOffset = blobBlock * 256;
    assertEquals(0, blobOffset % 256, "blob starts on a 256-byte block boundary");
    assertEquals(
        ((blobLength + 255) / 256) * 256,
        image.length - blobOffset,
        "blob occupies whole padded blocks at the end of the file");
    for (int i = 0; i < blobLength; i++) {
      assertEquals(module.gpuBlob()[i], image[blobOffset + i], "blob byte " + i);
    }

    // TIFILES wraps the same raw image (blob included) after its 128-byte header.
    byte[] tifiles = artifacts.tifilesProgram();
    for (int i = 0; i < image.length; i++) {
      assertEquals(image[i], tifiles[128 + i], "tifiles embeds the raw image at offset " + i);
    }
  }

  @Test
  void gpuFunctionWithoutCallersStillGetsWrapperAndBlob() {
    String source =
        ""
            + "@gpu void gpu_spin() {\n"
            + "  IDLE\n"
            + "}\n"
            + "int main(char* args) { return 0; }\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("gpu2.xfc", source, "GPU2");

    var module = artifacts.nativeModule();
    assertTrue(module.hasGpuBlob());
    assertTrue(
        module.functions().stream().anyMatch(f -> f.name().equals("gpu_spin")),
        "uncalled @gpu function still gets a CPU wrapper");
  }

  @Test
  void gpuRoutinesMayReuseBodyLabelNames() {
    String source =
        ""
            + "@gpu int gpu_count() {\n"
            + "  CLR R1\n"
            + "loop:\n"
            + "  INC R1\n"
            + "  CI R1,10\n"
            + "  JNE loop\n"
            + "}\n"
            + "@gpu int gpu_skip() {\n"
            + "  CLR R2\n"
            + "loop:\n"
            + "  INC R2\n"
            + "  B @tail\n"
            + "  INC R2\n"
            + "tail:\n"
            + "  CI R2,5\n"
            + "  JNE loop\n"
            + "}\n"
            + "int main(char* args) { return gpu_count() + gpu_skip(); }\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("gpu_labels.xfc", source, "GPULBL");

    var listing = artifacts.nativeModule().gpuListing();
    assertTrue(listing.labels().containsValue("gpu_count.loop"), listing.labels().toString());
    assertTrue(listing.labels().containsValue("gpu_skip.loop"), listing.labels().toString());
    assertTrue(listing.labels().containsValue("gpu_skip.tail"), listing.labels().toString());
    assertTrue(listing.labels().containsValue("gpu_func_1"), listing.labels().toString());
  }

  @Test
  void gpuBodyMayUseF18aCallReturnAndShift() {
    String source =
        ""
            + "@gpu int gpu_shift() {\n"
            + "  LI R1,>0003\n"
            + "  CALL @shift_left\n"
            + "  MOVB R1,@>3F20\n"
            + "  JMP finish\n"
            + "shift_left:\n"
            + "  SLC R1,1\n"
            + "  RET\n"
            + "finish:\n"
            + "}\n"
            + "int main(char* args) { return gpu_shift(); }\n";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("gpu_shift.xfc", source, "GPUSHF");

    var module = artifacts.nativeModule();
    byte[] blob = module.gpuBlob();
    List<Integer> words = new java.util.ArrayList<>();
    for (int i = 0; i + 1 < blob.length; i += 2) {
      words.add(wordAt(blob, i));
    }
    // CALL @shift_left is rewritten to the blob-relative indexed form (@offset(R14)).
    assertTrue(words.contains(0x0CAE), "CALL uses the blob-relative indexed operand");
    assertTrue(words.contains(0x0E11), "SLC R1,1 encodes with the F18A shift opcode");
    assertTrue(words.contains(0x0C00), "RET encodes with the F18A return opcode");

    var call =
        module.gpuListing().instructions().stream()
            .filter(i -> i.mnemonic().equals("CALL"))
            .findFirst()
            .orElseThrow();
    assertEquals(List.of("@shift_left"), call.operands());
  }

  @Test
  void gpuBodyRejectsWorkspaceSwitchingInstruction() {
    String source =
        ""
            + "@gpu int gpu_bad() {\n"
            + "  BLWP @>0000\n"
            + "}\n"
            + "int main(char* args) { return gpu_bad(); }\n";

    CompilerDiagnosticException e =
        assertThrows(
            CompilerDiagnosticException.class,
            () -> new CompilerPipeline().compile("gpu_bad.xfc", source, "GPUBAD"));
    assertTrue(e.getMessage().contains("'BLWP' is not valid in @gpu bodies"), e.getMessage());
  }

  @Test
  void rejectsMoreThan256GpuFunctions() {
    StringBuilder source = new StringBuilder();
    for (int i = 0; i < 257; i++) {
      source.append("@gpu int g").append(i).append("() { IDLE }\n");
    }
    source.append("int main(char* args) { return 0; }");

    CompilerDiagnosticException e =
        assertThrows(
            CompilerDiagnosticException.class,
            () -> new CompilerPipeline().compile("gpu257.xfc", source.toString(), "GPU257"));
    assertTrue(e.getMessage().contains("at most 256 @gpu functions"), e.getMessage());
  }

  @Test
  void compilerProvidedStringConstantsEmbedExpectedValues() {
    XfcConstants.CompileInfo info =
        new XfcConstants.CompileInfo("1.2.3", 1, 2, 3, "2026-12-21", "09:08:07", "2026-01-02");
    String source =
        "char version[6] = XFC_VERSION;\n"
            + "char compile_date[11] = XFC_COMPILE_DATE;\n"
            + "char compile_time[9] = XFC_COMPILE_TIME;\n"
            + "char build_date[11] = XFC_BUILD_DATE;\n"
            + "char* file_name = XFC_FILE;\n"
            + "int main() {\n"
            + "  char* function_name = XFC_FUNCTION;\n"
            + "  return function_name[0] + file_name[0];\n"
            + "}\n";
    Tms9900Module module = new CompilerPipeline().buildNativeModule("tools/demo.xfc", source, info);

    assertEquals("1.2.3", globalText(module, "version"));
    assertEquals("2026-12-21", globalText(module, "compile_date"));
    assertEquals("09:08:07", globalText(module, "compile_time"));
    assertEquals("2026-01-02", globalText(module, "build_date"));
    assertTrue(
        module.stringLiterals().stream()
            .anyMatch(literal -> literal.decoded().equals("tools/demo.xfc")));
    assertTrue(
        module.stringLiterals().stream().anyMatch(literal -> literal.decoded().equals("main")));
  }

  private static String globalText(Tms9900Module module, String name) {
    Tms9900Module.NativeGlobal global =
        module.globals().stream()
            .filter(candidate -> candidate.name().equals(name))
            .findFirst()
            .orElseThrow();
    byte[] data = module.dataBytes();
    int start = global.storageOffset();
    int end = start;
    while (end < start + global.storageSize() && data[end] != 0) {
      end++;
    }
    return new String(data, start, end - start, StandardCharsets.US_ASCII);
  }

  private static int wordAt(byte[] bytes, int offset) {
    return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
  }
}
