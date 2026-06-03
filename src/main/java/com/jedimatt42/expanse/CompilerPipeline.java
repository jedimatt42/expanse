package com.jedimatt42.expanse;

import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.backend.tms9900.Tms9900CodeGenerator;
import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import com.jedimatt42.expanse.ir.ModuleIr;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.pack.ExecutableImage;
import com.jedimatt42.expanse.pack.ExecutablePacker;
import com.jedimatt42.expanse.parser.Parser;
import com.jedimatt42.expanse.sema.SemanticAnalyzer;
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
