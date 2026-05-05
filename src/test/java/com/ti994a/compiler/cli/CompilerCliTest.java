package com.ti994a.compiler.cli;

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
        Path source = tempDir.resolve("hello.tc");
        Path program = tempDir.resolve("HELLO");
        Path raw = tempDir.resolve("HELLO.bin");

        Files.writeString(
            source,
            "extern int fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\\n\"); return 0; }",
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
    void compileCommandCanEmbedDebugRuntime() throws IOException {
        Path source = tempDir.resolve("hello.tc");
        Path standardRaw = tempDir.resolve("HELLO-standard.bin");
        Path debugProgram = tempDir.resolve("HELLODBG");
        Path debugRaw = tempDir.resolve("HELLO-debug.bin");

        Files.writeString(
            source,
            "extern int fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\\n\"); return 0; }",
            StandardCharsets.UTF_8
        );

        assertEquals(0, new CompilerCli().run(new String[] {"compile", source.toString(), tempDir.resolve("HELLO").toString(), standardRaw.toString()}));
        assertEquals(0, new CompilerCli().run(new String[] {"compile", "--debug-runtime", source.toString(), debugProgram.toString(), debugRaw.toString()}));

        assertTrue(Files.exists(debugProgram));
        assertTrue(Files.exists(debugRaw));
        assertTrue(Files.size(debugRaw) >= Files.size(standardRaw));
        assertTrue(!java.util.Arrays.equals(Files.readAllBytes(standardRaw), Files.readAllBytes(debugRaw)));
    }

    @Test
    void dumpModuleCommandPrintsDisassembly() throws IOException {
        Path source = tempDir.resolve("hello.tc");
        Files.writeString(
            source,
            "extern int fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\\n\"); return 0; }",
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
        assertTrue(dump.contains("module version=1 entryFunctionId=0"));
        assertTrue(dump.contains("CALL_IMPORT 0, 1 ; fc_tputs ordinal=1"));
        assertTrue(dump.contains("ADDR_LITERAL 0 ; literalOffset=0x0000 \"hi\\n\""));
    }
}
