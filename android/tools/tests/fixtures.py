"""Shared synthetic fixtures for pocextract tests.

Builds a minimal ``bin#`` card directory shaped exactly like the real
extracted game data (see bitemydusto/YGO-PoC-Toolset ``PoCLibrary.cs``:
u16 ids, 64-byte UTF-8 name records, u32 description offsets, u32
property bitfields, u16 version/pack flags).
"""

from __future__ import annotations

import struct
from pathlib import Path

NAME_SIZE = 64


def monster_prop(attribute: int, level: int, type_code: int, subtype: int,
                 atk: int, defense: int) -> int:
    """Build a monster property bitfield (docs/props.txt layout)."""
    return (
        ((attribute & 0x7) << 29)
        | ((level & 0xF) << 25)
        | ((type_code & 0x1F) << 20)
        | ((subtype & 0x3) << 18)
        | ((atk // 10) << 9)
        | (defense // 10)
    )


def spell_trap_prop(type_code: int, spell_trap_type: int) -> int:
    """Build a Spell/Trap property bitfield (type + 3-bit sub-type)."""
    return ((type_code & 0x1F) << 20) | ((spell_trap_type & 0x7) << 17)


def _description_blob(texts: list[str]) -> tuple[bytes, list[int]]:
    """Replicate PoCLibrary.SaveLibrary's description packing."""
    blob = b""
    offsets = []
    for text in texts:
        offsets.append(len(blob))
        if not text:
            blob += b"\x00\x00"
        else:
            blob += text.encode("utf-8") + b"\x00\x00\x00"
    return blob, offsets


def build_bin_dir(
    root: Path,
    *,
    ids: list[int] | None = None,
    names: list[str] | None = None,
    descriptions: list[str] | None = None,
    props: list[int] | None = None,
    packs: list[int] | None = None,
    pad_index: bool = True,
) -> Path:
    """Write a synthetic ``bin#`` directory and return it.

    Defaults describe three cards: the empty "Back" card (id 0xFFFF),
    a monster and a spell, mirroring the shape of real game data.
    """
    ids = [0xFFFF, 100, 200] if ids is None else ids
    names = ["", "Test Dragon", "Test Spell"] if names is None else names
    descriptions = (
        ["", "A test dragon.", "Quick play test.\nSecond line."]
        if descriptions is None
        else descriptions
    )
    props = (
        [0, monster_prop(2, 6, 1, 1, 2400, 1000), spell_trap_prop(22, 5)]
        if props is None
        else props
    )
    packs = [0, 0b011, 0b100] if packs is None else packs
    assert len(ids) == len(names) == len(props) == len(packs)

    bin_dir = root / "bin#"
    bin_dir.mkdir(parents=True, exist_ok=True)

    (bin_dir / "card_id.bin").write_bytes(struct.pack(f"<{len(ids)}H", *ids))
    (bin_dir / "card_prop.bin").write_bytes(struct.pack(f"<{len(props)}I", *props))
    (bin_dir / "card_pack.bin").write_bytes(struct.pack(f"<{len(packs)}H", *packs))

    name_blob = b""
    for name in names:
        encoded = name.encode("utf-8")
        name_blob += encoded.ljust(NAME_SIZE, b"\x00")
    (bin_dir / "card_nameeng.bin").write_bytes(name_blob)

    desc_blob, offsets = _description_blob(descriptions)
    (bin_dir / "card_desceng.bin").write_bytes(desc_blob)
    index_blob = struct.pack(f"<{len(offsets)}I", *offsets)
    if pad_index:
        index_blob = index_blob.ljust(8192, b"\x00")
    (bin_dir / "card_indxeng.bin").write_bytes(index_blob)

    return bin_dir
