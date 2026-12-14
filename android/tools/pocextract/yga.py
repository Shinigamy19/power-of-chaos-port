"""Decoder for Power of Chaos .yga images plus a stdlib-only PNG writer.

"YGA" = Yu-Gi-Oh Graphic Acronym. Format mapped from the MIT-licensed
derplayer/YuGiOh-PoC-ModTools (``YuGi/Headers/YGAHeader.cs``,
``YuGi/Filetypes/YGAFile.cs``):

- 24-byte header: magic ``yga\\0``, then int32 LE width@0x04, height@0x08,
  mode@0x0C (0 = raw pixels, 1 = LZSS), uncompressedSize@0x10,
  compressedSize@0x14. Payload starts at 0x18.
- pixels: 32 bpp BGRA, row-major, no row padding, no palette.

Notes verified against all 415 real ``.yga`` files of Yugi the Destiny:
every file uses mode 1, ``uncompressedSize == width*height*4`` and
``compressedSize == len(payload)`` exactly, so the ModTools quirk of
dropping the last byte when reading from disk is not needed here.

The PNG writer only uses the standard library (``struct`` + ``zlib``):
signature, IHDR (8-bit RGBA), one filtered scanline per row (filter 0),
zlib-compressed IDAT and IEND, each chunk CRC32-framed.
"""

from __future__ import annotations

import struct
import zlib
from pathlib import Path

from .lzss import decompress

MAGIC = b"yga\x00"
HEADER_SIZE = 24
MODE_RAW = 0
MODE_LZSS = 1

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


def decode_yga(data: bytes) -> tuple[int, int, bytes]:
    """Decode a .yga file to ``(width, height, bgra_pixels)``.

    Raises ValueError for a non-YGA blob, a truncated header, dimensions
    that disagree with the declared uncompressed size, an unknown mode,
    or a payload too short for the declared pixels.
    """
    if len(data) < HEADER_SIZE:
        raise ValueError(f"truncated YGA header: {len(data)} bytes")
    if data[:4] != MAGIC:
        raise ValueError(f"not a YGA image: magic={data[:4]!r}")
    width, height, mode, uncompressed, compressed = struct.unpack_from("<iiiii", data, 4)
    if width <= 0 or height <= 0:
        raise ValueError(f"invalid YGA dimensions {width}x{height}")
    expected = width * height * 4
    if uncompressed != expected:
        raise ValueError(
            f"uncompressed size {uncompressed} != width*height*4 ({expected})"
        )

    payload = data[HEADER_SIZE:]
    if mode == MODE_RAW:
        if len(payload) < expected:
            raise ValueError(f"YGA payload too short: {len(payload)} < {expected}")
        pixels = payload[:expected]
    elif mode == MODE_LZSS:
        pixels = decompress(payload, uncompressed)
    else:
        raise ValueError(f"unknown YGA mode {mode}")
    return width, height, bytes(pixels)


def _bgra_to_rgba(bgra: bytes) -> bytes:
    rgba = bytearray(bgra)
    rgba[0::4] = bgra[2::4]
    rgba[2::4] = bgra[0::4]
    return bytes(rgba)


def _chunk(ctype: bytes, data: bytes) -> bytes:
    crc = zlib.crc32(ctype + data) & 0xFFFFFFFF
    return struct.pack(">I", len(data)) + ctype + data + struct.pack(">I", crc)


def encode_png(width: int, height: int, bgra: bytes) -> bytes:
    """Encode 32 bpp BGRA pixels as an 8-bit RGBA PNG (stdlib only)."""
    if width <= 0 or height <= 0:
        raise ValueError(f"invalid PNG dimensions {width}x{height}")
    expected = width * height * 4
    if len(bgra) != expected:
        raise ValueError(f"pixel buffer {len(bgra)} bytes != {width}x{height}x4 ({expected})")

    rows = bytearray()
    for y in range(height):
        rows.append(0)  # PNG filter type 0 (None)
        rows += _bgra_to_rgba(bgra[y * width * 4 : (y + 1) * width * 4])

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    return b"".join(
        [
            PNG_SIGNATURE,
            _chunk(b"IHDR", ihdr),
            _chunk(b"IDAT", zlib.compress(bytes(rows), 9)),
            _chunk(b"IEND", b""),
        ]
    )


def write_png(width: int, height: int, bgra: bytes, path: str | Path) -> Path:
    """Write ``bgra`` pixels to ``path`` as PNG; returns the written path."""
    out = Path(path)
    out.write_bytes(encode_png(width, height, bgra))
    return out
