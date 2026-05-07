package com.ti994a.compiler.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import com.ti994a.compiler.parser.Parser;
import com.ti994a.compiler.sema.SemanticAnalyzer;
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

        Tms9900Module.NativeFunction main = module.functions().stream()
            .filter(function -> function.name().equals("main"))
            .findFirst()
            .orElseThrow();
        assertTrue(main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("MOV") && instruction.operands().equals(java.util.List.of("@>2000", "R9"))));
        assertTrue(main.instructions().stream().anyMatch(instruction -> instruction.mnemonic().equals("BL") && instruction.operands().equals(java.util.List.of("*R9"))));
    }

    private Tms9900Module generate(String source) {
        TranslationUnit unit = parser.parse(lexer.tokenize(new SourceFile("sample.tc", source)));
        ModuleIr ir = analyzer.analyze(unit);
        return generator.generate(ir);
    }
}
