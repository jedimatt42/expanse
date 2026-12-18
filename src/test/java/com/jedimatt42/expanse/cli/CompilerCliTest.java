package com.jedimatt42.expanse.cli;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompilerCliTest {
  @TempDir Path tempDir;

  @Test
  void compileWithOutputFlagWritesProgram() throws IOException {
    Path source = tempDir.resolve("hello.xfc");
    Path program = tempDir.resolve("HELLO");

    Files.writeString(
        source, "int main(char* args) { term_puts(\"hi\\n\"); return 0; }", StandardCharsets.UTF_8);

    int exitCode =
        new CompilerCli().run(new String[] {source.toString(), "--output", program.toString()});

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
        source, "int main(char* args) { term_puts(\"hi\\n\"); return 0; }", StandardCharsets.UTF_8);

    int exitCode =
        new CompilerCli()
            .run(new String[] {source.toString(), "--output", raw.toString(), "--raw"});

    assertEquals(0, exitCode);
    assertTrue(Files.exists(raw));
    byte[] image = Files.readAllBytes(raw);
    assertEquals(0xFC03, ((image[0] & 0xFF) << 8) | (image[1] & 0xFF));
  }

  @Test
  void compileWithNotScreenSafeFlagWritesZeroScreenSafeFlag() throws IOException {
    Path source = tempDir.resolve("hello.xfc");
    Path raw = tempDir.resolve("HELLO.raw");

    Files.writeString(
        source, "int main(char* args) { term_puts(\"hi\\n\"); return 0; }", StandardCharsets.UTF_8);

    int exitCode =
        new CompilerCli()
            .run(
                new String[] {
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
        source, "int main(char* args) { term_puts(\"hi\\n\"); return 0; }", StandardCharsets.UTF_8);

    int exitCode =
        new CompilerCli()
            .run(
                new String[] {
                  source.toString(), "--output", program.toString(), "--dump", dump.toString()
                });

    assertEquals(0, exitCode);
    assertTrue(Files.exists(program));
    assertTrue(Files.exists(dump));
    String dumpContent = Files.readString(dump, StandardCharsets.UTF_8);
    assertTrue(dumpContent.contains("module entryOffset=0x0000"));
    assertTrue(dumpContent.contains("term_puts ordinal=92"));
    assertTrue(dumpContent.contains("MOV  R0, @>2002 ; fc_api index"));
    assertTrue(dumpContent.contains("MOV  @>2000, R13 ; fc_api dispatch pointer"));
    assertTrue(dumpContent.contains("BL   *R13 ; fc_api"));
    assertTrue(dumpContent.contains("\"hi\\n\""));
  }

  @Test
  void compileGpuExampleWritesBlobDumpAndMatchingRawImage() throws IOException {
    Path program = tempDir.resolve("GPU");
    Path raw = tempDir.resolve("GPU.raw");
    Path dump = tempDir.resolve("gpu.dump");

    int programExit =
        new CompilerCli()
            .run(
                new String[] {
                  "examples/gpu.xfc", "--output", program.toString(), "--dump", dump.toString()
                });
    int rawExit =
        new CompilerCli()
            .run(new String[] {"examples/gpu.xfc", "--output", raw.toString(), "--raw"});

    assertEquals(0, programExit);
    assertEquals(0, rawExit);

    String dumpContent = Files.readString(dump, StandardCharsets.UTF_8);
    assertTrue(dumpContent.contains("bank0 size="), dumpContent);
    assertTrue(dumpContent.contains("base=0xA00C"), "bank 0 code follows the 12-byte header");
    assertTrue(dumpContent.contains("gpu blob length="), dumpContent);
    assertTrue(dumpContent.contains("0000: 020F 47FE"), "dispatcher starts at blob offset 0");
    assertTrue(dumpContent.contains("JEQ  gpu_func_0"), "dispatcher branches to gpu_func_0");
    assertTrue(dumpContent.contains("gpu_func_1:"), "routine label appears in the listing");
    assertTrue(dumpContent.contains("BL   @>4014"), "GPU-callable BLKCPY call is disassembled");

    byte[] image = Files.readAllBytes(raw);
    assertEquals(0xFC03, ((image[0] & 0xFF) << 8) | (image[1] & 0xFF));
    int samsWord = ((image[2] & 0xFF) << 8) | (image[3] & 0xFF);
    assertEquals(0x8000, samsWord & 0x8000, "extended header flag set");
    int blobBlock = ((image[8] & 0xFF) << 8) | (image[9] & 0xFF);
    int blobLength = ((image[10] & 0xFF) << 8) | (image[11] & 0xFF);
    assertTrue(blobLength > 0 && blobLength <= 1732, "blob length within loader limit");
    assertEquals(0, image.length % 256, "raw image ends on a block boundary");
    assertEquals(
        (blobBlock + (blobLength + 255) / 256) * 256,
        image.length,
        "blob occupies the blocks named in the header");
    int blobOffset = blobBlock * 256;
    assertEquals(0x020F, ((image[blobOffset] & 0xFF) << 8) | (image[blobOffset + 1] & 0xFF));
    assertEquals(0x47FE, ((image[blobOffset + 2] & 0xFF) << 8) | (image[blobOffset + 3] & 0xFF));

    byte[] tifiles = Files.readAllBytes(program);
    assertEquals(0x07, tifiles[0] & 0xFF);
    assertArrayEquals(image, java.util.Arrays.copyOfRange(tifiles, 128, 128 + image.length));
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
        "int main() {\n" + "    missing = 1;\n" + "    return 0;\n" + "}\n",
        StandardCharsets.UTF_8);

    ByteArrayOutputStream err = new ByteArrayOutputStream();
    PrintStream originalErr = System.err;
    try {
      System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
      int exitCode =
          new CompilerCli().run(new String[] {source.toString(), "--output", program.toString()});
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
  void helpFlagPrintsUsageAndReturnsZero() {
    int exitCode = new CompilerCli().run(new String[] {"--help"});
    assertEquals(0, exitCode);
  }

  @Test
  void lspModeDoesNotRequireOutputOrPrintBanner() {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();

    int exitCode =
        new CompilerCli(
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8))
            .run(new String[] {"--lsp"});

    assertEquals(0, exitCode);
    assertEquals("", out.toString(StandardCharsets.UTF_8));
    assertEquals("", err.toString(StandardCharsets.UTF_8));
  }

  @Test
  void lspModeRejectsCompileOptions() {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();

    int exitCode =
        new CompilerCli(
                new ByteArrayInputStream(new byte[0]),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8))
            .run(new String[] {"--lsp", "--output", "HELLO"});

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
        source, "int main(char* args) { term_puts(\"hi\\n\"); return 0; }", StandardCharsets.UTF_8);

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    PrintStream originalOut = System.out;
    try {
      System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
      int exitCode =
          new CompilerCli().run(new String[] {source.toString(), "--output", program.toString()});
      assertEquals(0, exitCode);
    } finally {
      System.setOut(originalOut);
    }
    String output = out.toString(StandardCharsets.UTF_8);
    assertTrue(output.contains(Version.VERSION));
    assertTrue(output.contains("███████"));
  }
}
