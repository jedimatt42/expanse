package com.ti994a.compiler.pack;

import com.ti994a.compiler.bytecode.BytecodeModule;
import com.ti994a.compiler.bytecode.BytecodeSerializer;
import com.ti994a.compiler.tifiles.TiFilesProgram;
import com.ti994a.compiler.tifiles.TiFilesWriter;

import java.io.ByteArrayOutputStream;

public final class ExecutablePacker {
    private final RuntimeImage runtimeImage;

    public ExecutablePacker() {
        this(RuntimeImage.bundledOrPlaceholder());
    }

    public ExecutablePacker(RuntimeImage runtimeImage) {
        this.runtimeImage = runtimeImage;
    }

    public ExecutableImage pack(BytecodeModule module) {
        byte[] vmModule = new BytecodeSerializer().serialize(module);
        byte[] runtimePayload = runtimeImage.paddedPayload();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeWord(out, 0xFCFC);
        writeWord(out, runtimeImage.samsPageCount());
        writeWord(out, runtimeImage.screenSafe() ? 0xFCFC : 0x0000);
        writeWord(out, runtimeImage.programStartAddress());
        out.writeBytes(runtimePayload);
        out.writeBytes(vmModule);
        return new ExecutableImage(out.toByteArray());
    }

    public byte[] packProgramFile(String fileName, BytecodeModule module) {
        ExecutableImage executable = pack(module);
        return new TiFilesWriter().write(new TiFilesProgram(fileName, executable.bytes()));
    }

    private static void writeWord(ByteArrayOutputStream out, int value) {
        out.write((value >>> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}
