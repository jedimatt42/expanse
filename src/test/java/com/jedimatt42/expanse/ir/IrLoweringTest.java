package com.jedimatt42.expanse.ir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.ast.AggregateKind;
import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.parser.Parser;
import com.jedimatt42.expanse.sema.SemanticAnalyzer;
import com.jedimatt42.expanse.sema.XfcConstants;
import org.junit.jupiter.api.Test;

class IrLoweringTest {
  private final Lexer lexer = new Lexer();
  private final Parser parser = new Parser();
  private final SemanticAnalyzer analyzer = new SemanticAnalyzer();

  @Test
  void lowersGlobalsFunctionsAndLocalReferences() {
    ModuleIr module =
        analyze(
            "int counter = 1; " + "int main(char* args) { int total = counter; return total; }");

    assertEquals(1, module.globals().size());
    ModuleIr.GlobalIr global = module.globals().get(0);
    assertEquals("counter", global.name());
    assertEquals("int", global.type().name());
    assertFalse(global.external());
    ModuleIr.ExpressionInitializerIr globalInitializer =
        assertInstanceOf(ModuleIr.ExpressionInitializerIr.class, global.initializer());
    ModuleIr.IntegerLiteralIr literal =
        assertInstanceOf(ModuleIr.IntegerLiteralIr.class, globalInitializer.expression());
    assertEquals("1", literal.lexeme());

    ModuleIr.FunctionIr main = module.functions().get(0);
    assertEquals("main", main.name());
    assertFalse(main.external());
    assertNotNull(main.body());
    assertEquals(1, main.parameters().size());
    assertEquals(1, main.locals().size());
    assertEquals("total", main.locals().get(0).name());

    ModuleIr.VariableDeclarationStatementIr declaration =
        assertInstanceOf(
            ModuleIr.VariableDeclarationStatementIr.class, main.body().statements().get(0));
    ModuleIr.ExpressionInitializerIr initializer =
        assertInstanceOf(
            ModuleIr.ExpressionInitializerIr.class,
            declaration.declarations().get(0).initializer());
    ModuleIr.ReferenceIr counterRef =
        assertInstanceOf(ModuleIr.ReferenceIr.class, initializer.expression());
    assertEquals(ModuleIr.ReferenceKind.GLOBAL, counterRef.kind());
    assertEquals("counter", counterRef.name());

    ModuleIr.ReturnIr returnIr =
        assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(1));
    ModuleIr.ReferenceIr totalRef =
        assertInstanceOf(ModuleIr.ReferenceIr.class, returnIr.expression());
    assertEquals(ModuleIr.ReferenceKind.LOCAL, totalRef.kind());
    assertEquals("total", totalRef.name());
  }

  @Test
  void lowersForLoopsCallsAndIndexExpressions() {
    ModuleIr module =
        analyze(
            "int foo(int value) { return value; } "
                + "int main() { int a[4]; for (int i = 0; i < 4; i = i + 1) foo(a[i]); return 0; }");

    ModuleIr.FunctionIr main = module.functions().get(1);
    assertEquals(2, main.locals().size());
    assertEquals("a", main.locals().get(0).name());
    assertEquals("i", main.locals().get(1).name());

    ModuleIr.ForIr forIr = assertInstanceOf(ModuleIr.ForIr.class, main.body().statements().get(1));
    ModuleIr.VariableDeclarationForInitializerIr initializer =
        assertInstanceOf(ModuleIr.VariableDeclarationForInitializerIr.class, forIr.initializer());
    assertEquals("i", initializer.declarations().get(0).name());

    ModuleIr.BinaryIr condition = assertInstanceOf(ModuleIr.BinaryIr.class, forIr.condition());
    assertEquals("<", condition.operator());

    ModuleIr.AssignmentIr update = assertInstanceOf(ModuleIr.AssignmentIr.class, forIr.update());
    assertEquals("=", update.operator());

    ModuleIr.ExpressionStatementIr body =
        assertInstanceOf(ModuleIr.ExpressionStatementIr.class, forIr.body());
    ModuleIr.CallIr call = assertInstanceOf(ModuleIr.CallIr.class, body.expression());
    assertEquals("foo", call.functionName());
    ModuleIr.IndexIr index = assertInstanceOf(ModuleIr.IndexIr.class, call.arguments().get(0));
    ModuleIr.ReferenceIr arrayRef = assertInstanceOf(ModuleIr.ReferenceIr.class, index.target());
    ModuleIr.ReferenceIr indexRef = assertInstanceOf(ModuleIr.ReferenceIr.class, index.index());
    assertEquals(ModuleIr.ReferenceKind.LOCAL, arrayRef.kind());
    assertEquals("a", arrayRef.name());
    assertEquals(ModuleIr.ReferenceKind.LOCAL, indexRef.kind());
    assertEquals("i", indexRef.name());
  }

  @Test
  void lowersPrefixIncrementToUnaryIr() {
    ModuleIr module = analyze("int main() { int x; ++x; return x; }");
    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.ExpressionStatementIr stmt =
        assertInstanceOf(ModuleIr.ExpressionStatementIr.class, main.body().statements().get(1));
    ModuleIr.UnaryIr inc = assertInstanceOf(ModuleIr.UnaryIr.class, stmt.expression());
    assertEquals("++", inc.operator());
  }

  @Test
  void lowersPostfixIncrementToPostfixIr() {
    ModuleIr module = analyze("int main() { int x; x++; return x; }");
    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.ExpressionStatementIr stmt =
        assertInstanceOf(ModuleIr.ExpressionStatementIr.class, main.body().statements().get(1));
    ModuleIr.PostfixIr inc = assertInstanceOf(ModuleIr.PostfixIr.class, stmt.expression());
    assertEquals("++", inc.operator());
  }

  @Test
  void decaysArrayParametersToPointersInIr() {
    ModuleIr module = analyze("int sum(int items[4]) { return items[0]; }");

    ModuleIr.FunctionIr sum = module.functions().get(0);
    assertEquals(1, sum.parameters().size());
    assertEquals("items", sum.parameters().get(0).name());
    assertEquals(1, sum.parameters().get(0).type().pointerDepth());
    assertTrue(sum.parameters().get(0).type().arrayLengths().isEmpty());
  }

  @Test
  void lowersAggregateDefinitionsAndMemberAccess() {
    ModuleIr module =
        analyze(
            "struct Node { char tag; int value; }; "
                + "int main() { struct Node node; struct Node* p = &node; return p->value; }");

    assertTrue(module.aggregateNames().contains("struct Node"));
    ModuleIr.AggregateTypeIr aggregate = module.aggregates().get(0);
    assertEquals("Node", aggregate.name());
    assertEquals(2, aggregate.members().size());
    assertEquals("value", aggregate.members().get(1).name());

    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.ReturnIr returnIr =
        assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
    ModuleIr.MemberAccessIr memberAccess =
        assertInstanceOf(ModuleIr.MemberAccessIr.class, returnIr.expression());
    assertEquals("value", memberAccess.member());
    ModuleIr.UnaryIr deref = assertInstanceOf(ModuleIr.UnaryIr.class, memberAccess.target());
    assertEquals("*", deref.operator());
  }

  @Test
  void lowersSwitchCaseAndDefault() {
    ModuleIr module =
        analyze(
            "int main() { int x = 1; int y = 0; switch (x) { case 1: y = 1; break; default: y = 2; } return y; }");

    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.SwitchIr switchIr =
        assertInstanceOf(ModuleIr.SwitchIr.class, main.body().statements().get(2));
    ModuleIr.BlockIr body = assertInstanceOf(ModuleIr.BlockIr.class, switchIr.body());
    ModuleIr.CaseIr caseIr = assertInstanceOf(ModuleIr.CaseIr.class, body.statements().get(0));
    assertEquals(1, caseIr.value());
    ModuleIr.DefaultIr defaultIr =
        assertInstanceOf(ModuleIr.DefaultIr.class, body.statements().get(2));
    assertInstanceOf(ModuleIr.ExpressionStatementIr.class, defaultIr.statement());
  }

  @Test
  void resolvesTypedefsInIrTypes() {
    ModuleIr module =
        analyze(
            "typedef struct { int x; int y; } point_t; "
                + "typedef point_t* point_ptr_t; "
                + "point_ptr_t global_point; "
                + "int main() { point_t local_point; point_ptr_t p = &local_point; return p->x; }");

    assertTrue(module.aggregateNames().contains("struct point_t"));
    assertEquals("point_t", module.globals().get(0).type().name());
    assertEquals(AggregateKind.STRUCT, module.globals().get(0).type().aggregateKind());
    assertEquals(1, module.globals().get(0).type().pointerDepth());

    ModuleIr.FunctionIr main = module.functions().get(0);
    assertEquals("point_t", main.locals().get(0).type().name());
    assertEquals(AggregateKind.STRUCT, main.locals().get(0).type().aggregateKind());
    assertEquals(0, main.locals().get(0).type().pointerDepth());
    assertEquals(1, main.locals().get(1).type().pointerDepth());
  }

  @Test
  void lowersEnumConstantsToIntegerLiterals() {
    ModuleIr module =
        analyze(
            "enum Color { RED, GREEN = 5, BLUE }; "
                + "int main() { int x = RED; int y = GREEN; int z = BLUE; return x + y + z; }");

    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.VariableDeclarationStatementIr declX =
        assertInstanceOf(
            ModuleIr.VariableDeclarationStatementIr.class, main.body().statements().get(0));
    ModuleIr.ExpressionInitializerIr initX =
        assertInstanceOf(
            ModuleIr.ExpressionInitializerIr.class, declX.declarations().get(0).initializer());
    ModuleIr.IntegerLiteralIr redLit =
        assertInstanceOf(ModuleIr.IntegerLiteralIr.class, initX.expression());
    assertEquals("0", redLit.lexeme());

    ModuleIr.VariableDeclarationStatementIr declY =
        assertInstanceOf(
            ModuleIr.VariableDeclarationStatementIr.class, main.body().statements().get(1));
    ModuleIr.ExpressionInitializerIr initY =
        assertInstanceOf(
            ModuleIr.ExpressionInitializerIr.class, declY.declarations().get(0).initializer());
    ModuleIr.IntegerLiteralIr greenLit =
        assertInstanceOf(ModuleIr.IntegerLiteralIr.class, initY.expression());
    assertEquals("5", greenLit.lexeme());

    ModuleIr.VariableDeclarationStatementIr declZ =
        assertInstanceOf(
            ModuleIr.VariableDeclarationStatementIr.class, main.body().statements().get(2));
    ModuleIr.ExpressionInitializerIr initZ =
        assertInstanceOf(
            ModuleIr.ExpressionInitializerIr.class, declZ.declarations().get(0).initializer());
    ModuleIr.IntegerLiteralIr blueLit =
        assertInstanceOf(ModuleIr.IntegerLiteralIr.class, initZ.expression());
    assertEquals("6", blueLit.lexeme());
  }

  @Test
  void lowersEnumConstantsInCaseLabels() {
    ModuleIr module =
        analyze(
            "enum Color { RED, GREEN, BLUE }; "
                + "int main() { int x = 0; switch (x) { case RED: return 1; case GREEN: return 2; default: return 0; } }");

    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.SwitchIr switchIr =
        assertInstanceOf(ModuleIr.SwitchIr.class, main.body().statements().get(1));
    ModuleIr.BlockIr body = assertInstanceOf(ModuleIr.BlockIr.class, switchIr.body());
    ModuleIr.CaseIr caseRed = assertInstanceOf(ModuleIr.CaseIr.class, body.statements().get(0));
    assertEquals(0, caseRed.value());
    ModuleIr.CaseIr caseGreen = assertInstanceOf(ModuleIr.CaseIr.class, body.statements().get(1));
    assertEquals(1, caseGreen.value());
  }

  @Test
  void lowersCompilerProvidedConstantsToLiterals() {
    XfcConstants.CompileInfo info =
        new XfcConstants.CompileInfo("1.2.3", 1, 2, 3, "2026-12-21", "09:08:07", "2026-01-02");
    String source =
        "char version[6] = XFC_VERSION;\n"
            + "int major = XFC_VERSION_MAJOR;\n"
            + "int build_line = XFC_LINE;\n"
            + "int main() {\n"
            + "  char* file_name = XFC_FILE;\n"
            + "  char* function_name = XFC_FUNCTION;\n"
            + "  char* compile_date = XFC_COMPILE_DATE;\n"
            + "  char* compile_time = XFC_COMPILE_TIME;\n"
            + "  char* build_date = XFC_BUILD_DATE;\n"
            + "  int line = XFC_LINE;\n"
            + "  return line;\n"
            + "}\n";
    TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
    ModuleIr module = analyzer.analyze(unit, info);

    assertEquals(3, module.globals().size());
    assertEquals("\"1.2.3\"", stringInitializer(module.globals().get(0).initializer()));
    assertEquals("1", integerInitializer(module.globals().get(1).initializer()));
    assertEquals("3", integerInitializer(module.globals().get(2).initializer()));

    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.BlockIr body = main.body();
    assertEquals("\"sample.xfc\"", localInitializer(body, 0));
    assertEquals("\"main\"", localInitializer(body, 1));
    assertEquals("\"2026-12-21\"", localInitializer(body, 2));
    assertEquals("\"09:08:07\"", localInitializer(body, 3));
    assertEquals("\"2026-01-02\"", localInitializer(body, 4));
    assertEquals("10", localInitializer(body, 5));
  }

  @Test
  void lowersCompilerLineConstantInCaseLabel() {
    XfcConstants.CompileInfo info =
        new XfcConstants.CompileInfo("1.2.3", 1, 2, 3, "2026-12-21", "09:08:07", "2026-01-02");
    String source =
        "int main() {\n"
            + "  int x = 0;\n"
            + "  switch (x) { case XFC_LINE: return 1; default: return 0; }\n"
            + "}\n";
    TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
    ModuleIr module = analyzer.analyze(unit, info);

    ModuleIr.FunctionIr main = module.functions().get(0);
    ModuleIr.SwitchIr switchIr =
        assertInstanceOf(ModuleIr.SwitchIr.class, main.body().statements().get(1));
    ModuleIr.BlockIr switchBody = assertInstanceOf(ModuleIr.BlockIr.class, switchIr.body());
    ModuleIr.CaseIr caseIr =
        assertInstanceOf(ModuleIr.CaseIr.class, switchBody.statements().get(0));
    assertEquals(3, caseIr.value());
  }

  private String stringInitializer(ModuleIr.InitializerIr initializer) {
    ModuleIr.ExpressionInitializerIr expressionInitializer =
        assertInstanceOf(ModuleIr.ExpressionInitializerIr.class, initializer);
    ModuleIr.StringLiteralIr literal =
        assertInstanceOf(ModuleIr.StringLiteralIr.class, expressionInitializer.expression());
    return literal.lexeme();
  }

  private String integerInitializer(ModuleIr.InitializerIr initializer) {
    ModuleIr.ExpressionInitializerIr expressionInitializer =
        assertInstanceOf(ModuleIr.ExpressionInitializerIr.class, initializer);
    ModuleIr.IntegerLiteralIr literal =
        assertInstanceOf(ModuleIr.IntegerLiteralIr.class, expressionInitializer.expression());
    return literal.lexeme();
  }

  private String localInitializer(ModuleIr.BlockIr body, int statementIndex) {
    ModuleIr.VariableDeclarationStatementIr declaration =
        assertInstanceOf(
            ModuleIr.VariableDeclarationStatementIr.class, body.statements().get(statementIndex));
    ModuleIr.InitializerIr initializer = declaration.declarations().get(0).initializer();
    ModuleIr.ExpressionInitializerIr expressionInitializer =
        assertInstanceOf(ModuleIr.ExpressionInitializerIr.class, initializer);
    if (expressionInitializer.expression() instanceof ModuleIr.IntegerLiteralIr integerLiteral) {
      return integerLiteral.lexeme();
    }
    ModuleIr.StringLiteralIr literal =
        assertInstanceOf(ModuleIr.StringLiteralIr.class, expressionInitializer.expression());
    return literal.lexeme();
  }

  private ModuleIr analyze(String source) {
    TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
    return analyzer.analyze(unit);
  }
}
