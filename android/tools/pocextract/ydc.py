"""Power of Chaos .ydc deck files - empirically reversed (spec S2).

No community tool documents this format (full-tree search of
derplayer/YuGiOh-PoC-ModTools and bitemydusto/YGO-PoC-Toolset came up
empty), so the layout below was derived empirically and cross-validated
against every deck file shipped by the three games: 85 decks read from
``Data.dat`` (yt 8, kt 19, jt 58) plus the 3 player ``Deck.ydc`` files
(88 total).

Verified structure::

    byte  0     version/marker: 0x01 in 88/88 files
    bytes 1..7  header, semantics UNKNOWN
    bytes 8..   exactly three length-prefixed blocks until EOF:
                  u16 count, count * u16 card id      (little-endian)

Block semantics, by evidence:
- ``deck`` (block 0): the main deck. Exactly 40 cards in all 9 yt
  decks and all 19 kt CPU decks; exceptions are the shipped player
  decks (kt player = 42) and jt decks (40..45 observed across 59
  files), so "PoC decks are 40 cards" holds for every CPU deck of
  yt/kt but not universally.
- ``fusions`` (block 1): 179/179 entries across all 88 files decode as
  fusion-type monsters (subtype 0b10) against the game's ``card_prop.bin``.
- ``extra`` (block 2): semantics UNKNOWN - only non-empty in jt files
  (0..15 ids), mixed monster/spell/trap types, only partly overlapping
  block 0. Left as an explicit list rather than guessed.

Header bytes 1..7: bytes 1..3 take three observed patterns
(``00 00 00`` 23 files, ``CC CC CC`` 31, ``FC 12 00`` 34); byte 0 is 1 in
88/88. Bytes 4..7 read as a u32 LE Unix timestamp land in 2003-2004 for
87/88 decks (66 in 2003, 21 in 2004; the exception is the yt player
``Deck.ydc`` at 2012-01-16), which is consistent with the games'
authored dates - strong candidate for a creation timestamp, but NOT
proven because the game code is closed-source.

Cross-checks that held on 88/88 files: the stream parses to exactly EOF
with 3 blocks, every id belongs to that game's ``card_id.bin`` set, and
no id appears more than 3 times in one block (PoC copy limit).
"""

from __future__ import annotations

import struct
from dataclasses import dataclass

MIN_SIZE = 10  # version byte + 7 header bytes + first block count
BLOCK_COUNT = 3


@dataclass(frozen=True)
class Deck:
    version: int
    header: bytes  # bytes 1..7, semantics unknown
    deck: list[int]  # block 0: main deck card ids
    fusions: list[int]  # block 1: fusion monster ids (179/179 observed)
    extra: list[int]  # block 2: UNKNOWN semantics


def parse_ydc(data: bytes, *, valid_ids: set[int] | None = None) -> Deck:
    """Parse a .ydc deck file.

    Raises ValueError when the file is shorter than the header, uses a
    version other than 1, truncates a block, ends with a block count
    other than 3, or - when ``valid_ids`` is given - references card ids
    outside that game's id set.
    """
    if len(data) < MIN_SIZE:
        raise ValueError(f"truncated .ydc header: {len(data)} bytes")
    version = data[0]
    if version != 1:
        raise ValueError(
            f"unsupported .ydc version {version}: expected 1 (observed in 88/88 decks)"
        )

    blocks: list[list[int]] = []
    pos = 8
    while pos < len(data):
        if pos + 2 > len(data):
            raise ValueError(f"truncated .ydc block count at offset {pos}")
        (count,) = struct.unpack_from("<H", data, pos)
        pos += 2
        if pos + 2 * count > len(data):
            raise ValueError(
                f"truncated .ydc block: count={count} needs {2 * count} bytes, "
                f"{len(data) - pos} available"
            )
        blocks.append(list(struct.unpack_from(f"<{count}H", data, pos)))
        pos += 2 * count

    if len(blocks) != BLOCK_COUNT:
        raise ValueError(f".ydc must contain {BLOCK_COUNT} blocks, found {len(blocks)}")

    if valid_ids is not None:
        unknown = sorted({i for block in blocks for i in block if i not in valid_ids})
        if unknown:
            raise ValueError(
                f".ydc references card ids outside this game's card_id set: {unknown}"
            )

    return Deck(
        version=version,
        header=data[1:8],
        deck=blocks[0],
        fusions=blocks[1],
        extra=blocks[2],
    )
