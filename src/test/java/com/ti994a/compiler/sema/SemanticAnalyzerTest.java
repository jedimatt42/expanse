package com.ti994a.compiler.sema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import com.ti994a.compiler.parser.Parser;
import com.ti994a.compiler.sema.SemanticException;
import java.util.List;
import org.junit.jupiter.api.Test;

class SemanticAnalyzerTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer analyzer = new SemanticAnalyzer();

    @Test
    void analyzesValidProgramAndProducesModuleSummary() {
        ModuleIr module = analyze(
            "extern void fc_tputs(char* msg); "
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

        assertEquals("break used outside of a loop or switch", exception.getMessage());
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
            () -> analyze("extern void fc_tputs(char* msg); int main() { fc_tputs(); }")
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

    @Test
    void rejectsFcApiWithWrongReturnType() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("extern int fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\"); return 0; }")
        );

        assertEquals("FC API 'fc_tputs' return type mismatch: declared 'int' but expected 'void'", exception.getMessage());
    }

    @Test
    void rejectsFcApiWithWrongParameterType() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("extern void fc_tputs(int msg); int main(char* args) { fc_tputs(0); return 0; }")
        );

        assertEquals("FC API 'fc_tputs' parameter 0 type mismatch: declared 'int' but expected 'char*'", exception.getMessage());
    }

    @Test
    void rejectsFcApiWithWrongParameterCount() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("extern void fc_tputs(char* msg, int extra); int main(char* args) { fc_tputs(\"hi\", 0); return 0; }")
        );

        assertEquals("FC API 'fc_tputs' expects 1 parameters but declared 2", exception.getMessage());
    }

    @Test
    void rejectsUnsupportedFcApi() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("extern int fc_dsr_catalog(int* dsr, char* path, int vol_cb, int dir_cb); int main(char* args) { return fc_dsr_catalog(0, 0, 0, 0); }")
        );

        assertEquals("FC API 'fc_dsr_catalog' uses types not yet supported (structs or function pointers)", exception.getMessage());
    }

    @Test
    void acceptsCorrectFcApiDeclaration() {
        ModuleIr module = analyze(
            "extern void fc_tputs(char* msg); extern int fc_strlen(char* s); "
                + "int main(char* args) { fc_tputs(\"hi\"); return fc_strlen(args); }"
        );

        assertEquals(3, module.functionNames().size());
        assertEquals("fc_tputs", module.functionNames().get(0));
        assertEquals("fc_strlen", module.functionNames().get(1));
        assertEquals("main", module.functionNames().get(2));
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
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { ++42; return 0; }")
        );
        assertEquals("prefix '++' requires an lvalue", exception.getMessage());
    }

    @Test
    void rejectsPostfixIncrementOnNonLvalue() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { 42++; return 0; }")
        );
        assertEquals("'++' requires an lvalue", exception.getMessage());
    }

    @Test
    void rejectsPrefixIncrementOnPointer() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main(char* args) { ++args; return 0; }")
        );
        assertEquals("prefix '++' requires a numeric operand", exception.getMessage());
    }

    @Test
    void acceptsUnknownExternDeclarationWithoutValidation() {
        ModuleIr module = analyze(
            "extern int my_custom_api(int x, char* buf); "
                + "int main(char* args) { return my_custom_api(0, args); }"
        );

        assertEquals(2, module.functionNames().size());
        assertEquals("my_custom_api", module.functionNames().get(0));
        assertEquals("main", module.functionNames().get(1));
    }

    @Test
    void acceptsPointerAndHandleAggregateMemberAccess() {
        ModuleIr module = analyze(
            "struct Node { char tag; int value; }; "
                + "int main() { struct Node node; struct Node* p = &node; handle<struct Node> h; p->value = 7; return h->value + p->value; }"
        );

        assertEquals(List.of("struct Node"), module.aggregateNames());
        assertEquals(1, module.functionNames().size());
    }

    @Test
    void rejectsUnknownAggregateMember() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("struct Node { int value; }; int main() { struct Node node; return node.missing; }")
        );

        assertEquals("struct Node has no member 'missing'", exception.getMessage());
    }

    @Test
    void acceptsSwitchCaseDefaultAndBreak() {
        ModuleIr module = analyze("int main() { int x = 2; int y = 0; switch (x) { case 1: y = 1; break; case 2: y = 2; default: y = y + 1; break; } return y; }");
        assertEquals(1, module.functions().size());
    }

    @Test
    void rejectsCaseOutsideSwitch() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { case 1: return 0; }")
        );
        assertEquals("case used outside of a switch", exception.getMessage());
    }

    @Test
    void rejectsDuplicateCaseValues() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { switch (1) { case 1: return 1; case 1: return 2; } }")
        );
        assertEquals("duplicate case value 1", exception.getMessage());
    }

    @Test
    void rejectsMultipleDefaultLabels() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { switch (1) { default: return 1; default: return 2; } }")
        );
        assertEquals("switch may contain only one default label", exception.getMessage());
    }

    @Test
    void acceptsTypedefDeclarations() {
        ModuleIr module = analyze(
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
                + "}"
        );

        // Should have 2 functions (main and implicit return 0 at end)
        assertEquals(1, module.functions().size());
        // Should have 4 global variables
        assertEquals(4, module.globalNames().size());
        assertEquals(true, module.globalNames().contains("global_var"));
        assertEquals(true, module.globalNames().contains("ptr"));
        assertEquals(true, module.globalNames().contains("point"));
        assertEquals(true, module.globalNames().contains("ppoint"));
        // Should have 1 aggregate (the struct)
        assertEquals(1, module.aggregateNames().size());
        assertEquals(true, module.aggregateNames().contains("struct point_t"));
    }

    @Test
    void rejectsUndefinedTypedefName() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("missing_t value; int main() { return 0; }")
        );

        assertEquals("unknown type 'missing_t'", exception.getMessage());
    }

    @Test
    void acceptsEnumConstantsInExpressions() {
        ModuleIr module = analyze(
            "enum Color { RED, GREEN, BLUE }; "
                + "int main() { int x = RED; int y = GREEN + BLUE; return x + y; }"
        );

        assertEquals(1, module.functions().size());
    }

    @Test
    void acceptsEnumConstantsInCaseLabels() {
        ModuleIr module = analyze(
            "enum Color { RED, GREEN, BLUE }; "
                + "int main() { int x = 0; switch (x) { case RED: return 1; case GREEN: return 2; case BLUE: return 3; default: return 0; } }"
        );

        assertEquals(1, module.functions().size());
    }

    @Test
    void acceptsEnumConstantsWithExplicitValues() {
        ModuleIr module = analyze(
            "enum Flags { A = 1, B = 2, C = 4 }; "
                + "int main() { int x = A + B; return x; }"
        );

        assertEquals(1, module.functions().size());
    }

    @Test
    void rejectsDuplicateEnumConstantNames() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("enum Color { RED, RED, BLUE }; int main() { return 0; }")
        );

        assertEquals("enum constant 'RED' is defined more than once", exception.getMessage());
    }

    @Test
    void rejectsEnumConstantNameClashingWithGlobal() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int RED; enum Color { RED, GREEN }; int main() { return 0; }")
        );

        assertEquals("global variable 'RED' conflicts with enum constant 'RED'", exception.getMessage());
    }

    @Test
    void rejectsGlobalNameClashingWithEnumConstant() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("enum Color { RED, GREEN }; int RED; int main() { return 0; }")
        );

        assertEquals("global variable 'RED' conflicts with enum constant 'RED'", exception.getMessage());
    }

    private ModuleIr analyze(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.fc", source)));
        return analyzer.analyze(unit);
    }
}
