package com.ti994a.compiler.bytecode;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BytecodeModuleDumper {
    private static final int HEADER_FUNCTION_TABLE = 0x1C;
    private static final int HEADER_IMPORT_TABLE = 0x20;
    private static final int HEADER_GLOBAL_TABLE = 0x24;
    private static final int HEADER_CODE = 0x28;
    private static final int HEADER_LITERAL = 0x2C;

    private final BytecodeSerializer serializer = new BytecodeSerializer();

    public String dump(BytecodeModule module) {
        byte[] serialized = serializer.serialize(module);
        List<BytecodeModule.BytecodeFunction> functions = module.functions().stream()
            .sorted(Comparator.comparingInt(BytecodeModule.BytecodeFunction::id))
            .toList();
        List<BytecodeModule.BytecodeImport> imports = module.imports().stream()
            .sorted(Comparator.comparingInt(BytecodeModule.BytecodeImport::id))
            .toList();
        List<BytecodeModule.BytecodeGlobal> globals = module.globals().stream()
            .sorted(Comparator.comparingInt(BytecodeModule.BytecodeGlobal::id))
            .toList();

        Map<Integer, FunctionLayout> functionLayouts = parseFunctionLayouts(serialized, functions.size());
        Map<Integer, BytecodeModule.BytecodeFunction> functionsById = indexFunctions(functions);
        Map<Integer, BytecodeModule.BytecodeImport> importsById = indexImports(imports);
        Map<Integer, BytecodeModule.BytecodeGlobal> globalsById = indexGlobals(globals);
        Map<Integer, Integer> literalOffsets = computeLiteralOffsets(module.stringLiterals());
        Map<Integer, Integer> globalOffsets = computeGlobalOffsets(globals);

        StringBuilder out = new StringBuilder();
        out.append("module version=").append(module.version())
            .append(" entryFunctionId=").append(module.entryFunctionId())
            .append(" serializedSize=").append(serialized.length)
            .append('\n');
        out.append("sections functionTable=").append(hex(readU32(serialized, HEADER_FUNCTION_TABLE)))
            .append(" importTable=").append(hex(readU32(serialized, HEADER_IMPORT_TABLE)))
            .append(" globalTable=").append(hex(readU32(serialized, HEADER_GLOBAL_TABLE)))
            .append(" code=").append(hex(readU32(serialized, HEADER_CODE)))
            .append(" literal=").append(hex(readU32(serialized, HEADER_LITERAL)))
            .append('\n');

        out.append("imports").append('\n');
        if (imports.isEmpty()) {
            out.append("  (none)").append('\n');
        } else {
            for (BytecodeModule.BytecodeImport importEntry : imports) {
                out.append("  [").append(importEntry.id()).append("] ")
                    .append(importEntry.name())
                    .append(" ordinal=").append(importEntry.ordinal())
                    .append(" argc=").append(importEntry.parameterCount())
                    .append(" return=").append(typeName(importEntry.returnTypeCode()))
                    .append('\n');
            }
        }

        out.append("globals").append('\n');
        if (globals.isEmpty()) {
            out.append("  (none)").append('\n');
        } else {
            for (BytecodeModule.BytecodeGlobal global : globals) {
                out.append("  [").append(global.id()).append("] ")
                    .append(global.name())
                    .append(" type=").append(typeName(global.typeCode()))
                    .append(" external=").append(global.external())
                    .append(" dataOffset=").append(global.external() ? "n/a" : hex(globalOffsets.get(global.id())))
                    .append(" storage=").append(global.external() ? 0 : storageSize(global))
                    .append('\n');
            }
        }

        out.append("literals").append('\n');
        if (module.stringLiterals().isEmpty()) {
            out.append("  (none)").append('\n');
        } else {
            for (int i = 0; i < module.stringLiterals().size(); i++) {
                out.append("  [").append(i).append("] offset=").append(hex(literalOffsets.get(i)))
                    .append(' ')
                    .append(module.stringLiterals().get(i))
                    .append('\n');
            }
        }

        out.append("functions").append('\n');
        if (functions.isEmpty()) {
            out.append("  (none)").append('\n');
        } else {
            for (FunctionLayout layout : functionLayouts.values()) {
                BytecodeModule.BytecodeFunction function = functionsById.get(layout.id());
                out.append("  [").append(function.id()).append("] ")
                    .append(function.name())
                    .append(" params=").append(function.parameterCount())
                    .append(" locals=").append(function.localCount())
                    .append(" maxStack=").append(function.maxEvalStack())
                    .append(" return=").append(typeName(function.returnTypeCode()))
                    .append(" codeOffset=").append(hex(layout.codeOffset()))
                    .append(" codeLength=").append(layout.codeLength())
                    .append('\n');

                int instructionOffset = layout.codeOffset();
                for (int i = 0; i < function.instructions().size(); i++) {
                    BytecodeModule.BytecodeInstruction instruction = function.instructions().get(i);
                    out.append("    ").append(hex(instructionOffset)).append(": ")
                        .append(formatInstruction(instruction, i, instructionOffset, function.instructions(), importsById, globalsById, literalOffsets, module.stringLiterals(), functionsById, globalOffsets))
                        .append('\n');
                    instructionOffset += instructionSize(instruction);
                }
            }
        }

        return out.toString();
    }

    private Map<Integer, FunctionLayout> parseFunctionLayouts(byte[] serialized, int functionCount) {
        Map<Integer, FunctionLayout> layouts = new LinkedHashMap<>();
        int functionTableOffset = readU32(serialized, HEADER_FUNCTION_TABLE);
        for (int i = 0; i < functionCount; i++) {
            int entryOffset = functionTableOffset + (i * 0x14);
            int id = readU16(serialized, entryOffset);
            int codeOffset = readU32(serialized, entryOffset + 0x0C);
            int codeLength = readU32(serialized, entryOffset + 0x10);
            layouts.put(id, new FunctionLayout(id, codeOffset, codeLength));
        }
        return layouts;
    }

    private Map<Integer, BytecodeModule.BytecodeFunction> indexFunctions(List<BytecodeModule.BytecodeFunction> functions) {
        Map<Integer, BytecodeModule.BytecodeFunction> byId = new LinkedHashMap<>();
        for (BytecodeModule.BytecodeFunction function : functions) {
            byId.put(function.id(), function);
        }
        return byId;
    }

    private Map<Integer, BytecodeModule.BytecodeImport> indexImports(List<BytecodeModule.BytecodeImport> imports) {
        Map<Integer, BytecodeModule.BytecodeImport> byId = new LinkedHashMap<>();
        for (BytecodeModule.BytecodeImport importEntry : imports) {
            byId.put(importEntry.id(), importEntry);
        }
        return byId;
    }

    private Map<Integer, BytecodeModule.BytecodeGlobal> indexGlobals(List<BytecodeModule.BytecodeGlobal> globals) {
        Map<Integer, BytecodeModule.BytecodeGlobal> byId = new LinkedHashMap<>();
        for (BytecodeModule.BytecodeGlobal global : globals) {
            byId.put(global.id(), global);
        }
        return byId;
    }

    private Map<Integer, Integer> computeLiteralOffsets(List<String> stringLiterals) {
        Map<Integer, Integer> offsets = new LinkedHashMap<>();
        int offset = 0;
        for (int i = 0; i < stringLiterals.size(); i++) {
            offsets.put(i, offset);
            offset += decodeStringLiteral(stringLiterals.get(i)).length() + 1;
        }
        return offsets;
    }

    private Map<Integer, Integer> computeGlobalOffsets(List<BytecodeModule.BytecodeGlobal> globals) {
        Map<Integer, Integer> offsets = new LinkedHashMap<>();
        int offset = 0;
        for (BytecodeModule.BytecodeGlobal global : globals) {
            offsets.put(global.id(), global.external() ? 0 : offset);
            if (!global.external()) {
                offset += storageSize(global);
            }
        }
        return offsets;
    }

    private String formatInstruction(
        BytecodeModule.BytecodeInstruction instruction,
        int instructionIndex,
        int instructionOffset,
        List<BytecodeModule.BytecodeInstruction> instructions,
        Map<Integer, BytecodeModule.BytecodeImport> importsById,
        Map<Integer, BytecodeModule.BytecodeGlobal> globalsById,
        Map<Integer, Integer> literalOffsets,
        List<String> literals,
        Map<Integer, BytecodeModule.BytecodeFunction> functionsById,
        Map<Integer, Integer> globalOffsets
    ) {
        List<Integer> operands = instruction.operands();
        return switch (instruction.opcode()) {
            case ADDR_LITERAL -> instruction.opcode() + " " + operands.get(0)
                + " ; literalOffset=" + hex(literalOffsets.get(operands.get(0)))
                + " " + literals.get(operands.get(0));
            case CALL_IMPORT -> {
                BytecodeModule.BytecodeImport importEntry = importsById.get(operands.get(0));
                yield instruction.opcode() + " " + operands.get(0) + ", " + operands.get(1)
                    + " ; " + importEntry.name() + " ordinal=" + importEntry.ordinal();
            }
            case CALL -> {
                BytecodeModule.BytecodeFunction function = functionsById.get(operands.get(0));
                yield instruction.opcode() + " " + operands.get(0) + ", " + operands.get(1)
                    + " ; " + function.name();
            }
            case LOAD_GLOBAL_I16, STORE_GLOBAL_I16, LOAD_GLOBAL_U8, STORE_GLOBAL_U8, ADDR_GLOBAL -> {
                BytecodeModule.BytecodeGlobal global = globalsById.get(operands.get(0));
                yield instruction.opcode() + " " + operands.get(0)
                    + " ; " + global.name() + " dataOffset=" + hex(globalOffsets.get(global.id()));
            }
            case JMP, JZ, JNZ -> instruction.opcode() + " " + operands.get(0)
                + " ; target=" + hex(branchTargetOffset(instructionOffset, instruction, instructionIndex, instructions));
            default -> formatPlainInstruction(instruction);
        };
    }

    private String formatPlainInstruction(BytecodeModule.BytecodeInstruction instruction) {
        if (instruction.operands().isEmpty()) {
            return instruction.opcode().toString();
        }
        return instruction.opcode() + " " + instruction.operands().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "));
    }

    private int branchTargetOffset(int instructionOffset, BytecodeModule.BytecodeInstruction instruction, int instructionIndex, List<BytecodeModule.BytecodeInstruction> instructions) {
        int targetInstructionIndex = instructionIndex + 1 + instruction.operands().get(0);
        int targetOffset = instructionOffset + instructionSize(instruction);
        for (int i = instructionIndex + 1; i < targetInstructionIndex; i++) {
            targetOffset += instructionSize(instructions.get(i));
        }
        if (targetInstructionIndex < instructionIndex + 1) {
            for (int i = instructionIndex; i > targetInstructionIndex; i--) {
                targetOffset -= instructionSize(instructions.get(i - 1));
            }
        }
        return targetOffset;
    }

    private int instructionSize(BytecodeModule.BytecodeInstruction instruction) {
        return 1 + switch (instruction.opcode()) {
            case PUSH_I16, LOAD_GLOBAL_I16, STORE_GLOBAL_I16, LOAD_GLOBAL_U8, STORE_GLOBAL_U8, ADDR_GLOBAL, JMP, JZ, JNZ -> 2;
            case LOAD_LOCAL, STORE_LOCAL, LOAD_ARG, STORE_ARG, ADDR_LOCAL, ADDR_ARG, ADD_PTR_I16, INDEX_ADDR -> 1;
            case ADDR_LITERAL -> 4;
            case CALL, CALL_IMPORT -> 3;
            default -> 0;
        };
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

    private String typeName(int typeCode) {
        return switch (typeCode) {
            case 0 -> "void";
            case 1 -> "int";
            case 2 -> "char";
            case 3 -> "bool";
            case 4 -> "ptr";
            default -> "type(" + typeCode + ")";
        };
    }

    private static String hex(int value) {
        return String.format("0x%04X", value & 0xFFFF);
    }

    private static int readU16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8);
    }

    private static int readU32(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
            | ((bytes[offset + 1] & 0xFF) << 8)
            | ((bytes[offset + 2] & 0xFF) << 16)
            | ((bytes[offset + 3] & 0xFF) << 24);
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

    private record FunctionLayout(int id, int codeOffset, int codeLength) {
    }
}
