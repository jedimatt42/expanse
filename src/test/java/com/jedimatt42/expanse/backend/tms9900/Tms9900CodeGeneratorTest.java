package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.ir.ConstantFolder;
import com.jedimatt42.expanse.ir.ModuleIr;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.parser.Parser;
import com.jedimatt42.expanse.sema.SemanticAnalyzer;
import java.util.List;
import org.junit.jupiter.api.Test;

class Tms9900CodeGeneratorTest {
  private final Lexer lexer = new Lexer();
  private final Parser parser = new Parser();
  private final SemanticAnalyzer analyzer = new SemanticAnalyzer();
  private final Tms9900CodeGenerator generator = new Tms9900CodeGenerator();

  @Test
  void generatesNativeEntryCallAndLiteralData() {
    Tms9900Module module =
        generate("int main(char* args) { int status = 0; term_puts(\"hi\\n\"); return status; }");

    assertEquals(0, module.entryOffset());
    assertEquals(1, module.imports().size());
    assertEquals("term_puts", module.imports().get(0).name());
    assertTrue(module.functions().stream().anyMatch(function -> function.name().equals("main")));
    assertEquals(1, module.stringLiterals().size());
    assertEquals("hi\n", module.stringLiterals().get(0).decoded());
    assertTrue(module.textBytes().length > 0);
    // String literal may be in code bank or data section; data section may be small

    Tms9900Module.NativeFunction main =
        module.functions().stream()
            .filter(function -> function.name().equals("main"))
            .findFirst()
            .orElseThrow();
    // param args unused → no param store; local status at offset 4
    assertStartsWith(
        main,
        List.of(
            instruction("AI", "R10", ">FFF8"),
            instruction("MOV", "R13", "@>0002(R10)"),
            instruction("MOV", "R11", "@>0006(R10)"),
            instruction("MOV", "R9", "*R10"),
            instruction("MOV", "R10", "R9")));
    assertContainsSequence(
        main,
        List.of(
            instruction("LI", "R0", ">005C"),
            instruction("MOV", "R0", "@>2002"),
            instruction("MOV", "@>2000", "R13"),
            instruction("BL", "*R13")));
    // frameSize=6, epilogue skips R11 restore area with AI R10, >0004.
    // MOV R9,R10 is eliminated and compacted away by the peephole optimizer.
    assertEndsWith(
        main,
        List.of(
            instruction("MOV", "@>0002(R9)", "R13"),
            instruction("MOV", "*R10+", "R9"),
            instruction("AI", "R10", ">0004"),
            instruction("MOV", "*R10+", "R11"),
            instruction("B", "*R11")));
  }

  @Test
  void emitsIncAndDecForPrefixIncrement() {
    Tms9900Module module = generate("int main() { int x; ++x; --x; return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(main.instructions().stream().anyMatch(i -> i.mnemonic().equals("INC")));
    assertTrue(main.instructions().stream().anyMatch(i -> i.mnemonic().equals("DEC")));
  }

  @Test
  void emitsIncAndDecForPostfixIncrement() {
    Tms9900Module module = generate("int main() { int x; x++; x--; return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(main.instructions().stream().anyMatch(i -> i.mnemonic().equals("INC")));
    assertTrue(main.instructions().stream().anyMatch(i -> i.mnemonic().equals("DEC")));
  }

  @Test
  void emitsSwitchComparisonsAndFallthroughCode() {
    Tms9900Module module =
        generate(
            "int main() { int x = 2; int y = 0; switch (x) { case 1: y = 1; break; case 2: y = 2; default: y = y + 1; break; } return y; }");
    Tms9900Module.NativeFunction main = function(module, "main");

    assertTrue(
        main.instructions().stream()
            .anyMatch(
                i -> i.mnemonic().equals("CI") && i.operands().equals(List.of("R1", ">0001"))));
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                i -> i.mnemonic().equals("CI") && i.operands().equals(List.of("R1", ">0002"))));
    assertTrue(
        main.instructions().stream()
                .filter(i -> i.mnemonic().equals("JEQ") || i.mnemonic().equals("JNE"))
                .count()
            >= 2,
        "switch should have >= 2 conditional branches (JEQ or JNE after peephole inversion)");
  }

