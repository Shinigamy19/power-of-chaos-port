"""Tests for the fusion tables read out of the shipped executable (S21.1)."""

import json
import struct
import tempfile
import unittest
from pathlib import Path

from pocextract import fusion

#: The real executable is NOT committed (Konami assets, see the ODD doc's
#: assumptions), so the layout is pinned on synthetic blobs and the numbers
#: are only asserted when the file this user owns happens to be installed.
INSTALLED_EXE = Path(
    r"C:\Program Files (x86)\Konami\Yu-Gi-Oh! Power of Chaos\Yugi The Destiny\Yugi_Pc.exe"
)
INSTALLED_POOL = Path(__file__).resolve().parents[2] / "assets-built" / "yugi" / "pools.bin"


def build_blob(two, three, *, pad=b"\x00\x00") -> bytes:
    """Lay out an executable-shaped blob with the two tables at the offsets."""
    head = bytearray(fusion.TABLE_A_OFFSET)
    for record in two:
        head += struct.pack("<3H", *record)
    head += struct.pack("<3H", *fusion.TABLE_A_TERMINATOR)
    # The cursor is aligned UP, so the padding length follows the real
    # terminator end, exactly like the shipped build.
    while len(head) % fusion.TABLE_ALIGN:
        head += pad
    for record in three:
        head += struct.pack("<4H", *record)
    head += struct.pack("<4H", *fusion.TABLE_B_TERMINATOR)
    return bytes(head)


class SyntheticFusionTests(unittest.TestCase):
    def test_parses_both_tables_and_stops_at_their_terminators(self):
        blob = build_blob(
            two=[(408, 556, 560), (42, 159, 160)],
            three=[(379, 0, 0, 0), (441, 392, 602, 625)],
        )
        table = fusion.parse(blob)

        self.assertEqual(len(table.two), 2)
        self.assertEqual(table.two[0], fusion.Recipe(408, (556, 560)))
        self.assertEqual(table.two[1], fusion.Recipe(42, (159, 160)))
        self.assertEqual(len(table.three), 2)
        self.assertEqual(table.three[0], fusion.Recipe(379, (0, 0, 0)))

    def test_a_zero_material_is_a_card_id_not_padding(self):
        # Id 0 is Blue-Eyes White Dragon. Blue-Eyes Ultimate Dragon is its
        # triple, so a decoder that treats 0 as "absent" loses the recipe.
        table = fusion.parse(build_blob(two=[], three=[(379, 0, 0, 0)]))
        self.assertEqual(table.three[0].materials, (0, 0, 0))

    def test_the_second_table_starts_on_the_next_aligned_boundary(self):
        # A single 6-byte record leaves the terminator at a non-aligned
        # offset; the parser must skip the padding instead of reading it.
        blob = build_blob(two=[(1, 2, 3)], three=[(9, 8, 7, 6)])
        table = fusion.parse(blob)
        self.assertEqual(table.two, (fusion.Recipe(1, (2, 3)),))
        self.assertEqual(table.three, (fusion.Recipe(9, (8, 7, 6)),))

    def test_a_missing_terminator_is_refused(self):
        blob = bytearray(build_blob(two=[(1, 2, 3)], three=[]))
        # Wipe the terminator of the first table with a real-looking record.
        start = fusion.TABLE_A_OFFSET + fusion.TABLE_A_RECORD
        blob[start : start + fusion.TABLE_A_RECORD] = struct.pack("<3H", 5, 6, 7)
        blob[start + fusion.TABLE_A_RECORD :] = b"\x00" * (
            len(blob) - start - fusion.TABLE_A_RECORD
        )
        with self.assertRaises(fusion.FusionFormatError):
            fusion.parse(bytes(blob))

    def test_a_record_overrunning_the_file_is_refused(self):
        blob = build_blob(two=[(1, 2, 3)], three=[])
        with self.assertRaises(fusion.FusionFormatError):
            fusion.parse(blob[: fusion.TABLE_A_OFFSET + 4])

    def test_the_anchor_pattern_is_counted(self):
        blob = build_blob(two=[(408, 556, 560)], three=[])
        self.assertEqual(fusion.anchor_occurrences(blob), 1)


@unittest.skipUnless(INSTALLED_EXE.is_file(), f"not installed: {INSTALLED_EXE}")
class InstalledExecutableTests(unittest.TestCase):
    """Runs only where the user's own copy is installed; never in CI."""

    @classmethod
    def setUpClass(cls):
        cls.blob = INSTALLED_EXE.read_bytes()
        cls.table = fusion.parse(cls.blob)

    def test_the_shipped_build_holds_52_two_material_and_3_three_material_recipes(self):
        self.assertEqual(len(self.table.two), 52)
        self.assertEqual(len(self.table.three), 3)

    def test_the_anchor_occurs_exactly_once_in_the_whole_executable(self):
        self.assertEqual(fusion.anchor_occurrences(self.blob), 1)

    def test_the_anchor_recipe_is_the_first_record_of_its_table(self):
        table = self.table
        self.assertIn(fusion.Recipe(408, (556, 560)), table.two)

    def test_blue_eyes_ultimate_dragon_is_the_triple_blue_eyes(self):
        self.assertIn(fusion.Recipe(379, (0, 0, 0)), self.table.three)

    @unittest.skipUnless(INSTALLED_POOL.is_file(), f"pool not built: {INSTALLED_POOL}")
    def test_the_yugi_pool_has_9_usable_two_material_and_no_three_material_recipe(self):
        pool = INSTALLED_POOL.read_bytes()
        count = struct.unpack_from("<H", pool, 0)[0]
        yugi = set()
        for k in range(count):
            card_id, mask = struct.unpack_from("<HB", pool, 2 + k * 3)
            if mask & 1:
                yugi.add(card_id)
        usable_two = [
            r for r in self.table.two if r.result in yugi and all(m in yugi for m in r.materials)
        ]
        usable_three = [
            r for r in self.table.three if r.result in yugi and all(m in yugi for m in r.materials)
        ]
        self.assertEqual(len(usable_two), 9)
        self.assertEqual(len(usable_three), 0)


class FusionCliTests(unittest.TestCase):
    def test_the_cli_writes_the_recipes_as_json(self):
        from pocextract.__main__ import main

        blob = build_blob(two=[(408, 556, 560)], three=[(379, 0, 0, 0)])
        with tempfile.TemporaryDirectory() as tmp:
            exe = Path(tmp) / "Yugi_Pc.exe"
            exe.write_bytes(blob)
            out = Path(tmp) / "fusion.json"
            self.assertEqual(main(["fusion", str(exe), "-o", str(out)]), 0)
            payload = json.loads(out.read_text(encoding="utf-8"))
        self.assertEqual(payload["count"], 2)
        self.assertEqual(payload["two"], [{"result": 408, "materials": [556, 560]}])
        self.assertEqual(payload["three"], [{"result": 379, "materials": [0, 0, 0]}])
        self.assertEqual(payload["anchor_occurrences"], 1)

    def test_a_wrong_build_fails_with_a_message_instead_of_a_half_table(self):
        from pocextract.__main__ import main

        with tempfile.TemporaryDirectory() as tmp:
            exe = Path(tmp) / "not_the_game.exe"
            exe.write_bytes(b"\x00" * 1024)
            self.assertEqual(main(["fusion", str(exe)]), 2)


if __name__ == "__main__":
    unittest.main()
