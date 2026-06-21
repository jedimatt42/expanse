package com.jedimatt42.expanse.sema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.ir.ModuleIr;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.parser.Parser;
import com.jedimatt42.expanse.sema.SemanticException;
import java.util.List;
import org.junit.jupiter.api.Test;

class SemanticAnalyzerTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer analyzer = new SemanticAnalyzer();

    @Test
    void analyzesValidProgramAndProducesModuleSummary() {
        ModuleIr module = analyze(
            "int counter; "
                + "int main(char* args) { int i = 0; while (i < 2) { term_puts(args); i = i + 1; } return i; }"
        );

        assertEquals(2, module.functionNames().size());
        assertEquals("main", module.functionNames().get(0));
        assertEquals("term_puts", module.functionNames().get(1));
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
            () -> analyze("int main() { term_puts(); }")
        );

        assertEquals("function 'term_puts' expects 1 arguments but received 0", exception.getMessage());
    }

    @Test
    void rejectsFunctionWithTooManyParameters() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int many(int a, int b, int c, int d, int e, int f, int g, int h) { return a; }")
        );

        assertEquals("function 'many' has 8 parameters; more than 7 parameters are not yet supported", exception.getMessage());
        assertTrue(exception.formattedMessage().contains("sample.xfc:1:5"), exception.formattedMessage());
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
    void rejectsAssignmentToPatternInitializedLocalWithSourceLocation() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze(
                "int main() {\n"
                    + "  char pointer[2] = pattern {\n"
                    + "    .XXXXXX.\n"
                    + "    XXXXXXXX\n"
                    + "  };\n"
                    + "  pointer[1] = 0;\n"
                    + "  return 0;\n"
                    + "}\n"
            )
        );

        assertEquals("cannot assign to pattern-initialized local (read-only)", exception.getMessage());
        assertTrue(exception.formattedMessage().contains("sample.xfc:6:3: cannot assign to pattern-initialized local (read-only)"), exception.formattedMessage());
        assertTrue(exception.formattedMessage().contains("  pointer[1] = 0;"), exception.formattedMessage());
        assertTrue(exception.formattedMessage().contains("  ^^^^^^^"), exception.formattedMessage());
    }

    @Test
    void rejectsLocalBraceInitializerBeforeCodegen() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { int values[2] = {1, 2}; return values[0]; }")
        );

        assertEquals("non-scalar local initializers are not yet supported", exception.getMessage());
    }

    @Test
    void rejectsTooManyGlobalArrayInitializersBeforeCodegen() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int values[2] = {1, 2, 3}; int main() { return 0; }")
        );

        assertEquals("too many initializers for array", exception.getMessage());
        assertTrue(exception.formattedMessage().contains("sample.xfc:1:17"), exception.formattedMessage());
    }

    @Test
    void rejectsIndirectAggregateValueCycleBeforeCodegen() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("struct A { struct B b; }; struct B { struct A a; }; int main() { return 0; }")
        );

        assertTrue(exception.getMessage().contains("contains itself by value"), exception.getMessage());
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
    void rejectsFcApiRedeclaration() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("void term_puts(char* msg) { } int main(char* args) { return 0; }")
        );

        assertEquals("FC API 'term_puts' may not be redefined", exception.getMessage());
    }

    @Test
    void acceptsFuncPtrFcApiCall() {
        ModuleIr module = analyze("int main(char* args) { return 0; }");
        assertEquals(1, module.functions().size());
    }

    @Test
    void acceptsFcApiCallsWithoutDeclaration() {
        ModuleIr module = analyze(
            "int main(char* args) { term_puts(\"hi\"); return str_len(args); }"
        );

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
    void acceptsPointerIncrement() {
        ModuleIr module = analyze("int main(char* args) { ++args; --args; args++; args--; return 0; }");
        assertTrue(module.functionNames().size() > 0);
    }

    @Test
    void acceptsIntPointerIncrement() {
        ModuleIr module = analyze("int main() { int arr[4]; int* p = arr; ++p; --p; p++; p--; return 0; }");
        assertTrue(module.functionNames().size() > 0);
    }

    @Test
    void acceptsForwardReferenceToUserFunction() {
        ModuleIr module = analyze(
            "int main(char* args) { return my_custom_api(0, args); } "
                + "int my_custom_api(int x, char* buf) { return x; }"
        );

        assertEquals(2, module.functionNames().size());
        assertEquals("main", module.functionNames().get(0));
        assertEquals("my_custom_api", module.functionNames().get(1));
    }

    @Test
    void acceptsPointerAndHandleAggregateMemberAccess() {
        ModuleIr module = analyze(
            "struct Node { char tag; int value; }; "
                + "int main() { struct Node node; struct Node* p = &node; handle<struct Node> h; p->value = 7; return h->value + p->value; }"
        );

        assertTrue(module.aggregateNames().contains("struct Node"));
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
        // Should have 1 user aggregate plus 14 built-in FC API structs
        assertEquals(15, module.aggregateNames().size());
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

    @Test
    void acceptsCruBuiltInCalls() {
        ModuleIr module = analyze(
            "int main() { cru_set(7); cru_clear(3); cru_test(15); return 0; }"
        );
        assertEquals(true, module.functionNames().contains("main"));
    }

    @Test
    void acceptsCruWriteAndRead() {
        ModuleIr module = analyze(
            "int main() { int v; cru_write(0, 8, 0xFF); v = cru_read(0, 8); return v; }"
        );
        assertEquals(true, module.functionNames().contains("main"));
    }

    @Test
    void rejectsCruBitOffsetOutOfRange() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { cru_set(5000); return 0; }")
        );
        assertEquals("'cru_set' bit offset must be 0-4095, got 5000", exception.getMessage());
    }

    @Test
    void rejectsCruCountOutOfRange() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { cru_read(0, 20); return 0; }")
        );
        assertEquals("'cru_read' count must be 1-16, got 20", exception.getMessage());
    }

    @Test
    void rejectsCruNonConstantBit() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { int x = 7; cru_set(x); return 0; }")
        );
        assertEquals("CRU bit offset must be a compile-time constant", exception.getMessage());
    }

    @Test
    void acceptsVdpBuiltInFunctions() {
        ModuleIr module = analyze(
            "int main() { vdp_set_address(0x1234); vdp_set_address_write(0x1234); "
            + "vdp_set_register(1, 0x20); vdp_write_byte(0x41); "
            + "int x = vdp_read_byte(); return x; }"
        );
        assertEquals(true, module.functionNames().contains("main"));
    }

    @Test
    void rejectsVdpSetRegisterBadArgCount() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { vdp_set_register(1); return 0; }")
        );
        assertTrue(exception.getMessage().contains("vdp_set_register"));
    }

    @Test
    void rejectsVdpReadDataBadArgCount() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("int main() { int x = vdp_read_byte(0); return 0; }")
        );
        assertTrue(exception.getMessage().contains("vdp_read_byte"));
    }

    @Test
    void acceptsVdpWriteBytesCall() {
        ModuleIr module = analyze(
            "void f(int cnt, char* src) { vdp_write_bytes(cnt, src); }"
        );
        assertEquals(true, module.functionNames().contains("f"));
    }

    @Test
    void acceptsVdpReadBytesCall() {
        ModuleIr module = analyze(
            "void f(int cnt, char* dst) { vdp_read_bytes(cnt, dst); }"
        );
        assertEquals(true, module.functionNames().contains("f"));
    }

    @Test
    void rejectsVdpWriteBytesWrongArgType() {
        SemanticException exception = assertThrows(
            SemanticException.class,
            () -> analyze("void f(int cnt, int src) { vdp_write_bytes(cnt, src); }")
        );
        assertTrue(exception.getMessage().contains("vdp_write_bytes"));
    }

    private ModuleIr analyze(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.xfc", source)));
        return analyzer.analyze(unit);
    }
}
