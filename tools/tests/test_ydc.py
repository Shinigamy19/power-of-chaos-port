"""Tests for the empirically reversed .ydc deck format (spec S2)."""

import struct
import unittest

from pocextract import ydc


def build_deck(blocks: list[list[int]], *, version: int = 1, header: bytes = b"\x00" * 7) -> bytes:
    """header: version byte + 7 raw bytes (semantics unknown)."""
    out = bytes([version]) + header
    for block in blocks:
        out += struct.pack("<H", len(block))
        if block:
            out += struct.pack(f"<{len(block)}H", *block)
    return out


class ParseYdcTests(unittest.TestCase):
    def test_parses_three_blocks(self):
        deck_ids = [34, 21, 126, 64, 64, 64]
        fusions = [408]
        blob = build_deck([deck_ids, fusions, []], header=b"\xCC" * 3 + b"\xC6\xC6\x87\x3E")
        deck = ydc.parse_ydc(blob)

        self.assertEqual(deck.version, 1)
        self.assertEqual(deck.header, b"\xCC" * 3 + b"\xC6\xC6\x87\x3E")
        self.assertEqual(deck.deck, deck_ids)
        self.assertEqual(deck.fusions, fusions)
        self.assertEqual(deck.extra, [])

    def test_parses_full_deck_sizes(self):
        main = list(range(1, 41))
        blob = build_deck([main, [], []])
        deck = ydc.parse_ydc(blob)
        self.assertEqual(deck.deck, main)

    def test_truncated_block_raises(self):
        blob = build_deck([[1, 2, 3], [], []])
        # Claim five ids where only three exist (count lives at offset 8).
        broken = blob[:8] + struct.pack("<H", 5) + blob[10:16]
        with self.assertRaisesRegex(ValueError, "truncated"):
            ydc.parse_ydc(broken)

    def test_unexpected_fourth_block_raises(self):
        blob = build_deck([[1], [], [], [2]])
        with self.assertRaisesRegex(ValueError, "3 blocks"):
            ydc.parse_ydc(blob)

    def test_short_file_raises(self):
        with self.assertRaisesRegex(ValueError, "header"):
            ydc.parse_ydc(b"\x01\x00\x00\x00")

    def test_unsupported_version_raises(self):
        with self.assertRaisesRegex(ValueError, "version 7"):
            ydc.parse_ydc(build_deck([[1], [], []], version=7))

    def test_valid_ids_check_rejects_unknown_card(self):
        blob = build_deck([[10, 999], [], []])
        ydc.parse_ydc(blob)  # without a known-id set nothing is rejected
        with self.assertRaisesRegex(ValueError, "999"):
            ydc.parse_ydc(blob, valid_ids={10, 11, 12})

    def test_valid_ids_check_accepts_known_cards(self):
        blob = build_deck([[10, 11], [12], []])
        deck = ydc.parse_ydc(blob, valid_ids={10, 11, 12})
        self.assertEqual(deck.deck, [10, 11])


if __name__ == "__main__":
    unittest.main()
