package com.ti994a.compiler.cli;

import com.ti994a.compiler.CompilerPipeline;
import com.ti994a.compiler.backend.tms9900.Tms9900Module;
import com.ti994a.compiler.backend.tms9900.Tms9900ModuleDumper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CompilerCli {
    public int run(String[] args) {
        if (args.length == 0 || args[0].equals("help") || args[0].equals("--help") || args[0].equals("-h")) {
            printUsage();
            return 0;
        }

        if (args[0].equals("compile")) {
            return compile(args);
        }
        if (args[0].equals("dump-module")) {
            return dumpModule(args);
        }

        System.err.println("Unknown command: " + args[0]);
        printUsage();
        return 1;
    }

    private int compile(String[] args) {
        if (args.length < 3 || args.length > 4) {
            printUsage();
            return 1;
        }

        Path sourcePath = Path.of(args[1]);
        Path programPath = Path.of(args[2]);
        Path rawPath = args.length == 4 ? Path.of(args[3]) : defaultRawPath(programPath);

        try {
            String sourceText = Files.readString(sourcePath, StandardCharsets.UTF_8);
            CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
                sourcePath.toString(),
                sourceText,
                programPath.getFileName().toString()
            );

            Path programParent = parentOrCurrent(programPath);
            Path rawParent = parentOrCurrent(rawPath);
            Files.createDirectories(programParent);
            Files.createDirectories(rawParent);
            Files.write(programPath, artifacts.tifilesProgram());
            Files.write(rawPath, artifacts.executableImage().bytes());

            System.out.println("wrote program: " + programPath);
            System.out.println("wrote raw image: " + rawPath);
            System.out.println("functions: " + artifacts.nativeModule().functions().size());
            System.out.println("imports: " + artifacts.nativeModule().imports().size());
            return 0;
        } catch (IOException exception) {
            System.err.println("I/O error: " + exception.getMessage());
            return 1;
        } catch (RuntimeException exception) {
            System.err.println("compile error: " + exception.getMessage());
            return 1;
        }
    }

    private int dumpModule(String[] args) {
        if (args.length != 2) {
            printUsage();
            return 1;
        }

        Path sourcePath = Path.of(args[1]);
        try {
            String sourceText = Files.readString(sourcePath, StandardCharsets.UTF_8);
            Tms9900Module module = new CompilerPipeline().buildNativeModule(sourcePath.toString(), sourceText);
            System.out.print(new Tms9900ModuleDumper().dump(module));
            return 0;
        } catch (IOException exception) {
            System.err.println("I/O error: " + exception.getMessage());
            return 1;
        } catch (RuntimeException exception) {
            System.err.println("compile error: " + exception.getMessage());
            return 1;
        }
    }

    private static Path defaultRawPath(Path programPath) {
        String fileName = programPath.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return parentOrCurrent(programPath).resolve(base + ".bin");
    }

    private static Path parentOrCurrent(Path path) {
        Path parent = path.getParent();
        return parent == null ? Path.of(".") : parent;
    }

    private static void printUsage() {
        System.out.println("Usage:");
        System.out.println("  compiler-sams compile <source.tc> <output-program> [output-bin]");
        System.out.println("  compiler-sams dump-module <source.tc>");
    }
}
