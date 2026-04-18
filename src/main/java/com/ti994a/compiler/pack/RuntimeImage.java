package com.ti994a.compiler.pack;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public record RuntimeImage(byte[] payload, int samsPageCount, int entryOffset, boolean screenSafe) {
    private static final int SAMS_PAGE_SIZE = 0x1000;
    private static final byte[] PLACEHOLDER_PAYLOAD = "TSVMRUNTIME".getBytes(StandardCharsets.US_ASCII);

    public RuntimeImage {
        payload = Arrays.copyOf(payload, payload.length);
        if (samsPageCount < 0) {
            throw new IllegalArgumentException("samsPageCount must be non-negative");
        }
        if (entryOffset < 0) {
            throw new IllegalArgumentException("entryOffset must be non-negative");
        }
        if (entryOffset >= paddedPayloadLength(payload.length, samsPageCount)) {
            throw new IllegalArgumentException("entryOffset must point inside the padded runtime payload");
        }
    }

    public static RuntimeImage placeholder() {
        return new RuntimeImage(PLACEHOLDER_PAYLOAD, 4, 0, true);
    }

    public byte[] paddedPayload() {
        int paddedLength = paddedPayloadLength(payload.length, samsPageCount);
        byte[] padded = new byte[paddedLength];
        System.arraycopy(payload, 0, padded, 0, payload.length);
        return padded;
    }

    public int programStartAddress() {
        return 0xA000 + 8 + entryOffset;
    }

    private static int paddedPayloadLength(int payloadLength, int samsPageCount) {
        return Math.max(payloadLength, samsPageCount * SAMS_PAGE_SIZE);
    }
}
