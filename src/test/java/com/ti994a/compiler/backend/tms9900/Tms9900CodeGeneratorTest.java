package com.ti994a.compiler.backend.tms9900;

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

class Tms9900CodeGeneratorTest {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer analyzer = new SemanticAnalyzer();
    private final Tms9900CodeGenerator generator = new Tms9900CodeGenerator();

    @Test
    void generatesNativeEntryCallAndLiteralData() {
        Tms9900Module module = generate(
            "extern int fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\\n\"); return 0; }"
        );

        assertEquals(0, module.entryOffset());
        assertEquals(1, module.imports().size());
        assertEquals("fc_tputs", module.imports().get(0).name());
        assertTrue(module.functions().stream().anyMatch(function -> function.name().equals("fc_main")));
        assertTrue(module.functions().stream().anyMatch(function -> function.name().equals("main")));
        assertEquals(1, module.stringLiterals().size());
        assertEquals("hi\n", module.stringLiterals().get(0).decoded());
        assertTrue(module.textBytes().length > 0);
        assertTrue(module.dataBytes().length >= 4);

        Tms9900Module.NativeFunction entry = function(module, "fc_main");
        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(function -> function.name().equals("main"))
            .findFirst()
            .orElseThrow();
        assertStartsWith(entry, List.of(
            instruction("AI", "R10", ">FFFE"),
            instruction("MOV", "R11", "*R10"),
            instruction("AI", "R10", ">FFFE"),
            instruction("MOV", "R9", "*R10")
        ));
        assertTrue(entry.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("BL") && instruction.operands().equals(List.of("@main"))));
        assertEndsWith(entry, List.of(
            instruction("MOV", "*R10+", "R8"),
            instruction("MOV", "*R10+", "R9"),
            instruction("MOV", "*R10+", "R11"),
            instruction("B", "*R11")
        ));
        assertStartsWith(main, List.of(
            instruction("AI", "R10", ">FFFE"),
            instruction("MOV", "R11", "*R10"),
            instruction("AI", "R10", ">FFFC"),
            instruction("MOV", "R8", "@>0000(R10)")
        ));
        assertTrue(main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("MOV") && instruction.operands().equals(java.util.List.of("@>2000", "R9"))));
        assertTrue(main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("BL") && instruction.operands().equals(java.util.List.of("*R9"))));
        assertEndsWith(main, List.of(
            instruction("AI", "R10", ">0004"),
            instruction("MOV", "R9", "R8"),
            instruction("MOV", "*R10+", "R11"),
            instruction("B", "*R11")
        ));
    }

    @Test
    void preservesReturnRegisterAcrossInternalCalls() {
        Tms9900Module module = generate(
            "int helper() { return 7; } int main(char* args) { return helper(); }"
        );

        Tms9900Module.NativeFunction helper = function(module, "helper");
        Tms9900Module.NativeFunction main = function(module, "main");

        assertStartsWith(helper, List.of(
            instruction("AI", "R10", ">FFFE"),
            instruction("MOV", "R11", "*R10")
        ));
        assertEndsWith(helper, List.of(
            instruction("MOV", "R9", "R8"),
            instruction("MOV", "*R10+", "R11"),
            instruction("B", "*R11")
        ));
        assertTrue(main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("BL") && instruction.operands().equals(List.of("@helper"))));
        assertEndsWith(main, List.of(
            instruction("MOV", "R9", "R8"),
            instruction("MOV", "*R10+", "R11"),
            instruction("B", "*R11")
        ));
    }

    private Tms9900Module generate(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.tc", source)));
        ModuleIr ir = analyzer.analyze(unit);
        return generator.generate(ir);
    }

    private static Tms9900Module.NativeFunction function(Tms9900Module module, String name) {
        return module.functions().stream()
            .filter(function -> function.name().equals(name))
            .findFirst()
            .orElseThrow();
    }

    private static void assertStartsWith(Tms9900Module.NativeFunction function, List<List<String>> expected) {
        assertTrue(function.instructions().size() >= expected.size());
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i), instructionShape(function.instructions().get(i)));
        }
    }

    private static void assertEndsWith(Tms9900Module.NativeFunction function, List<List<String>> expected) {
        assertTrue(function.instructions().size() >= expected.size());
        int start = function.instructions().size() - expected.size();
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i), instructionShape(function.instructions().get(start + i)));
        }
    }

    private static List<String> instruction(String mnemonic, String... operands) {
        java.util.ArrayList<String> shape = new java.util.ArrayList<>();
        shape.add(mnemonic);
        shape.addAll(List.of(operands));
        return shape;
    }

    private static List<String> instructionShape(Tms9900Module.NativeInstruction instruction) {
        java.util.ArrayList<String> shape = new java.util.ArrayList<>();
        shape.add(instruction.mnemonic());
        shape.addAll(instruction.operands());
        return shape;
    }
}
