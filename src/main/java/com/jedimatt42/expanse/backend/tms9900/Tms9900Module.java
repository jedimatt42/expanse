package com.jedimatt42.expanse.backend.tms9900;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public record Tms9900Module(
    int entryOffset,
    int samsPageCount,
    List<NativeFunction> functions,
    List<NativeImport> imports,
    List<NativeGlobal> globals,
    List<StringLiteral> stringLiterals,
    List<BankText> banks,
    byte[] dataBytes,
    List<TrampolineDataEntry> trampolineData,
    List<DataPageInfo> dataPages,
    byte[] gpuBlob,
    GpuListing gpuListing) {
  public static final int BANK_SIZE = 0x2000;
  public static final int BANK0_BASE_ADDRESS = 0xA008;
  public static final int BANK_BASE_ADDRESS = 0xA000;
  public static final int DATA_BASE_ADDRESS = 0xC000;
  public static final int DATA_PAGE_SIZE = 0x1000;

  /** Legacy (no GPU blob) header size: magic, sams, screen-safe, start. */
  public static final int LEGACY_HEADER_SIZE = 8;

  /**
   * Extended header size used when a GPU blob is present: the four legacy words plus gpu_blob_block
   * and gpu_blob_length (format flag &gt;8000 in the sams word).
   */
  public static final int EXTENDED_HEADER_SIZE = 12;

  public Tms9900Module {
    functions = List.copyOf(functions);
    imports = List.copyOf(imports);
    globals = List.copyOf(globals);
    stringLiterals = List.copyOf(stringLiterals);
    banks = List.copyOf(banks);
    dataBytes = Arrays.copyOf(dataBytes, dataBytes.length);
    trampolineData = List.copyOf(trampolineData);
    dataPages = List.copyOf(dataPages);
    gpuBlob = Arrays.copyOf(gpuBlob, gpuBlob.length);
    gpuListing = gpuListing == null ? GpuListing.EMPTY : gpuListing;
  }

  /** Convenience constructor for modules without a GPU blob. */
  public Tms9900Module(
      int entryOffset,
      int samsPageCount,
      List<NativeFunction> functions,
      List<NativeImport> imports,
      List<NativeGlobal> globals,
      List<StringLiteral> stringLiterals,
      List<BankText> banks,
      byte[] dataBytes,
      List<TrampolineDataEntry> trampolineData,
      List<DataPageInfo> dataPages) {
    this(
        entryOffset,
        samsPageCount,
        functions,
        imports,
        globals,
        stringLiterals,
        banks,
        dataBytes,
        trampolineData,
        dataPages,
        new byte[0],
        GpuListing.EMPTY);
  }

  /** Convenience constructor for a module with a GPU blob but no disassembly listing. */
  public Tms9900Module(
      int entryOffset,
      int samsPageCount,
      List<NativeFunction> functions,
      List<NativeImport> imports,
      List<NativeGlobal> globals,
      List<StringLiteral> stringLiterals,
      List<BankText> banks,
      byte[] dataBytes,
      List<TrampolineDataEntry> trampolineData,
      List<DataPageInfo> dataPages,
      byte[] gpuBlob) {
    this(
        entryOffset,
        samsPageCount,
        functions,
        imports,
        globals,
        stringLiterals,
        banks,
        dataBytes,
        trampolineData,
        dataPages,
        gpuBlob,
        GpuListing.EMPTY);
  }

  public byte[] textBytes() {
    int total = banks.stream().mapToInt(b -> b.bytes.length).sum();
    byte[] result = new byte[total];
    int offset = 0;
    for (BankText bank : banks) {
      System.arraycopy(bank.bytes, 0, result, offset, bank.bytes.length);
      offset += bank.bytes.length;
    }
    return result;
  }

  public byte[] payloadBytes() {
    byte[] text = textBytes();
    byte[] payload = new byte[text.length + dataBytes.length];
    System.arraycopy(text, 0, payload, 0, text.length);
    System.arraycopy(dataBytes, 0, payload, text.length, dataBytes.length);
    return payload;
  }

  public int payloadLength() {
    return textBytes().length + dataBytes.length;
  }

  /** True when this module carries an F18A GPU blob. */
  public boolean hasGpuBlob() {
    return gpuBlob.length > 0;
  }

  /**
   * Executable header size for this module: 8 bytes (legacy) or 12 bytes (extended, with a GPU
   * blob). The bank-0 code base shifts accordingly.
   */
  public int headerSize() {
    return hasGpuBlob() ? EXTENDED_HEADER_SIZE : LEGACY_HEADER_SIZE;
  }

  /**
   * Address where code for the given bank is loaded. Bank 0 starts after the executable header (8
   * or 12 bytes depending on whether a GPU blob is present); other banks start at &gt;A000.
   */
  public int codeBaseAddress(int bankId) {
    return bankId == 0 ? BANK_BASE_ADDRESS + headerSize() : BANK_BASE_ADDRESS;
  }

  public static int bankBaseAddress(int bankId) {
    return bankId == 0 ? BANK0_BASE_ADDRESS : BANK_BASE_ADDRESS;
  }

  public static int bankCodeStartOffset(int bankId) {
    return bankId == 0 ? LEGACY_HEADER_SIZE : 0;
  }

  public record BankText(int bankId, byte[] bytes) {
    public BankText {
      bytes = Arrays.copyOf(bytes, bytes.length);
    }
  }

  public record NativeFunction(
      String name,
      int parameterCount,
      int localCount,
      int bankId,
      int entryOffset,
      List<NativeInstruction> instructions,
      Map<Integer, String> labels) {
    public NativeFunction {
      instructions = List.copyOf(instructions);
      labels = Map.copyOf(labels);
    }
  }

  public record NativeImport(String name, int ordinal, int parameterCount) {}

  public record NativeGlobal(
      String name, int storageOffset, int storageSize, boolean external, int dataPageId) {}

  public record StringLiteral(
      int offset, String lexeme, String decoded, int dataPageId, int codePageBankId) {
    public boolean isCodePage() {
      return codePageBankId >= 0;
    }
  }

  public record DataPageInfo(int pageId, int samsPageNumber, int byteOffset, int size) {}

  public record TrampolineDataEntry(
      String name, int address, int targetBank, int returnBank, int funcAddr) {}

  public record NativeInstruction(
      int offset, List<Integer> words, String mnemonic, List<String> operands, String comment) {
    public NativeInstruction {
      words = List.copyOf(words);
      operands = List.copyOf(operands);
    }
  }

  /**
   * Blob-relative disassembly of the GPU blob, for {@code --dump}: instructions in the F18A GPU
   * dialect and the blob label offsets. Empty when the module has no GPU blob.
   */
  public record GpuListing(List<NativeInstruction> instructions, Map<Integer, String> labels) {
    public static final GpuListing EMPTY = new GpuListing(List.of(), Map.of());

    public GpuListing {
      instructions = List.copyOf(instructions);
      labels = Map.copyOf(labels);
    }
  }
}
