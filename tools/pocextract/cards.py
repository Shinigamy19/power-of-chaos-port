"""Card catalog loader for Power of Chaos ``bin#`` databases (spec S2).

Layout mapped from the MIT-licensed bitemydusto/YGO-PoC-Toolset:
``src/PoCTools/Library/PoCLibrary.cs`` (file framing), ``src/PoCTools/Card.cs``
(property accessors) and ``docs/props.txt`` (bitfield documentation).

Files read (all little-endian):
- ``card_id.bin``     - u16 card ids; its length defines the record count
- ``card_nameeng.bin``- 64-byte zero-padded UTF-8 name per card
- ``card_namespa.bin``- the same 64-byte fixed records for the SPANISH
  names (S19.35: the original Spanish release shows these in every text
  UI; the English bin stays for the card art/compat). Real data is
  CP1252-encoded, decoded UTF-8 first then CP1252 then Latin-1 like the
  Spanish descriptions. Optional like the spa description pair: when
  absent every record gets ``""`` (the port falls back to English).
- ``card_indxeng.bin``- u32 description offset per card (padded to 8192 B)
- ``card_desceng.bin``- NUL-terminated UTF-8 descriptions in one blob
- ``card_indxspa.bin``/``card_descspa.bin`` - the same index/blob pair for
  the SPANISH descriptions (spec S11.7). Optional: when the pair is
  present every record also carries ``description_es``; when absent (or
  half-present, treated as absent) it is the empty string. Real Spanish
  text is CP1252-encoded (verified on all 1101 non-empty records of
  Yugi the Destiny: only 418 decode as UTF-8, all decode as CP1252), so
  spa text is decoded UTF-8 first, then CP1252, then Latin-1 (the last
  resort never fails); the English path stays strict UTF-8 as before.
- ``card_prop.bin``   - u32 property bitfield per card: attribute@29..31,
  level@25..28, type@20..24, sub-type@18..19, ATK@9..17, DEF@0..8
  (ATK/DEF hold units of 10; Spell/Trap use sub-type + ATK's top bit as a
  3-bit sub-type, see docs/props.txt)
- ``card_pack.bin``   - u16 version flags: bit0 Yugi, bit1 Kaiba, bit2 Joey

Every value is decoded only where docs/props.txt (or Card.cs for the
derived Spell/Trap labels) documents it; anything else is the explicit
string ``UNKNOWN`` - never a guess. English text is verified pure ASCII in
the real data and is decoded as UTF-8, as PoCLibrary does.
"""

from __future__ import annotations

import struct
from dataclasses import dataclass
from pathlib import Path

UNKNOWN = "UNKNOWN"

ATTRIBUTE_NAMES = {
    0: "Divine",
    1: "Light",
    2: "Dark",
    3: "Water",
    4: "Fire",
    5: "Earth",
    6: "Wind",
    # 0b111 is undocumented in docs/props.txt -> UNKNOWN
}
SPELL_ATTRIBUTE_NAMES = {21: "Trap", 22: "Spell"}  # derived in Card.cs
TYPE_NAMES = {
    1: "Dragon",
    2: "Zombie",
    3: "Fiend",
    4: "Pyro",
    5: "Sea-Serpent",
    6: "Rock",
    7: "Machine",
    8: "Fish",
    9: "Dinosaur",
    10: "Insect",
    11: "Beast",
    12: "Beast-Warrior",
    13: "Plant",
    14: "Aqua",
    15: "Warrior",
    16: "Winged-Beast",
    17: "Fairy",
    18: "Spellcaster",
    19: "Thunder",
    20: "Reptile",
    21: "Trap",
    22: "Spell",
    24: "Divine-Beast",
    # 0, 0x17 and 0x19..0x1F are undocumented -> UNKNOWN
}
MONSTER_SUBTYPE_NAMES = {0: "Normal", 1: "Effect", 2: "Fusion", 3: "Ritual"}
SPELL_TRAP_TYPE_NAMES = {
    0: "Normal",
    1: "Counter",
    2: "Field",
    3: "Equip",
    4: "Continuous",
    5: "Quickplay",
    6: "Ritual",
    # 0b111 is undocumented -> UNKNOWN
}
SPELL_TRAP_SUBTYPE_NAMES = {21: "Trap", 22: "Spell"}  # Card.cs SubType getter

REQUIRED_BINARIES = (
    "card_id.bin",
    "card_nameeng.bin",
    "card_desceng.bin",
    "card_indxeng.bin",
    "card_prop.bin",
    "card_pack.bin",
)
NAME_SIZE = 64


