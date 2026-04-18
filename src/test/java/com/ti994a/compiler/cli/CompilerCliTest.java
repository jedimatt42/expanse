package com.ti994a.compiler.cli;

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
}
