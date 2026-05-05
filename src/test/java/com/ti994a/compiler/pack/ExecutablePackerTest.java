package com.ti994a.compiler.pack;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ti994a.compiler.bytecode.BytecodeModule;
import com.ti994a.compiler.bytecode.BytecodeSerializer;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ExecutablePackerTest {
    private final BytecodeModule emptyModule = new BytecodeModule(1, -1, java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of());

    @Test
    void defaultRuntimeLoadsBundledInterpreterImage() {
        RuntimeImage runtime = RuntimeImage.bundledOrPlaceholder();

        assertEquals(4, runtime.samsPageCount());
        assertTrue(runtime.payload().length > 1024);
    }

    @Test
    void debugRuntimeLoadsBundledDebugInterpreterImage() {
        RuntimeImage runtime = RuntimeImage.bundled(RuntimeImage.RuntimeVariant.DEBUG);

        assertEquals(4, runtime.samsPageCount());
        assertTrue(runtime.payload().length > 1024);
    }

    @Test
    void packsForceCommandHeaderRuntimeAndVmModule() {
        RuntimeImage runtime = new RuntimeImage(new byte[] {0x11, 0x22, 0x33}, 4, 1, true);
        ExecutablePacker packer = new ExecutablePacker(runtime);

        byte[] vmModule = new BytecodeSerializer().serialize(emptyModule);
        byte[] image = packer.pack(emptyModule).bytes();

        assertEquals(0xFCFC, readBeWord(image, 0));
        assertEquals(4, readBeWord(image, 2));
        assertEquals(0xFCFC, readBeWord(image, 4));
        assertEquals(0xA009, readBeWord(image, 6));

        int runtimeRegionLength = (4 * 0x1000) - 8;
        assertEquals(8 + runtimeRegionLength + vmModule.length, image.length);
        assertEquals(0x11, image[8] & 0xFF);
        assertEquals(0x22, image[9] & 0xFF);
        assertEquals(0x33, image[10] & 0xFF);

        byte[] padding = Arrays.copyOfRange(image, 11, 8 + runtimeRegionLength);
        assertEquals(0, java.util.stream.IntStream.range(0, padding.length).map(i -> padding[i]).sum());
        assertArrayEquals(vmModule, Arrays.copyOfRange(image, 8 + runtimeRegionLength, image.length));
    }

    @Test
    void packsTifilesProgramAroundExecutableImage() {
        RuntimeImage runtime = new RuntimeImage(new byte[] {0x55, 0x66}, 0, 0, false);
        ExecutablePacker packer = new ExecutablePacker(runtime);

        byte[] rawImage = packer.pack(emptyModule).bytes();
        byte[] tifiles = packer.packProgramFile("hello.bin", emptyModule);

        assertEquals(0x07, tifiles[0] & 0xFF);
        assertEquals("TIFILES", new String(tifiles, 1, 7, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals((rawImage.length + 255) / 256, readBeWord(tifiles, 8));
        assertEquals(0x01, tifiles[0x0A] & 0xFF);
        assertEquals(rawImage.length % 256, tifiles[0x0C] & 0xFF);
        assertEquals("HELLO     ", new String(tifiles, 0x10, 10, java.nio.charset.StandardCharsets.US_ASCII));
        assertArrayEquals(rawImage, Arrays.copyOfRange(tifiles, 128, 128 + rawImage.length));
    }

    private static int readBeWord(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }
}
