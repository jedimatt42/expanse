package com.jedimatt42.expanse.tifiles;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public final class TiFilesWriter {
    private static final int HEADER_SIZE = 128;
    private static final int PROGRAM_FLAG = 0x01;
    private static final int SECTOR_SIZE = 256;

    public byte[] write(TiFilesProgram program) {
        byte[] payload = program.payload();
        int sectors = (payload.length + (SECTOR_SIZE - 1)) / SECTOR_SIZE;
        int eofOffset = payload.length == 0 ? 0 : payload.length % SECTOR_SIZE;
        String tiName = normalizeFileName(program.filename());
        byte[] paddedPayload = new byte[sectors * SECTOR_SIZE];
        System.arraycopy(payload, 0, paddedPayload, 0, payload.length);

        byte[] header = new byte[HEADER_SIZE];
        header[0] = 0x07;
        byte[] magic = "TIFILES".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, header, 1, magic.length);
        writeBigEndianWord(header, 0x08, sectors);
        header[0x0A] = (byte) PROGRAM_FLAG;
        header[0x0B] = 0;
        header[0x0C] = (byte) (eofOffset & 0xFF);
        header[0x0D] = 0;
        writeLittleEndianWord(header, 0x0E, 0);

        byte[] nameBytes = tiName.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < 10; i++) {
            header[0x10 + i] = i < nameBytes.length ? nameBytes[i] : (byte) ' ';
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(header);
        out.writeBytes(paddedPayload);
        return out.toByteArray();
    }

    private static String normalizeFileName(String filename) {
        String basename = filename;
        int slash = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
        if (slash >= 0) {
            basename = filename.substring(slash + 1);
        }
        int dot = basename.lastIndexOf('.');
        if (dot > 0) {
            basename = basename.substring(0, dot);
        }

        StringBuilder normalized = new StringBuilder();
        for (int i = 0; i < basename.length() && normalized.length() < 10; i++) {
            char c = Character.toUpperCase(basename.charAt(i));
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_') {
                normalized.append(c);
            } else {
                normalized.append('_');
            }
        }

        if (normalized.isEmpty()) {
            normalized.append("PROGRAM");
        }
        if (normalized.length() > 10) {
            return normalized.substring(0, 10);
        }
        return normalized.toString();
    }

    private static void writeBigEndianWord(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) ((value >>> 8) & 0xFF);
        bytes[offset + 1] = (byte) (value & 0xFF);
    }

    private static void writeLittleEndianWord(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value & 0xFF);
        bytes[offset + 1] = (byte) ((value >>> 8) & 0xFF);
    }
}
