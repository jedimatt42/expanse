package com.jedimatt42.expanse.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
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
    void compileCommandWritesProgramAndRawImage() throws IOException {
        Path source = tempDir.resolve("hello.xfc");
        Path program = tempDir.resolve("HELLO");
        Path raw = tempDir.resolve("HELLO.bin");

        Files.writeString(
            source,
            "int main(char* args) { fc_term_puts(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        int exitCode = new CompilerCli().run(new String[] {"compile", source.toString(), program.toString(), raw.toString()});

        assertEquals(0, exitCode);
        assertTrue(Files.exists(program));
        assertTrue(Files.exists(raw));
        byte[] tifiles = Files.readAllBytes(program);
        byte[] image = Files.readAllBytes(raw);
        assertEquals(0x07, tifiles[0] & 0xFF);
        assertEquals(0xFCFC, ((image[0] & 0xFF) << 8) | (image[1] & 0xFF));
    }

    @Test
    void dumpModuleCommandPrintsNativeDisassembly() throws IOException {
        Path source = tempDir.resolve("hello.xfc");
        Files.writeString(
            source,
            "int main(char* args) { fc_term_puts(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        PrintStream originalOut = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            int exitCode = new CompilerCli().run(new String[] {"dump-module", source.toString()});
            assertEquals(0, exitCode);
        } finally {
            System.setOut(originalOut);
        }

        String dump = output.toString(StandardCharsets.UTF_8);
        assertTrue(dump.contains("module entryOffset=0x0000"));
        assertTrue(dump.contains("fc_term_puts ordinal=1"));
        assertTrue(dump.contains("MOV  @>2000, R8 ; fc_api dispatch pointer"));
        assertTrue(dump.contains("BL   *R8 ; fc_api"));
        assertTrue(dump.contains("\"hi\\n\""));
    }

    @Test
    void compileMultiSourceWithOutputFlag() throws IOException {
        Path source1 = tempDir.resolve("helper.xfc");
        Path source2 = tempDir.resolve("main.xfc");
        Path program = tempDir.resolve("MULTI");
        Path raw = tempDir.resolve("MULTI.bin");

        Files.writeString(source1, "int helper() { return 42; }\n", StandardCharsets.UTF_8);
        Files.writeString(source2, "int main(char* args) { return helper(); }\n", StandardCharsets.UTF_8);

        int exitCode = new CompilerCli().run(new String[] {
            "compile",
            source1.toString(), source2.toString(),
            "--output", program.toString(),
            "--bin", raw.toString()
        });

        assertEquals(0, exitCode);
        assertTrue(Files.exists(program));
        assertTrue(Files.exists(raw));
        byte[] image = Files.readAllBytes(raw);
        assertEquals(0xFCFC, ((image[0] & 0xFF) << 8) | (image[1] & 0xFF));
    }

    @Test
    void dumpModuleMultiSource() throws IOException {
        Path source1 = tempDir.resolve("helper.xfc");
        Path source2 = tempDir.resolve("main.xfc");

        Files.writeString(source1, "int helper() { return 42; }\n", StandardCharsets.UTF_8);
        Files.writeString(source2, "int main(char* args) { return helper(); }\n", StandardCharsets.UTF_8);

        PrintStream originalOut = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            int exitCode = new CompilerCli().run(new String[] {
                "dump-module",
                source1.toString(), source2.toString()
            });
            assertEquals(0, exitCode);
        } finally {
            System.setOut(originalOut);
        }

        String dump = output.toString(StandardCharsets.UTF_8);
        assertTrue(dump.contains("helper"), "dump should contain helper function");
        assertTrue(dump.contains("main"), "dump should contain main function");
    }
}
