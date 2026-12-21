package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jedimatt42.expanse.CompilerPipeline;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.sema.XfcConstants;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Executes compiled code in {@link Tms9900Simulator} to check runtime results. */
class Tms9900ExecutionTest {
  private final CompilerPipeline pipeline = new CompilerPipeline();

  private Tms9900Simulator load(String source) {
    return new Tms9900Simulator(pipeline.buildNativeModule("exec.xfc", source));
  }

  @Test
  void compilerProvidedLineAndVersionConstantsRun() {
    XfcConstants.CompileInfo info =
        new XfcConstants.CompileInfo("2.3.4", 2, 3, 4, "2026-12-21", "09:08:07", "2026-01-02");
    String source =
        "int main() {\n"
            + "  return XFC_LINE * 1000 + XFC_VERSION_MAJOR * 100"
            + " + XFC_VERSION_MINOR * 10 + XFC_VERSION_PATCH;\n"
            + "}\n";
    Tms9900Module module =
        pipeline.buildNativeModule(List.of(new SourceFile("exec.xfc", source)), info);
    Tms9900Simulator sim = new Tms9900Simulator(module);
    assertEquals(2000 + 234, sim.call("main"));
  }

  @Test
  void simulatorRunsArithmeticAndReturnsResult() {
    Tms9900Simulator sim = load("int add(int a, int b) { return a + b; }");
    assertEquals(5, sim.call("add", 2, 3));
  }

  @Test
  void simulatorTakesComparisonBranches() {
    Tms9900Simulator sim =
        load(
            "int lt(int a, int b) { if (a < b) return 1; return 0; }"
                + "int eqv(int a, int b) { if (a == b) return 1; return 0; }");
    assertEquals(1, sim.call("lt", 1, 2));
    assertEquals(0, sim.call("lt", 2, 1));
    assertEquals(0, sim.call("lt", 2, 2));
    assertEquals(1, sim.call("eqv", 7, 7));
    assertEquals(0, sim.call("eqv", 7, 8));
  }

  @Test
  void comparisonWithArrayElementRightOperandKeepsLeftParameter() {
    Tms9900Simulator sim =
        load(
            "int arr[4];\n"
                + "int hits;\n"
                + "void check(int n, int idx) {\n"
                + "    if (idx < arr[0]) {\n"
                + "        hits = hits + 1;\n"
                + "    }\n"
                + "}\n");
    sim.writeGlobal("arr", 0, 1);
    sim.call("check", 0, 1);
    assertEquals(0, sim.readGlobal("hits", 0), "1 < 1 is false");
    sim.call("check", 0, 0);
    assertEquals(1, sim.readGlobal("hits", 0), "0 < 1 is true");
  }

  @Test
  void comparisonWithVariableSubscriptRightOperandKeepsLeftParameter() {
    Tms9900Simulator sim =
        load(
            "int pane_top[2];\n"
                + "int hits;\n"
                + "void check(int n, int idx) {\n"
                + "    if (idx < pane_top[n]) {\n"
                + "        hits = hits + 1;\n"
                + "    }\n"
                + "}\n");
    sim.writeGlobal("pane_top", 1, 5);
    sim.call("check", 0, 1);
    assertEquals(0, sim.readGlobal("hits", 0), "1 < pane_top[0] (0) is false");
    sim.call("check", 1, 1);
    assertEquals(1, sim.readGlobal("hits", 0), "1 < pane_top[1] (5) is true");
  }

  @Test
  void secondParameterFirstUsedAfterSubscriptIsReadFromItsArgumentRegister() {
    Tms9900Simulator sim =
        load(
            "int pane_top[2];\n"
                + "void late_use(int n, int idx) {\n"
                + "    if (idx < pane_top[n]) {\n"
                + "        pane_top[n] = idx;\n"
                + "    }\n"
                + "}\n");
    sim.writeGlobal("pane_top", 0, 5);
    sim.call("late_use", 0, 1);
    assertEquals(1, sim.readGlobal("pane_top", 0), "1 < 5, so pane_top[0] becomes idx");
    sim.call("late_use", 0, 7);
    assertEquals(1, sim.readGlobal("pane_top", 0), "7 < 1 is false, so pane_top[0] is kept");
  }

