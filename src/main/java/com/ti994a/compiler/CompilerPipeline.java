package com.ti994a.compiler;

import com.ti994a.compiler.ast.TranslationUnit;
import com.ti994a.compiler.backend.tms9900.Tms9900CodeGenerator;
import com.ti994a.compiler.backend.tms9900.Tms9900Module;
import com.ti994a.compiler.ir.ModuleIr;
import com.ti994a.compiler.lexer.Lexer;
import com.ti994a.compiler.lexer.SourceFile;
import com.ti994a.compiler.pack.ExecutableImage;
import com.ti994a.compiler.pack.ExecutablePacker;
import com.ti994a.compiler.parser.Parser;
import com.ti994a.compiler.sema.SemanticAnalyzer;
import java.util.Map;

public final class CompilerPipeline {
    private final Lexer lexer = new Lexer();
    private final Parser parser = new Parser();
    private final SemanticAnalyzer semanticAnalyzer = new SemanticAnalyzer();
    private final Tms9900CodeGenerator codeGenerator = new Tms9900CodeGenerator();
    private final ExecutablePacker executablePacker = new ExecutablePacker();

    public Tms9900Module buildNativeModule(String sourceName, String sourceText) {
        return buildNativeModule(sourceName, sourceText, Map.of());
    }

    public Tms9900Module buildNativeModule(String sourceName, String sourceText, Map<String, Integer> forcedBanks) {
        TranslationUnit translationUnit = parser.parse(lexer.tokenize(new SourceFile(sourceName, sourceText)));
        ModuleIr moduleIr = semanticAnalyzer.analyze(translationUnit);
        return codeGenerator.generate(moduleIr, forcedBanks);
    }

    public CompilationArtifacts compile(String sourceName, String sourceText, String programFileName) {
        return compile(sourceName, sourceText, programFileName, Map.of());
    }

    public CompilationArtifacts compile(String sourceName, String sourceText, String programFileName, Map<String, Integer> forcedBanks) {
        Tms9900Module nativeModule = buildNativeModule(sourceName, sourceText, forcedBanks);
        ExecutableImage executableImage = executablePacker.pack(nativeModule);
        byte[] tifilesProgram = executablePacker.packProgramFile(programFileName, nativeModule);
        return new CompilationArtifacts(nativeModule, executableImage, tifilesProgram);
    }

    public record CompilationArtifacts(
        Tms9900Module nativeModule,
        ExecutableImage executableImage,
        byte[] tifilesProgram
    ) {
    }
}
