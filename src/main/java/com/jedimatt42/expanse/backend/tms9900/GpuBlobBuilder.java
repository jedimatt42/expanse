package com.jedimatt42.expanse.backend.tms9900;

import com.jedimatt42.expanse.diagnostic.CompilerDiagnosticException;
import com.jedimatt42.expanse.diagnostic.SourceLocation;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Assembles all {@code @gpu} routine bodies into a single position-independent F18A GPU blob.
 *
 * <p>The blob is pushed into GPU GRAM by the Force Command executable loader and its base address
 * is published to the mailbox at {@code >3F1E/1F} on every call (see {@code fcmd/src/f18a_gpu.h}).
 * Because the base is dynamic, the blob must be position-independent: data references and branches
 * to blob-local labels are rewritten to indexed {@code @offset(R14)} form, where R14 holds the blob
 * base.
 *
 * <p>Layout produced by {@link #emitDispatcher(int)} followed by one routine per {@code @gpu}
 * function (entry label {@code gpu_func_N}, N = declaration order), each ending with the auto
 * epilogue from {@link #emitEpilogue()}:
 *
 * <pre>
 *   &gt;3F01  func id byte (written by host)
 *   &gt;3F02-0D  arg[0..5] (written by host)
 *   &gt;3F0E  done flag (0 busy, &gt;FF done; routine writes &gt;FF)
 *   &gt;3F0F  status byte (0 OK; routine writes non-zero on error, before done)
 *   &gt;3F1E/1F  blob base address (written by host; loaded into R14 by dispatcher)
 *   &gt;3F20-2F  result[0..5] (written by routine if needed; read by host)
 * </pre>
 */
public final class GpuBlobBuilder {

  /** GPU_MAX_BLOB from fcmd: >4700 - >403C (GRAM below the GPU stack). */
  public static final int GPU_MAX_BLOB = 1732;

  static final int MAILBOX_FUNC = 0x3F01;
  static final int MAILBOX_DONE = 0x3F0E;
  static final int MAILBOX_STATUS = 0x3F0F;
  static final int MAILBOX_BASE = 0x3F1E;

  /** R14 = blob base (loaded from the mailbox by the dispatcher); index register for the blob. */
  static final int INDEX_REG = 14;

  /** R3 = function byte (&lt;&lt; 8) loaded by the dispatcher. */
  static final int FUNC_REG = 3;

  /** R15 = GPU stack pointer; top of the GPU stack region (>4700-47FF). */
  static final int GPU_STACK_TOP = 0x47FE;

  /** Encoded {@code B @offset(R14)} — absolute branch through the index register. */
  private static final int B_INDEXED_OPCODE = 0x046E; // 0x0440 | (2 << 4) | 14

  private final SourceLocation location;
  private final List<Integer> words = new ArrayList<>();
  private final List<BlobPatch> patches = new ArrayList<>();
  private final List<BlobInstruction> instructions = new ArrayList<>();
  private final Map<String, Integer> labelIds = new LinkedHashMap<>();
  private final Map<Integer, String> labelNames = new LinkedHashMap<>();
  private final Map<String, Integer> labelOffsets = new LinkedHashMap<>();
  // Prefix for body-local labels: each @gpu routine gets its own namespace (e.g. "gpu_add.").
  private String scope = "";

  public GpuBlobBuilder(SourceLocation location) {
    this.location = location;
  }

  /**
   * Starts a routine: its entry label {@code gpu_func_N} lives in the global namespace, and the
   * labels defined in its body are scoped under the routine name so routines may reuse names.
   */
  public void beginRoutine(int functionId, String functionName) {
    scope = "";
    markLabel("gpu_func_" + functionId);
    scope = functionName + ".";
  }

  /** Allocates / looks up a stable label id for a label name in the current scope. */
  public int labelIdFor(String name) {
    String key = scope + name;
    Integer id = labelIds.get(key);
    if (id == null) {
      id = labelIds.size();
      labelIds.put(key, id);
      labelNames.put(id, key);
    }
    return id;
  }

  /** Marks a label definition at the current position. Duplicate names are an error. */
  public void markLabel(String name) {
    String key = scope + name;
    if (labelOffsets.containsKey(key)) {
      throw diagnostic("duplicate label '" + key + "'");
    }
    labelOffsets.put(key, words.size() * 2);
    labelIdFor(name);
  }

  public void emit(Asm.Statement statement, String comment) {
    if (statement.encoded().words().isEmpty()) {
      return;
    }
    int start = words.size();
    words.addAll(statement.encoded().words());
    for (Tms9900Assembler.Patch patch : statement.encoded().patches()) {
      patches.add(
          new BlobPatch(
              patch.kind(), start + patch.wordOffset(), patch.symbol(), patch.labelId(), scope));
    }
    instructions.add(
        new BlobInstruction(
            start,
            statement.encoded().words().size(),
            Tms9900Assembler.Mnemonic.valueOf(statement.mnemonic()),
            statement.operands(),
            comment));
  }

  /**
   * Emits the blob entry dispatcher: sets up R15/R14, reads the function byte from the mailbox, and
   * branches to {@code gpu_func_N} for each function (N = declaration order). An unknown function
   * id reports status {@code >FF} and completes.
   */
  public void emitDispatcher(int functionCount) {
    emit(Asm.li(15, GPU_STACK_TOP), "gpu_stack_top");
    emit(Asm.mov(Asm.absAddr(MAILBOX_BASE), Asm.r(INDEX_REG)), "blob_base_from_mailbox");
    // MOVB to a register writes only the HIGH byte (the byte at the register's even
    // address); the low byte keeps whatever the previous GPU call left there. Clear
    // R3 first so the CI comparisons below see exactly func << 8.
    emit(Asm.clr(Asm.r(FUNC_REG)), "clear_func_reg");
    emit(Asm.movb(Asm.absAddr(MAILBOX_FUNC), Asm.r(FUNC_REG)), "function_byte");
    for (int n = 0; n < functionCount; n++) {
      emit(Asm.ci(FUNC_REG, (n << 8) & 0xFFFF), "case_" + n);
      emit(Asm.jeq(labelIdFor("gpu_func_" + n)), null);
    }
    emit(Asm.li(0, 0xFF00), "bad_function_status");
    emit(Asm.movb(Asm.r(0), Asm.absAddr(MAILBOX_STATUS)), "status_>FF");
    emit(Asm.movb(Asm.r(0), Asm.absAddr(MAILBOX_DONE)), "done_>FF");
    emit(Asm.idle(), null);
  }

  /**
   * Emits the auto epilogue for one routine: marks done and idles. The routine writes its own
   * status byte (before done) when it needs to report an error; status defaults to 0 because the
   * host pre-clears it.
   */
  public void emitEpilogue() {
    emit(Asm.li(0, 0xFF00), "done_marker");
    emit(Asm.movb(Asm.r(0), Asm.absAddr(MAILBOX_DONE)), "done_>FF");
    emit(Asm.idle(), null);
  }

  public Blob finish() {
    int[] resolved = words.stream().mapToInt(Integer::intValue).toArray();

    List<LongBranchFixup> fixups = collectLongBranchFixups();
    Set<Integer> expandedWords = new HashSet<>();
    for (LongBranchFixup fixup : fixups) {
      expandedWords.add(fixup.wordIndex());
    }

    // Resolve absolute patches: blob-local labels become indexed @offset(R14) references.
    // Anything else (CPU globals, functions, literals) cannot be referenced from GPU code.
    for (BlobPatch patch : patches) {
      if (patch.kind() != Tms9900Assembler.PatchKind.ABSOLUTE) {
        continue;
      }
      Integer offset = labelOffsets.get(patch.scope() + patch.symbol());
      if (offset == null) {
        throw diagnostic("GPU code cannot reference CPU data '" + patch.symbol() + "'");
      }
      resolved[patch.wordIndex()] = offset & 0xFFFF;
      BlobInstruction instruction = instructionAt(patch.wordIndex());
      int relativeWord = patch.wordIndex() - instruction.startWord();
      switch (instruction.mnemonic().format()) {
        case GENERAL_ADDRESS_PAIR -> {
          int firstWord = resolved[instruction.startWord()];
          int srcType = (firstWord >> 4) & 0x3;
          // Word 1 carries the source address only when the source operand is itself
          // absolute/symbolic (type 2); a register/indirect/auto source has no extra
          // word, so in that case word 1 (and word 2 when the source has an extra
          // word) carries the destination address.
          if (relativeWord == 1 && srcType == 2) {
            // source operand: register field is bits 3-0 (already zero for
            // absolute/symbolic sources, so OR-ing the index is safe)
            resolved[instruction.startWord()] = (firstWord | INDEX_REG) & 0xFFFF;
          } else if (relativeWord == 1 || relativeWord == 2) {
            // destination operand: register field is bits 9-6 (already zero for
            // absolute/symbolic destinations)
            resolved[instruction.startWord()] = (firstWord | (INDEX_REG << 6)) & 0xFFFF;
          }
        }
        case SINGLE_GENERAL_ADDRESS, SOURCE_AND_REGISTER, CRU_MULTI_BIT -> {
          int firstWord = resolved[instruction.startWord()];
          resolved[instruction.startWord()] = (firstWord | INDEX_REG) & 0xFFFF;
        }
        case REGISTER_IMMEDIATE, IMMEDIATE_ONLY -> {
          // An immediate value cannot carry a position-independent blob reference: the
          // resolved word would be a blob offset posing as a CPU address, which means
          // nothing to the GPU. Refuse instead of emitting silently wrong code.
          throw diagnostic(
              "GPU code cannot use label '"
                  + patch.symbol()
                  + "' as an immediate value; load the blob base from @>3F1E and add the"
                  + " offset instead");
        }
        case RELATIVE_BRANCH -> {
          // relative branches never carry absolute patches
        }
        case CONTROL, REGISTER_ONLY, SHIFT, CRU_BIT -> {
          // no operand words to patch
        }
      }
    }

    // Resolve relative branches using positions after expansion planning.
    for (BlobPatch patch : patches) {
      if (patch.kind() != Tms9900Assembler.PatchKind.RELATIVE_BYTE
          || expandedWords.contains(patch.wordIndex())) {
        continue;
      }
      Integer targetOffset = labelOffsets.get(labelNames.get(patch.labelId()));
      if (targetOffset == null) {
        throw diagnostic("unresolved label '" + labelNames.get(patch.labelId()) + "'");
      }
      int branchWord = patch.wordIndex();
      int targetWord = targetOffset / 2;
      int shiftedBranchWord = branchWord + expansionWordsBefore(fixups, branchWord);
      int shiftedTargetWord = targetWord + expansionWordsBefore(fixups, targetWord);
      int displacement = shiftedTargetWord - shiftedBranchWord - 1;
      if (displacement < -128 || displacement > 127) {
        throw diagnostic(
            "branch at word " + branchWord + " is out of range after long-branch expansion");
      }
      resolved[patch.wordIndex()] = (resolved[patch.wordIndex()] & 0xFF00) | (displacement & 0xFF);
    }

    // Expand out-of-range branches to indexed B @offset(R14).
    List<Integer> expandedList = new ArrayList<>();
    int wordCursor = 0;
    for (LongBranchFixup fixup : fixups) {
      while (wordCursor < fixup.wordIndex()) {
        expandedList.add(resolved[wordCursor]);
        wordCursor++;
      }
      wordCursor++; // skip the old branch word
      Integer targetOffset = labelOffsets.get(labelNames.get(fixup.labelId()));
      int targetWord = targetOffset / 2;
      int shiftedTargetWord = targetWord + expansionWordsBefore(fixups, targetWord);
      int targetBlobOffset = shiftedTargetWord * 2;
      switch (fixup.mnemonic()) {
        case "JMP" -> {
          expandedList.add(B_INDEXED_OPCODE);
          expandedList.add(targetBlobOffset & 0xFFFF);
        }
        default -> {
          int invertedOpcode =
              switch (fixup.mnemonic()) {
                case "JEQ" -> 0x1600; // JNE
                case "JNE" -> 0x1300; // JEQ
                case "JLT" -> 0x1400; // JHE
                case "JGT" -> 0x1200; // JLE
                case "JLE" -> 0x1500; // JGT
                case "JHE" -> 0x1100; // JLT
                case "JH" -> 0x1A00; // JL
                case "JL" -> 0x1B00; // JH
                case "JNC" -> 0x1800; // JOC
                case "JOC" -> 0x1700; // JNC
                default ->
                    throw diagnostic(
                        "cannot invert branch mnemonic " + fixup.mnemonic() + " for long branch");
              };
          expandedList.add(invertedOpcode | 2); // skip the 2-word B @offset(R14)
          expandedList.add(B_INDEXED_OPCODE);
          expandedList.add(targetBlobOffset & 0xFFFF);
        }
      }
    }
    while (wordCursor < resolved.length) {
      expandedList.add(resolved[wordCursor]);
      wordCursor++;
    }

    byte[] bytes = new byte[expandedList.size() * 2];
    for (int i = 0; i < expandedList.size(); i++) {
      bytes[i * 2] = (byte) ((expandedList.get(i) >>> 8) & 0xFF);
      bytes[(i * 2) + 1] = (byte) (expandedList.get(i) & 0xFF);
    }
    if (bytes.length > GPU_MAX_BLOB) {
      throw diagnostic("GPU blob is " + bytes.length + " bytes; maximum is " + GPU_MAX_BLOB);
    }

    // Recompute instruction offsets and label positions in the expanded output.
    List<Tms9900Module.NativeInstruction> finalizedInstructions = new ArrayList<>();
    for (BlobInstruction instruction : instructions) {
      int shift = expansionWordsBefore(fixups, instruction.startWord());
      int newStart = instruction.startWord() + shift;
      int newCount = instruction.wordCount();
      for (LongBranchFixup f : fixups) {
        if (f.wordIndex() == instruction.startWord()) {
          newCount += f.mnemonic().equals("JMP") ? 1 : 2;
        }
      }
      List<Integer> instrWords = new ArrayList<>();
      for (int w = 0; w < newCount; w++) {
        int newIdx = newStart + w;
        if (newIdx < expandedList.size()) {
          instrWords.add(expandedList.get(newIdx) & 0xFFFF);
        }
      }
      finalizedInstructions.add(
          new Tms9900Module.NativeInstruction(
              newStart * 2,
              instrWords,
              instruction.mnemonic().name(),
              displayOperands(instruction.operands()),
              instruction.comment()));
    }

    Map<Integer, String> expandedLabels = new LinkedHashMap<>();
    for (Map.Entry<String, Integer> entry : labelOffsets.entrySet()) {
      int labelWord = entry.getValue() / 2;
      int shift = expansionWordsBefore(fixups, labelWord);
      expandedLabels.put((labelWord + shift) * 2, entry.getKey());
    }

    return new Blob(bytes, finalizedInstructions, expandedLabels);
  }

  /** Branch operands are emitted as {@code L<labelId>}; show the blob label name instead. */
  private List<String> displayOperands(List<String> operands) {
    List<String> result = new ArrayList<>();
    for (String operand : operands) {
      String name =
          operand.matches("L\\d+") ? labelNames.get(Integer.parseInt(operand.substring(1))) : null;
      result.add(name != null ? name : operand);
    }
    return result;
  }

  private BlobInstruction instructionAt(int wordIndex) {
    for (BlobInstruction instruction : instructions) {
      if (wordIndex >= instruction.startWord()
          && wordIndex < instruction.startWord() + instruction.wordCount()) {
        return instruction;
      }
    }
    throw new IllegalStateException(
        "patch word " + wordIndex + " does not belong to an instruction");
  }

  private List<LongBranchFixup> collectLongBranchFixups() {
    List<LongBranchFixup> fixups = new ArrayList<>();
    for (BlobPatch patch : patches) {
      if (patch.kind() != Tms9900Assembler.PatchKind.RELATIVE_BYTE) {
        continue;
      }
      Integer labelOffset = labelOffsets.get(labelNames.get(patch.labelId()));
      if (labelOffset == null) {
        throw diagnostic("unresolved label '" + labelNames.get(patch.labelId()) + "'");
      }
      int displacement = (labelOffset - ((patch.wordIndex() * 2) + 2)) / 2;
      if (displacement < -128 || displacement > 127) {
        BlobInstruction instruction = instructionAt(patch.wordIndex());
        fixups.add(
            new LongBranchFixup(patch.wordIndex(), patch.labelId(), instruction.mnemonic().name()));
      }
    }
    return fixups;
  }

  private static int expansionWordsBefore(List<LongBranchFixup> fixups, int wordIndex) {
    int added = 0;
    for (LongBranchFixup fixup : fixups) {
      if (fixup.wordIndex() < wordIndex) {
        added += fixup.mnemonic().equals("JMP") ? 1 : 2;
      }
    }
    return added;
  }

  private CompilerDiagnosticException diagnostic(String message) {
    String where = location == null ? "@gpu" : location.describe();
    return new CompilerDiagnosticException(location, where + ": " + message);
  }

  public record Blob(
      byte[] bytes,
      List<Tms9900Module.NativeInstruction> instructions,
      Map<Integer, String> labels) {
    public Blob {
      instructions = List.copyOf(instructions);
      labels = Map.copyOf(labels);
    }
  }

  private record BlobPatch(
      Tms9900Assembler.PatchKind kind, int wordIndex, String symbol, int labelId, String scope) {}

  private record BlobInstruction(
      int startWord,
      int wordCount,
      Tms9900Assembler.Mnemonic mnemonic,
      List<String> operands,
      String comment) {
    private BlobInstruction {
      operands = List.copyOf(operands);
    }
  }

  private record LongBranchFixup(int wordIndex, int labelId, String mnemonic) {}
}
