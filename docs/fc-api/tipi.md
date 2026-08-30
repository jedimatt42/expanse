# TIPI API (`tipi_`)

Low-level access to the **TIPI** cartridge (Raspberry Pi co-processor speaking
over the TI's ROM/CRU interface). Force Command itself routes file, clock, and
network services through TIPI, so most programs never call these directly --
they are for custom TIPI services, diagnostics, and the raw request/response
mailbox protocol.

The TIPI card exposes two special entry points in its DSR header at `>4010`
(*recvmsg*) and `>4012` (*sendmsg*); FC's wrappers enable the card's ROM
window via CRU, invoke those routines with the GPL workspace (where **R0 =
length, R1 = buffer**), and hide the window again. The actual handshake with
the Pi runs through the card's shared RAM pages and CRU status/request ports.

## Message Framing

A TIPI message is a byte blob whose **first byte selects the Pi-side
service**. Well-known extension services:

| First byte | Service |
| ---------- | ------- |
| `0x20` | mouse |
| `0x21` | net-variables |
| `0x22` | TCP sockets (see [Networking](net.md)) |
| `0x23` | UDP |
| `0x24` | TLS sockets |
| `0x25` | user log |

Responses begin with the service's own data or status bytes (single
`255`=GOOD / `0`=BAD for control operations; raw bytes for data reads).

## Function Reference

### `tipi_log`

```c
void tipi_log(char* msg)
```

Writes a text line to the TIPI server's user log (service `0x25`).

**Parameters:** `msg` NUL-terminated text; at most ~255 bytes (the payload
buffer is 256 including the service byte).

**Returns:** nothing. Silently does nothing when no TIPI card is present. The
server's single acknowledgment byte is read and discarded, honoring the
service contract.

---

### `tipi_off`

```c
void tipi_off()
```

Disables the TIPI card's ROM/shared-RAM window (CRU bit 0 clear on the card's
base). The Pi-side state (open sockets, etc.) is unaffected; call `tipi_on`
again before further access.

**Parameters / returns:** none.

---

### `tipi_on`

```c
int tipi_on()
```

Ensures the TIPI card is present and enables its window.

**Returns:** `1` when the card was found and is now enabled, `0` when no TIPI
is present.

**Details:** the first call scans CRU bases `>1000`..`>1F00` for a card whose
DSR list leads with the device name `"TIPI"` and caches its base; later calls
just toggle the enable bit. FC's higher services (network, mouse, time) call
this internally.

---

### `tipi_recvmsg`

```c
void tipi_recvmsg(int* len, char* buf)
```

Receives one TIPI response message.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `len` | `int*` | In: normally ignored (the mailbox protocol self-describes length). **Out: number of bytes actually placed in `buf`.** |
| `buf` | `char*` | Destination; must be able to hold a full TIPI message (up to ~32KB, practically: size it for the service's contract). |

**Returns:** nothing (result in `*len`). Blocks until the Pi answers the
outstanding request.

**Details:** must follow a `tipi_on()` and a matching `tipi_sendmsg()` — the
TIPI transaction is a strict request/response pair; skipping the recv leaves
the mailbox state inconsistent for the next sender.

---

### `tipi_sendmsg`

```c
void tipi_sendmsg(int len, char* buf)
```

Sends one TIPI request message.

**Parameters:**

| Parameter | Type | Description |
| --------- | ---- | ----------- |
| `len` | `int` | Exact byte count to send (a NUL terminator is usually *not* included). |
| `buf` | `char*` | Source bytes; `buf[0]` is the service code. |

**Returns:** nothing. Requires `tipi_on()` to have succeeded.

**Manual request/response example:**

```c
char req[16];
int  respLen;
char resp[8];
req[0] = 0x25;                // user-log service
str_copy(req + 1, "hello from expanse");
tipi_on();
tipi_sendmsg(1 + str_len(req + 1), req);
tipi_recvmsg(&respLen, resp); // drain the GOOD byte
tipi_off();
```

## See Also

- [Networking API](net.md) -- TCP/TLS services built on this transport.
- [Mouse API](mouse.md) -- the `0x20` mouse service.
- [Time API](time.md) -- clock resolution via TIPI's `PI.CLOCK` pseudo-file.
