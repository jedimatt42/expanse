package com.jedimatt42.expanse.cli;

import com.jedimatt42.expanse.CompilerPipeline;
import com.jedimatt42.expanse.backend.tms9900.Tms9900ModuleDumper;
import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.lexer.LexerException;
import com.jedimatt42.expanse.lexer.SourceFile;
import com.jedimatt42.expanse.lsp.LanguageServerMain;
import com.jedimatt42.expanse.parser.ParserException;
import com.jedimatt42.expanse.sema.SemanticException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CompilerCli {
    private final InputStream input;
    private final PrintStream output;
    private final PrintStream error;

    public CompilerCli() {
        this(System.in, System.out, System.err);
    }

    CompilerCli(InputStream input, PrintStream output, PrintStream error) {
        this.input = input;
        this.output = output;
        this.error = error;
    }

    public int run(String[] args) {
        if (args.length >= 1 && args[0].equals("--lsp")) {
            if (args.length != 1) {
                error.println("error: --lsp cannot be combined with compile options");
                return 1;
            }
            return new LanguageServerMain().run(input, output, error);
        }

        if (args.length >= 1 && (args[0].equals("--version") || args[0].equals("-V"))) {
            Version.printVersion();
            return 0;
        }

        if (args.length == 0 || args[0].equals("help") || args[0].equals("--help") || args[0].equals("-h")) {
            printUsage();
            return 0;
        }

        return compile(args);
    }

    private int compile(String[] args) {
        if (args.length < 1) {
            printUsage();
            return 1;
        }

        Path sourcePath = Path.of(args[0]);
        Path programPath = null;
        Path dumpPath = null;
        boolean rawMode = false;
        boolean notScreenSafe = false;
        Map<String, Integer> forcedBanks = new LinkedHashMap<>();

        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--output")) {
                i++;
                if (i >= args.length) {
                    error.println("error: --output requires a path argument");
                    return 1;
                }
                programPath = Path.of(args[i]);
            } else if (arg.equals("--dump")) {
                i++;
                if (i >= args.length) {
                    error.println("error: --dump requires a path argument");
                    return 1;
                }
                dumpPath = Path.of(args[i]);
            } else if (arg.equals("--raw")) {
                rawMode = true;
            } else if (arg.equals("--not-screen-safe")) {
                notScreenSafe = true;
            } else if (arg.equals("--bank")) {
                i++;
                if (i >= args.length) {
                    error.println("error: --bank requires <function>:<bankId>");
                    return 1;
                }
                if (!addBankForce(forcedBanks, args[i])) return 1;
            } else {
                error.println("error: unexpected argument " + arg);
                printUsage();
                return 1;
            }
        }

        if (programPath == null) {
            error.println("error: --output is required");
            printUsage();
            return 1;
        }

        Version.printBanner();

        try {
            String sourceText = Files.readString(sourcePath, StandardCharsets.UTF_8);
            List<SourceFile> sources = List.of(new SourceFile(sourcePath.toString(), sourceText));
            CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
                sources,
                programPath.getFileName().toString(),
                forcedBanks,
                notScreenSafe
            );

            Files.createDirectories(parentOrCurrent(programPath));
            if (rawMode) {
                Files.write(programPath, artifacts.executableImage().bytes());
                output.println("wrote raw image: " + programPath);
            } else {
                Files.write(programPath, artifacts.tifilesProgram());
                output.println("wrote program: " + programPath);
            }

            if (dumpPath != null) {
                Files.createDirectories(parentOrCurrent(dumpPath));
                Files.writeString(dumpPath, new Tms9900ModuleDumper().dump(artifacts.nativeModule()));
                output.println("wrote dump: " + dumpPath);
            }

            output.println("functions: " + artifacts.nativeModule().functions().size());
            output.println("imports: " + artifacts.nativeModule().imports().size());
            if (!forcedBanks.isEmpty()) {
                output.println("banks: " + artifacts.nativeModule().samsPageCount() / 2);
                for (var fn : artifacts.nativeModule().functions()) {
                    output.println("  " + fn.name() + " -> bank " + fn.bankId());
                }
            }
            return 0;
        } catch (IOException exception) {
            error.println("I/O error: " + exception.getMessage());
            return 1;
        } catch (RuntimeException exception) {
            error.println("compile error: " + formattedCompileError(exception));
            return 1;
        }
    }

    private static String formattedCompileError(RuntimeException exception) {
        if (exception instanceof LexerException lexerException) {
            return lexerException.formattedMessage();
        }
        if (exception instanceof ParserException parserException) {
            return parserException.formattedMessage();
        }
        if (exception instanceof SemanticException semanticException) {
            return semanticException.formattedMessage();
        }
        if (exception instanceof CompilerDiagnosticException diagnosticException) {
            return diagnosticException.formattedMessage();
        }
        return exception.getMessage();
    }

    private boolean addBankForce(Map<String, Integer> forcedBanks, String arg) {
        String[] parts = arg.split(":");
        if (parts.length != 2) {
            error.println("error: --bank requires <function>:<bankId>, got " + arg);
            return false;
        }
        try {
            int bankId = Integer.parseInt(parts[1]);
            forcedBanks.put(parts[0], bankId);
            return true;
        } catch (NumberFormatException e) {
            error.println("error: invalid bank ID in " + arg);
            return false;
        }
    }

    private static Path parentOrCurrent(Path path) {
        Path parent = path.getParent();
        return parent == null ? Path.of(".") : parent;
    }

    private void printUsage() {
        output.println("Usage:");
        output.println("  expanse <source.xfc> --output <file> [--raw] [--dump <dumpfile>] [--not-screen-safe] [--bank <function>:<bankId>]...");
        output.println("  expanse --lsp");
        output.println();
        output.println("Options:");
        output.println("  --output <file>             Output file path (required for compile mode)");
        output.println("  --raw                       Write raw executable instead of TIFILES PROGRAM");
        output.println("  --dump <dumpfile>           Write disassembly dump to file");
        output.println("  --not-screen-safe           Mark program as not screen-safe (default: screen-safe)");
        output.println("  --bank <function>:<bankId>  Force function into a specific SAMS bank (repeatable)");
        output.println("  --lsp                       Run as a Language Server Protocol server over stdio");
    }
}
