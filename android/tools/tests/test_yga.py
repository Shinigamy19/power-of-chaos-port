"""Tests for the .yga decoder and the stdlib PNG writer (spec S2)."""

import struct
import unittest
import zlib
from pathlib import Path
from tempfile import TemporaryDirectory

from pocextract import lzss, yga

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


def build_yga(width: int, height: int, pixels: bytes, mode: int = 0) -> bytes:
    """Build a synthetic .yga file matching YGAHeader/YGAFile (MIT ModTools)."""
    if mode == 1:
        payload = lzss.compress(pixels)
        compressed_size = len(payload)
    else:
        payload = pixels
        compressed_size = 0
    header = b"yga\x00" + struct.pack(
        "<iiiii", width, height, mode, len(pixels), compressed_size
    )
    return header + payload


def parse_png(blob: bytes) -> list[tuple[str, bytes]]:
    """Structurally validate a PNG and return its chunks.

    Checks the 8-byte signature, per-chunk length framing and CRC32, and
    that the stream ends with IEND. Raises AssertionError-style failures
    via ValueError so tests can report exactly what broke.
    """
    if blob[:8] != PNG_SIGNATURE:
        raise ValueError(f"bad PNG signature: {blob[:8]!r}")
    chunks = []
    pos = 8
    while pos < len(blob):
        (length,) = struct.unpack_from(">I", blob, pos)
        ctype = blob[pos + 4 : pos + 8].decode("latin-1")
        data = blob[pos + 8 : pos + 8 + length]
        (crc,) = struct.unpack_from(">I", blob, pos + 8 + length)
        expected = zlib.crc32(blob[pos + 4 : pos + 8 + length]) & 0xFFFFFFFF
        if crc != expected:
            raise ValueError(f"chunk {ctype}: CRC mismatch {crc:#x} != {expected:#x}")
        chunks.append((ctype, data))
        pos += 12 + length
    if not chunks or chunks[-1][0] != "IEND":
        raise ValueError("PNG does not end with IEND")
    return chunks


class DecodeYgaTests(unittest.TestCase):
    def test_raw_mode_returns_dimensions_and_bgra_pixels(self):
        pixels = bytes(range(16))  # 2x2 BGRA
        width, height, out = yga.decode_yga(build_yga(2, 2, pixels, mode=0))
        self.assertEqual((width, height), (2, 2))
        self.assertEqual(out, pixels)

    def test_lzss_mode_roundtrips_pixels(self):
        pixels = bytes((i * 7) % 256 for i in range(64))  # 4x4 BGRA
        width, height, out = yga.decode_yga(build_yga(4, 4, pixels, mode=1))
        self.assertEqual((width, height), (4, 4))
        self.assertEqual(out, pixels)

    def test_rejects_bad_magic(self):
        blob = build_yga(2, 2, bytes(16))
        with self.assertRaisesRegex(ValueError, "not a YGA image"):
            yga.decode_yga(b"YGA!" + blob[4:])

    def test_rejects_truncated_header(self):
        with self.assertRaisesRegex(ValueError, "header"):
            yga.decode_yga(b"yga\x00" + b"\x00" * 10)

    def test_rejects_uncompressed_size_mismatch(self):
        blob = bytearray(build_yga(2, 2, bytes(16)))
        struct.pack_into("<i", blob, 16, 15)  # not width*height*4
        with self.assertRaisesRegex(ValueError, "uncompressed size"):
            yga.decode_yga(bytes(blob))

    def test_rejects_raw_payload_shorter_than_pixels(self):
        header = b"yga\x00" + struct.pack("<iiiii", 4, 4, 0, 64, 0)
        with self.assertRaisesRegex(ValueError, "payload"):
            yga.decode_yga(header + b"\x00" * 8)

    def test_rejects_unknown_mode(self):
        blob = bytearray(build_yga(2, 2, bytes(16)))
        struct.pack_into("<i", blob, 12, 7)
        with self.assertRaisesRegex(ValueError, "mode 7"):
            yga.decode_yga(bytes(blob))


class PngWriterTests(unittest.TestCase):
    def setUp(self):
        # Distinct per-channel bytes so BGRA -> RGBA reordering is visible.
        self.width, self.height = 3, 2
        self.bgra = bytes(
            [
                0x11, 0x22, 0x33, 0x44,  # pixel 0: B,G,R,A
                0x55, 0x66, 0x77, 0x88,  # pixel 1
                0x99, 0xAA, 0xBB, 0xCC,  # pixel 2
                0x01, 0x02, 0x03, 0x04,  # pixel 3
                0x10, 0x20, 0x30, 0x40,  # pixel 4
                0x50, 0x60, 0x70, 0x80,  # pixel 5
            ]
        )

    def test_encode_png_structure_and_pixels(self):
        blob = yga.encode_png(self.width, self.height, self.bgra)
        chunks = parse_png(blob)
        self.assertEqual([c for c, _ in chunks], ["IHDR", "IDAT", "IEND"])

        ihdr = chunks[0][1]
        self.assertEqual(
            ihdr, struct.pack(">IIBBBBB", self.width, self.height, 8, 6, 0, 0, 0)
        )

        raw = zlib.decompress(chunks[1][1])
        self.assertEqual(len(raw), self.height * (1 + self.width * 4))
        # Each scanline starts with filter byte 0; BGRA rows become RGBA.
        rgba = bytes(
            v
            for i in range(0, len(self.bgra), 4)
            for v in (self.bgra[i + 2], self.bgra[i + 1], self.bgra[i], self.bgra[i + 3])
        )
        for row in range(self.height):
            start = row * (1 + self.width * 4)
            self.assertEqual(raw[start], 0, "scanline filter byte must be 0")
            self.assertEqual(raw[start + 1 : start + 1 + self.width * 4],
                             rgba[row * self.width * 4 : (row + 1) * self.width * 4])

    def test_write_png_creates_file_that_parses(self):
        with TemporaryDirectory() as tmp:
            out = Path(tmp) / "out.png"
            result = yga.write_png(self.width, self.height, self.bgra, out)
            self.assertEqual(result, out)
            chunks = parse_png(out.read_bytes())
            self.assertEqual(chunks[0][1][:8], struct.pack(">II", self.width, self.height))

    def test_decode_then_encode_roundtrip_from_synthetic_yga(self):
        pixels = bytes((i * 13) % 256 for i in range(8 * 8 * 4))
        width, height, out = yga.decode_yga(build_yga(8, 8, pixels, mode=1))
        chunks = parse_png(yga.encode_png(width, height, out))
        raw = zlib.decompress(chunks[1][1])
        self.assertEqual(len(raw), height * (1 + width * 4))


if __name__ == "__main__":
    unittest.main()