@dataclass(frozen=True)
class Card:
    """One catalog record with exactly the documented fields decoded."""

    id: int
    name: str
    description: str
    attribute: str
    type: str
    level: int
    atk: int
    def_: int
    subtype: str
    spell_trap_type: str
    version_raw: int
    property_raw: int
    description_es: str = ""
    name_es: str = ""

    @property
    def in_yugi(self) -> bool:
        return bool(self.version_raw & 0x1)

    @property
    def in_kaiba(self) -> bool:
        return bool(self.version_raw & 0x2)

    @property
    def in_joey(self) -> bool:
        return bool(self.version_raw & 0x4)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "name": self.name,
            "name_es": self.name_es,
            "description": self.description,
            "description_es": self.description_es,
            "attribute": self.attribute,
            "type": self.type,
            "subtype": self.subtype,
            "level": self.level,
            "atk": self.atk,
            "def": self.def_,
            "spell_trap_type": self.spell_trap_type,
            "in_yugi": self.in_yugi,
            "in_kaiba": self.in_kaiba,
            "in_joey": self.in_joey,
        }


def _decode_property(prop: int) -> tuple[str, str, int, int, int, str, str]:
    """Decode one property bitfield per docs/props.txt / Card.cs.

    Returns (attribute, type, level, atk, def, subtype, spell_trap_type).
    """
    type_code = (prop >> 20) & 0x1F
    type_name = TYPE_NAMES.get(type_code, UNKNOWN)
    subtype_code = (prop >> 18) & 0x03

    if type_code in SPELL_ATTRIBUTE_NAMES:  # Spell (22) / Trap (21)
        attribute = SPELL_ATTRIBUTE_NAMES[type_code]
        subtype = SPELL_TRAP_SUBTYPE_NAMES[type_code]
        st_code = (prop >> 17) & 0x07
        spell_trap_type = SPELL_TRAP_TYPE_NAMES.get(st_code, UNKNOWN)
        # For Spell/Trap the level/ATK/DEF fields are not meaningful
        # (Card.cs returns 0); bits 17..19 hold the 3-bit S/T sub-type.
        return attribute, type_name, 0, 0, 0, subtype, spell_trap_type

    attribute_code = (prop >> 29) & 0x07
    attribute = ATTRIBUTE_NAMES.get(attribute_code, UNKNOWN)
    level = (prop >> 25) & 0x0F
    atk = ((prop >> 9) & 0x1FF) * 10
    defense = (prop & 0x1FF) * 10
    subtype = MONSTER_SUBTYPE_NAMES.get(subtype_code, UNKNOWN)
    # The 3-bit Spell/Trap sub-type only exists for Spell/Trap cards, so a
    # monster's value is explicitly UNKNOWN rather than a guess.
    return attribute, type_name, level, atk, defense, subtype, UNKNOWN


def _read_description(desc: bytes, offset: int, card_no: int) -> str:
    if offset >= len(desc):
        raise ValueError(
            f"card_indxeng.bin: offset {offset} beyond description blob "
            f"({len(desc)} bytes) at card {card_no}"
        )
    end = desc.find(b"\x00", offset)
    if end < 0:
        raise ValueError(f"card_desceng.bin: unterminated description at card {card_no}")
    return desc[offset:end].decode("utf-8")


def _load_spa_descriptions(bin_dir: Path, count: int, lang: str = "spa") -> list[str]:
    """Spanish descriptions from ``card_indxspa.bin``/``card_descspa.bin``.

    The pair is optional: when either file is missing the whole Spanish
    side is treated as absent and every record gets ``""`` (the bundle
    builder then falls back to English). Real data is CP1252-encoded, so
    each record is decoded UTF-8 first (synthetic/toolset-style data),
    then CP1252, then Latin-1 as the never-failing last resort.
    """
    index_path = bin_dir / f"card_indx{lang}.bin"
    desc_path = bin_dir / f"card_desc{lang}.bin"
    if not (index_path.is_file() and desc_path.is_file()):
        return [""] * count
    index_blob = index_path.read_bytes()
    if len(index_blob) < count * 4:
        raise ValueError(
            f"card_indx{lang}.bin: {len(index_blob)} bytes too small for {count} records"
        )
    offsets = struct.unpack(f"<{count}I", index_blob[: count * 4])
    desc = desc_path.read_bytes()
    descriptions: list[str] = []
    for i, offset in enumerate(offsets):
        if offset >= len(desc):
            raise ValueError(
                f"card_indx{lang}.bin: offset {offset} beyond description blob "
                f"({len(desc)} bytes) at card {i}"
            )
        end = desc.find(b"\x00", offset)
        if end < 0:
            raise ValueError(
                f"card_desc{lang}.bin: unterminated description at card {i}"
            )
        raw = desc[offset:end]
        try:
            text = raw.decode("utf-8")
        except UnicodeDecodeError:
            try:
                text = raw.decode("cp1252")
            except UnicodeDecodeError:
                text = raw.decode("latin-1")
        descriptions.append(text)
    return descriptions


