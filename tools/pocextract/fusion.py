"""Fusion recipes read from the shipped executable (spec S21.1).

## Ground truth

Measured on ``Yugi_Pc.exe`` (1 781 760 B) with a byte dump, not inferred:

* Table A at offset ``1 747 088`` (16-byte aligned): ``N`` records of 6 bytes,
  little-endian ``u16 result, u16 mat1, u16 mat2``, terminated by
  ``(999, 999, 999)``. The shipped build holds 52 records.
* The cursor is then advanced to the next 16-byte boundary (``1 747 408``);
  the two padding bytes between the tables are zero and are skipped, never
  read as a record.
* Table B at that boundary: ``N`` records of 8 bytes, little-endian
  ``u16 result, u16 mat1, u16 mat2, u16 mat3``, terminated by
  ``(999, 999, 999, 999)``. The shipped build holds 3 records.

## The two traps this module pins

1. **Id 0 is a real card** (Blue-Eyes White Dragon), not a "no material"
   marker. ``(379, 0, 0, 0)`` is Blue-Eyes Ultimate Dragon from THREE
   Blue-Eyes White Dragons - the canonical triple fusion, and the reason a
   decoder must not treat a zero material as padding.
2. **The anchor**. ``(408, 556, 560)`` = Metal Dragon <= Steel Ogre Grotto #1
   + Lesser Dragon occurs exactly ONCE as a ``<3H>`` pattern in the whole
   executable, so it identifies the table to anyone re-deriving it.

Nothing here is licensed data: the module reads the file the user already
owns and returns ids. The card NAMES come from the catalog, not from here.

The offset is a property of THIS build. [parse] verifies the terminator and
the record shapes and raises [FusionFormatError] on any other layout instead
of emitting a half-decoded table.
"""

from __future__ import annotations

import struct
from dataclasses import dataclass

TABLE_A_OFFSET = 1_747_088
TABLE_A_RECORD = 6
TABLE_A_TERMINATOR = (999, 999, 999)

#: Both tables start on a 16-byte boundary in the shipped build.
TABLE_ALIGN = 16
TABLE_B_RECORD = 8
TABLE_B_TERMINATOR = (999, 999, 999, 999)

#: Metal Dragon <= Steel Ogre Grotto #1 + Lesser Dragon.
ANCHOR = (408, 556, 560)

#: Sanity bound: a runaway walk must never read the whole executable.
MAX_RECORDS = 512


class FusionFormatError(ValueError):
    """The executable does not have the measured table layout."""


@dataclass(frozen=True)
class Recipe:
    result: int
    materials: tuple[int, ...]

    def to_dict(self) -> dict:
        return {"result": self.result, "materials": list(self.materials)}


@dataclass(frozen=True)
class FusionTable:
    two: tuple[Recipe, ...]
    three: tuple[Recipe, ...]

    def to_dict(self) -> dict:
        return {
            "count": len(self.two) + len(self.three),
            "two": [r.to_dict() for r in self.two],
            "three": [r.to_dict() for r in self.three],
        }


def _align(offset: int, alignment: int = TABLE_ALIGN) -> int:
    return (offset + alignment - 1) // alignment * alignment


def _read_records(
    blob: bytes, offset: int, width: int, terminator: tuple[int, ...]
) -> tuple[list[tuple[int, ...]], int]:
    """Walk fixed-width little-endian ``u16`` records until [terminator].

    Returns the records and the offset just past the terminator, so the caller
    can align and continue.
    """
    fields = width // 2
    rows: list[tuple[int, ...]] = []
    cursor = offset
    while True:
        if len(rows) > MAX_RECORDS:
            raise FusionFormatError(
                f"no terminator within {MAX_RECORDS} records at offset {offset}"
            )
        if cursor + width > len(blob):
            raise FusionFormatError(
                f"record overruns the file at offset {cursor} ({width} bytes)"
            )
        values = struct.unpack_from(f"<{fields}H", blob, cursor)
        cursor += width
        if values == terminator:
            return rows, cursor
        rows.append(values)


def parse(blob: bytes) -> FusionTable:
    """Decode both fusion tables from the executable's bytes."""
    raw_two, cursor = _read_records(blob, TABLE_A_OFFSET, TABLE_A_RECORD, TABLE_A_TERMINATOR)
    raw_three, _ = _read_records(blob, _align(cursor), TABLE_B_RECORD, TABLE_B_TERMINATOR)
    return FusionTable(
        two=tuple(Recipe(result=r[0], materials=tuple(r[1:])) for r in raw_two),
        three=tuple(Recipe(result=r[0], materials=tuple(r[1:])) for r in raw_three),
    )


def anchor_occurrences(blob: bytes) -> int:
    """How many times the anchor triple appears as ``<3H>`` in [blob]."""
    return blob.count(struct.pack("<3H", *ANCHOR))
