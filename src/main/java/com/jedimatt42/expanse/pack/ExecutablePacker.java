package com.jedimatt42.expanse.pack;

import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import com.jedimatt42.expanse.tifiles.TiFilesProgram;
import com.jedimatt42.expanse.tifiles.TiFilesWriter;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

public final class ExecutablePacker {
    private static final int LOAD_BASE = 0xA000;
    private static final int BANK_SIZE = 0x2000;
    private static final int PAGE_SIZE = 0x1000;
    private static final int HEADER_SIZE = 8;

    public ExecutableImage pack(Tms9900Module module) {
        return pack(module, false);
    }

    public ExecutableImage pack(Tms9900Module module, boolean notScreenSafe) {
        byte[] payload = buildSamsPayload(module);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeWord(out, 0xFCFC);
        writeWord(out, module.samsPageCount() & 0xFFFF);
        writeWord(out, notScreenSafe ? 0x0000 : 0xFCFC);
        writeWord(out, LOAD_BASE + HEADER_SIZE + module.entryOffset());
        out.writeBytes(payload);
        return new ExecutableImage(out.toByteArray());
    }

    public byte[] packProgramFile(String fileName, Tms9900Module module) {
        return packProgramFile(fileName, module, false);
    }

    public byte[] packProgramFile(String fileName, Tms9900Module module, boolean notScreenSafe) {
        ExecutableImage executable = pack(module, notScreenSafe);
        return new TiFilesWriter().write(new TiFilesProgram(fileName, executable.bytes()));
    }

    private byte[] buildSamsPayload(Tms9900Module module) {
        List<byte[]> banks = new ArrayList<>();
        for (Tms9900Module.BankText bank : module.banks()) {
            int padSize = bank.bankId() == 0 ? BANK_SIZE - HEADER_SIZE : BANK_SIZE;
            byte[] padded = padToSize(bank.bytes(), padSize);
            banks.add(padded);
        }
        int dataPageCount = Math.max(1, (module.dataBytes().length + PAGE_SIZE - 1) / PAGE_SIZE);
        byte[] dataSection = padToSize(module.dataBytes(), dataPageCount * PAGE_SIZE);

        int totalSize = banks.stream().mapToInt(b -> b.length).sum() + dataSection.length;
        byte[] payload = new byte[totalSize];
        int offset = 0;
        for (byte[] bank : banks) {
            System.arraycopy(bank, 0, payload, offset, bank.length);
            offset += bank.length;
        }
        System.arraycopy(dataSection, 0, payload, offset, dataSection.length);
        return payload;
    }

    private static byte[] padToSize(byte[] data, int size) {
        if (data.length >= size) {
            return data.clone();
        }
        byte[] padded = new byte[size];
        System.arraycopy(data, 0, padded, 0, data.length);
        return padded;
    }

    private static void writeWord(ByteArrayOutputStream out, int value) {
        out.write((value >>> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}
