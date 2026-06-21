package com.jedimatt42.expanse.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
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
}
