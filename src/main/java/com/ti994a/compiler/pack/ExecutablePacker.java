package com.ti994a.compiler.pack;

import com.ti994a.compiler.backend.tms9900.Tms9900Module;
import com.ti994a.compiler.tifiles.TiFilesProgram;
import com.ti994a.compiler.tifiles.TiFilesWriter;

import java.io.ByteArrayOutputStream;

public final class ExecutablePacker {
    private static final int LOAD_BASE = 0xA000;

    public ExecutableImage pack(Tms9900Module module) {
        byte[] payload = module.payloadBytes();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeWord(out, 0xFCFC);
        writeWord(out, 0x0000);
        writeWord(out, 0xFCFC);
        writeWord(out, LOAD_BASE + 8 + module.entryOffset());
        out.writeBytes(payload);
        return new ExecutableImage(out.toByteArray());
    }

    public byte[] packProgramFile(String fileName, Tms9900Module module) {
        ExecutableImage executable = pack(module);
        return new TiFilesWriter().write(new TiFilesProgram(fileName, executable.bytes()));
    }

    private static void writeWord(ByteArrayOutputStream out, int value) {
        out.write((value >>> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}
