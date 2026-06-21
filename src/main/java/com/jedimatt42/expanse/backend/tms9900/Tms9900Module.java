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
    List<DataPageInfo> dataPages
) {
    public static final int BANK_SIZE = 0x2000;
    public static final int BANK0_BASE_ADDRESS = 0xA008;
    public static final int BANK_BASE_ADDRESS = 0xA000;
    public static final int DATA_BASE_ADDRESS = 0xC000;
    public static final int DATA_PAGE_SIZE = 0x1000;

    public Tms9900Module {
        functions = List.copyOf(functions);
        imports = List.copyOf(imports);
        globals = List.copyOf(globals);
        stringLiterals = List.copyOf(stringLiterals);
        banks = List.copyOf(banks);
        dataBytes = Arrays.copyOf(dataBytes, dataBytes.length);
        trampolineData = List.copyOf(trampolineData);
        dataPages = List.copyOf(dataPages);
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

    public static int bankBaseAddress(int bankId) {
        return bankId == 0 ? BANK0_BASE_ADDRESS : BANK_BASE_ADDRESS;
    }

    public static int bankCodeStartOffset(int bankId) {
        return bankId == 0 ? 8 : 0;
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
        Map<Integer, String> labels
    ) {
        public NativeFunction {
            instructions = List.copyOf(instructions);
            labels = Map.copyOf(labels);
        }
    }

    public record NativeImport(String name, int ordinal, int parameterCount) {
    }

    public record NativeGlobal(String name, int storageOffset, int storageSize, boolean external, int dataPageId) {
    }

    public record StringLiteral(int offset, String lexeme, String decoded, int dataPageId, int codePageBankId) {
        public boolean isCodePage() { return codePageBankId >= 0; }
    }

    public record DataPageInfo(int pageId, int samsPageNumber, int byteOffset, int size) {
    }

    public record TrampolineDataEntry(String name, int address, int targetBank, int returnBank, int funcAddr) {
    }

    public record NativeInstruction(
        int offset,
        List<Integer> words,
        String mnemonic,
        List<String> operands,
        String comment
    ) {
        public NativeInstruction {
            words = List.copyOf(words);
            operands = List.copyOf(operands);
        }
    }
}
