package com.ti994a.compiler.pack;

import com.ti994a.compiler.bytecode.BytecodeModule;

public final class ExecutablePacker {
    public ExecutableImage pack(BytecodeModule module) {
        return new ExecutableImage(new byte[module.instructionCount()]);
    }
}
