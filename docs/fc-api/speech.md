# Speech API (`speech_`)

Drives the TI **Speech Synthesizer** peripheral (TMS5220 chip + 64K phrase
ROM). Three usage styles:

1. **Vocabulary phrases** -- built-in phrases addressed by the pre-defined
   `VOCAB_*` constants.
2. **LPC data** -- custom speech encoded as raw TMS5220 speak-external byte
   streams in memory.
3. **Streaming** -- start/continue stepping through an LPC buffer yourself
   (e.g. from a frame loop) so playback overlaps other work.

## Hardware Reference

| Item | Value |
| ---- | ----- |
| Status read port | `>9000` (needs spacing; FC installs a safe-read stub in scratchpad) |
| Command/data write port | `>9400` |
| Commands | reset `>70`, speak external `>60`, speak vocab `>50`, load address `>40`, read `>10` |
| Status bits | TALK `>80` (1 = speaking), LOW `>40` (1 = FIFO empty/low) |
| Detect signature | reading PHROM address 0 returns `>AA` |

The speech chip requires its FIFO topped up roughly once per video frame --
that cadence is built into these routines.

## Function Reference

### `speech_continue`

```c
void speech_continue(struct LpcPlaybackCtx* ctx)
```

Feeds the next chunk of an in-progress speak-external stream.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `ctx` | `struct LpcPlaybackCtx*` | The same context passed to `speech_start` (pre-defined): `char* addr` (cursor, updated), `int remaining` (bytes left, decremented). |

**Returns:** nothing.

**Details:** reads the chip status first; only when the FIFO signals LOW does
it push **up to 8 more bytes**. Call once per frame after `speech_start` until
`ctx->remaining == 0`. The context carries all state, so multiple streams
could interleave (only one chip, though).

---

### `speech_detect`

```c
int speech_detect()
```

Probes for a connected speech synthesizer.

**Returns:** `1` if present, `0` if not.

**Details:** resets the chip, issues a read command at PHROM address 0, and
checks for the `>AA` status pattern the 5220 emits on its data line.

---

### `speech_reset`

```c
void speech_reset()
```

Resets the speech chip (command `>70` plus the ROM-mandated status read) and
prepares the safe-read machinery.

**Parameters / returns:** none. Call it before first use if you have taken
over the chip by other means.

---

### `speech_say_data`

```c
void speech_say_data(char* data, int length)
```

Speaks a raw TMS5220 **speak-external** byte stream from CPU memory.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `data` | `char*` | The encoded LPC frames (12 bytes per frame; produced by a 5220 assembler/encoder). |
| `length` | `int` | Byte count. |

**Returns:** nothing **when the data has been fed**, not when speech ends --
the FIFO may still be draining. Follow with `speech_wait()` to synchronize.

**Details:** internally builds a temporary context and drives
`speech_start`/`speech_continue` from the v-blank, so this call itself blocks
for the feeding duration (roughly `length` bytes at the chip's rate).

---

### `speech_say_vocab`

```c
void speech_say_vocab(int phraseAddr)
```

Speaks a phrase from the speech ROM's built-in vocabulary.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `phraseAddr` | `int` | A **byte address inside the TMS5220 64K PHROM space** identifying the phrase. Use the pre-defined `VOCAB_*` constants -- e.g. `VOCAB_HELLO` (0x351A), `VOCAB_YES` (0x7D58), `VOCAB_NO` (0x3C4F). |

**Returns:** nothing; returns as soon as the command is issued (speech
continues asynchronously). Use `speech_wait()` to block.

**Details:** the 16-bit address is latched into the chip nibble-by-nibble
(LSB first) followed by the speak-vocabulary command. The complete set of
phrase constants (numbers, letters, words, and the `ZERO`..`NINE`/`DOLLARS`
series) is documented in [Speech Vocabulary](../speech-vocabulary.md).

---

### `speech_start`

```c
void speech_start(struct LpcPlaybackCtx* ctx)
```

Begins a speak-external stream from a caller-owned context.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `ctx` | `struct LpcPlaybackCtx*` | Pre-fill `addr` with the buffer start and `remaining` with the byte count; both fields are then maintained by the API. |

**Returns:** nothing.

**Details:** issues the speak-external command (12-bit LPC, slowest speak
rate setting, speak-while-loading off) and pushes **up to the first 16 bytes**
into the chip FIFO. Then call `speech_continue(ctx)` once per frame.

---

### `speech_wait`

```c
void speech_wait()
```

Busy-waits until the speech synthesizer finishes talking.

**Parameters / returns:** none. Polls the chip status until the TALK bit
clears. Pair it with `speech_say_vocab` / `speech_say_data` when you need
sequential phrases:

```c
speech_say_vocab(VOCAB_HELLO);
speech_wait();
speech_say_vocab(VOCAB_GOODBYE);
speech_wait();
```

## See Also

- [Speech Vocabulary](../speech-vocabulary.md) -- the full `VOCAB_*` phrase
  table.
- [Soundlist API](snd.md) -- tones on the shared sound subsystem.
