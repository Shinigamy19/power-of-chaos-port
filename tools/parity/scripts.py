"""Parser for the shipped Power of Chaos script tables.

Every screen in the original is composed by a plain-text table that names a
bitmap and an absolute position, e.g. ``deck_c/option.txt``::

    op_?_base.bmp       149281   // OPTION window
    op_?_full.bmp       415483   // FULLSCREEN
    op_sound.bmp        222417   // volume slider, left anchor

The position is ``xxxYYY`` - three digits per axis, so ``149281`` is
``(149, 281)``. The ``?`` in the asset name is the language letter (``s``
Spanish, ``e`` English, ...), substituted at load time.

Parsing these tables instead of hardcoding coordinates is what keeps the
port honest: the numbers come from Konami, not from a screenshot estimate.
The parser is tolerant about whitespace and comments and never invents a
value it did not read: unparsable tokens are reported in ``extra``.

Usage::

    python -m parity.scripts --file deck_c/option.txt --lang s
    python -m parity.scripts --dir deck_c --out build/scripts.json
"""

from __future__ import annotations

import json
import sys
from pathlib import Path


def parse_coords(token: str) -> tuple[int, int] | None:
    """Parse the ``xxxYYY`` absolute-position token into ``(x, y)``."""
    digits = token.strip()
    if len(digits) != 6 or not digits.isdigit():
        return None
    return int(digits[:3]), int(digits[3:])


def parse_table(text: str, *, lang: str | None = None, source: str = "") -> list[dict]:
    """Parse one script table into ordered entries."""
    entries: list[dict] = []
    for lineno, raw in enumerate(text.splitlines(), start=1):
        line = raw.split("//", 1)
        body = line[0].strip()
        comment = line[1].strip() if len(line) > 1 else ""
        if not body:
            continue
        tokens = body.split()
        if len(tokens) < 2:
            entries.append(
                {"line": lineno, "asset": tokens[0], "x": None, "y": None,
                 "comment": comment, "extra": tokens[1:]}
            )
            continue
        asset, coord_token, *extra = tokens
        if lang:
            asset = asset.replace("?", lang)
        coords = parse_coords(coord_token)
        entries.append(
            {
                "line": lineno,
                "asset": asset,
                "x": coords[0] if coords else None,
                "y": coords[1] if coords else None,
                "comment": comment,
                "extra": extra + ([] if coords else [coord_token]),
            }
        )
    if source:
        return [{"source": source, **e} for e in entries]
    return entries


def parse_file(path: str | Path, *, lang: str | None = None) -> list[dict]:
    """Read one table from disk.

    The comments are Japanese written on a CP932 system and the asset names
    are ASCII, so CP932 (strict) is tried first and CP1252 is the fallback for
    the tables that carried Latin text instead.
    """
    p = Path(path)
    raw = p.read_bytes()
    try:
        text = raw.decode("cp932")
    except UnicodeDecodeError:
        text = raw.decode("cp1252", "replace")
    return parse_table(text, lang=lang, source=str(p))


def main(argv: list[str] | None = None) -> int:
    argv = list(sys.argv[1:] if argv is None else argv)
    # Script tables carry CP1252 comments; a cp1252 console cannot print the
    # undecodable ones, so force UTF-8 with replacement on the way out.
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except (AttributeError, ValueError):
        pass
    args: dict[str, str] = {}
    i = 0
    while i < len(argv):
        if argv[i].startswith("--") and i + 1 < len(argv):
            args[argv[i][2:]] = argv[i + 1]
            i += 2
        else:
            i += 1
    lang = args.get("lang")

    if "file" in args:
        entries = parse_file(args["file"], lang=lang)
    elif "dir" in args:
        entries = []
        for p in sorted(Path(args["dir"]).rglob("*.txt")):
            entries.extend(parse_file(p, lang=lang))
    else:
        print("usage: python -m parity.scripts --file <table.txt> [--lang s]")
        print("       python -m parity.scripts --dir <folder> [--lang s] [--out <json>]")
        return 2

    payload = json.dumps(entries, indent=2, ensure_ascii=False) + "\n"
    if "out" in args:
        out = Path(args["out"])
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(payload, encoding="utf-8")
        print(f"{len(entries)} entries -> {out}")
    else:
        print(payload, end="")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