  @Test
  void secondParameterUsedInBodyAfterConstantComparisonIsKeptInItsRegister() {
    Tms9900Simulator sim =
        load(
            "int saved;\n"
                + "void g(int n, int idx) {\n"
                + "    if (idx < 4) {\n"
                + "        saved = idx;\n"
                + "    }\n"
                + "}\n");
    sim.call("g", 0, 2);
    assertEquals(2, sim.readGlobal("saved", 0));
  }

  @Test
  void loopGuardComparesLoopIndexAfterStructFieldRead() {
    Tms9900Simulator sim =
        load(
            "struct Pane { int count; int total; int avail; char path[96]; };\n"
                + "struct Pane panes[2];\n"
                + "int pane_top[2];\n"
                + "int drawn;\n"
                + "void draw_rows(int n) {\n"
                + "    int idx;\n"
                + "    int r;\n"
                + "    int cnt;\n"
                + "    cnt = panes[n].count;\n"
                + "    r = 0;\n"
                + "    while (r < cnt) {\n"
                + "        idx = pane_top[n] + r;\n"
                + "        if (idx >= panes[n].count) {\n"
                + "            break;\n"
                + "        }\n"
                + "        drawn = drawn + 1;\n"
                + "        r = r + 1;\n"
                + "    }\n"
                + "}\n");
    // panes[0].count is the first word of the first element.
    sim.writeGlobal("panes", 0, 16);
    sim.call("draw_rows", 0);
    assertEquals(16, sim.readGlobal("drawn", 0), "pane_top 0: every row index is below 16");
    sim.writeGlobal("pane_top", 0, 20);
    sim.call("draw_rows", 0);
    assertEquals(16, sim.readGlobal("drawn", 0), "pane_top 20: every row index is past 16");
  }

  @Test
  void inclusiveBreakGuardStopsOnEqualityCase() {
    String loop =
        "int list_h;\n"
            + "int limit;\n"
            + "int drawn;\n"
            + "void g(int n) {\n"
            + "    int r;\n"
            + "    r = 0;\n"
            + "    while (r < list_h) {\n"
            + "        GUARD\n"
            + "        drawn = drawn + 1;\n"
            + "        r = r + 1;\n"
            + "    }\n"
            + "}\n";
    List<String> guards =
        List.of(
            "if (r == 16) { break; }",
            "if (r > 15) { break; }",
            "if (r >= 16) { break; }",
            "if (r >= limit) { break; }",
            "if (limit <= r) { break; }");
    for (String guard : guards) {
      Tms9900Simulator sim = load(loop.replace("GUARD", guard));
      sim.writeGlobal("list_h", 0, 20);
      sim.writeGlobal("limit", 0, 16);
      sim.call("g", 0);
      assertEquals(16, sim.readGlobal("drawn", 0), guard);
    }
  }

  @Test
  void leafFunctionWithHandleDereferenceReturnsToCaller() {
    Tms9900Simulator sim =
        load(
            "struct FileEntry {\n"
                + "    char name[10];\n"
                + "    int size;\n"
                + "    char type;\n"
                + "    char flags;\n"
                + "};\n"
                + "struct FileSeg {\n"
                + "    int count;\n"
                + "    struct FileEntry entries[16];\n"
                + "};\n"
                + "struct Pane {\n"
                + "    int count;\n"
                + "    int used;\n"
                + "    handle<struct FileSeg> segs[4];\n"
                + "};\n"
                + "struct Pane panes[2];\n"
                + "struct FileSeg seg;\n"
                + "struct FileEntry* entry_at(struct Pane* p, int idx) {\n"
                + "    return &p->segs[idx >> 8]->entries[idx & 255];\n"
                + "}\n");
    // The handle in segs[0] is the address of seg; the stand-in dereference is the identity.
    sim.writeGlobal("panes", 2, sim.globalAddress("seg"));
    int entrySize = 14;
    int expected = sim.globalAddress("seg") + 2 + 3 * entrySize;
    assertEquals(expected, sim.call("entry_at", sim.globalAddress("panes"), 3));
  }

  @Test
  void multiplyGivesTwoComplementLowWord() {
    Tms9900Simulator sim = load("int mul(int a, int b) { return a * b; }");
    assertEquals(-21 & 0xFFFF, sim.call("mul", -3, 7));
    assertEquals(60000 & 0xFFFF, sim.call("mul", 300, 200));
    assertEquals(-6 & 0xFFFF, sim.call("mul", -2, 3));
  }

