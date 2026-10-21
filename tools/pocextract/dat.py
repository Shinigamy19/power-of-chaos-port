"""Extractor for Power of Chaos KCEJYUGI archives (Data.dat / Voice.dat).

Format mapped from ZenHAX/aluigi (2015) plus the MIT-licensed community
tools (derplayer/YuGiOh-PoC-ModTools, bitemydusto/YGO-PoC-Toolset):

- header: 8-byte magic ``KCEJYUGI`` + uint32 LE entry count
- N x 268-byte entries: 256-byte filename with nibbles swapped per byte
  (zero-padded, decoded as ASCII/Shift_JIS), then uint32 LE offset,
  uncompressed size, compressed size
- payload: stored bytes, or an LZSS stream when uncompressed != compressed
  size (see :mod:`pocextract.lzss`); payloads wrapped in ``YPK1`` get the
  nibble-swap + XOR 0xCC transform applied after that.
"""

from __future__ import annotations

import struct
from dataclasses import dataclass, field
from pathlib import Path
from typing import Iterable

from .lzss import decompress

MAGIC = b"KCEJYUGI"
ENTRY_SIZE = 268
NAME_SIZE = 256
YPK1_MAGIC = b"YPK1"
YPK1_XOR = 0xCC


@dataclass(frozen=True)
class Entry:
    name: str
    offset: int
    uncompressed_size: int
    compressed_size: int

    @property
    def is_compressed(self) -> bool:
        return self.uncompressed_size != self.compressed_size


@dataclass
class ExtractReport:
    total: int = 0
    stored: int = 0
    compressed: int = 0
    ypk1: int = 0
    extracted: int = 0
    failed: list[tuple[str, str]] = field(default_factory=list)

    def as_dict(self) -> dict:
        return {
            "total": self.total,
            "stored": self.stored,
            "compressed": self.compressed,
            "ypk1": self.ypk1,
            "extracted": self.extracted,
            "failed": [{"name": n, "error": e} for n, e in self.failed],
        }


def nibble_swap(data: bytes) -> bytes:
    return bytes(((b << 4) | (b >> 4)) & 0xFF for b in data)


def parse_index(raw: bytes) -> list[Entry]:
    """Parse the archive header and entry table from raw file bytes."""
    if raw[:8] != MAGIC:
        raise ValueError(f"not a KCEJYUGI archive: magic={raw[:8]!r}")
    count = struct.unpack_from("<I", raw, 8)[0]
    entries: list[Entry] = []
    base = 12
    for i in range(count):
        start = base + i * ENTRY_SIZE
        chunk = raw[start : start + ENTRY_SIZE]
        name_raw = nibble_swap(chunk[:NAME_SIZE])
        zero = name_raw.find(b"\x00")
        name_bytes = name_raw[:zero] if zero >= 0 else name_raw
        name = name_bytes.decode("shift_jis", errors="replace")
        offset, unc, cmp = struct.unpack_from("<III", chunk, NAME_SIZE)
        entries.append(Entry(name, offset, unc, cmp))
    return entries


def _entry_bytes(raw: bytes, entry: Entry) -> bytes:
    end = entry.offset + max(entry.uncompressed_size, entry.compressed_size)
    return raw[entry.offset : min(end, len(raw))]


def _decode_entry_with_flag(raw: bytes, entry: Entry) -> tuple[bytes, bool]:
    """Decode one entry's payload; returns (bytes, ypk1_was_applied)."""
    blob = _entry_bytes(raw, entry)
    if entry.is_compressed:
        blob = decompress(blob, entry.uncompressed_size)
    else:
        blob = blob[: entry.uncompressed_size]
    if blob.startswith(YPK1_MAGIC):
        body = blob[len(YPK1_MAGIC) :]
        return nibble_swap(bytes(b ^ YPK1_XOR for b in body)), True
    return blob, False


def decode_entry(raw: bytes, entry: Entry) -> bytes:
    """Decode one entry's payload to its final bytes."""
    return _decode_entry_with_flag(raw, entry)[0]


def read_archive(path: str | Path) -> tuple[bytes, list[Entry]]:
    raw = Path(path).read_bytes()
    return raw, parse_index(raw)


def extract(
    archive_path: str | Path,
    out_dir: str | Path,
    *,
    names: Iterable[str] | None = None,
) -> ExtractReport:
    """Extract every entry (or only ``names``) under ``out_dir``."""
    raw, entries = read_archive(archive_path)
    root = Path(out_dir)
    wanted = set(names) if names is not None else None
    report = ExtractReport(total=len(entries))

    for entry in entries:
        if wanted is not None and entry.name not in wanted:
            continue
        try:
            data, ypk1 = _decode_entry_with_flag(raw, entry)
            target = root.joinpath(*entry.name.split("\\"))
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
        except Exception as exc:  # keep extracting; failures are reported
            report.failed.append((entry.name, f"{type(exc).__name__}: {exc}"))
            continue
        report.extracted += 1
        if entry.is_compressed:
            report.compressed += 1
        else:
            report.stored += 1
        if ypk1:
            report.ypk1 += 1

    return report


def list_entries(archive_path: str | Path) -> list[Entry]:
    _, entries = read_archive(archive_path)
    return entries
