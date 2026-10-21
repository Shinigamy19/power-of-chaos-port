"""Okumura-style LZSS as used by the Power of Chaos .dat archives.

Algorithm mapped from the MIT-licensed community tools:
- derplayer/YuGiOh-PoC-ModTools (`YuGi/YuGiLZSS.cs`)
- bitemydusto/YGO-PoC-Toolset (`src/Unpacker/Program.cs`)

4096-byte window zero-filled, copy cursor starts at 0xFEE. Flag bytes are
LSB-first: bit 1 = literal byte, bit 0 = back-reference (12-bit offset,
4-bit length + 3 => 3..18 bytes). Decoding stops at the declared
uncompressed size.
"""

from __future__ import annotations

WINDOW = 4096
START_CURSOR = 0xFEE
MIN_MATCH = 3
MAX_MATCH = 18


def decompress(data: bytes, out_size: int) -> bytes:
    """Decode an LZSS stream, producing exactly ``out_size`` bytes."""
    window = bytearray(WINDOW)
    cursor = START_CURSOR
    out = bytearray()
    pos = 0
    total = len(data)

    while len(out) < out_size:
        if pos >= total:
            raise ValueError(
                f"LZSS stream truncated: need {out_size} bytes, got {len(out)}"
            )
        flags = data[pos]
        pos += 1
        for bit in range(8):
            if len(out) >= out_size:
                break
            if (flags >> bit) & 1:
                if pos >= total:
                    raise ValueError("LZSS stream truncated in literal")
                byte = data[pos]
                pos += 1
                out.append(byte)
                window[cursor] = byte
                cursor = (cursor + 1) & (WINDOW - 1)
            else:
                if pos + 2 > total:
                    raise ValueError("LZSS stream truncated in back-reference")
                b1 = data[pos]
                b2 = data[pos + 1]
                pos += 2
                offset = b1 | ((b2 & 0xF0) << 4)
                length = (b2 & 0x0F) + MIN_MATCH
                for i in range(length):
                    value = window[(offset + i) & (WINDOW - 1)]
                    out.append(value)
                    window[cursor] = value
                    cursor = (cursor + 1) & (WINDOW - 1)

    return bytes(out[:out_size])


def compress(data: bytes) -> bytes:
    """Greedy LZSS encoder producing a stream ``decompress`` decodes back.

    The encoder simulates the decoder window exactly (zero-filled, same
    cursor updates), so round-trips hold by construction. Straightforward
    O(window) search per token: intended for tests and small asset patches,
    not bulk repacking.
    """
    window = bytearray(WINDOW)
    cursor = START_CURSOR
    out = bytearray()
    i = 0
    total = len(data)

    while i < total:
        flags = 0
        items = bytearray()
        for bit in range(8):
            if i >= total:
                break
            max_len = min(MAX_MATCH, total - i)
            best_off = -1
            best_len = 0
            if max_len >= MIN_MATCH:
                first = data[i]
                for off in range(WINDOW):
                    if window[off] != first:
                        continue
                    length = 1
                    while length < max_len and window[(off + length) & (WINDOW - 1)] == data[i + length]:
                        length += 1
                    if length > best_len:
                        best_off = off
                        best_len = length
                        if length == max_len:
                            break
            if best_len >= MIN_MATCH:
                flags |= (0 << bit)  # back-reference
                length_code = best_len - MIN_MATCH
                items.append(best_off & 0xFF)
                items.append(((best_off >> 4) & 0xF0) | (length_code & 0x0F))
                for j in range(best_len):
                    value = data[i + j]
                    window[cursor] = value
                    cursor = (cursor + 1) & (WINDOW - 1)
                i += best_len
            else:
                flags |= (1 << bit)  # literal
                byte = data[i]
                items.append(byte)
                window[cursor] = byte
                cursor = (cursor + 1) & (WINDOW - 1)
                i += 1
        out.append(flags)
        out.extend(items)

    return bytes(out)
