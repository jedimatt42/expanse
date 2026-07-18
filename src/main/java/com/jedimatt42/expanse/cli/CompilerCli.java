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
import java.util.ArrayList;
import java.util.List;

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
        Path programPath = null;
        Path dumpPath = null;
        boolean rawMode = false;
        boolean notScreenSafe = false;
        boolean quiet = false;
        List<Path> sourcePaths = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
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
            } else if (arg.equals("--quiet")) {
                quiet = true;
            } else if (arg.startsWith("--")) {
                error.println("error: unexpected argument " + arg);
                printUsage();
                return 1;
            } else {
                sourcePaths.add(Path.of(arg));
            }
        }

        if (sourcePaths.isEmpty()) {
            error.println("error: at least one source file is required");
            printUsage();
            return 1;
        }

        if (programPath == null) {
            error.println("error: --output is required");
            printUsage();
            return 1;
        }

        if (!quiet) {
            Version.printBanner();
        }

        try {
            List<SourceFile> sources = new ArrayList<>();
            for (Path p : sourcePaths) {
                String sourceText = Files.readString(p, StandardCharsets.UTF_8);
                sources.add(new SourceFile(p.toString(), sourceText));
            }
            CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
                sources,
                programPath.getFileName().toString(),
                notScreenSafe
            );

            Files.createDirectories(parentOrCurrent(programPath));
            if (rawMode) {
                Files.write(programPath, artifacts.executableImage().bytes());
                if (!quiet) output.println("wrote raw image: " + programPath);
            } else {
                Files.write(programPath, artifacts.tifilesProgram());
                if (!quiet) output.println("wrote program: " + programPath);
            }

            if (dumpPath != null) {
                Files.createDirectories(parentOrCurrent(dumpPath));
                Files.writeString(dumpPath, new Tms9900ModuleDumper().dump(artifacts.nativeModule()));
                if (!quiet) output.println("wrote dump: " + dumpPath);
            }

            if (!quiet) {
                output.println("functions: " + artifacts.nativeModule().functions().size());
                output.println("imports: " + artifacts.nativeModule().imports().size());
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

    private static Path parentOrCurrent(Path path) {
        Path parent = path.getParent();
        return parent == null ? Path.of(".") : parent;
    }

    private void printUsage() {
        output.println("Usage:");
        output.println("  expanse [options] <source.xfc>...");
        output.println("  expanse --lsp");
        output.println();
        output.println("Options:");
        output.println("  --output <file>             Output file path (required)");
        output.println("  --raw                       Write raw executable instead of TIFILES PROGRAM");
        output.println("  --dump <dumpfile>           Write disassembly dump to file");
        output.println("  --not-screen-safe           Mark program as not screen-safe (default: screen-safe)");
        output.println("  --quiet                     Suppress banner and summary output for automated builds");
        output.println("  --lsp                       Run as a Language Server Protocol server over stdio");
        output.println("  --version, -V               Print version and exit");
        output.println("  --help, -h                  Print this help and exit");
        output.println();
        output.println("Bank assignment:");
        output.println("  Use @bank(N) before a function definition to place it in a specific SAMS bank.");
    }
}
