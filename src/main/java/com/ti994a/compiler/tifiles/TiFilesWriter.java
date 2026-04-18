package com.ti994a.compiler.tifiles;

public final class TiFilesWriter {
    public byte[] write(TiFilesProgram program) {
        return program.payload();
    }
}