def _load_spa_names(bin_dir: Path, count: int, lang: str = "spa") -> list[str]:
    """Spanish names from ``card_namespa.bin`` (64-byte fixed records).

    Optional like the spa description pair: when absent every record
    gets ``""`` (the port falls back to the English name). Real data is
    CP1252-encoded; the same UTF-8/CP1252/Latin-1 decode ladder as the
    descriptions applies. Records are space-padded, so trailing
    whitespace is stripped; only the bytes before the first NUL count.
    """
    names_path = bin_dir / f"card_name{lang}.bin"
    if not names_path.is_file():
        return [""] * count
    blob = names_path.read_bytes()
    if len(blob) < count * NAME_SIZE:
        raise ValueError(
            f"card_name{lang}.bin: {len(blob)} bytes too small for "
            f"{count} records of {NAME_SIZE}"
        )
    names: list[str] = []
    for i in range(count):
        raw = blob[i * NAME_SIZE : (i + 1) * NAME_SIZE].split(b"\x00")[0]
        try:
            text = raw.decode("utf-8")
        except UnicodeDecodeError:
            try:
                text = raw.decode("cp1252")
            except UnicodeDecodeError:
                text = raw.decode("latin-1")
        names.append(text.strip())
    return names


# App language code -> table suffix of the original.
LANGUAGES = {"es": "spa", "en": "eng", "fr": "fra", "de": "ger", "it": "ita"}


def load_translations(extracted_bin_dir: str | Path) -> dict[str, dict[int, list[str]]]:
    """``{language: {card id: [name, description]}}`` for every shipped language."""
    bin_dir = Path(extracted_bin_dir)
    if not (bin_dir / "card_id.bin").is_file():
        bin_dir = bin_dir / "bin#"
    id_blob = (bin_dir / "card_id.bin").read_bytes()
    ids = struct.unpack(f"<{len(id_blob) // 2}H", id_blob)
    translations = {}
    for code, table in LANGUAGES.items():
        names = _load_spa_names(bin_dir, len(ids), table)
        descriptions = _load_spa_descriptions(bin_dir, len(ids), table)
        translations[code] = {
            card: [name, text] for card, name, text in zip(ids, names, descriptions) if name
        }
    return translations


def load_catalog(extracted_bin_dir: str | Path) -> list[Card]:
    """Load every card from an extracted data dir's ``bin#`` folder.

    ``extracted_bin_dir`` may be the data directory that contains
    ``bin#`` or the ``bin#`` directory itself. The record count comes
    from ``card_id.bin``; the other binaries must cover that many
    records or a ValueError names the offending file.
    """
    bin_dir = Path(extracted_bin_dir)
    if not (bin_dir / "card_id.bin").is_file() and (bin_dir / "bin#").is_dir():
        bin_dir = bin_dir / "bin#"
    missing = [name for name in REQUIRED_BINARIES if not (bin_dir / name).is_file()]
    if missing:
        raise FileNotFoundError(
            f"missing card binaries in {bin_dir}: {', '.join(missing)}"
        )

    id_blob = (bin_dir / "card_id.bin").read_bytes()
    if len(id_blob) % 2:
        raise ValueError(f"card_id.bin: odd size {len(id_blob)}")
    count = len(id_blob) // 2
    card_ids = struct.unpack(f"<{count}H", id_blob)

    name_blob = (bin_dir / "card_nameeng.bin").read_bytes()
    if len(name_blob) < count * NAME_SIZE:
        raise ValueError(
            f"card_nameeng.bin: {len(name_blob)} bytes too small for "
            f"{count} records of {NAME_SIZE}"
        )
    prop_blob = (bin_dir / "card_prop.bin").read_bytes()
    if len(prop_blob) < count * 4:
        raise ValueError(
            f"card_prop.bin: {len(prop_blob)} bytes too small for {count} records"
        )
    props = struct.unpack(f"<{count}I", prop_blob[: count * 4])

    pack_blob = (bin_dir / "card_pack.bin").read_bytes()
    if len(pack_blob) < count * 2:
        raise ValueError(
            f"card_pack.bin: {len(pack_blob)} bytes too small for {count} records"
        )
    packs = struct.unpack(f"<{count}H", pack_blob[: count * 2])

    index_blob = (bin_dir / "card_indxeng.bin").read_bytes()
    if len(index_blob) < count * 4:
        raise ValueError(
            f"card_indxeng.bin: {len(index_blob)} bytes too small for {count} records"
        )
    offsets = struct.unpack(f"<{count}I", index_blob[: count * 4])
    desc = (bin_dir / "card_desceng.bin").read_bytes()
    descriptions_es = _load_spa_descriptions(bin_dir, count)
    names_es = _load_spa_names(bin_dir, count)

    catalog: list[Card] = []
    for i in range(count):
        name = name_blob[i * NAME_SIZE : (i + 1) * NAME_SIZE].split(b"\x00")[0].decode(
            "utf-8"
        )
        description = _read_description(desc, offsets[i], i)
        attribute, type_name, level, atk, defense, subtype, st_type = _decode_property(
            props[i]
        )
        catalog.append(
            Card(
                id=card_ids[i],
                name=name,
                description=description,
                attribute=attribute,
                type=type_name,
                level=level,
                atk=atk,
                def_=defense,
                subtype=subtype,
                spell_trap_type=st_type,
                version_raw=packs[i],
                property_raw=props[i],
                description_es=descriptions_es[i],
                name_es=names_es[i],
            )
        )
    return catalog
