package com.jedimatt42.expanse.pack;

import com.jedimatt42.expanse.backend.tms9900.GpuBlobBuilder;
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
  // ForceCommand executable header magic: 0xFC00 | major version (3.x).
  private static final int MAGIC = 0xFC03;
  private static final int SCREEN_SAFE = 0xFCFC;
  // Extended-header format flag: the header carries gpu_blob_block / gpu_blob_length words
  // after the four legacy words, and the GPU blob follows the CPU image.
  private static final int FCH_EXT = 0x8000;
  // The loader reads the blob in 256-byte blocks; both the CPU image and the blob are
  // padded to block boundaries in the file.
  private static final int BLOCK_SIZE = 256;

  public ExecutableImage pack(Tms9900Module module) {
    return pack(module, false);
  }

  public ExecutableImage pack(Tms9900Module module, boolean notScreenSafe) {
    byte[] payload = buildSamsPayload(module);
    int headerSize = module.headerSize();
    boolean hasGpu = module.hasGpuBlob();
    if (hasGpu && module.gpuBlob().length > GpuBlobBuilder.GPU_MAX_BLOB) {
      throw new IllegalStateException(
          "GPU blob is "
              + module.gpuBlob().length
              + " bytes; the loader accepts at most "
              + GpuBlobBuilder.GPU_MAX_BLOB);
    }
    // The blob is read by the loader in whole 256-byte blocks starting at gpu_blob_block, so the
    // CPU image (header included) is padded to a block boundary and the block index is derived
    // from that padded length.
    int cpuImageLength = headerSize + payload.length;
    int blobBlock = padToMultiple(cpuImageLength, BLOCK_SIZE) / BLOCK_SIZE;

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    writeWord(out, MAGIC);
    int samsWord = module.samsPageCount() & 0xFFFF;
    if (hasGpu) {
      samsWord |= FCH_EXT;
    }
    writeWord(out, samsWord);
    writeWord(out, notScreenSafe ? 0x0000 : SCREEN_SAFE);
    writeWord(out, LOAD_BASE + headerSize + module.entryOffset());
    if (hasGpu) {
      writeWord(out, blobBlock);
      writeWord(out, module.gpuBlob().length);
    }
    out.writeBytes(payload);
    if (hasGpu) {
      out.writeBytes(new byte[blobBlock * BLOCK_SIZE - cpuImageLength]);
      int blobPadded = padToMultiple(module.gpuBlob().length, BLOCK_SIZE);
      out.writeBytes(padToSize(module.gpuBlob(), blobPadded));
    }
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
      int padSize = bank.bankId() == 0 ? BANK_SIZE - module.headerSize() : BANK_SIZE;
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

  private static int padToMultiple(int length, int multiple) {
    return ((length + multiple - 1) / multiple) * multiple;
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
