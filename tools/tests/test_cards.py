"""Tests for the card catalog loader (spec S2, layout from YGO-PoC-Toolset)."""

import struct
import tempfile
import unittest
from pathlib import Path

from pocextract import cards
from tests.fixtures import build_bin_dir, monster_prop, spell_trap_prop


class LoadCatalogTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)

    def tearDown(self):
        self.tmp.cleanup()

    def test_loads_documented_fields_for_each_card(self):
        bin_dir = build_bin_dir(self.root)
        catalog = cards.load_catalog(bin_dir)

        self.assertEqual(len(catalog), 3)
        back, monster, spell = catalog

        self.assertEqual(back.id, 0xFFFF)
        self.assertEqual(back.name, "")
        self.assertEqual(back.description, "")

        self.assertEqual(monster.id, 100)
        self.assertEqual(monster.name, "Test Dragon")
        self.assertEqual(monster.description, "A test dragon.")
        self.assertEqual(monster.attribute, "Dark")
        self.assertEqual(monster.type, "Dragon")
        self.assertEqual(monster.subtype, "Effect")
        self.assertEqual(monster.level, 6)
        self.assertEqual(monster.atk, 2400)
        self.assertEqual(monster.def_, 1000)
        self.assertTrue(monster.in_yugi)
        self.assertTrue(monster.in_kaiba)
        self.assertFalse(monster.in_joey)

        self.assertEqual(spell.type, "Spell")
        self.assertEqual(spell.attribute, "Spell")
        self.assertEqual(spell.spell_trap_type, "Quickplay")
        self.assertEqual(spell.level, 0)
        self.assertEqual(spell.atk, 0)
        self.assertEqual(spell.def_, 0)
        self.assertFalse(spell.in_yugi)
        self.assertTrue(spell.in_joey)
        # Multi-line descriptions survive the null-terminated blob.
        self.assertEqual(spell.description, "Quick play test.\nSecond line.")

        as_dict = monster.to_dict()
        self.assertEqual(as_dict["def"], 1000)
        self.assertEqual(as_dict["atk"], 2400)

    def test_works_without_index_padding(self):
        bin_dir = build_bin_dir(self.root, pad_index=False)
        catalog = cards.load_catalog(bin_dir)
        self.assertEqual([c.name for c in catalog], ["", "Test Dragon", "Test Spell"])

    def test_trap_attribute_and_counter_subtype(self):
        bin_dir = build_bin_dir(
            self.root,
            ids=[7],
            names=["Test Trap"],
            descriptions=["Destroys a card."],
            props=[spell_trap_prop(21, 1)],
            packs=[7],
        )
        (trap,) = cards.load_catalog(bin_dir)
        self.assertEqual(trap.type, "Trap")
        self.assertEqual(trap.attribute, "Trap")
        self.assertEqual(trap.spell_trap_type, "Counter")
        self.assertTrue(trap.in_yugi and trap.in_kaiba and trap.in_joey)

    def test_undocumented_codes_are_explicit_unknown(self):
        bin_dir = build_bin_dir(
            self.root,
            ids=[1, 2, 3, 4],
            names=["a", "b", "c", "d"],
            descriptions=["", "", "", ""],
            props=[
                (23 << 20),          # type 0x17: not in docs/props.txt
                (7 << 29) | (1 << 20),  # attribute 0b111: not in docs/props.txt
                spell_trap_prop(22, 7),  # S/T sub-type 0b111: not documented
                monster_prop(1, 4, 15, 0, 0, 0),
            ],
            packs=[0, 0, 0, 0],
        )
        catalog = cards.load_catalog(bin_dir)
        self.assertEqual(catalog[0].type, cards.UNKNOWN)
        self.assertEqual(catalog[1].attribute, cards.UNKNOWN)
        self.assertEqual(catalog[2].spell_trap_type, cards.UNKNOWN)
        # Documented codes keep working in the same run.
        self.assertEqual(catalog[3].type, "Warrior")
        self.assertEqual(catalog[3].attribute, "Light")

    def test_missing_required_binary_raises(self):
        bin_dir = build_bin_dir(self.root)
        (bin_dir / "card_pack.bin").unlink()
        with self.assertRaises(FileNotFoundError) as ctx:
            cards.load_catalog(bin_dir)
        self.assertIn("card_pack.bin", str(ctx.exception))

    def test_short_name_file_raises(self):
        bin_dir = build_bin_dir(self.root)
        (bin_dir / "card_nameeng.bin").write_bytes(b"\x00" * 64)  # 1 record, 3 ids
        with self.assertRaisesRegex(ValueError, "card_nameeng.bin"):
            cards.load_catalog(bin_dir)

    def test_short_property_file_raises(self):
        bin_dir = build_bin_dir(self.root)
        (bin_dir / "card_prop.bin").write_bytes(struct.pack("<I", 0))
        with self.assertRaisesRegex(ValueError, "card_prop.bin"):
            cards.load_catalog(bin_dir)

    def test_description_offset_beyond_blob_raises(self):
        bin_dir = build_bin_dir(self.root)
        (bin_dir / "card_indxeng.bin").write_bytes(
            struct.pack("<III", 0, 5, 10_000)
        )
        with self.assertRaisesRegex(ValueError, "card_indxeng.bin"):
            cards.load_catalog(bin_dir)


if __name__ == "__main__":
    unittest.main()
