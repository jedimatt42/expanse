package com.jedimatt42.expanse;

import com.jedimatt42.expanse.ast.TranslationUnit;
import com.jedimatt42.expanse.backend.tms9900.Tms9900CodeGenerator;
import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import com.jedimatt42.expanse.ir.ConstantFolder;
import com.jedimatt42.expanse.ir.ModuleIr;
import com.jedimatt42.expanse.lexer.Lexer;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.lexer.Token;
import com.jedimatt42.expanse.pack.ExecutableImage;
import com.jedimatt42.expanse.pack.ExecutablePacker;
import com.jedimatt42.expanse.parser.Parser;
import com.jedimatt42.expanse.sema.SemanticAnalyzer;
import java.util.ArrayList;
import java.util.List;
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
        return buildNativeModule(List.of(new SourceFile(sourceName, sourceText)), forcedBanks);
    }

    public Tms9900Module buildNativeModule(List<SourceFile> sources, Map<String, Integer> forcedBanks) {
        List<Token> allTokens = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            List<Token> fileTokens = lexer.tokenize(sources.get(i));
            if (i < sources.size() - 1) {
                fileTokens = fileTokens.subList(0, fileTokens.size() - 1);
            }
            allTokens.addAll(fileTokens);
        }
        TranslationUnit translationUnit = parser.parse(allTokens);
        ModuleIr moduleIr = semanticAnalyzer.analyze(translationUnit);
        ModuleIr ir = ConstantFolder.fold(moduleIr);
        for (int i = 0; i < 2; i++) {
            ir = ConstantFolder.propagateConstants(ir);
            ir = ConstantFolder.fold(ir);
        }
        return codeGenerator.generate(ir, forcedBanks);
    }

    public CompilationArtifacts compile(String sourceName, String sourceText, String programFileName) {
        return compile(sourceName, sourceText, programFileName, Map.of());
    }

    public CompilationArtifacts compile(String sourceName, String sourceText, String programFileName, Map<String, Integer> forcedBanks) {
        return compile(List.of(new SourceFile(sourceName, sourceText)), programFileName, forcedBanks);
    }

    public CompilationArtifacts compile(List<SourceFile> sources, String programFileName, Map<String, Integer> forcedBanks) {
        return compile(sources, programFileName, forcedBanks, false);
    }

    public CompilationArtifacts compile(List<SourceFile> sources, String programFileName, Map<String, Integer> forcedBanks, boolean notScreenSafe) {
        Tms9900Module nativeModule = buildNativeModule(sources, forcedBanks);
        ExecutableImage executableImage = executablePacker.pack(nativeModule, notScreenSafe);
        byte[] tifilesProgram = executablePacker.packProgramFile(programFileName, nativeModule, notScreenSafe);
        return new CompilationArtifacts(nativeModule, executableImage, tifilesProgram);
    }

    public record CompilationArtifacts(
        Tms9900Module nativeModule,
        ExecutableImage executableImage,
        byte[] tifilesProgram
    ) {
    }
}
