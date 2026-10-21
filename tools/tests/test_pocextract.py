import struct
import tempfile
import unittest
from pathlib import Path

from pocextract import dat, lzss

MAGIC = b"KCEJYUGI"
ENTRY_SIZE = 268
NAME_SIZE = 256


def nibble_swap(data: bytes) -> bytes:
    return bytes(((b << 4) | (b >> 4)) & 0xFF for b in data)


def build_archive(entries):
    """Build a synthetic KCEJYUGI archive.

    entries: list of (name: str, payload: bytes, compressed: bool).
    ``payload`` is the final decoded content; compressed entries are
    LZSS-encoded by this helper.
    """
    header = MAGIC + struct.pack("<I", len(entries))
    table_size = len(entries) * ENTRY_SIZE
    body_start = len(header) + table_size

    table = b""
    body = b""
    offset = body_start
    for name, payload, compressed in entries:
        encoded_name = nibble_swap(name.encode("ascii"))
        stored = encoded_name + b"\x00" * (NAME_SIZE - len(encoded_name))
        if compressed:
            blob = lzss.compress(payload)
            unc, cmp = len(payload), len(blob)
        else:
            blob = payload
            unc = cmp = len(payload)
        stored += struct.pack("<III", offset, unc, cmp)
        stored += b"\x00" * (ENTRY_SIZE - len(stored))
        table += stored
        body += blob
        offset += len(blob)

    return header + table + body


class LzssTests(unittest.TestCase):
    def test_literals_roundtrip(self):
        payload = (b"the heart of the cards, " * 50) + bytes(range(256))
        stream = lzss.compress(payload)
        self.assertEqual(lzss.decompress(stream, len(payload)), payload)

    def test_backref_copies_from_window(self):
        # Hand-built stream: one literal 'A', then a backref of length 5
        # pointing at the literal's dictionary slot (cursor starts at 0xFEE).
        stream = bytes([0x01, ord("A"), 0xEE, 0xF5])
        self.assertEqual(lzss.decompress(stream, 6), b"A" * 6)

    def test_compressed_decompresses_to_more_than_stream(self):
        # 4 literals compress to a tiny stream that expands to 400 bytes.
        payload = b"ABCD" * 100
        stream = lzss.compress(payload)
        self.assertLess(len(stream), len(payload))
        self.assertEqual(lzss.decompress(stream, len(payload)), payload)


class ArchiveTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.out = Path(self.tmp.name) / "out"

    def tearDown(self):
        self.tmp.cleanup()

    def test_extracts_stored_entries_with_nested_dirs(self):
        archive = Path(self.tmp.name) / "data.dat"
        archive.write_bytes(
            build_archive(
                [
                    ("bin#\\card_desceng.bin", b"descriptions live here", False),
                    ("card\\big.bmp", b"BM" + b"\x00" * 30, False),
                    ("root.txt", b"plain text file", False),
                ]
            )
        )
        result = dat.extract(archive, self.out)
        self.assertEqual(result.extracted, 3)
        self.assertEqual(result.compressed, 0)
        self.assertEqual(
            (self.out / "bin#" / "card_desceng.bin").read_bytes(),
            b"descriptions live here",
        )
        self.assertEqual((self.out / "card" / "big.bmp").read_bytes(), b"BM" + b"\x00" * 30)
        self.assertEqual((self.out / "root.txt").read_bytes(), b"plain text file")

    def test_extracts_lzss_compressed_entry(self):
        payload = b"compressed card text " * 40
        archive = Path(self.tmp.name) / "data.dat"
        archive.write_bytes(
            build_archive([("bin#\\card_id.bin", payload, True)])
        )
        result = dat.extract(archive, self.out)
        self.assertEqual(result.extracted, 1)
        self.assertEqual(result.compressed, 1)
        self.assertEqual(
            (self.out / "bin#" / "card_id.bin").read_bytes(), payload
        )

    def test_ypk1_payload_is_transformed(self):
        plain = b"volume label payload"
        xored = bytes(b ^ 0xCC for b in plain)
        wrapped = b"YPK1" + nibble_swap(xored)
        archive = Path(self.tmp.name) / "data.dat"
        archive.write_bytes(build_archive([("misc\\data.bin", wrapped, False)]))
        result = dat.extract(archive, self.out)
        self.assertEqual(result.ypk1, 1)
        self.assertEqual(
            (self.out / "misc" / "data.bin").read_bytes(), plain
        )

    def test_parse_index_reports_fields(self):
        archive = Path(self.tmp.name) / "data.dat"
        archive.write_bytes(
            build_archive([("card\\a.bmp", b"BM123", False)])
        )
        entries = dat.parse_index(archive.read_bytes())
        self.assertEqual(len(entries), 1)
        entry = entries[0]
        self.assertEqual(entry.name, "card\\a.bmp")
        self.assertEqual(entry.uncompressed_size, 5)
        self.assertEqual(entry.compressed_size, 5)
        self.assertEqual(entry.offset, 12 + ENTRY_SIZE)


if __name__ == "__main__":
    unittest.main()
