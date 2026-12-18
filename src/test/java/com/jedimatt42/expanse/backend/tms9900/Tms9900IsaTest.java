package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import com.jedimatt42.expanse.lexer.SourceFile;
import java.util.List;
import org.junit.jupiter.api.Test;

class Tms9900IsaTest {
  private static final SourceLocation LOC =
      SourceLocation.at(new SourceFile("asm_isa.xfc", "x"), 0);

  @Test
  void asmBodyRejectsClockControlInstructions() {
    for (String mnemonic : List.of("CKON", "CKOF")) {
      CompilerDiagnosticException e =
          assertThrows(
              CompilerDiagnosticException.class,
              () -> AsmTextParser.parse(mnemonic + "\nB *R11", List.of(), name -> 0, LOC));
      assertTrue(
          e.getMessage().contains("'" + mnemonic + "' is not valid in @asm bodies"),
          e.getMessage());
    }
  }

  @Test
  void asmBodyStillAcceptsOtherControlInstructions() {
    List<AsmTextParser.ParsedItem> items =
        AsmTextParser.parse("IDLE\nRSET\nB *R11", List.of(), name -> 0, LOC);

    assertEquals(3, items.size());
  }
}
