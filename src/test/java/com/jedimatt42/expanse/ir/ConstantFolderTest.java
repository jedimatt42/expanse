package com.jedimatt42.expanse.ir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.parser.Parser;
import com.jedimatt42.expanse.sema.SemanticAnalyzer;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConstantFolderTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer analyzer = new SemanticAnalyzer();

    private ModuleIr optimize(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
        ModuleIr ir = analyzer.analyze(unit);
        ir = ConstantFolder.fold(ir);
        for (int i = 0; i < 2; i++) {
            ir = ConstantFolder.propagateConstants(ir);
            ir = ConstantFolder.fold(ir);
        }
        return ir;
    }

    @Test
    void foldsArithmetic() {
        ModuleIr ir = optimize("int main() { return 2 + 3; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(0));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("5", lit.lexeme());
    }

    @Test
    void foldsCompoundExpression() {
        ModuleIr ir = optimize("int main() { return (2 + 3) * 4 - 1; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(0));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("19", lit.lexeme());
    }

    @Test
    void foldsMultiplyByZero() {
        ModuleIr ir = optimize("int main() { return 42 * 0; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(0));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("0", lit.lexeme());
    }

    @Test
    void foldsModuloByOne() {
        ModuleIr ir = optimize("int main() { return 99 % 1; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(0));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("0", lit.lexeme());
    }

    @Test
    void propagatesLocalVarDeclIntoReturn() {
        ModuleIr ir = optimize("int main() { int x = 5; return x; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(1));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("5", lit.lexeme());
    }

    @Test
    void propagatesThroughExpression() {
        ModuleIr ir = optimize("int main() { int x = 5; return x + 3; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(1));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("8", lit.lexeme());
    }

    @Test
    void propagatesChainedLocals() {
        ModuleIr ir = optimize("int main() { int a = 3; int b = a + 1; return b + 2; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("6", lit.lexeme());
    }

    @Test
    void tracksReassignedConstant() {
        ModuleIr ir = optimize("int main() { int x = 5; x = 10; return x; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ret.expression());
        assertEquals("10", lit.lexeme());
    }

    @Test
    void doesNotPropagatePastFunctionCall() {
        ModuleIr ir = optimize(
            "int helper() { return 0; }"
                + "int main(char* args) { int x = 5; helper(); return x; }"
        );
        ModuleIr.FunctionIr main = ir.functions().get(1);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
        ModuleIr.ReferenceIr ref = assertInstanceOf(ModuleIr.ReferenceIr.class, ret.expression());
        assertEquals("x", ref.name());
    }

    @Test
    void doesNotPropagatePastPostfixIncrement() {
        ModuleIr ir = optimize("int main() { int x = 5; x++; return x; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
        ModuleIr.ReferenceIr ref = assertInstanceOf(ModuleIr.ReferenceIr.class, ret.expression());
        assertEquals("x", ref.name());
    }

    @Test
    void doesNotPropagatePastPrefixIncrement() {
        ModuleIr ir = optimize("int main() { int x = 5; ++x; return x; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
        ModuleIr.ReferenceIr ref = assertInstanceOf(ModuleIr.ReferenceIr.class, ret.expression());
        assertEquals("x", ref.name());
    }

    @Test
    void doesNotPropagateParameter() {
        ModuleIr ir = optimize("int main(char* args) { return args[0]; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(0));
        ModuleIr.IndexIr idx = assertInstanceOf(ModuleIr.IndexIr.class, ret.expression());
        ModuleIr.ReferenceIr ref = assertInstanceOf(ModuleIr.ReferenceIr.class, idx.target());
        assertEquals("args", ref.name());
    }

    @Test
    void propagatesIntoIfCondition() {
        ModuleIr ir = optimize(
            "int main() { int x = 1; if (x) { return 10; } return 20; }"
        );
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.IfIr ifStmt = assertInstanceOf(ModuleIr.IfIr.class, main.body().statements().get(1));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ifStmt.condition());
        assertEquals("1", lit.lexeme());
    }

    @Test
    void stopsPropagationAtBranchModification() {
        ModuleIr ir = optimize(
            "int main() { int x = 1; if (x) { x = 2; } return x; }"
        );
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
        ModuleIr.ReferenceIr ref = assertInstanceOf(ModuleIr.ReferenceIr.class, ret.expression());
        assertEquals("x", ref.name());
    }

    @Test
    void propagatesThroughWhileCondition() {
        ModuleIr ir = optimize(
            "int main() { int x = 0; while (x) { return 1; } return 2; }"
        );
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.WhileIr whileStmt = assertInstanceOf(ModuleIr.WhileIr.class, main.body().statements().get(1));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, whileStmt.condition());
        assertEquals("0", lit.lexeme());
    }

    @Test
    void noChangeForGlobalReference() {
        ModuleIr ir = optimize("int g = 10; int main() { return g; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(0));
        ModuleIr.ReferenceIr ref = assertInstanceOf(ModuleIr.ReferenceIr.class, ret.expression());
        assertEquals("g", ref.name());
    }

    @Test
    void doesNotPropagateAddressOf() {
        ModuleIr ir = optimize("int main() { int x = 5; int* p = &x; return *p; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.ReturnIr ret = assertInstanceOf(ModuleIr.ReturnIr.class, main.body().statements().get(2));
        ModuleIr.UnaryIr deref = assertInstanceOf(ModuleIr.UnaryIr.class, ret.expression());
        assertEquals("*", deref.operator());
        ModuleIr.ReferenceIr ref = assertInstanceOf(ModuleIr.ReferenceIr.class, deref.operand());
        assertEquals("p", ref.name());
    }

    @Test
    void propagatesBoolLocal() {
        ModuleIr ir = optimize("int main() { bool flag = 1; if (flag) { return 10; } return 20; }");
        ModuleIr.FunctionIr main = ir.functions().get(0);
        ModuleIr.IfIr ifStmt = assertInstanceOf(ModuleIr.IfIr.class, main.body().statements().get(1));
        ModuleIr.IntegerLiteralIr lit = assertInstanceOf(ModuleIr.IntegerLiteralIr.class, ifStmt.condition());
        assertEquals("1", lit.lexeme());
    }
}