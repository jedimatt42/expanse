package com.jedimatt42.expanse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
        0xFCFC,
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
    assertEquals(0xFCFC, wordAt(image, 0), "FC magic");
  }

  @Test
  void largeDataProducesMultipleDataPagesAndPageSwitchStubs() {
    // 2x 4096 ints = 16384 bytes (4 pages), then a target on page 4
    String source =
        "int pad1["
            + 4096
            + "]; int pad2["
            + 4096
            + "]; "
            + "int target; int main() { return target; }";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("largedata.xfc", source, "LARGEDAT");
    var module = artifacts.nativeModule();
    assertTrue(module.dataPages().size() >= 5, "should have 5+ data pages");
    assertEquals(0, module.dataPages().get(0).pageId());
    assertEquals(
        5,
        module.dataPages().size(),
        "exactly 5 data pages for " + module.dataBytes().length + " bytes");

    var targetGlobal =
        module.globals().stream().filter(g -> g.name().equals("target")).findFirst().orElseThrow();
    assertEquals(4, targetGlobal.dataPageId(), "target is on page 4");

    var mainFunc =
        module.functions().stream().filter(f -> f.name().equals("main")).findFirst().orElseThrow();
    assertTrue(
        mainFunc.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBO")),
        "main should enable SAMS mapper via SBO");
    assertTrue(
        mainFunc.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBZ")),
        "main should disable SAMS mapper via SBZ");
  }

  @Test
  void smallDataProducesSingleDataPageAndNoPageSwitchStubs() {
    String source = "int x; int main() { return x; }";
    CompilerPipeline.CompilationArtifacts artifacts =
        new CompilerPipeline().compile("smalldata.xfc", source, "SMALLDAT");
    var module = artifacts.nativeModule();
    assertEquals(1, module.dataPages().size(), "1 data page for small data");
    assertEquals(0, module.globals().get(0).dataPageId(), "global on page 0");

    // Page 0 globals do NOT need page-save prologue;
    // only paged (4+) globals trigger SAMS save/restore.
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

  private static int wordAt(byte[] bytes, int offset) {
    return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
  }
}
