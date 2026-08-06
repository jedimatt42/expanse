package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.*;

import com.jedimatt42.expanse.CompilerPipeline;
import org.junit.jupiter.api.Test;

class PatternLocalTest {
  private final CompilerPipeline pipeline = new CompilerPipeline();

  @Test
  void functionLocalPatternEmitsInCodeBank() {
    Tms9900Module module =
        pipeline.buildNativeModule(
            "localpat.xfc",
            "int main(char* args) {\n"
                + "  char s[2] = pattern {\n"
                + "    .XXXXXX.\n"
                + "    XXXXXXXX\n"
                + "  };\n"
                + "  return s[0] + s[1];\n"
                + "}");

    // Should compile without error
    assertTrue(module.functions().stream().anyMatch(f -> f.name().equals("main")));
    assertTrue(module.textBytes().length > 0);
  }

  @Test
  void functionLocalPatternDataNotInDataSection() {
    Tms9900Module module =
        pipeline.buildNativeModule(
            "localpat.xfc",
            "char* msg = \"hello\";\n"
                + "int main(char* args) {\n"
                + "  char s[2] = pattern {\n"
                + "    .XXXXXX.\n"
                + "    XXXXXXXX\n"
                + "  };\n"
                + "  return s[0];\n"
                + "}");

    // Pattern data should be in code bank, not data section.
    // The data section should only contain the "hello" string literal.
    assertEquals(
        "hello",
        module.stringLiterals().stream().filter(l -> !l.isCodePage()).findFirst().get().decoded());
  }

  @Test
  void functionLocalPatternRejectsWrite() {
    Exception ex =
        assertThrows(
            RuntimeException.class,
            () ->
                pipeline.buildNativeModule(
                    "localpat.xfc",
                    "int main(char* args) {\n"
                        + "  char s[2] = pattern {\n"
                        + "    .XXXXXX.\n"
                        + "    XXXXXXXX\n"
                        + "  };\n"
                        + "  s[0] = 0xFF;\n"
                        + "  return 0;\n"
                        + "}"));
    assertTrue(
        ex.getMessage().contains("pattern-initialized"),
        "Expected pattern-initialized error, got: " + ex.getMessage());
  }
}
