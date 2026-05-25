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

    private TranslationUnit parse(String source) {
        return parser.parse(lexer.tokenize(new SourceFile("sample.fc", source)));
    }
}
