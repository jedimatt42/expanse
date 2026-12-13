package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jedimatt42.expanse.CompilerPipeline;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Executes compiled code in {@link Tms9900Simulator} to check runtime results. */
class Tms9900ExecutionTest {
  private final CompilerPipeline pipeline = new CompilerPipeline();

  private Tms9900Simulator load(String source) {
    return new Tms9900Simulator(pipeline.buildNativeModule("exec.xfc", source));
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
