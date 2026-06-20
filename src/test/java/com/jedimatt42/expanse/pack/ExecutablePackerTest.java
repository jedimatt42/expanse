package com.jedimatt42.expanse.pack;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExecutablePackerTest {
    private final Tms9900Module emptyModule = new Tms9900Module(
        0,
        2,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(new Tms9900Module.BankText(0, new byte[] {0x11, 0x22, 0x33, 0x44})),
        new byte[] {0x55, 0x66},
        List.of(),
        List.of()
    );

    @Test
    void packsForceCommandHeaderAndNativePayload() {
        ExecutablePacker packer = new ExecutablePacker();

        byte[] image = packer.pack(emptyModule).bytes();

        assertEquals(0xFCFC, readBeWord(image, 0));
        assertEquals(0x0002, readBeWord(image, 2));
        assertEquals(0xFCFC, readBeWord(image, 4));
        assertEquals(0xA008, readBeWord(image, 6));
        assertArrayEquals(new byte[] {0x11, 0x22, 0x33, 0x44}, java.util.Arrays.copyOfRange(image, 8, 12));
        assertEquals(0x00, image[12]);
        assertEquals(0x00, image[13]);
    }

    @Test
    void notScreenSafeFlagWritesZero() {
        ExecutablePacker packer = new ExecutablePacker();

        byte[] image = packer.pack(emptyModule, true).bytes();

        assertEquals(0x0000, readBeWord(image, 4));
    }

    @Test
    void packsTifilesProgramAroundExecutableImage() {
        ExecutablePacker packer = new ExecutablePacker();

        byte[] rawImage = packer.pack(emptyModule).bytes();
        byte[] tifiles = packer.packProgramFile("hello.bin", emptyModule);

        assertEquals(0x07, tifiles[0] & 0xFF);
        assertEquals("TIFILES", new String(tifiles, 1, 7, StandardCharsets.US_ASCII));
        assertEquals((rawImage.length + 255) / 256, readBeWord(tifiles, 8));
        assertEquals(0x01, tifiles[0x0A] & 0xFF);
        assertEquals(rawImage.length % 256, tifiles[0x0C] & 0xFF);
        assertEquals("HELLO     ", new String(tifiles, 0x10, 10, StandardCharsets.US_ASCII));
        assertArrayEquals(rawImage, java.util.Arrays.copyOfRange(tifiles, 128, 128 + rawImage.length));
    }

    private static int readBeWord(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }
}
