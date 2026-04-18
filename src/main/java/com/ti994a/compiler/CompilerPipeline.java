package com.ti994a.compiler;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.bytecode.BytecodeGenerator;
import com.ti994a.compiler.bytecode.BytecodeModule;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import com.ti994a.compiler.pack.ExecutableImage;
import com.ti994a.compiler.pack.ExecutablePacker;
import com.ti994a.compiler.parser.Parser;
import com.ti994a.compiler.sema.SemanticAnalyzer;

public final class CompilerPipeline {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer semanticAnalyzer = new SemanticAnalyzer();
    private final BytecodeGenerator bytecodeGenerator = new BytecodeGenerator();
    private final ExecutablePacker executablePacker = new ExecutablePacker();

    public CompilationArtifacts compile(String sourceName, String sourceText, String programFileName) {
        TranslationUnit translationUnit = parser.parse(lexer.tokenize(new SourceFile(sourceName, sourceText)));
        ModuleIr moduleIr = semanticAnalyzer.analyze(translationUnit);
        BytecodeModule bytecodeModule = bytecodeGenerator.generate(moduleIr);
        ExecutableImage executableImage = executablePacker.pack(bytecodeModule);
        byte[] tifilesProgram = executablePacker.packProgramFile(programFileName, bytecodeModule);
        return new CompilationArtifacts(bytecodeModule, executableImage, tifilesProgram);
    }

    public record CompilationArtifacts(
        BytecodeModule bytecodeModule,
        ExecutableImage executableImage,
        byte[] tifilesProgram
    ) {
    }
}
