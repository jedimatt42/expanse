package com.jedimatt42.expanse.pack;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jedimatt42.expanse.backend.tms9900.Tms9900Module;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExecutablePackerTest {
  private final Tms9900Module emptyModule =
      new Tms9900Module(
          0,
          2,
          List.of(),
          List.of(),
          List.of(),
          List.of(),
          List.of(new Tms9900Module.BankText(0, new byte[] {0x11, 0x22, 0x33, 0x44})),
          new byte[] {0x55, 0x66},
          List.of(),
          List.of());

  @Test
  void packsForceCommandHeaderAndNativePayload() {
    ExecutablePacker packer = new ExecutablePacker();

    byte[] image = packer.pack(emptyModule).bytes();

    assertEquals(0xFC03, readBeWord(image, 0));
    assertEquals(0x0002, readBeWord(image, 2));
    assertEquals(0xFCFC, readBeWord(image, 4));
    assertEquals(0xA008, readBeWord(image, 6));
    assertArrayEquals(
        new byte[] {0x11, 0x22, 0x33, 0x44}, java.util.Arrays.copyOfRange(image, 8, 12));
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

  /** Module carrying an 84-byte GPU blob: same shape as emptyModule plus the blob. */
  private final Tms9900Module gpuModule(byte[] gpuBlob) {
    return new Tms9900Module(
        0,
        2,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(new Tms9900Module.BankText(0, new byte[] {0x11, 0x22, 0x33, 0x44})),
        new byte[] {0x55, 0x66},
        List.of(),
        List.of(),
        gpuBlob);
  }

  @Test
  void gpuBlobSwitchesToExtendedHeaderAndAppendsPaddedBlob() {
    byte[] gpuBlob = new byte[84];
    for (int i = 0; i < gpuBlob.length; i++) {
      gpuBlob[i] = (byte) (i + 1);
    }
    ExecutablePacker packer = new ExecutablePacker();

    byte[] image = packer.pack(gpuModule(gpuBlob)).bytes();

    // Extended header: magic, sams|FCH_EXT, screen-safe, start (>A000 + 12), blob block, blob
    // length.
    assertEquals(0xFC03, readBeWord(image, 0));
    assertEquals(0x8002, readBeWord(image, 2), "FCH_EXT flag set alongside sams page count");
    assertEquals(0xFCFC, readBeWord(image, 4));
    assertEquals(0xA00C, readBeWord(image, 6), "bank-0 code base shifts by the extended header");
    assertEquals(48, readBeWord(image, 8), "blob block index within the file");
    assertEquals(84, readBeWord(image, 10), "blob length");

    // CPU image: 12-byte header + 8180-byte bank 0 + 4096-byte data page = 12288 = 48 blocks.
    assertEquals(12288, readBeWord(image, 8) * 256);
    assertArrayEquals(
        new byte[] {0x11, 0x22, 0x33, 0x44}, java.util.Arrays.copyOfRange(image, 12, 16));

    // Blob lives at block 48 (file offset 12288), padded to a 256-byte block.
    int blobOffset = readBeWord(image, 8) * 256;
    assertEquals(image.length, blobOffset + 256);
    assertArrayEquals(gpuBlob, java.util.Arrays.copyOfRange(image, blobOffset, blobOffset + 84));
    for (int i = blobOffset + 84; i < image.length; i++) {
      assertEquals(0x00, image[i], "blob padding must be zero at offset " + i);
    }
  }

  @Test
  void multiBlockBlobPadsEachBlock() {
    byte[] gpuBlob = new byte[300]; // 2 blocks: 256 + 44 used
    ExecutablePacker packer = new ExecutablePacker();

    byte[] image = packer.pack(gpuModule(gpuBlob)).bytes();

    assertEquals(300, readBeWord(image, 10));
    int blobOffset = readBeWord(image, 8) * 256;
    assertEquals(image.length, blobOffset + 512, "300-byte blob occupies 2 padded blocks");
    assertArrayEquals(gpuBlob, java.util.Arrays.copyOfRange(image, blobOffset, blobOffset + 300));
  }

  @Test
  void blobBlockIncludesHeaderWhenNoBankZeroPadding() {
    // Without a bank 0 the CPU image is only the 12-byte header plus the data page, so the
    // block index must come from header + payload rather than the payload alone.
    Tms9900Module module =
        new Tms9900Module(
            0,
            2,
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            new byte[] {0x55},
            List.of(),
            List.of(),
            new byte[84]);
    ExecutablePacker packer = new ExecutablePacker();

    byte[] image = packer.pack(module).bytes();

    // 12 + 4096 = 4108 bytes of CPU image, padded to 4352 = block 17.
    assertEquals(17, readBeWord(image, 8), "blob block counts the header");
    assertEquals(17 * 256, image.length - 256, "blob starts at the padded block boundary");
    assertArrayEquals(new byte[84], java.util.Arrays.copyOfRange(image, 17 * 256, 17 * 256 + 84));
  }

  @Test
  void rejectsGpuBlobLargerThanLoaderLimit() {
    ExecutablePacker packer = new ExecutablePacker();

    IllegalStateException e =
        assertThrows(IllegalStateException.class, () -> packer.pack(gpuModule(new byte[1733])));

    assertTrue(e.getMessage().contains("1733 bytes"), e.getMessage());
    assertTrue(e.getMessage().contains("at most 1732"), e.getMessage());
  }

  @Test
  void tifilesWrapsExtendedImageUnchanged() {
    ExecutablePacker packer = new ExecutablePacker();
    byte[] gpuBlob = new byte[84];

    byte[] rawImage = packer.pack(gpuModule(gpuBlob)).bytes();
    byte[] tifiles = packer.packProgramFile("gpu.bin", gpuModule(gpuBlob));

    // --raw vs PROGRAM differ only by the TIFILES wrapper: the raw image (blob included)
    // is embedded verbatim after the 128-byte TIFILES header.
    assertArrayEquals(rawImage, java.util.Arrays.copyOfRange(tifiles, 128, 128 + rawImage.length));
  }

  private static int readBeWord(byte[] bytes, int offset) {
    return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
  }
}
