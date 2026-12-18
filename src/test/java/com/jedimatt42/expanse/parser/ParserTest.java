package com.jedimatt42.expanse.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.ast.AggregateDefinition;
import com.jedimatt42.expanse.ast.AggregateKind;
import com.jedimatt42.expanse.ast.AssignmentExpression;
import com.jedimatt42.expanse.ast.BinaryExpression;
import com.jedimatt42.expanse.ast.BooleanLiteralExpression;
import com.jedimatt42.expanse.ast.CallExpression;
import com.jedimatt42.expanse.ast.CaseStatement;
import com.jedimatt42.expanse.ast.CastExpression;
import com.jedimatt42.expanse.ast.CompoundStatement;
import com.jedimatt42.expanse.ast.DefaultStatement;
import com.jedimatt42.expanse.ast.EnumConstant;
import com.jedimatt42.expanse.ast.EnumDefinition;
import com.jedimatt42.expanse.ast.ExpressionInitializer;
import com.jedimatt42.expanse.ast.ExpressionStatement;
import com.jedimatt42.expanse.ast.ForStatement;
import com.jedimatt42.expanse.ast.FunctionDefinition;
import com.jedimatt42.expanse.ast.GlobalVariableDeclaration;
import com.jedimatt42.expanse.ast.IdentifierExpression;
import com.jedimatt42.expanse.ast.IfStatement;
import com.jedimatt42.expanse.ast.IndexExpression;
import com.jedimatt42.expanse.ast.IntegerLiteralExpression;
import com.jedimatt42.expanse.ast.MemberAccessExpression;
import com.jedimatt42.expanse.ast.PatternInitializer;
import com.jedimatt42.expanse.ast.PostfixExpression;
import com.jedimatt42.expanse.ast.ReturnStatement;
import com.jedimatt42.expanse.ast.SwitchStatement;
import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.ast.TypedefDeclaration;
import com.jedimatt42.expanse.ast.UnaryExpression;
import com.jedimatt42.expanse.ast.VariableDeclarationForInitializer;
import com.jedimatt42.expanse.ast.VariableDeclarationStatement;
import com.jedimatt42.expanse.ast.WhileStatement;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import org.junit.jupiter.api.Test;

class ParserTest {
  private final Lexer lexer = new Lexer();
  private final Parser parser = new Parser();

  @Test
  void rejectsFunctionDeclarationWithoutBody() {
    assertThrows(ParserException.class, () -> parse("int foo(char* msg);"));
  }

  @Test
  void parserErrorReportsSourceLineAndToken() {
    ParserException exception =
        assertThrows(ParserException.class, () -> parse("int main() {\n  return 0\n}\n"));

    String diagnostic = exception.formattedMessage();
    assertTrue(
        diagnostic.contains("sample.xfc:3:1: expected ';' after return statement near '}'"),
        diagnostic);
    assertTrue(diagnostic.contains("}\n^"), diagnostic);
  }

