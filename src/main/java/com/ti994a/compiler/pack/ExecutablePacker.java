package com.ti994a.compiler.pack;

import com.ti994a.compiler.bytecode.BytecodeModule;
import com.ti994a.compiler.bytecode.BytecodeSerializer;

public final class ExecutablePacker {
    public ExecutableImage pack(BytecodeModule module) {
        return new ExecutableImage(new BytecodeSerializer().serialize(module));
    }
}
