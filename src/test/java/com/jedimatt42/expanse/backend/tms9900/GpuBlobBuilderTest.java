package com.jedimatt42.expanse.backend.tms9900;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import com.jedimatt42.expanse.lexer.SourceFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GpuBlobBuilderTest {
  private static final SourceLocation LOC =
      SourceLocation.at(new SourceFile("gpu_test.xfc", "x"), 0);

  // Encodings verified against the fcmd gpu_base.asm image and the compiler smoke dump.
  private static final int LI_R15_47FE_HI = 0x020F; // LI R15,>47FE (GPU stack top)
  private static final int MOV_R14_3F1E = 0xC3A0; // MOV R14,@>3F1E (blob base from mailbox)
  private static final int CLR_R3 = 0x04C3;
  private static final int MOVB_3F01_R3 = 0xD0E0; // MOVB @>3F01,R3
  private static final int CI_R3 = 0x0283;
  private static final int JEQ_BASE = 0x1300;
  private static final int LI_R0_FF00 = 0x0200; // LI R0,>FF00 (with >FF00 immediate word)
  private static final int MOVB_R0_ADDR = 0xD800; // MOVB R0,@addr
  private static final int IDLE = 0x0340;
  private static final int B_INDEXED_R14 = 0x046E; // B @offset(R14)

  @Test
  void dispatcherEmitsPrologueCaseChainAndDefaultStatus() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(2);
    builder.markLabel("gpu_func_0");
    builder.emitEpilogue();
    builder.markLabel("gpu_func_1");
    builder.emitEpilogue();
    GpuBlobBuilder.Blob blob = builder.finish();
    List<Integer> words = words(blob.bytes());

    // Prologue: stack top, blob base, function byte.
    assertEquals(LI_R15_47FE_HI, words.get(0));
    assertEquals(0x47FE, words.get(1));
    assertEquals(MOV_R14_3F1E, words.get(2));
    assertEquals(0x3F1E, words.get(3));
    assertEquals(CLR_R3, words.get(4));
    assertEquals(MOVB_3F01_R3, words.get(5));
    assertEquals(0x3F01, words.get(6));

    // Case chain: CI R3,n<<8 + JEQ gpu_func_n for each function.
    int func0Word = wordOfLabel(blob, "gpu_func_0");
    int func1Word = wordOfLabel(blob, "gpu_func_1");
    assertEquals(CI_R3, words.get(7));
    assertEquals(0x0000, words.get(8));
    assertEquals(JEQ_BASE | (func0Word - 9 - 1), words.get(9));
    assertEquals(CI_R3, words.get(10));
    assertEquals(0x0100, words.get(11));
    assertEquals(JEQ_BASE | (func1Word - 12 - 1), words.get(12));

    // Default tail: status >FF, done >FF, IDLE.
    assertEquals(LI_R0_FF00, words.get(13));
    assertEquals(0xFF00, words.get(14));
    assertEquals(MOVB_R0_ADDR, words.get(15));
    assertEquals(0x3F0F, words.get(16));
    assertEquals(MOVB_R0_ADDR, words.get(17));
    assertEquals(0x3F0E, words.get(18));
    assertEquals(IDLE, words.get(19));

    // Auto epilogue after each routine: done >FF + IDLE (status left for the host).
    assertEquals(func0Word, 20);
    assertEquals(
        List.of(LI_R0_FF00, 0xFF00, MOVB_R0_ADDR, 0x3F0E, IDLE),
        words.subList(func0Word, func0Word + 5));
    assertEquals(func1Word, func0Word + 5);
    assertEquals(
        List.of(LI_R0_FF00, 0xFF00, MOVB_R0_ADDR, 0x3F0E, IDLE),
        words.subList(func1Word, func1Word + 5));
  }

  @Test
  void eachDispatcherCaseBranchesToItsOwnRoutine() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(3);
    builder.markLabel("gpu_func_0");
    emitBody(builder, "CLR R1\nCLR R2\nCLR R3");
    builder.emitEpilogue();
    builder.markLabel("gpu_func_1");
    emitBody(builder, "CLR R1");
    builder.emitEpilogue();
    builder.markLabel("gpu_func_2");
    builder.emitEpilogue();
    GpuBlobBuilder.Blob blob = builder.finish();
    List<Integer> words = words(blob.bytes());

    // Each case is CI R3,n<<8 (2 words) followed by a one-word JEQ, starting at word 7.
    for (int n = 0; n < 3; n++) {
      int jeqWord = 9 + 3 * n;
      assertEquals(JEQ_BASE, words.get(jeqWord) & 0xFF00, "case " + n + " is a JEQ");
      int displacement = (byte) (words.get(jeqWord) & 0xFF);
      assertEquals(
          wordOfLabel(blob, "gpu_func_" + n),
          jeqWord + 1 + displacement,
          "case " + n + " lands on gpu_func_" + n);
    }

    // Routine 0 is 3 CLRs plus the 5-word epilogue; routine 1 is 1 CLR plus the epilogue.
    int func0 = wordOfLabel(blob, "gpu_func_0");
    assertEquals(func0 + 8, wordOfLabel(blob, "gpu_func_1"));
    assertEquals(func0 + 8 + 6, wordOfLabel(blob, "gpu_func_2"));
  }

  @Test
  void shortBranchResolvesPcRelativeWithinBlob() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, "CI R1,0\nJEQ done\nLI R1,1\ndone:");
    builder.emitEpilogue();
    List<Integer> words = words(builder.finish().bytes());

    // Dispatcher for one function: 7 prologue + 3 case + 7 default tail = 17 words.
    // Body: CI R1,0 (2), JEQ done (1 at word 19), LI R1,1 (2), done at word 22.
    assertEquals(0x0281, words.get(17)); // CI R1,0
    assertEquals(JEQ_BASE | 2, words.get(19)); // JEQ +2 (target - branch - 1)
    assertFalse(words.contains(B_INDEXED_R14), "in-range branches stay single-word PC-relative");
  }

  @Test
  void absoluteBranchToBlobLabelBecomesIndexedR14() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, "B @skip\nLI R1,1\nskip:");
    builder.emitEpilogue();
    GpuBlobBuilder.Blob blob = builder.finish();
    List<Integer> words = words(blob.bytes());

    // B @skip is rewritten to B @offset(R14) with the blob-relative offset as the operand.
    int skipOffset = offsetOfLabel(blob, "skip");
    assertEquals(B_INDEXED_R14, words.get(17));
    assertEquals(skipOffset, words.get(18));
  }

  @Test
  void outOfRangeBranchExpandsToInvertedSkipAndIndexedBranch() {
    StringBuilder body = new StringBuilder("JEQ far\n");
    for (int i = 0; i < 100; i++) {
      body.append("CI R1,1\n");
    }
    body.append("far:");

    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, body.toString());
    builder.emitEpilogue();
    GpuBlobBuilder.Blob blob = builder.finish();
    List<Integer> words = words(blob.bytes());

    // JEQ far (displacement 200 > 127) expands in place to:
    //   JNE +2  (skip the indexed branch when not taken)
    //   B @offset(R14)
    //   <offset>
    // Original layout: dispatcher 17 words, JEQ at 17, 200 filler words, far at 218.
    // After expansion far moves to word 220 (offset 440).
    assertEquals(0x1602, words.get(17)); // JNE +2
    assertEquals(B_INDEXED_R14, words.get(18));
    assertEquals(offsetOfLabel(blob, "far"), words.get(19));
    assertEquals(440, offsetOfLabel(blob, "far"));
    // 223 original words + 2 expansion words.
    assertEquals(225 * 2, blob.bytes().length);
  }

  @Test
  void mailboxAbsoluteOperandsPassThroughUntouched() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, "MOV @>3F02, R1\nMOVB R1, @>3F20\nSWPB R1");
    builder.emitEpilogue();
    List<Integer> words = words(builder.finish().bytes());

    // Bare @>XXXX operands are literal absolute words with no patch: the mailbox
    // addresses pass through untouched (MOV R1<-[3F02] = C060, MOVB R1->[3F20] = D801).
    assertEquals(List.of(0xC060, 0x3F02), words.subList(17, 19));
    assertEquals(List.of(0xD801, 0x3F20), words.subList(19, 21));
    assertEquals(0x06C1, words.get(21)); // SWPB R1
  }

  @Test
  void rejectsReferenceToCpuData() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, "MOV @counter, R1");
    builder.emitEpilogue();

    CompilerDiagnosticException e =
        assertThrows(CompilerDiagnosticException.class, builder::finish);
    assertTrue(
        e.getMessage().contains("GPU code cannot reference CPU data 'counter'"), e.getMessage());
  }

  @Test
  void rejectsBlobLabelAsImmediateValue() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, "LI R0,@target\ntarget:\nCLR R1");
    builder.emitEpilogue();

    CompilerDiagnosticException e =
        assertThrows(CompilerDiagnosticException.class, builder::finish);
    assertTrue(
        e.getMessage().contains("GPU code cannot use label 'target' as an immediate value"),
        e.getMessage());
  }

  @Test
  void rejectsUnresolvedBranchTarget() {
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, "JMP nowhere");
    builder.emitEpilogue();

    CompilerDiagnosticException e =
        assertThrows(CompilerDiagnosticException.class, builder::finish);
    assertTrue(e.getMessage().contains("unresolved label 'nowhere'"), e.getMessage());
  }

  @Test
  void rejectsDuplicateLabel() {
    GpuBlobBuilder builder = newBuilder();
    builder.markLabel("dup");
    CompilerDiagnosticException e =
        assertThrows(CompilerDiagnosticException.class, () -> builder.markLabel("dup"));
    assertTrue(e.getMessage().contains("duplicate label 'dup'"), e.getMessage());
  }

  @Test
  void rejectsBlobLargerThan1732Bytes() {
    StringBuilder body = new StringBuilder();
    for (int i = 0; i < 900; i++) {
      body.append("CI R1,1\n");
    }
    GpuBlobBuilder builder = newBuilder();
    builder.emitDispatcher(1);
    builder.markLabel("gpu_func_0");
    emitBody(builder, body.toString());
    builder.emitEpilogue();

    CompilerDiagnosticException e =
        assertThrows(CompilerDiagnosticException.class, builder::finish);
    assertTrue(
        e.getMessage().contains("maximum is " + GpuBlobBuilder.GPU_MAX_BLOB), e.getMessage());
  }

  private static GpuBlobBuilder newBuilder() {
    return new GpuBlobBuilder(LOC);
  }

  /** Mirrors Tms9900CodeGenerator.buildGpuBlob's body feed: labels marked, statements emitted. */
  private static void emitBody(GpuBlobBuilder builder, String text) {
    for (AsmTextParser.ParsedItem item :
        AsmTextParser.parse(
            text, List.of(), builder::labelIdFor, LOC, AsmTextParser.Dialect.F18A_GPU)) {
      if (item.definedLabel() != null) {
        builder.markLabel(item.definedLabel());
      }
      if (item.statement() != null) {
        builder.emit(item.statement(), null);
      }
    }
  }

  private static List<Integer> words(byte[] blob) {
    List<Integer> result = new ArrayList<>();
    for (int i = 0; i + 1 < blob.length; i += 2) {
      result.add(((blob[i] & 0xFF) << 8) | (blob[i + 1] & 0xFF));
    }
    return result;
  }

  private static int wordOfLabel(GpuBlobBuilder.Blob blob, String name) {
    return offsetOfLabel(blob, name) / 2;
  }

  private static int offsetOfLabel(GpuBlobBuilder.Blob blob, String name) {
    Map<Integer, String> labels = blob.labels();
    return labels.entrySet().stream()
        .filter(entry -> entry.getValue().equals(name))
        .mapToInt(Map.Entry::getKey)
        .findFirst()
        .orElseThrow(() -> new AssertionError("label '" + name + "' not in " + labels));
  }
}
