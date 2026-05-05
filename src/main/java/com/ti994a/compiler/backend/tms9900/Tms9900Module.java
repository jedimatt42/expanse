package com.ti994a.compiler.backend.tms9900;

import java.util.Arrays;
import java.util.List;

public record Tms9900Module(
    int entryOffset,
    List<NativeFunction> functions,
    List<NativeImport> imports,
    List<NativeGlobal> globals,
    List<StringLiteral> stringLiterals,
    byte[] textBytes,
    byte[] dataBytes
) {
    public Tms9900Module {
        functions = List.copyOf(functions);
        imports = List.copyOf(imports);
        globals = List.copyOf(globals);
        stringLiterals = List.copyOf(stringLiterals);
        textBytes = Arrays.copyOf(textBytes, textBytes.length);
        dataBytes = Arrays.copyOf(dataBytes, dataBytes.length);
    }

    public byte[] payloadBytes() {
        byte[] payload = new byte[textBytes.length + dataBytes.length];
        System.arraycopy(textBytes, 0, payload, 0, textBytes.length);
        System.arraycopy(dataBytes, 0, payload, textBytes.length, dataBytes.length);
        return payload;
    }

    public int payloadLength() {
        return textBytes.length + dataBytes.length;
    }

    public record NativeFunction(
        String name,
        int parameterCount,
        int localCount,
        int entryOffset,
        List<NativeInstruction> instructions
    ) {
        public NativeFunction {
            instructions = List.copyOf(instructions);
        }
    }

    public record NativeImport(String name, int ordinal, int parameterCount) {
    }

    public record NativeGlobal(String name, int storageOffset, int storageSize, boolean external) {
    }

    public record StringLiteral(int offset, String lexeme, String decoded) {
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
