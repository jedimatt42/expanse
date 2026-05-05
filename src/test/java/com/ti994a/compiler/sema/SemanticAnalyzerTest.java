package com.ti994a.compiler.sema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import com.ti994a.compiler.parser.Parser;
import org.junit.jupiter.api.Test;

class SemanticAnalyzerTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer analyzer = new SemanticAnalyzer();

    @Test
    void analyzesValidProgramAndProducesModuleSummary() {
        ModuleIr module = analyze(
            "extern int fc_tputs(char* msg); "
                + "int counter; "
                + "int main(char* args) { int i = 0; while (i < 2) { fc_tputs(args); i = i + 1; } return i; }"
        );

        assertEquals(2, module.functionNames().size());
        assertEquals("fc_tputs", module.functionNames().get(0));
        assertEquals("main", module.functionNames().get(1));
        assertEquals(1, module.globalNames().size());
        assertEquals("counter", module.globalNames().get(0));
    }

    @Test
    void rejectsUndefinedIdentifier() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { return missing; }")
        );

        assertEquals("undefined identifier 'missing'", exception.getMessage());
    }

    @Test
    void rejectsBreakOutsideLoop() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { break; return 0; }")
        );

        assertEquals("break used outside of a loop", exception.getMessage());
    }

    @Test
    void rejectsVoidVariableDeclaration() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { void bad; return 0; }")
        );

        assertEquals("local variable 'bad' may not have plain void type", exception.getMessage());
    }

    @Test
    void rejectsWrongArgumentCount() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("extern int fc_tputs(char* msg); int main() { return fc_tputs(); }")
        );

        assertEquals("function 'fc_tputs' expects 1 arguments but received 0", exception.getMessage());
    }

    @Test
    void rejectsAssignmentToArrayVariable() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { int items[2]; items = 1; return 0; }")
        );

        assertEquals("assignment target is not assignable", exception.getMessage());
    }

    @Test
    void rejectsVoidFunctionReturningAValue() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("void main() { return 1; }")
        );

        assertEquals("void function may not return a value", exception.getMessage());
    }

    @Test
    void rejectsNonNumericCompoundMultiplyAssignment() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main(char* args) { char* p = args; p *= 2; return 0; }")
        );

        assertEquals("operator '*=' requires numeric operands", exception.getMessage());
    }

    private ModuleIr analyze(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.tc", source)));
        return analyzer.analyze(unit);
    }
}
