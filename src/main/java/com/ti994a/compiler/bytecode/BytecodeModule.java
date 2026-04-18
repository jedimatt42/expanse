package com.ti994a.compiler.bytecode;

import java.util.List;

public record BytecodeModule(
    int version,
    int entryFunctionId,
    List<BytecodeFunction> functions,
    List<BytecodeImport> imports,
    List<BytecodeGlobal> globals,
    List<String> stringLiterals
) {
    public int instructionCount() {
        return functions.stream().mapToInt(function -> function.instructions().size()).sum();
    }

    public record BytecodeFunction(
        int id,
        String name,
        int parameterCount,
        int localCount,
        int maxEvalStack,
        int returnTypeCode,
        List<BytecodeInstruction> instructions
    ) {
    }

    public record BytecodeImport(
        int id,
        String name,
        int ordinal,
        int parameterCount,
        int returnTypeCode
    ) {
    }

    public record BytecodeGlobal(
        int id,
        String name,
        int typeCode,
        List<Integer> arrayLengths,
        BytecodeInitializer initializer,
        boolean external
    ) {
    }

    public record BytecodeInstruction(Opcode opcode, List<Integer> operands) {
        public static BytecodeInstruction of(Opcode opcode, int... operands) {
            return new BytecodeInstruction(opcode, java.util.Arrays.stream(operands).boxed().toList());
        }
    }

    public sealed interface BytecodeInitializer permits InstructionInitializer, ListInitializer {
    }

    public record InstructionInitializer(List<BytecodeInstruction> instructions) implements BytecodeInitializer {
    }

    public record ListInitializer(List<BytecodeInitializer> initializers) implements BytecodeInitializer {
    }
}
