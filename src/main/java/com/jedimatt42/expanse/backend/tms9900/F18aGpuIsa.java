package com.jedimatt42.expanse.backend.tms9900;

import java.util.Map;

/**
 * Instruction-set rules for {@code @gpu} bodies, checked against the F18A GPU. The F18A runs a
 * TMS9900-family instruction set with its own additions: {@code RET}, {@code CALL}, {@code PUSH},
 * {@code POP}, {@code SLC}, and {@code PIX}, which is the GPU meaning of the {@code XOP} opcode.
 * The encodings match xdt99's {@code xas99 -18} table.
 *
 * <p>The F18A leaves out some TMS9900 instructions, and it changes the meaning of others. The
 * PICO9918 implements the F18A GPU too, and it accepts the instructions the F18A lacks, so programs
 * that use them would not run on an F18A. The PICO9918 also ignores CKON and CKOF. All of these are
 * rejected here, with the reason in each message. See the F18A GPU section of the PICO9918
 * Programmer's Reference.
 */
final class F18aGpuIsa {
  private static final String NOT_ON_F18A =
      "the F18A GPU does not implement it (the PICO9918 does, so it would not run on an F18A)";

  private static final Map<String, String> REJECTED =
      Map.of(
          "BLWP",
          NOT_ON_F18A,
          "LWPI",
          NOT_ON_F18A,
          "STWP",
          NOT_ON_F18A,
          "LIMI",
          NOT_ON_F18A,
          "RTWP",
          "the F18A RTWP restores only the PC from R14 and the status from R15; return"
              + " with B *R11, or with RET from a CALL",
          "LDCR",
          "the F18A LDCR drives its SPI flash port, not the CRU, and the PICO9918 ignores" + " it",
          "STCR",
          "the F18A STCR reads its SPI flash port, not the CRU, and the PICO9918 ignores" + " it",
          "CKON",
          "the PICO9918 ignores CKON, so GPU code using it is not portable",
          "CKOF",
          "the PICO9918 ignores CKOF, so GPU code using it is not portable");

  private static final Map<String, Tms9900Assembler.Mnemonic> ALIASES =
      Map.of("PIX", Tms9900Assembler.Mnemonic.XOP);

  private F18aGpuIsa() {}

  /** Why the mnemonic may not appear in a GPU body, or null when it is allowed. */
  static String rejectionReason(String mnemonic) {
    return REJECTED.get(mnemonic);
  }

  /** The TMS9900 encoding for a GPU spelling that differs from the table name, or null. */
  static Tms9900Assembler.Mnemonic alias(String mnemonic) {
    return ALIASES.get(mnemonic);
  }
}
