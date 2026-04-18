package com.ti994a.compiler.bytecode;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BytecodeSerializer {
    private static final int HEADER_SIZE = 0x34;
    private static final int GLOBAL_FLAG_EXTERNAL = 0x0001;
    private static final int GLOBAL_FLAG_HAS_INITIALIZER = 0x0002;
    private static final int FUNCTION_FLAG_ENTRY = 0x0002;
    private static final int FUNCTION_FLAG_NO_RETURN_VALUE = 0x0004;
    private static final int INITIALIZER_KIND_EXPRESSION = 0x01;
    private static final int INITIALIZER_KIND_LIST = 0x02;

    public byte[] serialize(BytecodeModule module) {
        List<BytecodeModule.BytecodeFunction> functions = module.functions().stream()
            .sorted(Comparator.comparingInt(BytecodeModule.BytecodeFunction::id))
            .toList();
        List<BytecodeModule.BytecodeImport> imports = module.imports().stream()
            .sorted(Comparator.comparingInt(BytecodeModule.BytecodeImport::id))
            .toList();
        List<BytecodeModule.BytecodeGlobal> globals = module.globals().stream()
            .sorted(Comparator.comparingInt(BytecodeModule.BytecodeGlobal::id))
            .toList();

        LiteralPool literals = new LiteralPool();
        int[] stringLiteralOffsets = new int[module.stringLiterals().size()];
        for (int i = 0; i < module.stringLiterals().size(); i++) {
            stringLiteralOffsets[i] = literals.internDecoded(module.stringLiterals().get(i));
        }

        Map<Integer, Integer> importNameOffsets = new LinkedHashMap<>();
        for (BytecodeModule.BytecodeImport importEntry : imports) {
            importNameOffsets.put(importEntry.id(), literals.internRaw(importEntry.name()));
        }

        Map<Integer, Integer> globalNameOffsets = new LinkedHashMap<>();
        for (BytecodeModule.BytecodeGlobal global : globals) {
            globalNameOffsets.put(global.id(), literals.internRaw(global.name()));
        }

        Map<Integer, Integer> globalDataOffsets = new LinkedHashMap<>();
        int globalDataSize = 0;
        for (BytecodeModule.BytecodeGlobal global : globals) {
            int storageSize = global.external() ? 0 : storageSize(global);
            globalDataOffsets.put(global.id(), global.external() ? 0 : globalDataSize);
            globalDataSize += storageSize;
        }

        List<SerializedFunction> serializedFunctions = new ArrayList<>();
        ByteArrayOutputStream codeSection = new ByteArrayOutputStream();
        for (BytecodeModule.BytecodeFunction function : functions) {
            byte[] code = serializeInstructions(function.instructions(), stringLiteralOffsets, globalDataOffsets);
            int codeOffset = codeSection.size();
            codeSection.writeBytes(code);
            serializedFunctions.add(new SerializedFunction(function, codeOffset, code.length));
        }

        byte[] functionTable = buildFunctionTable(serializedFunctions, module.entryFunctionId());
        byte[] importTable = buildImportTable(imports, importNameOffsets);
        byte[] globalTable = buildGlobalTable(globals, globalNameOffsets, globalDataOffsets, stringLiteralOffsets);
        byte[] literalSection = literals.toByteArray();
        byte[] codeBytes = codeSection.toByteArray();

        int functionTableOffset = HEADER_SIZE;
        int importTableOffset = functionTableOffset + functionTable.length;
        int globalTableOffset = importTableOffset + importTable.length;
        int codeOffset = globalTableOffset + globalTable.length;
        int literalOffset = codeOffset + codeBytes.length;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryWriter writer = new BinaryWriter(out);
        writer.writeAscii("TVM1");
        writer.writeU16(module.version());
        writer.writeU16(0);
        writer.writeU16(functions.size());
        writer.writeU16(imports.size());
        writer.writeU16(globals.size());
        writer.writeU16(0);
        writer.writeU32(codeBytes.length);
        writer.writeU32(literalSection.length);
        writer.writeU32(globalDataSize);
        writer.writeU32(functionTableOffset);
        writer.writeU32(importTableOffset);
        writer.writeU32(globalTableOffset);
        writer.writeU32(codeOffset);
        writer.writeU32(literalOffset);
        writer.writeU16(module.entryFunctionId());
        writer.writeU16(0);
        out.writeBytes(functionTable);
        out.writeBytes(importTable);
        out.writeBytes(globalTable);
        out.writeBytes(codeBytes);
        out.writeBytes(literalSection);
        return out.toByteArray();
    }

    private byte[] buildFunctionTable(List<SerializedFunction> functions, int entryFunctionId) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryWriter writer = new BinaryWriter(out);
        for (SerializedFunction function : functions) {
            int flags = 0;
            if (function.function().id() == entryFunctionId) {
                flags |= FUNCTION_FLAG_ENTRY;
            }
            if (function.function().returnTypeCode() == 0) {
                flags |= FUNCTION_FLAG_NO_RETURN_VALUE;
            }
            writer.writeU16(function.function().id());
            writer.writeU16(flags);
            writer.writeU16(function.function().parameterCount());
            writer.writeU16(function.function().localCount());
            writer.writeU16(function.function().maxEvalStack());
            writer.writeU16(function.function().returnTypeCode());
            writer.writeU32(function.codeOffset());
            writer.writeU32(function.codeLength());
        }
        return out.toByteArray();
    }

    private byte[] buildImportTable(List<BytecodeModule.BytecodeImport> imports, Map<Integer, Integer> nameOffsets) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryWriter writer = new BinaryWriter(out);
        for (BytecodeModule.BytecodeImport importEntry : imports) {
            writer.writeU16(importEntry.id());
            writer.writeU16(importEntry.ordinal());
            writer.writeU16(importEntry.parameterCount());
            writer.writeU16(importEntry.returnTypeCode());
            writer.writeU32(nameOffsets.get(importEntry.id()));
        }
        return out.toByteArray();
    }

    private byte[] buildGlobalTable(
        List<BytecodeModule.BytecodeGlobal> globals,
        Map<Integer, Integer> nameOffsets,
        Map<Integer, Integer> globalDataOffsets,
        int[] stringLiteralOffsets
    ) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryWriter writer = new BinaryWriter(out);
        for (BytecodeModule.BytecodeGlobal global : globals) {
            byte[] initializerBytes = serializeInitializer(global.initializer(), stringLiteralOffsets, globalDataOffsets);
            int flags = 0;
            if (global.external()) {
                flags |= GLOBAL_FLAG_EXTERNAL;
            }
            if (initializerBytes.length > 0) {
                flags |= GLOBAL_FLAG_HAS_INITIALIZER;
            }
            writer.writeU16(global.id());
            writer.writeU16(global.typeCode());
            writer.writeU16(flags);
            writer.writeU16(global.arrayLengths().size());
            writer.writeU32(globalDataOffsets.get(global.id()));
            writer.writeU32(global.external() ? 0 : storageSize(global));
            writer.writeU32(nameOffsets.get(global.id()));
            writer.writeU32(initializerBytes.length);
            for (Integer length : global.arrayLengths()) {
                writer.writeU16(length);
            }
            out.writeBytes(initializerBytes);
        }
        return out.toByteArray();
    }

    private byte[] serializeInitializer(
        BytecodeModule.BytecodeInitializer initializer,
        int[] stringLiteralOffsets,
        Map<Integer, Integer> globalDataOffsets
    ) {
        if (initializer == null) {
            return new byte[0];
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryWriter writer = new BinaryWriter(out);
        if (initializer instanceof BytecodeModule.InstructionInitializer instructionInitializer) {
            byte[] code = serializeInstructions(instructionInitializer.instructions(), stringLiteralOffsets, globalDataOffsets);
            writer.writeU8(INITIALIZER_KIND_EXPRESSION);
            writer.writeU32(code.length);
            out.writeBytes(code);
            return out.toByteArray();
        }

        BytecodeModule.ListInitializer listInitializer = (BytecodeModule.ListInitializer) initializer;
        writer.writeU8(INITIALIZER_KIND_LIST);
        writer.writeU16(listInitializer.initializers().size());
        for (BytecodeModule.BytecodeInitializer nested : listInitializer.initializers()) {
            out.writeBytes(serializeInitializer(nested, stringLiteralOffsets, globalDataOffsets));
        }
        return out.toByteArray();
    }

    private byte[] serializeInstructions(
        List<BytecodeModule.BytecodeInstruction> instructions,
        int[] stringLiteralOffsets,
        Map<Integer, Integer> globalDataOffsets
    ) {
        int[] instructionOffsets = computeInstructionOffsets(instructions);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BinaryWriter writer = new BinaryWriter(out);
        for (int i = 0; i < instructions.size(); i++) {
            BytecodeModule.BytecodeInstruction instruction = instructions.get(i);
            writer.writeU8(instruction.opcode().code());
            writeOperands(writer, instruction, i, instructionOffsets, stringLiteralOffsets, globalDataOffsets);
        }
        return out.toByteArray();
    }

    private int[] computeInstructionOffsets(List<BytecodeModule.BytecodeInstruction> instructions) {
        int[] offsets = new int[instructions.size() + 1];
        for (int i = 0; i < instructions.size(); i++) {
            offsets[i + 1] = offsets[i] + instructionSize(instructions.get(i));
        }
        return offsets;
    }

    private int instructionSize(BytecodeModule.BytecodeInstruction instruction) {
        return 1 + operandSize(instruction.opcode());
    }

    private int operandSize(Opcode opcode) {
        return switch (opcode) {
            case PUSH_I16, LOAD_GLOBAL_I16, STORE_GLOBAL_I16, LOAD_GLOBAL_U8, STORE_GLOBAL_U8, ADDR_GLOBAL, JMP, JZ, JNZ -> 2;
            case LOAD_LOCAL, STORE_LOCAL, LOAD_ARG, STORE_ARG, ADDR_LOCAL, ADDR_ARG, ADD_PTR_I16, INDEX_ADDR -> 1;
            case ADDR_LITERAL -> 4;
            case CALL, CALL_IMPORT -> 3;
            default -> 0;
        };
    }

    private void writeOperands(
        BinaryWriter writer,
        BytecodeModule.BytecodeInstruction instruction,
        int instructionIndex,
        int[] instructionOffsets,
        int[] stringLiteralOffsets,
        Map<Integer, Integer> globalDataOffsets
    ) {
        List<Integer> operands = instruction.operands();
        switch (instruction.opcode()) {
            case PUSH_I16 -> {
                expectOperandCount(instruction, 1);
                writer.writeS16(operands.get(0));
            }
            case LOAD_LOCAL, STORE_LOCAL, LOAD_ARG, STORE_ARG, ADDR_LOCAL, ADDR_ARG, ADD_PTR_I16, INDEX_ADDR -> {
                expectOperandCount(instruction, 1);
                writer.writeU8(operands.get(0));
            }
            case LOAD_GLOBAL_I16, STORE_GLOBAL_I16, LOAD_GLOBAL_U8, STORE_GLOBAL_U8, ADDR_GLOBAL -> {
                expectOperandCount(instruction, 1);
                writer.writeU16(globalDataOffsets.get(operands.get(0)));
            }
            case ADDR_LITERAL -> {
                expectOperandCount(instruction, 1);
                writer.writeU32(stringLiteralOffsets[operands.get(0)]);
            }
            case JMP, JZ, JNZ -> {
                expectOperandCount(instruction, 1);
                int relativeInstructionDelta = operands.get(0);
                int targetInstructionIndex = instructionIndex + 1 + relativeInstructionDelta;
                int targetByteOffset = instructionOffsets[targetInstructionIndex];
                int nextInstructionByteOffset = instructionOffsets[instructionIndex + 1];
                writer.writeS16(targetByteOffset - nextInstructionByteOffset);
            }
            case CALL, CALL_IMPORT -> {
                expectOperandCount(instruction, 2);
                writer.writeU16(operands.get(0));
                writer.writeU8(operands.get(1));
            }
            default -> expectOperandCount(instruction, 0);
        }
    }

    private void expectOperandCount(BytecodeModule.BytecodeInstruction instruction, int expected) {
        if (instruction.operands().size() != expected) {
            throw new IllegalArgumentException("Opcode " + instruction.opcode() + " expected " + expected + " operands but received " + instruction.operands().size());
        }
    }

    private int storageSize(BytecodeModule.BytecodeGlobal global) {
        int elementSize = switch (global.typeCode()) {
            case 2 -> 1;
            case 4 -> 4;
            default -> 2;
        };
        int count = 1;
        for (Integer length : global.arrayLengths()) {
            count *= length;
        }
        return elementSize * count;
    }

    private static final class LiteralPool {
        private final Map<String, Integer> offsets = new LinkedHashMap<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        private int internDecoded(String stringLiteralLexeme) {
            return internRaw(decodeStringLiteral(stringLiteralLexeme));
        }

        private int internRaw(String value) {
            Integer existing = offsets.get(value);
            if (existing != null) {
                return existing;
            }
            int offset = bytes.size();
            offsets.put(value, offset);
            bytes.writeBytes(value.getBytes(StandardCharsets.ISO_8859_1));
            bytes.write(0);
            return offset;
        }

        private byte[] toByteArray() {
            return bytes.toByteArray();
        }

        private static String decodeStringLiteral(String lexeme) {
            StringBuilder decoded = new StringBuilder();
            for (int i = 1; i < lexeme.length() - 1; i++) {
                char c = lexeme.charAt(i);
                if (c == '\\') {
                    char escaped = lexeme.charAt(++i);
                    decoded.append(switch (escaped) {
                        case 'n' -> '\n';
                        case 'r' -> '\r';
                        case 't' -> '\t';
                        case '\\' -> '\\';
                        case '\'' -> '\'';
                        case '"' -> '"';
                        case '0' -> '\0';
                        default -> escaped;
                    });
                } else {
                    decoded.append(c);
                }
            }
            return decoded.toString();
        }
    }

    private record SerializedFunction(BytecodeModule.BytecodeFunction function, int codeOffset, int codeLength) {
    }

    private static final class BinaryWriter {
        private final ByteArrayOutputStream out;

        private BinaryWriter(ByteArrayOutputStream out) {
            this.out = out;
        }

        private void writeAscii(String text) {
            out.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
        }

        private void writeU8(int value) {
            out.write(value & 0xFF);
        }

        private void writeU16(int value) {
            out.write(value & 0xFF);
            out.write((value >>> 8) & 0xFF);
        }

        private void writeS16(int value) {
            writeU16(value);
        }

        private void writeU32(int value) {
            out.write(value & 0xFF);
            out.write((value >>> 8) & 0xFF);
            out.write((value >>> 16) & 0xFF);
            out.write((value >>> 24) & 0xFF);
        }
    }
}
