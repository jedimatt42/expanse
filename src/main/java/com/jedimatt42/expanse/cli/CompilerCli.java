package com.jedimatt42.expanse.cli;

import com.jedimatt42.expanse.CompilerPipeline;
import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import com.jedimatt42.expanse.backend.tms9900.Tms9900ModuleDumper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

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
        if (args.length < 3) {
            printUsage();
            return 1;
        }

        Path sourcePath = Path.of(args[1]);
        Path programPath = Path.of(args[2]);

        // Parse optional [output-bin], [output-dump], and --bank flags
        Path rawPath = null;
        Path dumpPath = null;
        Map<String, Integer> forcedBanks = new LinkedHashMap<>();
        for (int i = 3; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--bank")) {
                i++;
                if (i >= args.length) {
                    System.err.println("error: --bank requires <function>:<bankId>");
                    return 1;
                }
                String[] parts = args[i].split(":");
                if (parts.length != 2) {
                    System.err.println("error: --bank requires <function>:<bankId>, got " + args[i]);
                    return 1;
                }
                try {
                    int bankId = Integer.parseInt(parts[1]);
                    forcedBanks.put(parts[0], bankId);
                } catch (NumberFormatException e) {
                    System.err.println("error: invalid bank ID in " + args[i]);
                    return 1;
                }
            } else if (rawPath == null) {
                rawPath = Path.of(arg);
            } else if (dumpPath == null) {
                dumpPath = Path.of(arg);
            } else {
                System.err.println("error: unexpected argument " + arg);
                printUsage();
                return 1;
            }
        }
        if (rawPath == null) {
            rawPath = defaultRawPath(programPath);
        }

        try {
            String sourceText = Files.readString(sourcePath, StandardCharsets.UTF_8);
            CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
                sourcePath.toString(),
                sourceText,
                programPath.getFileName().toString(),
                forcedBanks
            );

            Path programParent = parentOrCurrent(programPath);
            Path rawParent = parentOrCurrent(rawPath);
            Files.createDirectories(programParent);
            Files.createDirectories(rawParent);
            Files.write(programPath, artifacts.tifilesProgram());
            Files.write(rawPath, artifacts.executableImage().bytes());

            if (dumpPath != null) {
                Files.createDirectories(parentOrCurrent(dumpPath));
                Files.writeString(dumpPath, new Tms9900ModuleDumper().dump(artifacts.nativeModule()));
                System.out.println("wrote dump: " + dumpPath);
            }

            System.out.println("wrote program: " + programPath);
            System.out.println("wrote raw image: " + rawPath);
            System.out.println("functions: " + artifacts.nativeModule().functions().size());
            System.out.println("imports: " + artifacts.nativeModule().imports().size());
            if (!forcedBanks.isEmpty()) {
                System.out.println("banks: " + artifacts.nativeModule().samsPageCount() / 2);
                for (var fn : artifacts.nativeModule().functions()) {
                    System.out.println("  " + fn.name() + " -> bank " + fn.bankId());
                }
            }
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
        if (args.length < 2) {
            printUsage();
            return 1;
        }

        Path sourcePath = Path.of(args[1]);
        Map<String, Integer> forcedBanks = new LinkedHashMap<>();
        for (int i = 2; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--bank")) {
                i++;
                if (i >= args.length) {
                    System.err.println("error: --bank requires <function>:<bankId>");
                    return 1;
                }
                String[] parts = args[i].split(":");
                if (parts.length != 2) {
                    System.err.println("error: --bank requires <function>:<bankId>, got " + args[i]);
                    return 1;
                }
                try {
                    int bankId = Integer.parseInt(parts[1]);
                    forcedBanks.put(parts[0], bankId);
                } catch (NumberFormatException e) {
                    System.err.println("error: invalid bank ID in " + args[i]);
                    return 1;
                }
            } else {
                System.err.println("error: unexpected argument " + arg);
                printUsage();
                return 1;
            }
        }

        try {
            String sourceText = Files.readString(sourcePath, StandardCharsets.UTF_8);
            Tms9900Module module = new CompilerPipeline().buildNativeModule(sourcePath.toString(), sourceText, forcedBanks);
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
        System.out.println("  expanse compile <source.xfc> <output-program> [output-bin] [output-dump] [--bank <function>:<bankId>]...");
        System.out.println("  expanse dump-module <source.xfc> [--bank <function>:<bankId>]...");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  --bank <function>:<bankId>   Force function into a specific SAMS bank (repeatable)");
    }
}
