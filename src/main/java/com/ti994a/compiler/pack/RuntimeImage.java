package com.ti994a.compiler.pack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public record RuntimeImage(byte[] payload, int samsPageCount, int entryOffset, boolean screenSafe) {
    private static final int FC_HEADER_SIZE = 8;
    private static final int SAMS_PAGE_SIZE = 0x1000;
    private static final byte[] PLACEHOLDER_PAYLOAD = "TSVMRUNTIME".getBytes(StandardCharsets.US_ASCII);

    public enum RuntimeVariant {
        STANDARD("/runtime/ti99/runtime.bin"),
        DEBUG("/runtime/ti99/runtime-debug.bin");

        private final String resourcePath;

        RuntimeVariant(String resourcePath) {
            this.resourcePath = resourcePath;
        }
    }

    public RuntimeImage {
        payload = Arrays.copyOf(payload, payload.length);
        if (samsPageCount < 0) {
            throw new IllegalArgumentException("samsPageCount must be non-negative");
        }
        if (entryOffset < 0) {
            throw new IllegalArgumentException("entryOffset must be non-negative");
        }
        if (payload.length > paddedPayloadLength(payload.length, samsPageCount)) {
            throw new IllegalArgumentException("payload exceeds banked runtime capacity");
        }
        if (entryOffset >= paddedPayloadLength(payload.length, samsPageCount)) {
            throw new IllegalArgumentException("entryOffset must point inside the padded runtime payload");
        }
    }

    public static RuntimeImage placeholder() {
        return new RuntimeImage(PLACEHOLDER_PAYLOAD, 4, 0, true);
    }

    public static RuntimeImage bundledOrPlaceholder() {
        try (InputStream inputStream = RuntimeImage.class.getResourceAsStream(RuntimeVariant.STANDARD.resourcePath)) {
            if (inputStream == null) {
                return placeholder();
            }
            return new RuntimeImage(inputStream.readAllBytes(), 4, 0, true);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load bundled TI runtime", exception);
        }
    }

    public static RuntimeImage bundled(RuntimeVariant variant) {
        try (InputStream inputStream = RuntimeImage.class.getResourceAsStream(variant.resourcePath)) {
            if (inputStream == null) {
                throw new IllegalStateException("Missing bundled TI runtime " + variant.resourcePath);
            }
            return new RuntimeImage(inputStream.readAllBytes(), 4, 0, true);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load bundled TI runtime " + variant.resourcePath, exception);
        }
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
        if (samsPageCount == 0) {
            return payloadLength;
        }
        return Math.max(payloadLength, (samsPageCount * SAMS_PAGE_SIZE) - FC_HEADER_SIZE);
    }
}
