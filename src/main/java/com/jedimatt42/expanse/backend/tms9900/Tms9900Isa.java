package com.jedimatt42.expanse.backend.tms9900;

import java.util.Map;

/**
 * Instructions that {@code @asm} bodies may not use. The TMS9900 table still lists them, but the
 * compiler's target has no use for them, so they are rejected rather than assembled.
 */
final class Tms9900Isa {
  private static final Map<String, String> REJECTED =
      Map.of(
          "CKON", "CKON (clock on) has no use on the TI-99/4A CPU",
          "CKOF", "CKOF (clock off) has no use on the TI-99/4A CPU");

  private Tms9900Isa() {}

  /** Why the mnemonic may not appear in an @asm body, or null when it is allowed. */
  static String rejectionReason(String mnemonic) {
    return REJECTED.get(mnemonic);
  }
}