  @Test
  void parsesGlobalVariableDeclaration() {
    TranslationUnit unit = parse("int counter = 1, total[4];");

    GlobalVariableDeclaration global =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(0));
    assertEquals("int", global.declaration().type().name());
    assertEquals(2, global.declaration().declarators().size());
    assertEquals("counter", global.declaration().declarators().get(0).declarator().name());
    ExpressionInitializer initializer =
        assertInstanceOf(
            ExpressionInitializer.class, global.declaration().declarators().get(0).initializer());
    IntegerLiteralExpression literal =
        assertInstanceOf(IntegerLiteralExpression.class, initializer.expression());
    assertEquals("1", literal.lexeme());
    assertEquals(1, global.declaration().declarators().get(1).declarator().arrayLengths().size());
    assertEquals(4, global.declaration().declarators().get(1).declarator().arrayLengths().get(0));
  }

  @Test
  void parses8WidePatternInitializer() {
    TranslationUnit unit =
        parse(
            "char sprite[8] = pattern {\n"
                + "  ........\n"
                + "  .XXXXXX.\n"
                + "};\n"
                + "int main() { return 0; }");

    GlobalVariableDeclaration global =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(0));
    PatternInitializer pattern =
        assertInstanceOf(
            PatternInitializer.class, global.declaration().declarators().get(0).initializer());
    assertEquals(2, pattern.data().length);
    assertEquals(0x00, pattern.data()[0]);
    assertEquals(0x7E, pattern.data()[1]);
  }

  @Test
  void parses16WidePatternInitializer() {
    TranslationUnit unit =
        parse(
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

    GlobalVariableDeclaration global =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(0));
    PatternInitializer pattern =
        assertInstanceOf(
            PatternInitializer.class, global.declaration().declarators().get(0).initializer());
    assertEquals(32, pattern.data().length);
    assertEquals((byte) 0xFF, pattern.data()[0]); // Q1 row 0 left
    assertEquals(0x00, pattern.data()[1]); // Q1 row 1 left
    assertEquals((byte) 0xFF, pattern.data()[8]); // Q3 row 0 right
    assertEquals(0x00, pattern.data()[16]); // Q2 row 8 left
    assertEquals((byte) 0xFF, pattern.data()[31]); // Q4 row 15 right
  }

  @Test
  void parsesPatternWithAllXRow() {
    TranslationUnit unit =
        parse(
            "char sprite[8] = pattern {\n" + "  XXXXXXXX\n" + "};\n" + "int main() { return 0; }");
    GlobalVariableDeclaration global =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(0));
    PatternInitializer pattern =
        assertInstanceOf(
            PatternInitializer.class, global.declaration().declarators().get(0).initializer());
    assertEquals(1, pattern.data().length);
    assertEquals((byte) 0xFF, pattern.data()[0]);
  }

  @Test
  void rejectsPatternWithInvalidCharacters() {
    assertThrows(
        ParserException.class,
        () ->
            parse(
                "char sprite[8] = pattern {\n"
                    + "  O....XXX\n"
                    + "};\n"
                    + "int main() { return 0; }"));
  }

  @Test
  void rejectsPatternWithWrongWidth() {
    assertThrows(
        ParserException.class,
        () ->
            parse(
                "char sprite[8] = pattern {\n"
                    + "  ...XXX\n"
                    + "};\n"
                    + "int main() { return 0; }"));
  }

  @Test
  void parsesFunctionDefinitionWithNestedStatements() {
    TranslationUnit unit =
        parse(
            "int main(char* args) { int x = 1; if (true) { return x; } else { while (x) { break; } } return 0; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    assertEquals("main", function.name());
    assertEquals(1, function.parameters().size());

    CompoundStatement body = function.body();
    assertEquals(3, body.statements().size());

    VariableDeclarationStatement declaration =
        assertInstanceOf(VariableDeclarationStatement.class, body.statements().get(0));
    assertEquals("x", declaration.declaration().declarators().get(0).declarator().name());

    IfStatement ifStatement = assertInstanceOf(IfStatement.class, body.statements().get(1));
    BooleanLiteralExpression condition =
        assertInstanceOf(BooleanLiteralExpression.class, ifStatement.condition());
    assertEquals(true, condition.value());

    CompoundStatement thenBranch =
        assertInstanceOf(CompoundStatement.class, ifStatement.thenBranch());
    ReturnStatement thenReturn =
        assertInstanceOf(ReturnStatement.class, thenBranch.statements().get(0));
    IdentifierExpression returned =
        assertInstanceOf(IdentifierExpression.class, thenReturn.expression());
    assertEquals("x", returned.name());

    CompoundStatement elseBranch =
        assertInstanceOf(CompoundStatement.class, ifStatement.elseBranch());
    WhileStatement whileStatement =
        assertInstanceOf(WhileStatement.class, elseBranch.statements().get(0));
    CompoundStatement whileBody = assertInstanceOf(CompoundStatement.class, whileStatement.body());
    assertEquals(1, whileBody.statements().size());

    ReturnStatement finalReturn = assertInstanceOf(ReturnStatement.class, body.statements().get(2));
    IntegerLiteralExpression zero =
        assertInstanceOf(IntegerLiteralExpression.class, finalReturn.expression());
    assertEquals("0", zero.lexeme());
  }

  @Test
  void parsesForLoopAndExpressionPrecedence() {
    TranslationUnit unit =
        parse("int main() { for (int i = 0; i < 10; i = i + 1) sum = foo(a[i], 3) + 2 * 4; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    CompoundStatement body = function.body();
    ForStatement forStatement = assertInstanceOf(ForStatement.class, body.statements().get(0));

    VariableDeclarationForInitializer initializer =
        assertInstanceOf(VariableDeclarationForInitializer.class, forStatement.initializer());
    assertEquals("i", initializer.declaration().declarators().get(0).declarator().name());

    BinaryExpression condition = assertInstanceOf(BinaryExpression.class, forStatement.condition());
    assertEquals("<", condition.operator());

    AssignmentExpression update =
        assertInstanceOf(AssignmentExpression.class, forStatement.update());
    assertEquals("=", update.operator());

    ExpressionStatement statement =
        assertInstanceOf(ExpressionStatement.class, forStatement.body());
    AssignmentExpression assignment =
        assertInstanceOf(AssignmentExpression.class, statement.expression());
    assertEquals("=", assignment.operator());

    BinaryExpression sumExpression = assertInstanceOf(BinaryExpression.class, assignment.value());
    assertEquals("+", sumExpression.operator());

    CallExpression call = assertInstanceOf(CallExpression.class, sumExpression.left());
    IdentifierExpression callee = assertInstanceOf(IdentifierExpression.class, call.callee());
    assertEquals("foo", callee.name());
    IndexExpression indexedArgument =
        assertInstanceOf(IndexExpression.class, call.arguments().get(0));
    IdentifierExpression indexedTarget =
        assertInstanceOf(IdentifierExpression.class, indexedArgument.target());
    assertEquals("a", indexedTarget.name());

    BinaryExpression multiplied = assertInstanceOf(BinaryExpression.class, sumExpression.right());
    assertEquals("*", multiplied.operator());
  }

  @Test
  void parsesPrefixIncrementAndDecrement() {
    TranslationUnit unit = parse("int main() { int x; ++x; --x; return 0; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    CompoundStatement body = function.body();

    VariableDeclarationStatement decl =
        assertInstanceOf(VariableDeclarationStatement.class, body.statements().get(0));
    assertEquals("x", decl.declaration().declarators().get(0).declarator().name());

    ExpressionStatement preInc =
        assertInstanceOf(ExpressionStatement.class, body.statements().get(1));
    UnaryExpression incExpr = assertInstanceOf(UnaryExpression.class, preInc.expression());
    assertEquals("++", incExpr.operator());
    assertEquals("x", assertInstanceOf(IdentifierExpression.class, incExpr.operand()).name());

    ExpressionStatement preDec =
        assertInstanceOf(ExpressionStatement.class, body.statements().get(2));
    UnaryExpression decExpr = assertInstanceOf(UnaryExpression.class, preDec.expression());
    assertEquals("--", decExpr.operator());
  }

  @Test
  void parsesPostfixIncrementAndDecrement() {
    TranslationUnit unit = parse("int main() { int x; x++; x--; return 0; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    CompoundStatement body = function.body();

    ExpressionStatement postInc =
        assertInstanceOf(ExpressionStatement.class, body.statements().get(1));
    PostfixExpression incExpr = assertInstanceOf(PostfixExpression.class, postInc.expression());
    assertEquals("++", incExpr.operator());
    assertEquals("x", assertInstanceOf(IdentifierExpression.class, incExpr.operand()).name());

    ExpressionStatement postDec =
        assertInstanceOf(ExpressionStatement.class, body.statements().get(2));
    PostfixExpression decExpr = assertInstanceOf(PostfixExpression.class, postDec.expression());
    assertEquals("--", decExpr.operator());
  }

  @Test
  void parsesPointerDereferenceWithPostfixIncrement() {
    TranslationUnit unit = parse("int main() { int x; int* p; *p++; return x; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    CompoundStatement body = function.body();
    ExpressionStatement exprStmt =
        assertInstanceOf(ExpressionStatement.class, body.statements().get(2));
    UnaryExpression deref = assertInstanceOf(UnaryExpression.class, exprStmt.expression());
    assertEquals("*", deref.operator());
    PostfixExpression postInc = assertInstanceOf(PostfixExpression.class, deref.operand());
    assertEquals("++", postInc.operator());
    assertEquals("p", assertInstanceOf(IdentifierExpression.class, postInc.operand()).name());
  }

  @Test
  void parsesAggregateDefinitionsAndMemberAccess() {
    TranslationUnit unit =
        parse(
            "struct Node { char tag; int value; }; "
                + "union Bits { char c; int i; }; "
                + "int main() { struct Node node; handle<struct Node> h; node.value = h->value; return node.value; }");

    AggregateDefinition structDef =
        assertInstanceOf(AggregateDefinition.class, unit.declarations().get(0));
    assertEquals(AggregateKind.STRUCT, structDef.kind());
    assertEquals("Node", structDef.name());
    assertEquals(2, structDef.members().size());
    assertEquals("value", structDef.members().get(1).declarator().name());

    AggregateDefinition unionDef =
        assertInstanceOf(AggregateDefinition.class, unit.declarations().get(1));
    assertEquals(AggregateKind.UNION, unionDef.kind());

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(2));
    VariableDeclarationStatement handleDecl =
        assertInstanceOf(VariableDeclarationStatement.class, function.body().statements().get(1));
    assertEquals("handle", handleDecl.declaration().type().name());
    assertEquals(
        AggregateKind.STRUCT, handleDecl.declaration().type().handleTarget().aggregateKind());
    assertEquals("Node", handleDecl.declaration().type().handleTarget().name());

    ExpressionStatement assignmentStatement =
        assertInstanceOf(ExpressionStatement.class, function.body().statements().get(2));
    AssignmentExpression assignment =
        assertInstanceOf(AssignmentExpression.class, assignmentStatement.expression());
    MemberAccessExpression left =
        assertInstanceOf(MemberAccessExpression.class, assignment.target());
    assertEquals("value", left.member());
    MemberAccessExpression right =
        assertInstanceOf(MemberAccessExpression.class, assignment.value());
    assertEquals("value", right.member());
    UnaryExpression deref = assertInstanceOf(UnaryExpression.class, right.target());
    assertEquals("*", deref.operator());
    assertEquals("h", assertInstanceOf(IdentifierExpression.class, deref.operand()).name());
  }

  @Test
  void parsesTypedefDeclarations() {
    TranslationUnit unit =
        parse(
            "typedef int my_int_t; "
                + "typedef char* my_char_ptr_t; "
                + "typedef struct { int x; int y; } point_t; "
                + "typedef point_t* point_ptr_t; "
                + "my_int_t global_var; "
                + "my_char_ptr_t ptr; "
                + "point_t point; "
                + "point_ptr_t ppoint;");

    // Check typedef int my_int_t;
    TypedefDeclaration typedef1 =
        assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(0));
    assertEquals("int", typedef1.type().name());
    assertEquals("my_int_t", typedef1.name());

    // Check typedef char* my_char_ptr_t;
    TypedefDeclaration typedef2 =
        assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(1));
    assertEquals("char", typedef2.type().name());
    assertEquals(1, typedef2.type().pointerDepth());
    assertEquals("my_char_ptr_t", typedef2.name());

    // Check typedef struct { int x; int y; } point_t;
    TypedefDeclaration typedef3 =
        assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(2));
    assertEquals("", typedef3.type().name()); // anonymous struct
    assertEquals(AggregateKind.STRUCT, typedef3.type().aggregateKind());
    assertEquals("point_t", typedef3.name());

    // Check typedef point_t* point_ptr_t;
    TypedefDeclaration typedef4 =
        assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(3));
    assertEquals("point_t", typedef4.type().name());
    assertEquals(1, typedef4.type().pointerDepth());
    assertEquals("point_ptr_t", typedef4.name());

    // Check variable declarations using typedefs
    GlobalVariableDeclaration global1 =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(4));
    assertEquals("my_int_t", global1.declaration().type().name());
    assertEquals("global_var", global1.declaration().declarators().get(0).declarator().name());

    GlobalVariableDeclaration global2 =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(5));
    assertEquals("my_char_ptr_t", global2.declaration().type().name());
    assertEquals("ptr", global2.declaration().declarators().get(0).declarator().name());

    GlobalVariableDeclaration global3 =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(6));
    assertEquals("point_t", global3.declaration().type().name());
    assertEquals("point", global3.declaration().declarators().get(0).declarator().name());

    GlobalVariableDeclaration global4 =
        assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(7));
    assertEquals("point_ptr_t", global4.declaration().type().name());
    assertEquals("ppoint", global4.declaration().declarators().get(0).declarator().name());
  }

  @Test
  void parsesTypedefNamesInLocalDeclarations() {
    TranslationUnit unit =
        parse("typedef int my_int_t; int main() { my_int_t local_var = 1; return local_var; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(1));
    VariableDeclarationStatement declaration =
        assertInstanceOf(VariableDeclarationStatement.class, function.body().statements().get(0));
    assertEquals("my_int_t", declaration.declaration().type().name());
    assertEquals("local_var", declaration.declaration().declarators().get(0).declarator().name());
  }

  @Test
  void parsesSwitchCaseDefaultAndFallthroughLabels() {
    TranslationUnit unit =
        parse(
            "int main() { switch (x) { case 1: case 2: y = 3; break; default: y = 4; } return y; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    SwitchStatement switchStatement =
        assertInstanceOf(SwitchStatement.class, function.body().statements().get(0));
    IdentifierExpression condition =
        assertInstanceOf(IdentifierExpression.class, switchStatement.expression());
    assertEquals("x", condition.name());

    CompoundStatement body = assertInstanceOf(CompoundStatement.class, switchStatement.body());
    CaseStatement caseOne = assertInstanceOf(CaseStatement.class, body.statements().get(0));
    IntegerLiteralExpression one =
        assertInstanceOf(IntegerLiteralExpression.class, caseOne.value());
    assertEquals("1", one.lexeme());

    CaseStatement caseTwo = assertInstanceOf(CaseStatement.class, caseOne.statement());
    IntegerLiteralExpression two =
        assertInstanceOf(IntegerLiteralExpression.class, caseTwo.value());
    assertEquals("2", two.lexeme());

    DefaultStatement defaultStatement =
        assertInstanceOf(DefaultStatement.class, body.statements().get(2));
    ExpressionStatement defaultExpr =
        assertInstanceOf(ExpressionStatement.class, defaultStatement.statement());
    assertInstanceOf(AssignmentExpression.class, defaultExpr.expression());
  }

  @Test
  void parsesEnumDefinitionWithAutoValues() {
    TranslationUnit unit = parse("enum Color { RED, GREEN, BLUE }; int main() { return RED; }");

    EnumDefinition enumDef = assertInstanceOf(EnumDefinition.class, unit.declarations().get(0));
    assertEquals("Color", enumDef.name());
    assertEquals(3, enumDef.constants().size());

    EnumConstant red = enumDef.constants().get(0);
    assertEquals("RED", red.name());
    assertEquals(null, red.value());

    EnumConstant green = enumDef.constants().get(1);
    assertEquals("GREEN", green.name());
    assertEquals(null, green.value());

    EnumConstant blue = enumDef.constants().get(2);
    assertEquals("BLUE", blue.name());
    assertEquals(null, blue.value());
  }

  @Test
  void parsesEnumDefinitionWithExplicitValues() {
    TranslationUnit unit = parse("enum Flags { A = 1, B = 4, C = 8 }; int main() { return A; }");

    EnumDefinition enumDef = assertInstanceOf(EnumDefinition.class, unit.declarations().get(0));
    assertEquals("Flags", enumDef.name());
    assertEquals(3, enumDef.constants().size());

    EnumConstant a = enumDef.constants().get(0);
    assertEquals("A", a.name());
    IntegerLiteralExpression aValue = assertInstanceOf(IntegerLiteralExpression.class, a.value());
    assertEquals("1", aValue.lexeme());

    EnumConstant b = enumDef.constants().get(1);
    assertEquals("B", b.name());
    IntegerLiteralExpression bValue = assertInstanceOf(IntegerLiteralExpression.class, b.value());
    assertEquals("4", bValue.lexeme());
  }

  @Test
  void parsesEnumConstantUsageInExpressions() {
    TranslationUnit unit =
        parse("enum Color { RED, GREEN, BLUE }; int main() { int x = RED + GREEN; return x; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(1));
    VariableDeclarationStatement decl =
        assertInstanceOf(VariableDeclarationStatement.class, function.body().statements().get(0));
    ExpressionInitializer initializer =
        assertInstanceOf(
            ExpressionInitializer.class, decl.declaration().declarators().get(0).initializer());
    BinaryExpression binary = assertInstanceOf(BinaryExpression.class, initializer.expression());
    assertEquals("+", binary.operator());
    IdentifierExpression left = assertInstanceOf(IdentifierExpression.class, binary.left());
    assertEquals("RED", left.name());
    IdentifierExpression right = assertInstanceOf(IdentifierExpression.class, binary.right());
    assertEquals("GREEN", right.name());
  }

  @Test
  void parsesEnumConstantInCaseLabel() {
    TranslationUnit unit =
        parse(
            "enum Color { RED, GREEN }; int main() { switch (x) { case RED: return 1; case GREEN: return 2; } return 0; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(1));
    SwitchStatement switchStmt =
        assertInstanceOf(SwitchStatement.class, function.body().statements().get(0));
    CompoundStatement body = assertInstanceOf(CompoundStatement.class, switchStmt.body());
    CaseStatement caseStmt = assertInstanceOf(CaseStatement.class, body.statements().get(0));
    IdentifierExpression caseValue = assertInstanceOf(IdentifierExpression.class, caseStmt.value());
    assertEquals("RED", caseValue.name());
  }

  @Test
  void parsesAsmAnnotationAndCapturesRawBody() {
    TranslationUnit unit =
        parse("@asm int add(int a, int b) { A R2, R1 ; add b into a\n B *R11\n }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    assertEquals("add", function.name());
    assertEquals(2, function.parameters().size());
    assertNull(function.body(), "@asm function should not have a structured body");
    assertNotNull(function.asmText(), "@asm function should carry raw asm text");
    assertTrue(
        function.asmText().contains("A R2, R1"), "asm text should include the A instruction");
    assertTrue(function.asmText().contains("B *R11"), "asm text should include the B return");
    assertNull(function.bankId(), "no @bank annotation should yield null bankId");
  }

  @Test
  void parsesAsmAndBankAnnotationsInEitherOrder() {
    TranslationUnit asmFirst = parse("@asm @bank(2) void helper() { B *R11 }");
    TranslationUnit bankFirst = parse("@bank(2) @asm void helper() { B *R11 }");

    for (TranslationUnit unit : new TranslationUnit[] {asmFirst, bankFirst}) {
      FunctionDefinition function =
          assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
      assertEquals("helper", function.name());
      assertEquals(2, function.bankId(), "@bank(2) should be applied");
      assertNotNull(function.asmText(), "@asm text should be applied");
      assertNull(function.body(), "body should be null in favor of asmText");
    }
  }

  @Test
  void rejectsAsmAnnotationOnGlobalVariable() {
    assertThrows(ParserException.class, () -> parse("@asm int counter;"));
  }

  @Test
  void parsesGpuAnnotationAndCapturesRawBody() {
    TranslationUnit unit =
        parse(
            "@gpu int gpu_add(int a, int b) { MOV @>3F02, R1 ; mailbox arg\n MOVB R1, @>3F20\n }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
    assertEquals("gpu_add", function.name());
    assertEquals(2, function.parameters().size());
    assertNull(function.body(), "@gpu function should not have a structured body");
    assertNull(function.asmText(), "@gpu function should not carry @asm text");
    assertNotNull(function.gpuText(), "@gpu function should carry raw GPU asm text");
    assertTrue(
        function.gpuText().contains("MOV @>3F02, R1"), "gpu text should include the mailbox read");
    assertTrue(
        function.gpuText().contains("MOVB R1, @>3F20"), "gpu text should include the result write");
    assertNull(function.bankId(), "no @bank annotation should yield null bankId");
  }

  @Test
  void rejectsGpuCombinedWithAsm() {
    assertThrows(ParserException.class, () -> parse("@gpu @asm int f() { }"));
    assertThrows(ParserException.class, () -> parse("@asm @gpu int f() { }"));
  }

  @Test
  void rejectsGpuCombinedWithBank() {
    assertThrows(ParserException.class, () -> parse("@gpu @bank(1) int f() { }"));
    assertThrows(ParserException.class, () -> parse("@bank(1) @gpu int f() { }"));
  }

  @Test
  void rejectsDuplicateGpuAnnotation() {
    assertThrows(ParserException.class, () -> parse("@gpu @gpu int f() { }"));
  }

  @Test
  void rejectsGpuAnnotationOnGlobalVariable() {
    assertThrows(ParserException.class, () -> parse("@gpu int counter;"));
  }

  @Test
  void rejectsUnknownAnnotation() {
    assertThrows(ParserException.class, () -> parse("@bond(1) void f() { }"));
  }

  @Test
  void parsesCastToStructPointer() {
    TranslationUnit unit =
        parse(
            "struct Foo { int a; }; struct Foo* p; "
                + "int main() { p = (struct Foo*)0x8320; return 0; }");

    FunctionDefinition function =
        assertInstanceOf(FunctionDefinition.class, unit.declarations().get(2));
    ExpressionStatement statement =
        assertInstanceOf(ExpressionStatement.class, function.body().statements().get(0));
    AssignmentExpression assignment =
        assertInstanceOf(AssignmentExpression.class, statement.expression());
    assertInstanceOf(CastExpression.class, assignment.value());
  }

  private TranslationUnit parse(String source) {
    return parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
  }
}
