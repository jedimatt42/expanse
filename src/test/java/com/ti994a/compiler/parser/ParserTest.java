package com.ti994a.compiler.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.ti994a.compiler.ast.AssignmentExpression;
import com.ti994a.compiler.ast.AggregateDefinition;
import com.ti994a.compiler.ast.AggregateKind;
import com.ti994a.compiler.ast.BinaryExpression;
import com.ti994a.compiler.ast.BooleanLiteralExpression;
import com.ti994a.compiler.ast.CaseStatement;
import com.ti994a.compiler.ast.CallExpression;
import com.ti994a.compiler.ast.CompoundStatement;
import com.ti994a.compiler.ast.DefaultStatement;
import com.ti994a.compiler.ast.EnumConstant;
import com.ti994a.compiler.ast.EnumDefinition;
import com.ti994a.compiler.ast.ExpressionStatement;
import com.ti994a.compiler.ast.ExpressionInitializer;
import com.ti994a.compiler.ast.ForStatement;
import com.ti994a.compiler.ast.FunctionDeclaration;
import com.ti994a.compiler.ast.FunctionDefinition;
import com.ti994a.compiler.ast.GlobalVariableDeclaration;
import com.ti994a.compiler.ast.IdentifierExpression;
import com.ti994a.compiler.ast.IfStatement;
import com.ti994a.compiler.ast.IndexExpression;
import com.ti994a.compiler.ast.MemberAccessExpression;
import com.ti994a.compiler.ast.PostfixExpression;
import com.ti994a.compiler.ast.UnaryExpression;
import com.ti994a.compiler.ast.IntegerLiteralExpression;
import com.ti994a.compiler.ast.ReturnStatement;
import com.ti994a.compiler.ast.SwitchStatement;
import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ast.TypedefDeclaration;
import com.ti994a.compiler.ast.VariableDeclarationForInitializer;
import com.ti994a.compiler.ast.VariableDeclarationStatement;
import com.ti994a.compiler.ast.WhileStatement;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import org.junit.jupiter.api.Test;

class ParserTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();

    @Test
    void parsesExternFunctionDeclarationAndGlobalVariableDeclaration() {
        TranslationUnit unit = parse("extern int fc_tputs(char* msg); int counter = 1, total[4];");

        FunctionDeclaration function = assertInstanceOf(FunctionDeclaration.class, unit.declarations().get(0));
        assertEquals("int", function.returnType().name());
        assertEquals("fc_tputs", function.name());
        assertEquals(1, function.parameters().size());
        assertEquals("char", function.parameters().get(0).type().name());
        assertEquals(1, function.parameters().get(0).declarator().pointerDepth());
        assertEquals("msg", function.parameters().get(0).declarator().name());
        assertEquals(true, function.isExtern());

        GlobalVariableDeclaration global = assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(1));
        assertEquals("int", global.declaration().type().name());
        assertEquals(2, global.declaration().declarators().size());
        assertEquals("counter", global.declaration().declarators().get(0).declarator().name());
        ExpressionInitializer initializer = assertInstanceOf(ExpressionInitializer.class, global.declaration().declarators().get(0).initializer());
        IntegerLiteralExpression literal = assertInstanceOf(IntegerLiteralExpression.class, initializer.expression());
        assertEquals("1", literal.lexeme());
        assertEquals(1, global.declaration().declarators().get(1).declarator().arrayLengths().size());
        assertEquals(4, global.declaration().declarators().get(1).declarator().arrayLengths().get(0));
    }

    @Test
    void parsesFunctionDefinitionWithNestedStatements() {
        TranslationUnit unit = parse("int main(char* args) { int x = 1; if (true) { return x; } else { while (x) { break; } } return 0; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
        assertEquals("main", function.name());
        assertEquals(1, function.parameters().size());

        CompoundStatement body = function.body();
        assertEquals(3, body.statements().size());

        VariableDeclarationStatement declaration = assertInstanceOf(VariableDeclarationStatement.class, body.statements().get(0));
        assertEquals("x", declaration.declaration().declarators().get(0).declarator().name());

        IfStatement ifStatement = assertInstanceOf(IfStatement.class, body.statements().get(1));
        BooleanLiteralExpression condition = assertInstanceOf(BooleanLiteralExpression.class, ifStatement.condition());
        assertEquals(true, condition.value());

        CompoundStatement thenBranch = assertInstanceOf(CompoundStatement.class, ifStatement.thenBranch());
        ReturnStatement thenReturn = assertInstanceOf(ReturnStatement.class, thenBranch.statements().get(0));
        IdentifierExpression returned = assertInstanceOf(IdentifierExpression.class, thenReturn.expression());
        assertEquals("x", returned.name());

        CompoundStatement elseBranch = assertInstanceOf(CompoundStatement.class, ifStatement.elseBranch());
        WhileStatement whileStatement = assertInstanceOf(WhileStatement.class, elseBranch.statements().get(0));
        CompoundStatement whileBody = assertInstanceOf(CompoundStatement.class, whileStatement.body());
        assertEquals(1, whileBody.statements().size());

        ReturnStatement finalReturn = assertInstanceOf(ReturnStatement.class, body.statements().get(2));
        IntegerLiteralExpression zero = assertInstanceOf(IntegerLiteralExpression.class, finalReturn.expression());
        assertEquals("0", zero.lexeme());
    }

    @Test
    void parsesForLoopAndExpressionPrecedence() {
        TranslationUnit unit = parse("int main() { for (int i = 0; i < 10; i = i + 1) sum = foo(a[i], 3) + 2 * 4; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
        CompoundStatement body = function.body();
        ForStatement forStatement = assertInstanceOf(ForStatement.class, body.statements().get(0));

        VariableDeclarationForInitializer initializer = assertInstanceOf(VariableDeclarationForInitializer.class, forStatement.initializer());
        assertEquals("i", initializer.declaration().declarators().get(0).declarator().name());

        BinaryExpression condition = assertInstanceOf(BinaryExpression.class, forStatement.condition());
        assertEquals("<", condition.operator());

        AssignmentExpression update = assertInstanceOf(AssignmentExpression.class, forStatement.update());
        assertEquals("=", update.operator());

        ExpressionStatement statement = assertInstanceOf(ExpressionStatement.class, forStatement.body());
        AssignmentExpression assignment = assertInstanceOf(AssignmentExpression.class, statement.expression());
        assertEquals("=", assignment.operator());

        BinaryExpression sumExpression = assertInstanceOf(BinaryExpression.class, assignment.value());
        assertEquals("+", sumExpression.operator());

        CallExpression call = assertInstanceOf(CallExpression.class, sumExpression.left());
        IdentifierExpression callee = assertInstanceOf(IdentifierExpression.class, call.callee());
        assertEquals("foo", callee.name());
        IndexExpression indexedArgument = assertInstanceOf(IndexExpression.class, call.arguments().get(0));
        IdentifierExpression indexedTarget = assertInstanceOf(IdentifierExpression.class, indexedArgument.target());
        assertEquals("a", indexedTarget.name());

        BinaryExpression multiplied = assertInstanceOf(BinaryExpression.class, sumExpression.right());
        assertEquals("*", multiplied.operator());
    }

    @Test
    void parsesPrefixIncrementAndDecrement() {
        TranslationUnit unit = parse("int main() { int x; ++x; --x; return 0; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
        CompoundStatement body = function.body();

        VariableDeclarationStatement decl = assertInstanceOf(VariableDeclarationStatement.class, body.statements().get(0));
        assertEquals("x", decl.declaration().declarators().get(0).declarator().name());

        ExpressionStatement preInc = assertInstanceOf(ExpressionStatement.class, body.statements().get(1));
        UnaryExpression incExpr = assertInstanceOf(UnaryExpression.class, preInc.expression());
        assertEquals("++", incExpr.operator());
        assertEquals("x", assertInstanceOf(IdentifierExpression.class, incExpr.operand()).name());

        ExpressionStatement preDec = assertInstanceOf(ExpressionStatement.class, body.statements().get(2));
        UnaryExpression decExpr = assertInstanceOf(UnaryExpression.class, preDec.expression());
        assertEquals("--", decExpr.operator());
    }

    @Test
    void parsesPostfixIncrementAndDecrement() {
        TranslationUnit unit = parse("int main() { int x; x++; x--; return 0; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
        CompoundStatement body = function.body();

        ExpressionStatement postInc = assertInstanceOf(ExpressionStatement.class, body.statements().get(1));
        PostfixExpression incExpr = assertInstanceOf(PostfixExpression.class, postInc.expression());
        assertEquals("++", incExpr.operator());
        assertEquals("x", assertInstanceOf(IdentifierExpression.class, incExpr.operand()).name());

        ExpressionStatement postDec = assertInstanceOf(ExpressionStatement.class, body.statements().get(2));
        PostfixExpression decExpr = assertInstanceOf(PostfixExpression.class, postDec.expression());
        assertEquals("--", decExpr.operator());
    }

    @Test
    void parsesPointerDereferenceWithPostfixIncrement() {
        TranslationUnit unit = parse("int main() { int x; int* p; *p++; return x; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
        CompoundStatement body = function.body();
        ExpressionStatement exprStmt = assertInstanceOf(ExpressionStatement.class, body.statements().get(2));
        UnaryExpression deref = assertInstanceOf(UnaryExpression.class, exprStmt.expression());
        assertEquals("*", deref.operator());
        PostfixExpression postInc = assertInstanceOf(PostfixExpression.class, deref.operand());
        assertEquals("++", postInc.operator());
        assertEquals("p", assertInstanceOf(IdentifierExpression.class, postInc.operand()).name());
    }

    @Test
    void parsesAggregateDefinitionsAndMemberAccess() {
        TranslationUnit unit = parse(
            "struct Node { char tag; int value; }; "
                + "union Bits { char c; int i; }; "
                + "int main() { struct Node node; handle<struct Node> h; node.value = h->value; return node.value; }"
        );

        AggregateDefinition structDef = assertInstanceOf(AggregateDefinition.class, unit.declarations().get(0));
        assertEquals(AggregateKind.STRUCT, structDef.kind());
        assertEquals("Node", structDef.name());
        assertEquals(2, structDef.members().size());
        assertEquals("value", structDef.members().get(1).declarator().name());

        AggregateDefinition unionDef = assertInstanceOf(AggregateDefinition.class, unit.declarations().get(1));
        assertEquals(AggregateKind.UNION, unionDef.kind());

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(2));
        VariableDeclarationStatement handleDecl = assertInstanceOf(VariableDeclarationStatement.class, function.body().statements().get(1));
        assertEquals("handle", handleDecl.declaration().type().name());
        assertEquals(AggregateKind.STRUCT, handleDecl.declaration().type().handleTarget().aggregateKind());
        assertEquals("Node", handleDecl.declaration().type().handleTarget().name());

        ExpressionStatement assignmentStatement = assertInstanceOf(ExpressionStatement.class, function.body().statements().get(2));
        AssignmentExpression assignment = assertInstanceOf(AssignmentExpression.class, assignmentStatement.expression());
        MemberAccessExpression left = assertInstanceOf(MemberAccessExpression.class, assignment.target());
        assertEquals("value", left.member());
        MemberAccessExpression right = assertInstanceOf(MemberAccessExpression.class, assignment.value());
        assertEquals("value", right.member());
        UnaryExpression deref = assertInstanceOf(UnaryExpression.class, right.target());
        assertEquals("*", deref.operator());
        assertEquals("h", assertInstanceOf(IdentifierExpression.class, deref.operand()).name());
    }

    @Test
    void parsesTypedefDeclarations() {
        TranslationUnit unit = parse(
            "typedef int my_int_t; "
                + "typedef char* my_char_ptr_t; "
                + "typedef struct { int x; int y; } point_t; "
                + "typedef point_t* point_ptr_t; "
                + "my_int_t global_var; "
                + "my_char_ptr_t ptr; "
                + "point_t point; "
                + "point_ptr_t ppoint;"
        );

        // Check typedef int my_int_t;
        TypedefDeclaration typedef1 = assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(0));
        assertEquals("int", typedef1.type().name());
        assertEquals("my_int_t", typedef1.name());

        // Check typedef char* my_char_ptr_t;
        TypedefDeclaration typedef2 = assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(1));
        assertEquals("char", typedef2.type().name());
        assertEquals(1, typedef2.type().pointerDepth());
        assertEquals("my_char_ptr_t", typedef2.name());

        // Check typedef struct { int x; int y; } point_t;
        TypedefDeclaration typedef3 = assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(2));
        assertEquals("", typedef3.type().name()); // anonymous struct
        assertEquals(AggregateKind.STRUCT, typedef3.type().aggregateKind());
        assertEquals("point_t", typedef3.name());

        // Check typedef point_t* point_ptr_t;
        TypedefDeclaration typedef4 = assertInstanceOf(TypedefDeclaration.class, unit.declarations().get(3));
        assertEquals("point_t", typedef4.type().name());
        assertEquals(1, typedef4.type().pointerDepth());
        assertEquals("point_ptr_t", typedef4.name());

        // Check variable declarations using typedefs
        GlobalVariableDeclaration global1 = assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(4));
        assertEquals("my_int_t", global1.declaration().type().name());
        assertEquals("global_var", global1.declaration().declarators().get(0).declarator().name());

        GlobalVariableDeclaration global2 = assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(5));
        assertEquals("my_char_ptr_t", global2.declaration().type().name());
        assertEquals("ptr", global2.declaration().declarators().get(0).declarator().name());

        GlobalVariableDeclaration global3 = assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(6));
        assertEquals("point_t", global3.declaration().type().name());
        assertEquals("point", global3.declaration().declarators().get(0).declarator().name());

        GlobalVariableDeclaration global4 = assertInstanceOf(GlobalVariableDeclaration.class, unit.declarations().get(7));
        assertEquals("point_ptr_t", global4.declaration().type().name());
        assertEquals("ppoint", global4.declaration().declarators().get(0).declarator().name());
    }

    @Test
    void parsesTypedefNamesInLocalDeclarations() {
        TranslationUnit unit = parse("typedef int my_int_t; int main() { my_int_t local_var = 1; return local_var; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(1));
        VariableDeclarationStatement declaration = assertInstanceOf(VariableDeclarationStatement.class, function.body().statements().get(0));
        assertEquals("my_int_t", declaration.declaration().type().name());
        assertEquals("local_var", declaration.declaration().declarators().get(0).declarator().name());
    }

    @Test
    void parsesSwitchCaseDefaultAndFallthroughLabels() {
        TranslationUnit unit = parse("int main() { switch (x) { case 1: case 2: y = 3; break; default: y = 4; } return y; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(0));
        SwitchStatement switchStatement = assertInstanceOf(SwitchStatement.class, function.body().statements().get(0));
        IdentifierExpression condition = assertInstanceOf(IdentifierExpression.class, switchStatement.expression());
        assertEquals("x", condition.name());

        CompoundStatement body = assertInstanceOf(CompoundStatement.class, switchStatement.body());
        CaseStatement caseOne = assertInstanceOf(CaseStatement.class, body.statements().get(0));
        IntegerLiteralExpression one = assertInstanceOf(IntegerLiteralExpression.class, caseOne.value());
        assertEquals("1", one.lexeme());

        CaseStatement caseTwo = assertInstanceOf(CaseStatement.class, caseOne.statement());
        IntegerLiteralExpression two = assertInstanceOf(IntegerLiteralExpression.class, caseTwo.value());
        assertEquals("2", two.lexeme());

        DefaultStatement defaultStatement = assertInstanceOf(DefaultStatement.class, body.statements().get(2));
        ExpressionStatement defaultExpr = assertInstanceOf(ExpressionStatement.class, defaultStatement.statement());
        assertInstanceOf(AssignmentExpression.class, defaultExpr.expression());
    }

    @Test
    void rejectsExternFunctionDefinition() {
        ParserException exception = org.junit.jupiter.api.Assertions.assertThrows(
            ParserException.class,
            () -> parse("extern int main() { return 0; }")
        );

        assertEquals("token@18: extern function definition is not supported near '{'", exception.getMessage());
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
        TranslationUnit unit = parse("enum Color { RED, GREEN, BLUE }; int main() { int x = RED + GREEN; return x; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(1));
        VariableDeclarationStatement decl = assertInstanceOf(VariableDeclarationStatement.class, function.body().statements().get(0));
        ExpressionInitializer initializer = assertInstanceOf(ExpressionInitializer.class, decl.declaration().declarators().get(0).initializer());
        BinaryExpression binary = assertInstanceOf(BinaryExpression.class, initializer.expression());
        assertEquals("+", binary.operator());
        IdentifierExpression left = assertInstanceOf(IdentifierExpression.class, binary.left());
        assertEquals("RED", left.name());
        IdentifierExpression right = assertInstanceOf(IdentifierExpression.class, binary.right());
        assertEquals("GREEN", right.name());
    }

    @Test
    void parsesEnumConstantInCaseLabel() {
        TranslationUnit unit = parse("enum Color { RED, GREEN }; int main() { switch (x) { case RED: return 1; case GREEN: return 2; } return 0; }");

        FunctionDefinition function = assertInstanceOf(FunctionDefinition.class, unit.declarations().get(1));
        SwitchStatement switchStmt = assertInstanceOf(SwitchStatement.class, function.body().statements().get(0));
        CompoundStatement body = assertInstanceOf(CompoundStatement.class, switchStmt.body());
        CaseStatement caseStmt = assertInstanceOf(CaseStatement.class, body.statements().get(0));
        IdentifierExpression caseValue = assertInstanceOf(IdentifierExpression.class, caseStmt.value());
        assertEquals("RED", caseValue.name());
    }

    private TranslationUnit parse(String source) {
        return parser.parse(lexer.tokenize(new SourceFile("sample.fc", source)));
    }
}