  @Test
  void fourRegisterParametersKeepTheirArguments() {
    Tms9900Simulator sim =
        load("int f(int a, int b, int c, int d) { return a * 1000 + b * 100 + c * 10 + d; }");
    assertEquals(1234, sim.call("f", 1, 2, 3, 4));
  }

  @Test
  void fourRegisterParametersKeepTheirArgumentsWithFrame() {
    Tms9900Simulator sim =
        load(
            "int f(int a, int b, int c, int d) {\n"
                + "    int x;\n"
                + "    x = a * 1000 + b * 100 + c * 10 + d;\n"
                + "    return x;\n"
                + "}\n");
    assertEquals(1234, sim.call("f", 1, 2, 3, 4));
  }

  @Test
  void multiplyDoesNotClobberFifthRegisterVariable() {
    Tms9900Simulator sim =
        load("int f(int a, int b, int c, int d, int e) { return a * b + e + (c - c) + (d - d); }");
    assertEquals(17, sim.call("f", 3, 4, 9, 9, 5));
  }

  @Test
  void variableShiftUsesValueAndCount() {
    Tms9900Simulator sim =
        load(
            "int shl(int a, int b) { return a << b; }"
                + "int shr(int a, int b) { return a >> b; }");
    assertEquals(8, sim.call("shl", 1, 3));
    assertEquals(12, sim.call("shl", 3, 2));
    assertEquals(-4 & 0xFFFF, sim.call("shr", -8, 1));
  }

  @Test
  void compoundAssignmentToRegisterVariableUpdatesIt() {
    Tms9900Simulator sim = load("int f(int a, int b) { a += b; a -= 1; a *= 2; return a; }");
    assertEquals(6, sim.call("f", 1, 3));
  }

  @Test
  void compoundAssignmentToFrameLocalInNonLeafFunctionUpdatesIt() {
    Tms9900Simulator sim =
        load(
            "int two() { return 2; }"
                + "int f(int a) { int x; x = a; x += two(); x <<= 2; return x; }");
    assertEquals(12, sim.call("f", 1));
  }

  @Test
  void compoundShiftOnGlobalUsesValueAndCount() {
    Tms9900Simulator sim =
        load("int gv; void shl(int n) { gv <<= n; } void shr(int n) { gv >>= n; }");
    sim.writeGlobal("gv", 0, 1);
    sim.call("shl", 3);
    assertEquals(8, sim.readGlobal("gv", 0));
    sim.writeGlobal("gv", 0, -8);
    sim.call("shr", 1);
    assertEquals(-4 & 0xFFFF, sim.readGlobal("gv", 0));
  }

  @Test
  void compoundShiftOnRegisterVariableDoesNotClobberFifthRegisterVariable() {
    Tms9900Simulator sim =
        load(
            "int f(int a, int b, int c, int d, int e) { a <<= b; return a + e + (c - c) + (d - d); }");
    assertEquals(13, sim.call("f", 1, 3, 9, 9, 5));
  }

  @Test
  void variableShiftDoesNotClobberFifthRegisterVariable() {
    Tms9900Simulator sim =
        load(
            "int f(int a, int b, int c, int d, int e) { return (a << b) + e + (c - c) + (d - d); }");
    assertEquals(13, sim.call("f", 1, 3, 9, 9, 5));
  }

  @Test
  void comparisonWithStructFieldRightOperandKeepsLeftParameter() {
    Tms9900Simulator sim =
        load(
            "struct Pane { int count; int total; };\n"
                + "struct Pane panes[2];\n"
                + "int hits;\n"
                + "void check(int n, int idx) {\n"
                + "    if (idx < panes[n].count) {\n"
                + "        hits = hits + 1;\n"
                + "    }\n"
                + "}\n");
    // struct Pane is two words, so panes[1].count is word 2 of the panes array.
    sim.writeGlobal("panes", 2, 5);
    sim.call("check", 0, 1);
    assertEquals(0, sim.readGlobal("hits", 0), "1 < panes[0].count (0) is false");
    sim.call("check", 1, 1);
    assertEquals(1, sim.readGlobal("hits", 0), "1 < panes[1].count (5) is true");
  }
}
