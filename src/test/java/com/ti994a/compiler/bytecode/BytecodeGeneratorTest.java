package com.ti994a.compiler.bytecode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import com.ti994a.compiler.parser.Parser;
import com.ti994a.compiler.sema.SemanticAnalyzer;
import java.util.List;
import org.junit.jupiter.api.Test;

class BytecodeGeneratorTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer analyzer = new SemanticAnalyzer();
    private final BytecodeGenerator generator = new BytecodeGenerator();

    @Test
    void generatesImportsGlobalsAndEntryFunction() {
        BytecodeModule module = generate(
            "extern int fc_tputs(char* msg); "
                + "int counter = 1; "
                + "int main(char* args) { fc_tputs(args); return counter; }"
        );

        assertEquals(1, module.version());
        assertEquals(0, module.entryFunctionId());
        assertEquals(1, module.imports().size());
        assertEquals("fc_tputs", module.imports().get(0).name());
        assertEquals(1, module.imports().get(0).ordinal());
        assertEquals(1, module.globals().size());
        assertEquals("counter", module.globals().get(0).name());
        assertEquals(1, module.functions().size());

        BytecodeModule.BytecodeFunction main = module.functions().get(0);
        assertEquals("main", main.name());
        assertEquals(1, main.parameterCount());

        List<Opcode> opcodes = main.instructions().stream().map(BytecodeModule.BytecodeInstruction::opcode).toList();
        assertEquals(List.of(Opcode.LOAD_ARG, Opcode.CALL_IMPORT, Opcode.POP, Opcode.LOAD_GLOBAL_I16, Opcode.RET_VAL), opcodes);
    }

    @Test
    void generatesLiteralPoolLocalsAndControlFlow() {
        BytecodeModule module = generate(
            "extern int fc_tputs(char* msg); "
                + "int main() { int i = 0; while (i < 1) { fc_tputs(\"hi\"); i = i + 1; } return 0; }"
        );

        assertEquals(1, module.stringLiterals().size());
        assertEquals("\"hi\"", module.stringLiterals().get(0));

        BytecodeModule.BytecodeFunction main = module.functions().get(0);
        assertEquals(1, main.localCount());
        assertTrue(main.maxEvalStack() >= 2);

        List<Opcode> opcodes = main.instructions().stream().map(BytecodeModule.BytecodeInstruction::opcode).toList();
        assertTrue(opcodes.contains(Opcode.STORE_LOCAL));
        assertTrue(opcodes.contains(Opcode.JZ));
        assertTrue(opcodes.contains(Opcode.JMP));
        assertTrue(opcodes.contains(Opcode.ADDR_LITERAL));
        assertTrue(opcodes.contains(Opcode.CALL_IMPORT));
    }

    @Test
    void generatesShortCircuitLogicalOperators() {
        BytecodeModule module = generate(
            "int main() { int a = 0; int b = 1; int c = a && b; int d = a || b; return d; }"
        );

        List<Opcode> opcodes = module.functions().get(0).instructions().stream().map(BytecodeModule.BytecodeInstruction::opcode).toList();
        assertTrue(opcodes.contains(Opcode.JZ));
        assertTrue(opcodes.contains(Opcode.JNZ));
        assertTrue(opcodes.contains(Opcode.PUSH_TRUE));
        assertTrue(opcodes.contains(Opcode.PUSH_FALSE));
        assertEquals(0, opcodes.stream().filter(opcode -> opcode == Opcode.MUL_I16).count());
        assertEquals(0, opcodes.stream().filter(opcode -> opcode == Opcode.ADD_I16).count());
    }

    @Test
    void generatesCompoundAssignmentArithmetic() {
        BytecodeModule module = generate(
            "int main() { int a = 4; a += 3; a -= 1; a *= 2; a /= 3; a %= 2; return a; }"
        );

        List<Opcode> opcodes = module.functions().get(0).instructions().stream().map(BytecodeModule.BytecodeInstruction::opcode).toList();
        assertTrue(opcodes.contains(Opcode.ADD_I16));
        assertTrue(opcodes.contains(Opcode.SUB_I16));
        assertTrue(opcodes.contains(Opcode.MUL_I16));
        assertTrue(opcodes.contains(Opcode.DIV_I16));
        assertTrue(opcodes.contains(Opcode.MOD_I16));
        assertTrue(opcodes.stream().filter(opcode -> opcode == Opcode.STORE_LOCAL).count() >= 6);
    }

    @Test
    void generatesPointerArithmeticWithScaledIndexing() {
        BytecodeModule module = generate(
            "int main(char* args) { char* p = args + 1; char* q = 2 + args; char* r = args - 1; return 0; }"
        );

        List<Opcode> opcodes = module.functions().get(0).instructions().stream().map(BytecodeModule.BytecodeInstruction::opcode).toList();
        assertTrue(opcodes.contains(Opcode.INDEX_ADDR));
        assertTrue(opcodes.contains(Opcode.SWAP));
        assertTrue(opcodes.contains(Opcode.NEG_I16));
    }

    private BytecodeModule generate(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.tc", source)));
        ModuleIr ir = analyzer.analyze(unit);
        return generator.generate(ir);
    }
}
