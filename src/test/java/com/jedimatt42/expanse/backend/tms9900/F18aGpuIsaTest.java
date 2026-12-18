package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import com.jedimatt42.expanse.lexer.SourceFile;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class F18aGpuIsaTest {
  private static final SourceLocation LOC =
      SourceLocation.at(new SourceFile("gpu_isa.xfc", "x"), 0);

  @Test
  void gpuDialectEncodesF18aExtensions() {
    List<Integer> words =
        encode(
            "RET\nCALL @>3F20\nPUSH R1\nPOP R2\nSLC R1,4\nPIX R1,1",
            AsmTextParser.Dialect.F18A_GPU);

    // RET 0C00, CALL @>3F20 (absolute operand + address word), PUSH R1, POP R2,
    // SLC R1,4 (count in bits 4-7 like SLA), PIX R1,1 (XOP opcode, GPU spelling).
    assertEquals(List.of(0x0C00, 0x0CA0, 0x3F20, 0x0D01, 0x0F02, 0x0E41, 0x2C41), words);
  }

  @Test
  void gpuDialectRejectsTms9900InstructionsThatChangeMeaning() {
    for (String body :
        List.of(
            "BLWP @>0000",
            "LWPI >8300",
            "STWP R1",
            "LIMI >0002",
            "RTWP",
            "LDCR R1,8",
            "STCR R1,8",
            "CKON",
            "CKOF")) {
      String mnemonic = body.split(" ")[0];
      CompilerDiagnosticException e =
          assertThrows(
              CompilerDiagnosticException.class,
              () -> encode(body, AsmTextParser.Dialect.F18A_GPU));
      assertTrue(
          e.getMessage().contains("'" + mnemonic + "' is not valid in @gpu bodies"),
          e.getMessage());
    }
  }

  @Test
  void gpuDialectTreatsXopAsPix() {
    // On the F18A GPU the XOP opcode is the pixel instruction, so both spellings encode the same.
    assertEquals(
        encode("PIX R1,1", AsmTextParser.Dialect.F18A_GPU),
        encode("XOP R1,1", AsmTextParser.Dialect.F18A_GPU));
    assertEquals(List.of(0x2C41), encode("XOP R1,1", AsmTextParser.Dialect.F18A_GPU));
  }

  @Test
  void tms9900DialectRejectsF18aExtensions() {
    for (String body : List.of("RET", "CALL @>3F20", "PUSH R1", "POP R1", "SLC R1,1", "PIX R1,1")) {
      String mnemonic = body.split(" ")[0];
      CompilerDiagnosticException e =
          assertThrows(
              CompilerDiagnosticException.class, () -> encode(body, AsmTextParser.Dialect.TMS9900));
      assertTrue(
          e.getMessage().contains("'" + mnemonic + "' is an F18A GPU instruction"), e.getMessage());
    }
  }

  @Test
  void tms9900DialectKeepsWorkspaceAndCruInstructions() {
    List<Integer> words =
        encode(
            "BLWP @>0000\nLWPI >8300\nSTWP R1\nLIMI >0002\nLDCR R1,8\nSTCR R1,8\nXOP R1,2",
            AsmTextParser.Dialect.TMS9900);

    assertEquals(
        List.of(0x0420, 0x0000, 0x02E0, 0x8300, 0x02A1, 0x0300, 0x0002, 0x3201, 0x3601, 0x2C81),
        words);
  }

  /** Assembles a body the way the blob builder does and returns the flattened words. */
  private static List<Integer> encode(String text, AsmTextParser.Dialect dialect) {
    List<Integer> words = new ArrayList<>();
    for (AsmTextParser.ParsedItem item :
        AsmTextParser.parse(text, List.of(), name -> 0, LOC, dialect)) {
      if (item.statement() != null) {
        words.addAll(item.statement().encoded().words());
      }
    }
    return words;
  }
}
