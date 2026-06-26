package com.jedimatt42.expanse.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompilerCliTest {
    @TempDir
    Path tempDir;

    @Test
    void compileWithOutputFlagWritesProgram() throws IOException {
        Path source = tempDir.resolve("hello.xfc");
        Path program = tempDir.resolve("HELLO");

        Files.writeString(
            source,
            "int main(char* args) { term_puts(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        int exitCode = new CompilerCli().run(new String[] {
            source.toString(), "--output", program.toString()
        });

        assertEquals(0, exitCode);
        assertTrue(Files.exists(program));
        byte[] tifiles = Files.readAllBytes(program);
        assertEquals(0x07, tifiles[0] & 0xFF);
    }

    @Test
    void compileWithRawFlagWritesRawImage() throws IOException {
        Path source = tempDir.resolve("hello.xfc");
        Path raw = tempDir.resolve("HELLO.raw");

        Files.writeString(
            source,
            "int main(char* args) { term_puts(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        int exitCode = new CompilerCli().run(new String[] {
            source.toString(), "--output", raw.toString(), "--raw"
        });

        assertEquals(0, exitCode);
        assertTrue(Files.exists(raw));
        byte[] image = Files.readAllBytes(raw);
        assertEquals(0xFCFC, ((image[0] & 0xFF) << 8) | (image[1] & 0xFF));
    }

    @Test
    void compileWithNotScreenSafeFlagWritesZeroScreenSafeFlag() throws IOException {
        Path source = tempDir.resolve("hello.xfc");
        Path raw = tempDir.resolve("HELLO.raw");

        Files.writeString(
            source,
            "int main(char* args) { term_puts(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        int exitCode = new CompilerCli().run(new String[] {
            source.toString(), "--output", raw.toString(), "--raw", "--not-screen-safe"
        });

        assertEquals(0, exitCode);
        assertTrue(Files.exists(raw));
        byte[] image = Files.readAllBytes(raw);
        assertEquals(0x0000, ((image[4] & 0xFF) << 8) | (image[5] & 0xFF));
    }

    @Test
    void compileWithDumpFlagWritesDumpFile() throws IOException {
        Path source = tempDir.resolve("hello.xfc");
        Path program = tempDir.resolve("HELLO");
        Path dump = tempDir.resolve("hello.dump");

        Files.writeString(
            source,
            "int main(char* args) { term_puts(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        int exitCode = new CompilerCli().run(new String[] {
            source.toString(), "--output", program.toString(),
            "--dump", dump.toString()
        });

        assertEquals(0, exitCode);
        assertTrue(Files.exists(program));
        assertTrue(Files.exists(dump));
        String dumpContent = Files.readString(dump, StandardCharsets.UTF_8);
        assertTrue(dumpContent.contains("module entryOffset=0x0000"));
        assertTrue(dumpContent.contains("term_puts ordinal=1"));
        assertTrue(dumpContent.contains("MOV  @>2000, R13 ; fc_api dispatch pointer"));
        assertTrue(dumpContent.contains("BL   *R13 ; fc_api"));
        assertTrue(dumpContent.contains("\"hi\\n\""));
    }

    @Test
    void compileWithMissingOutputReturnsError() {
        Path source = tempDir.resolve("hello.xfc");
        int exitCode = new CompilerCli().run(new String[] {source.toString()});
        assertEquals(1, exitCode);
    }

    @Test
    void compileErrorReportsSourceLineAndToken() throws IOException {
        Path source = tempDir.resolve("bad.xfc");
        Path program = tempDir.resolve("BAD");

        Files.writeString(
            source,
            "int main() {\n" +
            "    missing = 1;\n" +
            "    return 0;\n" +
            "}\n",
            StandardCharsets.UTF_8
        );

        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream originalErr = System.err;
        try {
            System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
            int exitCode = new CompilerCli().run(new String[] {
                source.toString(), "--output", program.toString()
            });
            assertEquals(1, exitCode);
        } finally {
            System.setErr(originalErr);
        }

        String diagnostic = err.toString(StandardCharsets.UTF_8);
        assertTrue(diagnostic.contains(source + ":2:5: undefined identifier 'missing'"), diagnostic);
        assertTrue(diagnostic.contains("    missing = 1;"), diagnostic);
        assertTrue(diagnostic.contains("    ^^^^^^^"), diagnostic);
    }

    @Test
    void compileWithBankFlagAcceptsForcedBank() throws IOException {
        Path source = tempDir.resolve("multi.xfc");
        Path program = tempDir.resolve("MULTI");

        Files.writeString(source,
            "int helper() { return 42; }\n" +
            "int main(char* args) { return helper(); }\n",
            StandardCharsets.UTF_8);

        int exitCode = new CompilerCli().run(new String[] {
            source.toString(), "--output", program.toString(),
            "--bank", "helper:1"
        });

        assertEquals(0, exitCode);
        assertTrue(Files.exists(program));
    }

    @Test
    void helpFlagPrintsUsageAndReturnsZero() {
        int exitCode = new CompilerCli().run(new String[] {"--help"});
        assertEquals(0, exitCode);
    }

    @Test
    void lspModeDoesNotRequireOutputOrPrintBanner() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int exitCode = new CompilerCli(
            new ByteArrayInputStream(new byte[0]),
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8)
        ).run(new String[] {"--lsp"});

        assertEquals(0, exitCode);
        assertEquals("", out.toString(StandardCharsets.UTF_8));
        assertEquals("", err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void lspModeRejectsCompileOptions() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int exitCode = new CompilerCli(
            new ByteArrayInputStream(new byte[0]),
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8)
        ).run(new String[] {"--lsp", "--output", "HELLO"});

        assertEquals(1, exitCode);
        assertEquals("", out.toString(StandardCharsets.UTF_8));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("--lsp cannot be combined"));
    }

    @Test
    void versionFlagPrintsVersionAndReturnsZero() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        try {
            System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
            int exitCode = new CompilerCli().run(new String[] {"--version"});
            assertEquals(0, exitCode);
        } finally {
            System.setOut(originalOut);
        }
        String output = out.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains("Expanse v"));
        assertTrue(output.contains(Version.VERSION));
        assertTrue(output.contains(Version.URL));
    }

    @Test
    void versionShortFlagWorks() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        try {
            System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
            int exitCode = new CompilerCli().run(new String[] {"-V"});
            assertEquals(0, exitCode);
        } finally {
            System.setOut(originalOut);
        }
        String output = out.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains(Version.VERSION));
    }

    @Test
    void compilePrintsBanner() throws IOException {
        Path source = tempDir.resolve("hello.xfc");
        Path program = tempDir.resolve("HELLO");
        Files.writeString(
            source,
            "int main(char* args) { term_puts(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        try {
            System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
            int exitCode = new CompilerCli().run(new String[] {
                source.toString(), "--output", program.toString()
            });
            assertEquals(0, exitCode);
        } finally {
            System.setOut(originalOut);
        }
        String output = out.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains(Version.VERSION));
        assertTrue(output.contains("███████"));
    }
}
