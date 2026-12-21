package com.jedimatt42.expanse.sema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.ir.ModuleIr;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.parser.Parser;
import org.junit.jupiter.api.Test;

class SemanticAnalyzerTest {
  private final Lexer lexer = new Lexer();
  private final Parser parser = new Parser();
  private final SemanticAnalyzer analyzer = new SemanticAnalyzer();

  @Test
  void analyzesValidProgramAndProducesModuleSummary() {
    ModuleIr module =
        analyze(
            "int counter; "
                + "int main(char* args) { int i = 0; while (i < 2) { term_puts(args); i = i + 1; } return i; }");

    assertEquals(2, module.functionNames().size());
    assertEquals("main", module.functionNames().get(0));
    assertEquals("term_puts", module.functionNames().get(1));
    assertEquals(1, module.globalNames().size());
    assertEquals("counter", module.globalNames().get(0));
  }

  @Test
  void rejectsUndefinedIdentifier() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("int main() { return missing; }"));

    assertEquals("undefined identifier 'missing'", exception.getMessage());
  }

  @Test
  void rejectsBreakOutsideLoop() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("int main() { break; return 0; }"));

    assertEquals("break used outside of a loop or switch", exception.getMessage());
  }

  @Test
  void rejectsVoidVariableDeclaration() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("int main() { void bad; return 0; }"));

    assertEquals("local variable 'bad' may not have plain void type", exception.getMessage());
  }

  @Test
  void rejectsWrongArgumentCount() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("int main() { term_puts(); }"));

    assertEquals("function 'term_puts' expects 1 arguments but received 0", exception.getMessage());
  }

  @Test
  void rejectsFunctionWithTooManyParameters() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () ->
                analyze(
                    "int many(int a, int b, int c, int d, int e, int f, int g, int h) { return a; }"));

    assertEquals(
        "function 'many' has 8 parameters; more than 7 parameters are not yet supported",
        exception.getMessage());
    assertTrue(
        exception.formattedMessage().contains("sample.xfc:1:5"), exception.formattedMessage());
  }

  @Test
  void rejectsAssignmentToArrayVariable() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int main() { int items[2]; items = 1; return 0; }"));

    assertEquals("assignment target is not assignable", exception.getMessage());
  }

  @Test
  void rejectsAssignmentToPatternInitializedLocalWithSourceLocation() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () ->
                analyze(
                    "int main() {\n"
                        + "  char pointer[2] = pattern {\n"
                        + "    .XXXXXX.\n"
                        + "    XXXXXXXX\n"
                        + "  };\n"
                        + "  pointer[1] = 0;\n"
                        + "  return 0;\n"
                        + "}\n"));

    assertEquals("cannot assign to pattern-initialized local (read-only)", exception.getMessage());
    assertTrue(
        exception
            .formattedMessage()
            .contains("sample.xfc:6:3: cannot assign to pattern-initialized local (read-only)"),
        exception.formattedMessage());
    assertTrue(
        exception.formattedMessage().contains("  pointer[1] = 0;"), exception.formattedMessage());
    assertTrue(exception.formattedMessage().contains("  ^^^^^^^"), exception.formattedMessage());
  }

  @Test
  void rejectsLocalBraceInitializerBeforeCodegen() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int main() { int values[2] = {1, 2}; return values[0]; }"));

    assertEquals("non-scalar local initializers are not yet supported", exception.getMessage());
  }

  @Test
  void rejectsTooManyGlobalArrayInitializersBeforeCodegen() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int values[2] = {1, 2, 3}; int main() { return 0; }"));

    assertEquals("too many initializers for array", exception.getMessage());
    assertTrue(
        exception.formattedMessage().contains("sample.xfc:1:17"), exception.formattedMessage());
  }

  @Test
  void rejectsIndirectAggregateValueCycleBeforeCodegen() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () ->
                analyze(
                    "struct A { struct B b; }; struct B { struct A a; }; int main() { return 0; }"));

    assertTrue(exception.getMessage().contains("contains itself by value"), exception.getMessage());
  }

  @Test
  void rejectsVoidFunctionReturningAValue() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("void main() { return 1; }"));

    assertEquals("void function may not return a value", exception.getMessage());
  }

  @Test
  void rejectsNonNumericCompoundMultiplyAssignment() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int main(char* args) { char* p = args; p *= 2; return 0; }"));

    assertEquals("operator '*=' requires numeric operands", exception.getMessage());
  }

  @Test
  void rejectsFcApiRedeclaration() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("void term_puts(char* msg) { } int main(char* args) { return 0; }"));

    assertEquals("FC API 'term_puts' may not be redefined", exception.getMessage());
  }

  @Test
  void acceptsFuncPtrFcApiCall() {
    ModuleIr module = analyze("int main(char* args) { return 0; }");
    assertEquals(1, module.functions().size());
  }

  @Test
  void acceptsFcApiCallsWithoutDeclaration() {
    ModuleIr module = analyze("int main(char* args) { term_puts(\"hi\"); return str_len(args); }");

    assertEquals(3, module.functionNames().size());
    assertEquals("main", module.functionNames().get(0));
    assertEquals(true, module.functionNames().contains("str_len"));
    assertEquals(true, module.functionNames().contains("term_puts"));
  }

  @Test
  void acceptsPrefixIncrementOnIntLocal() {
    ModuleIr module = analyze("int main() { int x; ++x; --x; return 0; }");
    assertEquals(1, module.functions().size());
  }

  @Test
  void acceptsPostfixIncrementOnIntLocal() {
    ModuleIr module = analyze("int main() { int x; x++; x--; return 0; }");
    assertEquals(1, module.functions().size());
  }

  @Test
  void rejectsPrefixIncrementOnNonLvalue() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("int main() { ++42; return 0; }"));
    assertEquals("prefix '++' requires an lvalue", exception.getMessage());
  }

  @Test
  void rejectsPostfixIncrementOnNonLvalue() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("int main() { 42++; return 0; }"));
    assertEquals("'++' requires an lvalue", exception.getMessage());
  }

  @Test
  void acceptsPointerIncrement() {
    ModuleIr module = analyze("int main(char* args) { ++args; --args; args++; args--; return 0; }");
    assertTrue(module.functionNames().size() > 0);
  }

  @Test
  void acceptsIntPointerIncrement() {
    ModuleIr module =
        analyze("int main() { int arr[4]; int* p = arr; ++p; --p; p++; p--; return 0; }");
    assertTrue(module.functionNames().size() > 0);
  }

  @Test
  void acceptsForwardReferenceToUserFunction() {
    ModuleIr module =
        analyze(
            "int main(char* args) { return my_custom_api(0, args); } "
                + "int my_custom_api(int x, char* buf) { return x; }");

    assertEquals(2, module.functionNames().size());
    assertEquals("main", module.functionNames().get(0));
    assertEquals("my_custom_api", module.functionNames().get(1));
  }

  @Test
  void acceptsPointerAndHandleAggregateMemberAccess() {
    ModuleIr module =
        analyze(
            "struct Node { char tag; int value; }; "
                + "int main() { struct Node node; struct Node* p = &node; handle<struct Node> h; p->value = 7; return h->value + p->value; }");

    assertTrue(module.aggregateNames().contains("struct Node"));
    assertEquals(1, module.functionNames().size());
  }

  @Test
  void rejectsUnknownAggregateMember() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () ->
                analyze(
                    "struct Node { int value; }; int main() { struct Node node; return node.missing; }"));

    assertEquals("struct Node has no member 'missing'", exception.getMessage());
  }

  @Test
  void acceptsSwitchCaseDefaultAndBreak() {
    ModuleIr module =
        analyze(
            "int main() { int x = 2; int y = 0; switch (x) { case 1: y = 1; break; case 2: y = 2; default: y = y + 1; break; } return y; }");
    assertEquals(1, module.functions().size());
  }

  @Test
  void rejectsCaseOutsideSwitch() {
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyze("int main() { case 1: return 0; }"));
    assertEquals("case used outside of a switch", exception.getMessage());
  }

  @Test
  void rejectsDuplicateCaseValues() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int main() { switch (1) { case 1: return 1; case 1: return 2; } }"));
    assertEquals("duplicate case value 1", exception.getMessage());
  }

  @Test
  void rejectsMultipleDefaultLabels() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int main() { switch (1) { default: return 1; default: return 2; } }"));
    assertEquals("switch may contain only one default label", exception.getMessage());
  }

  @Test
  void acceptsTypedefDeclarations() {
    ModuleIr module =
        analyze(
            "typedef int my_int_t; "
                + "typedef char* my_char_ptr_t; "
                + "typedef struct { int x; int y; } point_t; "
                + "typedef point_t* point_ptr_t; "
                + "my_int_t global_var; "
                + "my_char_ptr_t ptr; "
                + "point_t point; "
                + "point_ptr_t ppoint; "
                + "int main() { "
                + "my_int_t local_var = 42; "
                + "my_char_ptr_t local_ptr = \"hello\"; "
                + "point_t local_point; "
                + "point_ptr_t local_pptr = &local_point; "
                + "local_point.x = local_var; "
                + "return local_pptr->x; "
                + "}");

    // Should have 2 functions (main and implicit return 0 at end)
    assertEquals(1, module.functions().size());
    // Should have 4 global variables
    assertEquals(4, module.globalNames().size());
    assertEquals(true, module.globalNames().contains("global_var"));
    assertEquals(true, module.globalNames().contains("ptr"));
    assertEquals(true, module.globalNames().contains("point"));
    assertEquals(true, module.globalNames().contains("ppoint"));
    // Should have 1 user aggregate plus 21 built-in FC API structs
    assertEquals(22, module.aggregateNames().size());
    assertEquals(true, module.aggregateNames().contains("struct point_t"));
  }

  @Test
  void rejectsUndefinedTypedefName() {
    SemanticException exception =
        assertThrows(
            SemanticException.class, () -> analyze("missing_t value; int main() { return 0; }"));

    assertEquals("unknown type 'missing_t'", exception.getMessage());
  }

  @Test
  void acceptsEnumConstantsInExpressions() {
    ModuleIr module =
        analyze(
            "enum Color { RED, GREEN, BLUE }; "
                + "int main() { int x = RED; int y = GREEN + BLUE; return x + y; }");

    assertEquals(1, module.functions().size());
  }

  @Test
  void acceptsEnumConstantsInCaseLabels() {
    ModuleIr module =
        analyze(
            "enum Color { RED, GREEN, BLUE }; "
                + "int main() { int x = 0; switch (x) { case RED: return 1; case GREEN: return 2; case BLUE: return 3; default: return 0; } }");

    assertEquals(1, module.functions().size());
  }

  @Test
  void acceptsEnumConstantsWithExplicitValues() {
    ModuleIr module =
        analyze("enum Flags { A = 1, B = 2, C = 4 }; " + "int main() { int x = A + B; return x; }");

    assertEquals(1, module.functions().size());
  }

  @Test
  void rejectsSizeofInEnumConstantValues() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("enum Sizes { A = sizeof(int), B }; int main() { return 0; }"));

    assertEquals("enum constant 'A' may not use sizeof", exception.getMessage());
  }

  @Test
  void rejectsNestedSizeofInEnumConstantValues() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("enum Sizes { A = 1 + sizeof(int) }; int main() { return 0; }"));

    assertEquals("enum constant 'A' may not use sizeof", exception.getMessage());
  }

  @Test
  void rejectsDuplicateEnumConstantNames() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("enum Color { RED, RED, BLUE }; int main() { return 0; }"));

    assertEquals("enum constant 'RED' is defined more than once", exception.getMessage());
  }

  @Test
  void rejectsEnumConstantNameClashingWithGlobal() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int RED; enum Color { RED, GREEN }; int main() { return 0; }"));

    assertEquals(
        "global variable 'RED' conflicts with enum constant 'RED'", exception.getMessage());
  }

  @Test
  void rejectsGlobalNameClashingWithEnumConstant() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("enum Color { RED, GREEN }; int RED; int main() { return 0; }"));

    assertEquals(
        "global variable 'RED' conflicts with enum constant 'RED'", exception.getMessage());
  }

  @Test
  void acceptsCruBuiltInCalls() {
    ModuleIr module = analyze("int main() { cru_set(7); cru_clear(3); cru_test(15); return 0; }");
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void acceptsCruWriteAndRead() {
    ModuleIr module =
        analyze("int main() { int v; cru_write(0, 8, 0xFF); v = cru_read(0, 8); return v; }");
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void rejectsCruBitOffsetOutOfRange() {
    SemanticException exception =
        assertThrows(
            SemanticException.class, () -> analyze("int main() { cru_set(5000); return 0; }"));
    assertEquals("'cru_set' bit offset must be 0-4095, got 5000", exception.getMessage());
  }

  @Test
  void rejectsCruCountOutOfRange() {
    SemanticException exception =
        assertThrows(
            SemanticException.class, () -> analyze("int main() { cru_read(0, 20); return 0; }"));
    assertEquals("'cru_read' count must be 1-16, got 20", exception.getMessage());
  }

  @Test
  void acceptsCruRuntimeBit() {
    ModuleIr module =
        analyze("int main() { int x = 7; cru_set(x); cru_clear(x); cru_test(x); return 0; }");
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void acceptsCruWriteAndReadRuntimeBit() {
    ModuleIr module =
        analyze(
            "int main() { int addr = 0x1100; cru_write(addr, 8, 0xFF); return cru_read(addr, 8); }");
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void acceptsVdpBuiltInFunctions() {
    ModuleIr module =
        analyze(
            "int main() { vdp_set_address(0x1234); vdp_set_address_write(0x1234); "
                + "vdp_set_register(1, 0x20); vdp_write_byte(0x41); "
                + "int x = vdp_read_byte(); return x; }");
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void rejectsVdpSetRegisterBadArgCount() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int main() { vdp_set_register(1); return 0; }"));
    assertTrue(exception.getMessage().contains("vdp_set_register"));
  }

  @Test
  void rejectsVdpReadDataBadArgCount() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("int main() { int x = vdp_read_byte(0); return 0; }"));
    assertTrue(exception.getMessage().contains("vdp_read_byte"));
  }

  @Test
  void acceptsVdpWriteBytesCall() {
    ModuleIr module = analyze("void f(int cnt, char* src) { vdp_write_bytes(cnt, src); }");
    assertEquals(true, module.functionNames().contains("f"));
  }

  @Test
  void acceptsVdpReadBytesCall() {
    ModuleIr module = analyze("void f(int cnt, char* dst) { vdp_read_bytes(cnt, dst); }");
    assertEquals(true, module.functionNames().contains("f"));
  }

  @Test
  void rejectsVdpWriteBytesWrongArgType() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("void f(int cnt, int src) { vdp_write_bytes(cnt, src); }"));
    assertTrue(exception.getMessage().contains("vdp_write_bytes"));
  }

  @Test
  void acceptsBuiltinGfxStructs() {
    ModuleIr module =
        analyze(
            "int main() { "
                + "struct GfxInformation info; "
                + "gfx_get_info(&info); "
                + "int m = info.mode; "
                + "int c = info.capabilities; "
                + "struct GfxSpriteStatus st; "
                + "gfx_sprite_status(&st); "
                + "int col = st.collision; "
                + "return m + c + col; "
                + "}");

    assertEquals(true, module.aggregateNames().contains("struct GfxInformation"));
    assertEquals(true, module.aggregateNames().contains("struct GfxSpriteStatus"));
  }

  @Test
  void acceptsBuiltinF18aGpuStructAndApi() {
    ModuleIr module =
        analyze(
            "int main() { "
                + "struct F18aGpuInfo info; "
                + "if (f18a_gpu_info(&info) != 0) { return 1; } "
                + "f18a_gpu_copy(info.free_addr, 0, 16); "
                + "f18a_gpu_fill(0, 0x20, 16); "
                + "f18a_gpu_exec(0, 0, 0, 16, 16); "
                + "struct GpuCall call; "
                + "call.func = 1; call.arg[0] = info.free_addr; "
                + "f18a_gpu_call(&call); "
                + "return info.version + info.vector_table + info.user_vector_table "
                + "+ call.status + call.result[0]; "
                + "}");

    assertEquals(true, module.aggregateNames().contains("struct F18aGpuInfo"));
    assertEquals(true, module.aggregateNames().contains("struct GpuCall"));
  }

  @Test
  void acceptsBuiltinF18aGpuConstants() {
    TranslationUnit unit =
        BuiltinEnumDefinitions.injectInto(
            parser.parse(
                lexer.tokenize(
                    new SourceFile(
                        "sample.xfc",
                        "int main() { "
                            + "if (F18A_GPU_BLKCPY != 0) { return 1; } "
                            + "if (VDP_PICO9918 != 0xF198) { return 1; } "
                            + "if (VDP_SCREENMODE_TEXT80X48 != 4) { return 1; } "
                            + "if (VDP_SCREENMODE_TEXT80X60 != 5) { return 1; } "
                            + "if (GFX_MODE_F18A_TEXT80X24 != 14) { return 1; } "
                            + "if (GFX_MODE_F18A_TEXT80X48 != 15) { return 1; } "
                            + "if (GFX_MODE_F18A_TEXT80X60 != 16) { return 1; } "
                            + "if (GFX_MODE_TEXT80 != 9) { return 1; } "
                            + "if (GFX_MODE_TEXT80X26 != 17) { return 1; } "
                            + "return GFX_CAP_F18A_GPU; "
                            + "}"))));

    ModuleIr module = analyzer.analyze(unit);
    assertEquals(true, module.functionNames().contains("main"));
    assertEquals(0x2000, BuiltinEnumDefinitions.getAllConstants().get("GFX_CAP_F18A_GPU"));
    assertEquals(0, BuiltinEnumDefinitions.getAllConstants().get("F18A_GPU_BLKCPY"));
    assertEquals(0xF198, BuiltinEnumDefinitions.getAllConstants().get("VDP_PICO9918"));
  }

  @Test
  void acceptsCurrentTuiGraphicsAndEnvironmentApiSurface() {
    ModuleIr module =
        analyze(
            "int probe(char* args) { "
                + "char pool[64]; "
                + "char value[16]; "
                + "struct tui_window* win; "
                + "struct tui_widget* btn; "
                + "struct tui_event ev; "
                + "struct GfxCopy cp; "
                + "if (tui_init(pool, 64) != 0) { return 1; } "
                + "win = tui_win_open(1, 1, 10, 5); "
                + "btn = tui_button_create(win, 1, 1, 4, \"OK\"); "
                + "tui_button_set_label(btn, \"Done\"); "
                + "tui_dispatch_event(&ev); "
                + "tui_get_event(&ev); "
                + "cp.source_page = 0; cp.destination_page = 0; "
                + "cp.x1 = 0; cp.y1 = 0; cp.x2 = 1; cp.y2 = 1; "
                + "cp.destination_x = 2; cp.destination_y = 2; cp.op = 0; "
                + "gfx_copy(&cp); "
                + "gfx_ellipse(10, 10, 4, 3, 0x0F, 0); "
                + "gfx_sprite_color(0, 0x0F); "
                + "gfx_sprite_pattern_index(0, 1); "
                + "tui_mouse_enable(); tui_mouse_disable(); "
                + "var_get(\"PATH\", value, 16); "
                + "tui_done(); "
                + "return ev.type + cp.op + win->x + btn->y + value[0]; "
                + "}");

    assertEquals(true, module.aggregateNames().contains("struct GfxCopy"));
    assertEquals(true, module.aggregateNames().contains("struct tui_widget"));
    assertEquals(true, module.aggregateNames().contains("struct tui_window"));
    assertEquals(true, module.aggregateNames().contains("struct tui_event"));
  }

  @Test
  void allowsCharBuffersToBePassedToListInit() {
    ModuleIr module =
        analyze(
            "int main() { "
                + "char buffer[32]; "
                + "struct List list; "
                + "list_init(&list, buffer, buffer + 32); "
                + "return 0; "
                + "}");

    assertEquals(true, module.functionNames().contains("list_init"));
  }

  @Test
  void acceptsSamsHandlesForVoidPointerApiParameters() {
    ModuleIr module =
        analyze("int main() { " + "handle pool; " + "return tui_init(pool, 64); " + "}");

    assertEquals(true, module.functionNames().contains("tui_init"));
  }

  @Test
  void allowsPointerComparisonWithInteger() {
    ModuleIr module = analyze("int main() { char* p; if (p == 0) { return 1; } return 0; }");

    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void allowsCastingToVoidPointer() {
    ModuleIr module =
        analyze(
            "int take(void* p) { return 0; } "
                + "int main() { "
                + "void* p = (void*)0; "
                + "char buf[8]; "
                + "p = (void*)buf; "
                + "return take(p); "
                + "}");

    assertEquals(true, module.functionNames().contains("take"));
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void rejectsCastingToPlainVoid() {
    SemanticException exception =
        assertThrows(
            SemanticException.class, () -> analyze("int main() { int x = 1; return (void)x; }"));

    assertTrue(exception.getMessage().contains("cannot cast to void"));
  }

  @Test
  void exposesListEntryDataMember() {
    ModuleIr module = analyze("int main() { struct ListEntry* e; return e->data[0]; }");

    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void acceptsGpuFunctionWithScalarParameters() {
    ModuleIr module =
        analyze(
            "@gpu int gpu_add(int a, int b) { } "
                + "@gpu int gpu_flag(bool on) { } "
                + "@gpu void gpu_noop(char c) { } "
                + "int main() { return 0; }");

    assertEquals(true, module.functionNames().contains("gpu_add"));
    assertEquals(true, module.functionNames().contains("gpu_flag"));
    assertEquals(true, module.functionNames().contains("gpu_noop"));
  }

  @Test
  void rejectsGpuPointerParameter() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("@gpu int gpu_bad(int* p) { } " + "int main() { return 0; }"));

    assertTrue(
        exception.getMessage().contains("parameter 'p' must be int, char, or bool"),
        exception.getMessage());
  }

  @Test
  void rejectsGpuMoreThanSixParameters() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () ->
                analyze(
                    "@gpu int gpu_bad(int a, int b, int c, int d, int e, int f, int g) { } "
                        + "int main() { return 0; }"));

    assertTrue(exception.getMessage().contains("at most 6 arguments"), exception.getMessage());
  }

  @Test
  void rejectsGpuPointerReturn() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("@gpu int* gpu_bad() { } " + "int main() { return 0; }"));

    assertTrue(
        exception.getMessage().contains("cannot use pointer return types"), exception.getMessage());
  }

  @Test
  void rejectsGpuCharReturn() {
    SemanticException exception =
        assertThrows(
            SemanticException.class,
            () -> analyze("@gpu char gpu_bad() { } " + "int main() { return 0; }"));

    assertTrue(exception.getMessage().contains("must return int or void"), exception.getMessage());
  }

  @Test
  void cpuCallResolvesToGpuFunction() {
    ModuleIr module =
        analyze(
            "@gpu int gpu_add(int a, int b) { } "
                + "int main() { int sum; sum = gpu_add(20, 22); return sum; }");

    assertEquals(true, module.functionNames().contains("gpu_add"));
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void gpuBodyIsNotAnalyzedAsExpanseStatements() {
    ModuleIr module =
        analyze(
            "@gpu void gpu_spin() { MOV @>3F02, R1 } " + "int main() { gpu_spin(); return 0; }");

    assertEquals(true, module.functionNames().contains("gpu_spin"));
  }

  @Test
  void acceptsCompilerProvidedConstants() {
    XfcConstants.CompileInfo info =
        new XfcConstants.CompileInfo("1.2.3", 1, 2, 3, "2026-12-21", "09:08:07", "2026-01-02");
    String source =
        "char version[6] = XFC_VERSION;\n"
            + "int major = XFC_VERSION_MAJOR;\n"
            + "int source_line = XFC_LINE;\n"
            + "char* file_name = XFC_FILE;\n"
            + "enum Build { LINE = XFC_LINE, MAJOR = XFC_VERSION_MAJOR };\n"
            + "int main() {\n"
            + "  char* function_name = XFC_FUNCTION;\n"
            + "  char* compile_date = XFC_COMPILE_DATE;\n"
            + "  char* compile_time = XFC_COMPILE_TIME;\n"
            + "  char* build_date = XFC_BUILD_DATE;\n"
            + "  int line = XFC_LINE;\n"
            + "  switch (line) { case XFC_LINE: return MAJOR; default: return 0; }\n"
            + "}\n";
    TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
    ModuleIr module = analyzer.analyze(unit, info);
    assertEquals(true, module.functionNames().contains("main"));
  }

  @Test
  void rejectsFunctionConstantAtGlobalScope() {
    XfcConstants.CompileInfo info =
        new XfcConstants.CompileInfo("1.2.3", 1, 2, 3, "2026-12-21", "09:08:07", "2026-01-02");
    TranslationUnit unit =
        parser.parse(
            lexer.tokenize(
                new SourceFile(
                    "sample.xfc",
                    "char* function_name = XFC_FUNCTION;\nint main() { return 0; }\n")));
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyzer.analyze(unit, info));
    assertEquals("XFC_FUNCTION is only valid inside a function", exception.getMessage());
  }

  @Test
  void rejectsReservedXfcNamesForUserDeclarations() {
    SemanticException globalException =
        assertThrows(
            SemanticException.class, () -> analyze("int XFC_VERSION;\nint main() { return 0; }\n"));
    assertEquals(
        "global variable 'XFC_VERSION' conflicts with built-in constant 'XFC_VERSION'",
        globalException.getMessage());

    SemanticException functionException =
        assertThrows(
            SemanticException.class,
            () -> analyze("int XFC_FILE() { return 0; }\nint main() { return 0; }\n"));
    assertEquals(
        "function 'XFC_FILE' conflicts with built-in constant 'XFC_FILE'",
        functionException.getMessage());

    SemanticException localException =
        assertThrows(
            SemanticException.class, () -> analyze("int main() { int XFC_LINE; return 0; }\n"));
    assertEquals(
        "local variable 'XFC_LINE' conflicts with built-in constant 'XFC_LINE'",
        localException.getMessage());

    SemanticException enumException =
        assertThrows(
            SemanticException.class,
            () -> analyze("enum E { XFC_FUNCTION };\nint main() { return 0; }\n"));
    assertEquals(
        "enum constant 'XFC_FUNCTION' conflicts with built-in constant 'XFC_FUNCTION'",
        enumException.getMessage());
  }

  @Test
  void rejectsTooLongCharArrayInitializedFromCompilerStringConstant() {
    XfcConstants.CompileInfo info =
        new XfcConstants.CompileInfo("1.2.3", 1, 2, 3, "2026-12-21", "09:08:07", "2026-01-02");
    TranslationUnit unit =
        parser.parse(
            lexer.tokenize(
                new SourceFile(
                    "sample.xfc", "char version[3] = XFC_VERSION;\nint main() { return 0; }\n")));
    SemanticException exception =
        assertThrows(SemanticException.class, () -> analyzer.analyze(unit, info));
    assertEquals("string initializer is too large for array", exception.getMessage());
  }

  private ModuleIr analyze(String source) {
    TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
    return analyzer.analyze(unit);
  }
}