  @Test
  void inlinePageSwitchBetweenPagedGlobals() {
    // pad[4096] → pages 0-1, pad2[4096] → pages 2-3
    // a at offset 16384 (page 4), pad3[4095] fills rest of page 4 + all of page 5
    // b at offset 24576 (page 6)
    Tms9900Module module =
        generate(
            "int pad["
                + 4096
                + "]; int pad2["
                + 4096
                + "]; int a; int pad3["
                + 4095
                + "]; int b; "
                + "int main() { return a + b; }");

    Tms9900Module.NativeFunction main = function(module, "main");
    // Prologue uses SBO/SBZ, inline switch to page 6, epilogue restore
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBO")),
        "prologue should enable SAMS mapper via SBO");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBZ")),
        "epilogue should disable SAMS mapper via SBZ");
    boolean hasPage6Switch =
        main.instructions().stream()
            .filter(i -> i.mnemonic().equals("LI") && i.operands().size() >= 2)
            .anyMatch(i -> i.operands().get(1).equals("$$samsPage_6"));
    assertTrue(hasPage6Switch, "should have inline switch to $$samsPage_6");
  }

  @Test
  void preservesReturnRegisterAcrossInternalCalls() {
    Tms9900Module module =
        generate("int helper(int x) { return x; } int main(char* args) { return helper(42); }");

    Tms9900Module.NativeFunction helper = function(module, "helper");
    Tms9900Module.NativeFunction main = function(module, "main");

    // helper is leaf with all-register params, no locals → no frame needed.
    // After copy prop + DSE, MOV R1,R4 is also eliminated (all uses of R4
    // are rewritten to use R1), leaving just B *R11.
    assertEndsWith(helper, List.of(instruction("B", "*R11")));
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                instruction ->
                    instruction.mnemonic().equals("BL")
                        && instruction.operands().equals(List.of("@helper"))));
    // main has unused param, makes call → non-leaf with frameSize=2 (saved R9 only)
    // MOV R9,R10 in epilogue is eliminated and compacted away by copy propagation.
    assertEndsWith(
        main,
        List.of(
            instruction("MOV", "*R10+", "R9"),
            instruction("MOV", "*R10+", "R11"),
            instruction("B", "*R11")));
  }

  @Test
  void passesEighthExternalArgumentInR8() {
    Tms9900Module module =
        generate("int main(char* args) { return eight_args(1, 2, 3, 4, 5, 6, 7, 8); }");

    Tms9900Module.NativeFunction main = function(module, "main");

    assertContainsSequence(
        main,
        List.of(
            instruction("MOV", "*R10+", "R1"),
            instruction("MOV", "*R10+", "R2"),
            instruction("MOV", "*R10+", "R3"),
            instruction("MOV", "*R10+", "R4"),
            instruction("MOV", "*R10+", "R5"),
            instruction("MOV", "*R10+", "R6"),
            instruction("MOV", "*R10+", "R7"),
            instruction("MOV", "*R10+", "R8"),
            instruction("DECT", "R10"),
            instruction("MOV", "R9", "*R10"),
            instruction("LI", "R0", ">03E8"),
            instruction("MOV", "R0", "@>2002"),
            instruction("MOV", "@>2000", "R9"),
            instruction("BL", "*R9")));
  }

  @Test
  void generatesIndexedAccessPointerArithmeticAndExtendedArithmetic() {
    Tms9900Module module =
        generate(
            "int values[4]; int main() { int* p = values; values[1] = 7; p += 2; values[2] *= 3; return (p[0] / 2) % 5; }");

    Tms9900Module.NativeFunction main = function(module, "main");

    assertTrue(
        main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("MPY")));
    assertTrue(
        main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("DIV")));
    assertTrue(
        main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("A")));
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                instruction ->
                    instruction.mnemonic().equals("MOV")
                        && instruction.operands().contains("*R8")));
  }

  @Test
  void strengthReducesMultiplyByPowerOfTwo() {
    Tms9900Module module =
        generate("int f(int x) { return x * 8; } int main(char* args) { return f(3); }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(f.instructions().stream().anyMatch(i -> i.mnemonic().equals("SLA")));
    assertFalse(f.instructions().stream().anyMatch(i -> i.mnemonic().equals("MPY")));
  }

  @Test
  void strengthReducesSignedDivideByPowerOfTwo() {
    Tms9900Module module =
        generate("int f(int x) { return x / 16; } int main(char* args) { return f(100); }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(f.instructions().stream().anyMatch(i -> i.mnemonic().equals("SRA")));
    assertFalse(f.instructions().stream().anyMatch(i -> i.mnemonic().equals("DIV")));
  }

  @Test
  void strengthReducesSignedModuloByPowerOfTwo() {
    Tms9900Module module =
        generate("int f(int x) { return x % 16; } int main(char* args) { return f(100); }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(f.instructions().stream().anyMatch(i -> i.mnemonic().equals("ANDI")));
    assertFalse(f.instructions().stream().anyMatch(i -> i.mnemonic().equals("DIV")));
  }

  @Test
  void leavesNonPowerOfTwoMulDivModUnchanged() {
    Tms9900Module module =
        generate(
            "int f(int x) { return (x * 3) / 5 + (x % 7); } int main(char* args) { return f(10); }");
    Tms9900Module.NativeFunction f = function(module, "f");
    long mpyCount = f.instructions().stream().filter(i -> i.mnemonic().equals("MPY")).count();
    long divCount = f.instructions().stream().filter(i -> i.mnemonic().equals("DIV")).count();
    assertTrue(mpyCount > 0, "MPY should be used for x*3");
    assertTrue(divCount > 0, "DIV should be used for /5 and %7");
  }

  @Test
  void strengthReducesPointerArithmeticForPowerOfTwoSizes() {
    Tms9900Module module =
        generate("int values[4]; int main(char* args) { int* p = values + 3; return *p; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SLA")));
  }

  @Test
  void fusesVdpAddressWriteIdiom() {
    Tms9900Module module =
        generate(
            "void f(int addr) { char* vdpwa = (char*)0x8C02; "
                + "*vdpwa = addr & 0xFF; "
                + "*vdpwa = ((addr & 0xFF00) >> 8) | 0x40; "
                + "}");
    Tms9900Module.NativeFunction f = function(module, "f");

    assertContainsSequence(
        f, List.of(instruction("SWPB", "R1"), instruction("MOVB", "R1", "@>8C02")));
    assertContainsSequence(
        f,
        List.of(
            instruction("MOV", "R4", "R1"),
            instruction("ORI", "R1", ">4000"),
            instruction("MOVB", "R1", "@>8C02")));
  }

  @Test
  void lowersHighByteExtractWithSwpb() {
    Tms9900Module module = generate("int f(int addr) { return ((addr & 0xFF00) >> 8) | 0x40; }");
    Tms9900Module.NativeFunction f = function(module, "f");

    assertContainsSequence(
        f,
        List.of(
            instruction("SWPB", "R1"),
            instruction("ANDI", "R1", ">00FF"),
            instruction("ORI", "R1", ">0040")));
    assertFalse(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("SRA")),
        "high-byte extract should not use the generic shift path");
  }

  @Test
  void invertsPostDecrementWhileLoop() {
    Tms9900Module module =
        generate("int f(int cnt) { int x = 0; while (cnt-- > 0) { x = x + 1; } return x; }");
    Tms9900Module.NativeFunction f = function(module, "f");

    assertTrue(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("JGT")),
        "bottom-test loop should branch back with JGT");
    assertTrue(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("JLE")),
        "bottom-test loop should exit with JLE");
  }

  @Test
  void laysOutGlobalArrayAndStringInitializers() {
    Tms9900Module module =
        generate(
            "int numbers[3] = {1, 2, 3}; char message[6] = \"hello\"; int main() { return numbers[1]; }");

    assertEquals(2, module.globals().size());
    assertEquals("numbers", module.globals().get(0).name());
    assertEquals(0, module.globals().get(0).storageOffset());
    assertEquals(6, module.globals().get(0).storageSize());
    assertEquals("message", module.globals().get(1).name());
    assertEquals(6, module.globals().get(1).storageOffset());
    assertEquals(6, module.globals().get(1).storageSize());
    assertArrayEquals(
        new byte[] {0x00, 0x01, 0x00, 0x02, 0x00, 0x03, 'h', 'e', 'l', 'l', 'o', 0x00},
        module.dataBytes());
  }

  @Test
  void laysOut8WidePatternInitializer() {
    Tms9900Module module =
        generate(
            "char sprite[8] = pattern {\n"
                + "  ........\n"
                + "  .XXXXXX.\n"
                + "  ........\n"
                + "  ........\n"
                + "  ........\n"
                + "  ........\n"
                + "  ........\n"
                + "  ........\n"
                + "};\n"
                + "int main() { return 0; }");

    byte[] expected = new byte[8];
    expected[1] = (byte) 0x7E;
    assertArrayEquals(expected, module.dataBytes());
  }

  @Test
  void laysOut16WidePatternInitializerWithQuadrantOrdering() {
    Tms9900Module module =
        generate(
            "char hi_res[32] = pattern {\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "  ................\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "  ................\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "  ................\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "  ................\n"
                + "  ................\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "  ................\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "  ................\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "  ................\n"
                + "  XXXXXXXXXXXXXXXX\n"
                + "};\n"
                + "int main() { return 0; }");

    byte[] expected = {
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00, // Q1 (bytes 0-7)
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00, // Q3 (bytes 8-15)
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF, // Q2 (bytes 16-23)
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF,
      0x00,
      (byte) 0xFF // Q4 (bytes 24-31)
    };
    assertArrayEquals(expected, module.dataBytes());
  }

  @Test
  void emitsHandleDerefForHandleArgToApiCall() {
    var apiFunc =
        new ModuleIr.FunctionIr(
            "term_puts",
            new ModuleIr.IrType("void", 0, List.of()),
            List.of(new ModuleIr.ParameterIr("msg", new ModuleIr.IrType("char", 1, List.of()))),
            List.of(),
            true,
            null);
    var mainFunc =
        new ModuleIr.FunctionIr(
            "main",
            new ModuleIr.IrType("int", 0, List.of()),
            List.of(),
            List.of(new ModuleIr.LocalIr("h", new ModuleIr.IrType("handle", 0, List.of()))),
            false,
            new ModuleIr.BlockIr(
                List.of(
                    new ModuleIr.ExpressionStatementIr(
                        new ModuleIr.CallIr(
                            "term_puts",
                            List.of(
                                new ModuleIr.ReferenceIr(
                                    "h",
                                    ModuleIr.ReferenceKind.LOCAL,
                                    new ModuleIr.IrType("handle", 0, List.of()))))),
                    new ModuleIr.ReturnIr(new ModuleIr.IntegerLiteralIr("0")))));
    Tms9900Module module = generator.generate(new ModuleIr(List.of(apiFunc, mainFunc), List.of()));
    Tms9900Module.NativeFunction main = function(module, "main");

    assertContainsSequence(
        main, List.of(instruction("MOV", "@>2036", "R2"), instruction("BL", "*R2")));
  }

  @Test
  void dataPagesPartitionedCorrectlyForSmallData() {
    Tms9900Module module = generate("int x; int main() { return x; }");
    assertTrue(module.dataPages().size() >= 1);
    assertEquals(0, module.dataPages().get(0).pageId());
    assertEquals(0, module.globals().get(0).dataPageId(), "small global on page 0");
  }

  @Test
  void largeGlobalSpansMultipleDataPages() {
    // 8193 ints = 16386 bytes → fills pages 0-3 (16K) and 2 bytes into page 4
    Tms9900Module module = generate("int large[" + 8193 + "]; int main() { return large[0]; }");
    // ceil(16386 / 4096) = 5 data pages
    assertTrue(module.dataPages().size() >= 5, "should have 5+ data pages");
    assertEquals(0, module.dataPages().get(0).byteOffset());
    assertEquals(0x1000 * 4, module.dataPages().get(4).byteOffset(), "page 4 starts at 16K");
  }

  @Test
  void globalDataPageIdReflectsOffset() {
    Tms9900Module module =
        generate("int pad[" + 8192 + "]; int target; int main() { return target; }");
    // pad fills 0-16383 (pages 0-3), target at offset 16384 (page 4)
    var targetGlobal =
        module.globals().stream().filter(g -> g.name().equals("target")).findFirst().orElseThrow();
    assertEquals(4, targetGlobal.dataPageId(), "target starts on page 4");
  }

  @Test
  void functionUsingPageFourPlusGetsPageSwitchPrologue() {
    // 8192 ints = 16384 bytes = exactly 4 pages
    // Then another global at offset 16384 starts on page 4
    Tms9900Module module =
        generate("int pad[" + 8192 + "]; int target; int main() { return target; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBO")),
        "main should enable SAMS mapper with SBO");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBZ")),
        "main should disable SAMS mapper with SBZ");
  }

  @Test
  void rejectsMoreThanTwoHandleArgsToApiCall() {
    var apiFunc =
        new ModuleIr.FunctionIr(
            "eight_args",
            new ModuleIr.IrType("int", 0, List.of()),
            List.of(new ModuleIr.ParameterIr("a", new ModuleIr.IrType("int", 0, List.of()))),
            List.of(),
            true,
            null);
    var handleType = new ModuleIr.IrType("handle", 0, List.of());
    var mainFunc =
        new ModuleIr.FunctionIr(
            "main",
            new ModuleIr.IrType("int", 0, List.of()),
            List.of(),
            List.of(),
            false,
            new ModuleIr.BlockIr(
                List.of(
                    new ModuleIr.ExpressionStatementIr(
                        new ModuleIr.CallIr(
                            "eight_args",
                            List.of(
                                new ModuleIr.ReferenceIr(
                                    "h1", ModuleIr.ReferenceKind.LOCAL, handleType),
                                new ModuleIr.ReferenceIr(
                                    "h2", ModuleIr.ReferenceKind.LOCAL, handleType),
                                new ModuleIr.ReferenceIr(
                                    "h3", ModuleIr.ReferenceKind.LOCAL, handleType)))),
                    new ModuleIr.ReturnIr(new ModuleIr.IntegerLiteralIr("0")))));

    UnsupportedOperationException ex =
        assertThrows(
            UnsupportedOperationException.class,
            () -> generator.generate(new ModuleIr(List.of(apiFunc, mainFunc), List.of())));
    assertTrue(ex.getMessage().contains("more than 2 handle arguments"));
  }

  @Test
  void emitsHandleDerefForUnaryStar() {
    var handleType = new ModuleIr.IrType("handle", 0, List.of());
    var mainFunc =
        new ModuleIr.FunctionIr(
            "main",
            new ModuleIr.IrType("int", 0, List.of()),
            List.of(),
            List.of(new ModuleIr.LocalIr("h", handleType)),
            false,
            new ModuleIr.BlockIr(
                List.of(
                    new ModuleIr.ExpressionStatementIr(
                        new ModuleIr.UnaryIr(
                            "*",
                            new ModuleIr.ReferenceIr(
                                "h", ModuleIr.ReferenceKind.LOCAL, handleType))),
                    new ModuleIr.ReturnIr(new ModuleIr.IntegerLiteralIr("0")))));
    Tms9900Module module = generator.generate(new ModuleIr(List.of(mainFunc), List.of()));
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main, List.of(instruction("MOV", "@>2036", "R2"), instruction("BL", "*R2")));
  }

  @Test
  void emitsHeapDispatchForMalloc() {
    var mainFunc =
        new ModuleIr.FunctionIr(
            "main",
            new ModuleIr.IrType("int", 0, List.of()),
            List.of(),
            List.of(),
            false,
            new ModuleIr.BlockIr(
                List.of(
                    new ModuleIr.ExpressionStatementIr(
                        new ModuleIr.CallIr(
                            "sams_malloc", List.of(new ModuleIr.IntegerLiteralIr("16")))),
                    new ModuleIr.ReturnIr(new ModuleIr.IntegerLiteralIr("0")))));
    Tms9900Module module = generator.generate(new ModuleIr(List.of(mainFunc), List.of()));
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main, List.of(instruction("MOV", "@>2038", "R8"), instruction("BL", "*R8")));
  }

  @Test
  void emitsHeapDispatchForCalloc() {
    var mainFunc =
        new ModuleIr.FunctionIr(
            "main",
            new ModuleIr.IrType("int", 0, List.of()),
            List.of(),
            List.of(),
            false,
            new ModuleIr.BlockIr(
                List.of(
                    new ModuleIr.ExpressionStatementIr(
                        new ModuleIr.CallIr(
                            "sams_calloc",
                            List.of(
                                new ModuleIr.IntegerLiteralIr("4"),
                                new ModuleIr.IntegerLiteralIr("16")))),
                    new ModuleIr.ReturnIr(new ModuleIr.IntegerLiteralIr("0")))));
    Tms9900Module module = generator.generate(new ModuleIr(List.of(mainFunc), List.of()));
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main, List.of(instruction("MOV", "@>203C", "R8"), instruction("BL", "*R8")));
  }

  @Test
  void emitsHeapDispatchForFree() {
    var mainFunc =
        new ModuleIr.FunctionIr(
            "main",
            new ModuleIr.IrType("int", 0, List.of()),
            List.of(),
            List.of(),
            false,
            new ModuleIr.BlockIr(
                List.of(
                    new ModuleIr.ExpressionStatementIr(
                        new ModuleIr.CallIr(
                            "sams_free", List.of(new ModuleIr.IntegerLiteralIr("0")))),
                    new ModuleIr.ReturnIr(new ModuleIr.IntegerLiteralIr("0")))));
    Tms9900Module module = generator.generate(new ModuleIr(List.of(mainFunc), List.of()));
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main, List.of(instruction("MOV", "@>203A", "R8"), instruction("BL", "*R8")));
  }

  @Test
  void emitsMemberOffsetForPointerAndHandleAggregateAccess() {
    Tms9900Module module =
        generate(
            "struct Node { char tag; int value; }; "
                + "int main() { struct Node node; struct Node* p = &node; handle<struct Node> h; p->value = 7; h->value = p->value; return h->value; }");

    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                instruction ->
                    instruction.mnemonic().equals("INCT")
                        && instruction.operands().equals(List.of("R1"))),
        "member access should add the aligned field offset");
    assertContainsSequence(
        main,
        List.of(
            instruction("MOV", "@>2036", "R2"),
            instruction("BL", "*R2"),
            instruction("INCT", "R1")));
  }

  @Test
  void preservesFramePointerAcrossDoubleToIntHelper() {
    Tms9900Module module = generate("int f(double x) { return (int)x; }");
    Tms9900Module.NativeFunction f = function(module, "f");

    // Inline double-to-int reads the exponent byte from R1,
    // branches on sign, then builds the result from mantissa digits.
    List<List<String>> seq =
        List.of(
            instruction("MOV", "R1", "R5"),
            instruction("SRA", "R5", "8"),
            instruction("CI", "R5", ">0000"));
    assertContainsSequence(f, seq);
    // No BL instructions means no helper call.
    assertTrue(f.instructions().stream().noneMatch(i -> i.mnemonic().equals("BL")));
  }

  @Test
  void passesDoubleArgumentsAsPointersAndCleansTemporaries() {
    Tms9900Module module =
        generate(
            "double second(double x, double y) { return y; } "
                + "int main() { double z; z = second(1.0, 2.0); return 0; }");

    Tms9900Module.NativeFunction second = function(module, "second");
    Tms9900Module.NativeFunction main = function(module, "main");

    // param x unused, param y referenced → only y is stored, at offset 2 (after saved R9)
    assertContainsSequence(
        second,
        List.of(
            instruction("MOV", "*R2", "@>0002(R9)"),
            instruction("MOV", "@>0002(R2)", "@>0004(R9)"),
            instruction("MOV", "@>0004(R2)", "@>0006(R9)"),
            instruction("MOV", "@>0006(R2)", "@>0008(R9)")));
    assertContainsSequence(
        main,
        List.of(
            instruction("MOV", "R10", "R1"),
            instruction("MOV", "R10", "R2"),
            instruction("AI", "R2", ">0008"),
            instruction("BL", "@second"),
            instruction("AI", "R10", ">0010")));
  }

  @Test
  void treatsDoubleArithmeticHelpersAsCallsForReturnAddressSave() {
    Tms9900Module module = generate("double add(double x, double y) { return x + y; }");
    Tms9900Module.NativeFunction add = function(module, "add");

    assertTrue(
        add.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("MOV")
                        && i.operands().get(0).equals("R11")
                        && i.operands().get(1).contains("(R10)")),
        "callee must save R11 before calling __adddf3");
    assertContainsSequence(
        add, List.of(instruction("BL", "@__adddf3"), instruction("AI", "R10", ">0010")));
    assertTrue(
        add.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("MOV")
                        && i.operands().get(0).equals("*R10+")
                        && i.operands().get(1).equals("R11")),
        "callee must restore R11 before returning");
  }

  @Test
  void literalPassedToInternalFunctionStaysInDataSection() {
    // show() may run in another code bank, so the string must be readable from every bank.
    Tms9900Module module =
        generate(
            "void show(char* s) { term_puts(s); }"
                + " int main(char* args) { show(\"escaped\\n\"); return 0; }");

    Tms9900Module.StringLiteral literal =
        module.stringLiterals().stream()
            .filter(l -> l.decoded().equals("escaped\n"))
            .findFirst()
            .orElseThrow();
    assertFalse(literal.isCodePage());
  }

  @Test
  void literalPassedOnlyToExternalApiStaysInCodePage() {
    Tms9900Module module =
        generate("int main(char* args) { term_puts(\"local\\n\"); return 0; }");

    Tms9900Module.StringLiteral literal =
        module.stringLiterals().stream()
            .filter(l -> l.decoded().equals("local\n"))
            .findFirst()
            .orElseThrow();
    assertTrue(literal.isCodePage());
  }

  @Test
  void placesDoubleLiteralsAfterStringLiteralsInData() {
    Tms9900Module module = generate("int main() { term_puts(\"marker\\n\"); return (int)1.5; }");
    byte[] data = module.dataBytes();

    // The string literal "marker\n" may be in a code bank (Phase 14a).
    // If it is, the data section starts directly with the double literal at offset 0.
    // If it's in the data section, double follows at aligned offset after the string.
    int doubleOffset;
    if (module.stringLiterals().get(0).isCodePage()) {
      doubleOffset = 0;
    } else {
      assertEquals('m', data[0]);
      doubleOffset = module.stringLiterals().get(0).decoded().length() + 1;
      if ((doubleOffset & 1) != 0) {
        doubleOffset++;
      }
    }
    assertEquals(0x40, data[doubleOffset] & 0xFF);
    assertEquals(0x01, data[doubleOffset + 1] & 0xFF);
    assertEquals(50, data[doubleOffset + 2] & 0xFF);
    assertEquals(0x00, data[doubleOffset + 3] & 0xFF);
    assertEquals(0x00, data[doubleOffset + 4] & 0xFF);
    assertEquals(0x00, data[doubleOffset + 5] & 0xFF);
    assertEquals(0x00, data[doubleOffset + 6] & 0xFF);
    assertEquals(0x00, data[doubleOffset + 7] & 0xFF);
  }

  @Test
  void packedFunctionBytesStartAtRecordedEntryOffsetsAfterCompaction() {
    Tms9900Module module =
        generate(
            "int main(char* args) { term_puts(\"x\"); return helper(); } "
                + "int helper() { return 7; }");

    assertFunctionEntriesMatchBankBytes(module);
  }

  @Test
  void longBranchExpansionKeepsSubsequentEntryOffsetsAccurate() {
    StringBuilder source = new StringBuilder("int main() { int x = 0; if (x == 0) { ");
    for (int i = 0; i < 200; i++) {
      source.append("term_puts(\"x\");");
    }
    source.append(" } return helper(); } int helper() { return 7; }");

    Tms9900Module module = generate(source.toString());
    assertFunctionEntriesMatchBankBytes(module);
  }

  @Test
  void callbackAdaptersPreserveArgumentAndReturn() {
    Tms9900Module module =
        generate(
            "void cb1(struct VolInfo* v) { term_putc('a'); } "
                + "void cb2(struct DirEntry* d) { term_putc('b'); } "
                + "int main() { return dsr_catalog((struct DeviceServiceRoutine*)0, \"x\", cb1, cb2); }");

    byte[] data = module.dataBytes();
    List<Integer> starts = new java.util.ArrayList<>();
    for (int i = 0; i + 3 < data.length; i += 2) {
      int w0 = ((data[i] & 0xFF) << 8) | (data[i + 1] & 0xFF);
      int w1 = ((data[i + 2] & 0xFF) << 8) | (data[i + 3] & 0xFF);
      if (w0 == 0x064A && w1 == 0xC68B) {
        starts.add(i);
      }
    }
    assertEquals(2, starts.size(), "expected one adapter per callback");

    for (int i = 0; i < starts.size(); i++) {
      int start = starts.get(i);
      int limit = i + 1 < starts.size() ? starts.get(i + 1) : data.length;
      boolean restoresArgument = false;
      boolean hasReturn = false;
      boolean shiftsPage = false;
      for (int off = start; off + 3 < limit; off += 2) {
        int w0 = ((data[off] & 0xFF) << 8) | (data[off + 1] & 0xFF);
        int w1 = ((data[off + 2] & 0xFF) << 8) | (data[off + 3] & 0xFF);
        if (w0 == 0xC06A && w1 == 0x0004) {
          restoresArgument = true;
        }
        if (w0 == 0x045B) {
          hasReturn = true;
        }
        if (w0 == 0x06C1) {
          shiftsPage = true;
        }
      }
      assertTrue(restoresArgument, "adapter " + i + " should restore the R1 callback argument");
      assertTrue(shiftsPage, "adapter " + i + " should shift the page into the SAMS high byte");
      assertTrue(hasReturn, "adapter " + i + " should end with B *R11");
    }
  }

  private static void assertFunctionEntriesMatchBankBytes(Tms9900Module module) {
    for (Tms9900Module.NativeFunction function : module.functions()) {
      if (function.instructions().isEmpty()) {
        continue;
      }
      byte[] bankBytes =
          module.banks().stream()
              .filter(bank -> bank.bankId() == function.bankId())
              .findFirst()
              .orElseThrow()
              .bytes();
      List<Integer> firstInstructionWords = function.instructions().get(0).words();
      int entryOffset = function.entryOffset();
      for (int i = 0; i < firstInstructionWords.size(); i++) {
        int expected = firstInstructionWords.get(i) & 0xFFFF;
        int actual =
            ((bankBytes[entryOffset + i * 2] & 0xFF) << 8)
                | (bankBytes[entryOffset + i * 2 + 1] & 0xFF);
        assertEquals(
            expected,
            actual,
            function.name() + " first instruction word " + i + " should be at entry offset");
      }
    }
  }

  @Test
  void localCharArrayInitializedByStringLiteralCopiesBytes() {
    Tms9900Module module = generate("int main() { char s[3] = \"hi\"; return s[0]; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main,
        List.of(
            instruction("LI", "R1", ">6800"),
            instruction("MOVB", "R1", "@>0002(R9)"),
            instruction("LI", "R1", ">6900"),
            instruction("MOVB", "R1", "@>0003(R9)")));
    // The initializer must copy characters, not store the literal's address in the array.
    assertFalse(
        main.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("MOV")
                        && i.operands().size() == 2
                        && i.operands().get(1).equals("@>0002(R9)")));
  }

  @Test
  void localCharAssignmentStoresHighByteInFrame() {
    Tms9900Module module = generate("int main() { char c = 'a'; term_putc(c); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main,
        List.of(
            instruction("LI", "R1", ">0061"),
            instruction("SWPB", "R1"),
            instruction("MOVB", "R1", "@>0004(R9)"),
            instruction("SWPB", "R1")));
  }

  @Test
  void relativeBranchesCrossingLongBranchExpansionTargetLabels() {
    Tms9900Module module =
        generate(
            "int name_equals(char* name, char* want) {"
                + " int i; char a; char b; i = 0;"
                + " while (name[i] != 0 && want[i] != 0) {"
                + "  a = name[i]; b = want[i];"
                + "  if (a >= 'a' && a <= 'z') { a = a - 32; }"
                + "  if (b >= 'a' && b <= 'z') { b = b - 32; }"
                + "  if (a != b) { return 0; }"
                + "  i = i + 1;"
                + " }"
                + " return name[i] == want[i];"
                + "}"
                + "int main() { return name_equals(\"A\", \"A\"); }");

    for (Tms9900Module.NativeFunction function : module.functions()) {
      for (Tms9900Module.NativeInstruction instruction : function.instructions()) {
        if (!isRelativeBranch(instruction.mnemonic()) || instruction.words().isEmpty()) {
          continue;
        }
        int word = instruction.words().get(0) & 0xFFFF;
        if ((word & 0xFFC0) == 0x0440) {
          continue; // expanded long branch: B @target
        }
        int displacement = word & 0xFF;
        if ((displacement & 0x80) != 0) {
          displacement -= 256;
        }
        if (Math.abs(displacement) <= 3) {
          continue; // long-branch expansion helper (inverted branch over B @)
        }
        int target = instruction.offset() + 2 + displacement * 2;
        assertTrue(
            function.labels().containsKey(target),
            function.name()
                + " branch "
                + instruction.mnemonic()
                + " at "
                + Integer.toHexString(instruction.offset())
                + " targets non-label offset "
                + Integer.toHexString(target));
      }
    }
  }

  @Test
  void expandedBranchTargetsPointToLabelsAfterExpansion() {
    StringBuilder body = new StringBuilder();
    for (int i = 0; i < 80; i++) {
      body.append("term_puts(\"x\");");
    }
    Tms9900Module module =
        generate(
            "int f(int n) { int i = 0; while (i < n) { "
                + body
                + " i = i + 1; } return i; } int main() { return f(3); }");

    int expanded = 0;
    for (Tms9900Module.NativeFunction function : module.functions()) {
      int base = Tms9900Module.bankBaseAddress(function.bankId()) + function.entryOffset();
      for (Tms9900Module.NativeInstruction instruction : function.instructions()) {
        if (!isRelativeBranch(instruction.mnemonic()) || instruction.words().isEmpty()) {
          continue;
        }
        List<Integer> words = instruction.words();
        int targetWord = -1;
        if (words.size() >= 2 && (words.get(0) & 0xFFC0) == 0x0440) {
          targetWord = words.get(1);
        } else if (words.size() >= 3 && (words.get(1) & 0xFFC0) == 0x0440) {
          targetWord = words.get(2);
        }
        if (targetWord < 0) {
          continue;
        }
        expanded++;
        int targetOffset = (targetWord & 0xFFFF) - base;
        assertTrue(
            function.labels().containsKey(targetOffset),
            function.name()
                + " expanded branch "
                + instruction.mnemonic()
                + " at "
                + Integer.toHexString(instruction.offset())
                + " targets non-label offset "
                + Integer.toHexString(targetOffset));
      }
    }
    assertTrue(expanded > 0, "expected at least one expanded long branch");
  }

  private static boolean isRelativeBranch(String mnemonic) {
    return switch (mnemonic) {
      case "JMP",
              "JEQ",
              "JNE",
              "JLT",
              "JGT",
              "JLE",
              "JHE",
              "JH",
              "JL",
              "JNC",
              "JNO",
              "JOC",
              "JOP" ->
          true;
      default -> false;
    };
  }

  private Tms9900Module generate(String source) {
    TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
    ModuleIr ir = analyzer.analyze(unit);
    ir = ConstantFolder.fold(ir);
    for (int i = 0; i < 2; i++) {
      ir = ConstantFolder.propagateConstants(ir);
      ir = ConstantFolder.fold(ir);
    }
    return generator.generate(ir);
  }

  private static Tms9900Module.NativeFunction function(Tms9900Module module, String name) {
    return module.functions().stream()
        .filter(function -> function.name().equals(name))
        .findFirst()
        .orElseThrow();
  }

  private static void assertStartsWith(
      Tms9900Module.NativeFunction function, List<List<String>> expected) {
    assertTrue(function.instructions().size() >= expected.size());
    for (int i = 0; i < expected.size(); i++) {
      assertEquals(expected.get(i), instructionShape(function.instructions().get(i)));
    }
  }

  private static void assertEndsWith(
      Tms9900Module.NativeFunction function, List<List<String>> expected) {
    assertTrue(function.instructions().size() >= expected.size());
    int start = function.instructions().size() - expected.size();
    for (int i = 0; i < expected.size(); i++) {
      assertEquals(expected.get(i), instructionShape(function.instructions().get(start + i)));
    }
  }

  private static void assertContainsSequence(
      Tms9900Module.NativeFunction function, List<List<String>> expected) {
    List<List<String>> actual =
        function.instructions().stream().map(Tms9900CodeGeneratorTest::instructionShape).toList();
    for (int start = 0; start <= actual.size() - expected.size(); start++) {
      boolean matches = true;
      for (int i = 0; i < expected.size(); i++) {
        if (!actual.get(start + i).equals(expected.get(i))) {
          matches = false;
          break;
        }
      }
      if (matches) {
        return;
      }
    }
    throw new AssertionError("Expected instruction sequence not found");
  }

  private static List<String> instruction(String mnemonic, String... operands) {
    java.util.ArrayList<String> shape = new java.util.ArrayList<>();
    shape.add(mnemonic);
    shape.addAll(List.of(operands));
    return shape;
  }

  private static List<String> instructionShape(Tms9900Module.NativeInstruction instruction) {
    java.util.ArrayList<String> shape = new java.util.ArrayList<>();
    shape.add(instruction.mnemonic());
    shape.addAll(instruction.operands());
    return shape;
  }

  @Test
  void splitsOversizedMainIntoContinuationFunctions() {
    StringBuilder sb = new StringBuilder();
    sb.append("int main(char* args) {\n");
    for (int i = 0; i < 2000; i++) {
      sb.append("  term_puts(\"x\");\n");
    }
    sb.append("  return 0;\n");
    sb.append("}\n");

    Tms9900Module module = generate(sb.toString());

    boolean hasCont = module.functions().stream().anyMatch(f -> f.name().contains("$$cont"));
    assertTrue(hasCont, "Should have continuation functions after splitting");
    assertTrue(module.banks().size() > 1, "Should span multiple banks");

    Tms9900Module.NativeFunction main = function(module, "main");
    boolean hasSplitJump =
        main.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("BL")
                        && i.operands().size() > 0
                        && i.operands().get(0).contains("$$cont"));
    assertTrue(hasSplitJump, "Head should end with BL to continuation address");
  }

  @Test
  void emitsImmediateLoadForEnumConstants() {
    // Use a non-foldable expression so enum constants survive constant propagation
    Tms9900Module module =
        generate(
            "enum Color { RED, GREEN = 10, BLUE }; "
                + "int main(int x) { int a; if (x == 0) { a = RED; } else { a = BLUE; } return GREEN + a; }");

    Tms9900Module.NativeFunction main = function(module, "main");
    // GREEN = 10 = >000A should be loaded as immediate
    boolean hasGreenLoad =
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("LI") && i.operands().get(1).equals(">000A"));
    assertTrue(hasGreenLoad, "Should load GREEN (10) as immediate >000A");

    // BLUE = 11 = >000B should be loaded as immediate (in the else branch)
    boolean hasBlueLoad =
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("LI") && i.operands().get(1).equals(">000B"));
    assertTrue(hasBlueLoad, "Should load BLUE (11) as immediate >000B");
  }

  @Test
  void emitsCruSetInstruction() {
    Tms9900Module module = generate("int main() { cru_set(7); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBO")),
        "Should emit SBO for cru_set");
  }

  @Test
  void emitsCruClearInstruction() {
    Tms9900Module module = generate("int main() { cru_clear(15); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBZ")),
        "Should emit SBZ for cru_clear");
  }

  @Test
  void emitsCruTestInstruction() {
    Tms9900Module module = generate("int main() { int x; x = cru_test(3); return x; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("TB")),
        "Should emit TB for cru_test");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("JNE")),
        "TB sets EQ when the bit is 1, so JNE must select the zero result");
    assertTrue(
        main.instructions().stream().noneMatch(i -> i.mnemonic().equals("JEQ")),
        "TB sets EQ when the bit is 1, so JEQ would invert the result");
  }

  @Test
  void emitsCruWriteInstruction() {
    Tms9900Module module = generate("int main() { cru_write(0, 8, 0xFF); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("LDCR")),
        "Should emit LDCR for cru_write");
  }

  @Test
  void emitsCruReadInstruction() {
    Tms9900Module module = generate("int main() { int x; x = cru_read(0, 8); return x; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("STCR")),
        "Should emit STCR for cru_read");
  }

  @Test
  void emitsCruWriteFullBitAddress() {
    Tms9900Module module = generate("int main() { cru_write(16, 2, 0x0100); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("LI")
                        && i.operands().get(0).equals("R12")
                        && i.operands().get(1).equals(">0020")),
        "LDCR has no displacement field, so R12 must hold the full bit address");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("LDCR")),
        "Should emit LDCR for cru_write");
  }

  @Test
  void emitsCruReadFullBitAddressAndClearsResult() {
    Tms9900Module module = generate("int main() { int x; x = cru_read(16, 2); return x; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("LI")
                        && i.operands().get(0).equals("R12")
                        && i.operands().get(1).equals(">0020")),
        "STCR has no displacement field, so R12 must hold the full bit address");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("CLR") && i.operands().get(0).equals("R1")),
        "Should clear the result before STCR so bits outside the field are zero");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("STCR")),
        "Should emit STCR for cru_read");
  }

  @Test
  void emitsCruSetRuntimeBit() {
    Tms9900Module module = generate("int main(int addr) { cru_set(addr); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOV") && i.operands().get(1).equals("R12")),
        "Should load runtime bit address into R12");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SLA")),
        "Should shift R12 left for CRU hardware");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBO")),
        "Should emit SBO for cru_set with runtime bit");
  }

  @Test
  void emitsCruClearRuntimeBit() {
    Tms9900Module module = generate("int main(int addr) { cru_clear(addr); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOV") && i.operands().get(1).equals("R12")),
        "Should load runtime bit address into R12");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SLA")),
        "Should shift R12 left for CRU hardware");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SBZ")),
        "Should emit SBZ for cru_clear with runtime bit");
  }

  @Test
  void emitsCruTestRuntimeBit() {
    Tms9900Module module = generate("int main(int addr) { return cru_test(addr); }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOV") && i.operands().get(1).equals("R12")),
        "Should load runtime bit address into R12");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SLA")),
        "Should shift R12 left for CRU hardware");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("TB")),
        "Should emit TB for cru_test with runtime bit");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("JNE")),
        "TB sets EQ when the bit is 1, so JNE must select the zero result");
  }

  @Test
  void emitsCruWriteRuntimeBit() {
    Tms9900Module module = generate("int main(int addr) { cru_write(addr, 8, 0xFF); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SLA")),
        "Should shift R12 left for CRU hardware");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("LDCR")),
        "Should emit LDCR for cru_write with runtime bit");
  }

  @Test
  void emitsCruReadRuntimeBit() {
    Tms9900Module module = generate("int main(int addr) { return cru_read(addr, 8); }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOV") && i.operands().get(1).equals("R12")),
        "Should load runtime bit address into R12");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("SLA")),
        "Should shift R12 left for CRU hardware");
    assertTrue(
        main.instructions().stream().anyMatch(i -> i.mnemonic().equals("STCR")),
        "Should emit STCR for cru_read with runtime bit");
  }

  @Test
  void emitsVdpSetAddress() {
    Tms9900Module module = generate("int main() { vdp_set_address(0x1234); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("SWPB") && i.operands().get(0).equals("R1")),
        "Should emit SWPB R1 for VDP addr LSB");
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("MOVB")
                        && i.operands().get(0).equals("R1")
                        && i.operands().get(1).equals("@>8C02")),
        "Should emit MOVB R1,@>8C02 for VDPWA write");
  }

  @Test
  void emitsVdpSetAddressWrite() {
    Tms9900Module module = generate("int main() { vdp_set_address_write(0x1234); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(
                i -> i.mnemonic().equals("ORI") && i.operands().equals(List.of("R1", ">4000"))),
        "Should emit ORI R1,>4000 for VDP write flag");
  }

  @Test
  void emitsVdpSetRegister() {
    Tms9900Module module = generate("int main() { vdp_set_register(2, 0x80); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOVB") && i.operands().get(1).equals("@>8C02")),
        "Should emit MOVB to >8C02 for VDP register set");
  }

  @Test
  void emitsVdpWriteData() {
    Tms9900Module module = generate("int main() { vdp_write_byte(0x41); return 0; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertTrue(
        main.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOVB") && i.operands().get(1).equals("@>8C00")),
        "Should emit MOVB to >8C00 for VDP data write");
  }

  @Test
  void emitsVdpReadData() {
    Tms9900Module module = generate("int main() { int x = vdp_read_byte(); return x; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main, List.of(instruction("MOVB", "@>8800", "R1"), instruction("SRL", "R1", "8")));
  }

  @Test
  void emitsVdpStatusWithPromotion() {
    Tms9900Module module = generate("int main() { int x = vdp_status() & 0x80; return x; }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main,
        List.of(
            instruction("MOVB", "@>8802", "R1"),
            instruction("SRL", "R1", "8"),
            instruction("ANDI", "R1", ">0080")));
  }

  @Test
  void bitwiseAndWithConstantEmitsAndi() {
    Tms9900Module module = generate("int f(int x) { return x & 0x10; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(
        f.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("ANDI") && i.operands().contains(">0010")),
        "x & 0x10 should emit ANDI R1,>0010");
    assertFalse(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("INV")),
        "constant & should not emit INV");
    assertFalse(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("SZC")),
        "constant & should not emit SZC");
  }

  @Test
  void bitwiseOrWithConstantEmitsOri() {
    Tms9900Module module = generate("int f(int x) { return 0x40 | x; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(
        f.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("ORI") && i.operands().contains(">0040")),
        "0x40 | x should emit ORI R1,>0040");
    assertFalse(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("SOC")),
        "constant | should not emit SOC");
  }

  @Test
  void notInConditionSkipsBooleanMaterialization() {
    // while (!(x & 1)) { x = x + 2; } — the ! should not materialize a 0/1 bool in R1.
    // Body uses +2 so the only possible LI R1,>0001 would be the ! materialization.
    Tms9900Module module = generate("int f(int x) { while (!(x & 1)) { x = x + 2; } return x; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(
        f.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("ANDI") && i.operands().contains(">0001")),
        "x & 1 should emit ANDI R1,>0001");
    assertFalse(
        f.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("LI")
                        && i.operands().size() >= 2
                        && i.operands().get(0).equals("R1")
                        && i.operands().get(1).equals(">0001")),
        "! materialization (LI R1,>0001) should not appear");
  }

  @Test
  void emitsVdpWriteBytesLoop() {
    Tms9900Module module = generate("void f(int cnt, char* src) { vdp_write_bytes(cnt, src); }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(
        f.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOVB") && i.operands().get(1).equals("@>8C00")),
        "Should emit MOVB to >8C00 for VDP data write in loop");
    assertTrue(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("JNE")),
        "Should emit JNE for write loop");
  }

  @Test
  void emitsVdpReadBytesLoop() {
    Tms9900Module module = generate("void f(int cnt, char* dst) { vdp_read_bytes(cnt, dst); }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(
        f.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("MOVB") && i.operands().get(0).equals("@>8800")),
        "Should emit MOVB @>8800 for VDP data read in loop");
    assertTrue(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("JNE")),
        "Should emit JNE for read loop");
  }

  // --- Path A emission-time optimization tests ---

  @Test
  void simpleBinaryOperandsUseR2TemporaryDirectly() {
    Tms9900Module module = generate("int f(int a, int b) { return a + b; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertContainsSequence(
        f,
        List.of(
            instruction("MOV", "R1", "R2"),
            instruction("MOV", "R5", "R1"),
            instruction("A", "R2", "R1")));
    assertDoesNotContainSequence(f, List.of(instruction("MOV", "R1", "R14")));
  }

  @Test
  void binaryLeftIntegerLiteralLoadsDirectlyToR2() {
    Tms9900Module module = generate("int f(int a) { return 42 + a; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    // Simple operands: left integer literal → LI R2 directly (no R1/R14 detour)
    assertTrue(
        f.instructions().stream()
            .anyMatch(
                i -> i.mnemonic().equals("LI") && i.operands().equals(List.of("R2", ">002A"))));
    // Right operand in R1; left already in R2; A R2,R1
    assertTrue(
        f.instructions().stream()
            .anyMatch(i -> i.mnemonic().equals("A") && i.operands().equals(List.of("R2", "R1"))));
    assertFalse(
        f.instructions().stream().anyMatch(i -> i.operands().contains("R14")),
        "simple binary should not use R14");
  }

  @Test
  void simpleMultiArgumentCallPlacesArgumentsDirectlyInRegisters() {
    Tms9900Module module =
        generate("int h(int a, int b, int c) { return a; } int main() { return h(1, 2, 3); }");
    Tms9900Module.NativeFunction main = function(module, "main");
    assertContainsSequence(
        main,
        List.of(
            instruction("LI", "R1", ">0001"),
            instruction("LI", "R2", ">0002"),
            instruction("LI", "R3", ">0003"),
            instruction("BL", "@h")));
    assertDoesNotContainSequence(
        main,
        List.of(
            instruction("DECT", "R10"),
            instruction("MOV", "R1", "*R10"),
            instruction("MOV", "*R10+", "R1")));
  }

  @Test
  void comparisonLeftRegisterVarLoadsDirectlyToR2() {
    Tms9900Module module = generate("int f(int a, int b) { if (a > b) return 1; return 0; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    // Path A loads left operand to R2 directly; copy propagation reads it from R1 (the incoming
    // register) rather than its allocated R4
    assertContainsSequence(
        f,
        List.of(
            instruction("MOV", "R1", "R2"),
            instruction("MOV", "R5", "R1"),
            instruction("C", "R1", "R2")));
    // Should NOT have push/pop pair for the left operand
    assertDoesNotContainSequence(
        f,
        List.of(
            instruction("AI", "R10", ">FFFE"),
            instruction("MOV", "R1", "*R10"),
            instruction("MOV", "R5", "R1"),
            instruction("MOV", "*R10+", "R2")));
  }

  @Test
  void comparisonWithSubscriptRightOperandReloadsLeftOperandIntoR2() {
    Tms9900Module module =
        generate("int arr[4]; int f(int a, int b) { if (b < arr[a]) return 1; return 0; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    // The subscript uses R2 as scratch, so the left operand must be popped into R2 after it
    // and immediately before the compare.
    assertContainsSequence(
        f, List.of(instruction("MOV", "*R10+", "R2"), instruction("C", "R1", "R2")));
  }

  @Test
  void printedRegisterOperandsMatchEncodedWords() {
    List<String> sources =
        List.of(
            "int arr[4]; void f(int n, int idx) { if (idx < arr[0]) { arr[n] = 1; } }",
            "int pane_top[2];"
                + " void g(int n, int idx) { if (idx < pane_top[n]) { pane_top[n] = idx; } }",
            "int h(int a, int b) { int x; int y; x = a; y = b; return x + y; }",
            "int k(int a) { int i = 0; while (i < a) { i = i + 1; } return i; }");
    for (String source : sources) {
      for (Tms9900Module.NativeFunction function : generate(source).functions()) {
        for (Tms9900Module.NativeInstruction instruction : function.instructions()) {
          assertRegisterOperandsMatchWord(function.name(), instruction);
        }
      }
    }
  }

  @Test
  void handleDereferenceInLeafCandidateSavesReturnAddress() {
    Tms9900Module module =
        generate(
            "struct S { int v; };\n"
                + "struct P { int n; handle<struct S> h; };\n"
                + "int first(struct P* p) { return p->h->v; }");
    Tms9900Module.NativeFunction f = function(module, "first");
    // The dereference calls through BL *R2, which overwrites R11, so R11 must be saved.
    assertTrue(
        f.instructions().stream()
            .anyMatch(
                i ->
                    i.mnemonic().equals("MOV")
                        && !i.operands().isEmpty()
                        && i.operands().get(0).equals("R11")),
        "function with a handle dereference should save R11 in its prologue");
    assertTrue(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("BL")),
        "handle dereference should emit a BL");
  }

  @Test
  void indexScalingByNonPowerOfTwoElementSizeUsesMultiply() {
    Tms9900Module module =
        generate(
            "struct S { char name[10]; int size; char type; char flags; };\n"
                + "struct S arr[4];\n"
                + "int f(int i) { return arr[i].size; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    assertTrue(
        f.instructions().stream().anyMatch(i -> i.mnemonic().equals("MPY")),
        "scaling a 14-byte element index should use MPY");
    long unrolledAdds =
        f.instructions().stream()
            .filter(i -> i.mnemonic().equals("A") && i.operands().equals(List.of("R8", "R1")))
            .count();
    assertTrue(unrolledAdds < 2, "scaling should not unroll into repeated adds");
  }

  @Test
  void assignmentFromRegisterVarUsesDirectMove() {
    Tms9900Module module =
        generate("int f(int a, int b) { int x; int y; x = a; y = b; return x + y; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    // The assignment y = b emits a direct MOV without an R1 detour. b arrives in R2 and is
    // copied to R7 directly.
    assertContainsSequence(f, List.of(instruction("MOV", "R2", "R7")));
  }

  @Test
  void postfixIncDecSavesDirectlyFromRegister() {
    Tms9900Module module = generate("int f(int a) { a++; return a; }");
    Tms9900Module.NativeFunction f = function(module, "f");
    // Should push R4 directly, not MOV R4,R1 then push
    assertContainsSequence(
        f,
        List.of(
            instruction("DECT", "R10"),
            instruction("MOV", "R4", "*R10"),
            instruction("INC", "R4"),
            instruction("MOV", "*R10+", "R1")));
    // Should NOT have MOV R4,R1 before the stack push
    assertDoesNotContainSequence(
        f, List.of(instruction("MOV", "R4", "R1"), instruction("DECT", "R10")));
  }

  @Test
  void switchCaseStringLiteralIsEmitted() {
    Tms9900Module module =
        generate(
            "char* f(int x) { switch (x) { case 1: return \"GRAPHICS1\"; "
                + "default: return \"?\"; } }");

    assertTrue(
        module.stringLiterals().stream().anyMatch(lit -> lit.decoded().equals("GRAPHICS1")),
        "string literal returned from a switch case should be emitted");
  }

  // --- assertion helpers ---

  /**
   * Checks that register operands printed for an instruction name the same registers as the encoded
   * word. The peephole pass rewrites words, so printed text must follow those rewrites.
   */
  private static void assertRegisterOperandsMatchWord(
      String functionName, Tms9900Module.NativeInstruction instruction) {
    List<String> operands = instruction.operands();
    int word = instruction.words().get(0);
    String where = functionName + " " + instruction.mnemonic() + " " + operands;
    boolean registerPair =
        operands.size() == 2
            && isRegisterOperand(operands.get(0))
            && isRegisterOperand(operands.get(1));
    switch (instruction.mnemonic()) {
      case "MOV", "A", "C", "S", "SOC", "SZC" -> {
        if (registerPair) {
          assertEquals(registerNumber(operands.get(0)), word & 0xF, where + " source");
          assertEquals(registerNumber(operands.get(1)), (word >> 6) & 0xF, where + " destination");
        }
      }
      case "LI", "AI", "CI", "ANDI", "ORI" -> {
        if (!operands.isEmpty() && isRegisterOperand(operands.get(0))) {
          assertEquals(registerNumber(operands.get(0)), word & 0xF, where + " register");
        }
      }
      default -> {}
    }
  }

  private static boolean isRegisterOperand(String operand) {
    return operand.matches("R\\d+");
  }

  private static int registerNumber(String operand) {
    return Integer.parseInt(operand.substring(1));
  }

  private static void assertDoesNotContainSequence(
      Tms9900Module.NativeFunction function, List<List<String>> unexpected) {
    List<List<String>> actual =
        function.instructions().stream().map(Tms9900CodeGeneratorTest::instructionShape).toList();
    for (int start = 0; start <= actual.size() - unexpected.size(); start++) {
      boolean matches = true;
      for (int i = 0; i < unexpected.size(); i++) {
        if (!actual.get(start + i).equals(unexpected.get(i))) {
          matches = false;
          break;
        }
      }
      if (matches) {
        throw new AssertionError("Unexpected instruction sequence found: " + unexpected);
      }
    }
  }
}
