"""CLI: python -m pocextract {list,extract,yga,catalog,build-pack} <args>.

- list     <archive.dat>                 list archive entries
- extract  <archive.dat> -o DIR          extract an archive to a directory
- yga      <file.yga> -o out.png         decode one .yga image to PNG
- catalog  <extracted-data-dir>          JSON summary of the card catalog
- fusion   <Yugi_Pc.exe> [-o out.json]   the fusion recipes read from the
                                         shipped executable (S21.1):
                                         two-material + three-material
                                         tables, with the anchor check
- build-pack --data-dir DIR|Data.dat --game G -o DIR [--voice Voice.dat]
                                         build a per-game content pack (S8);
                                         adds chrome/ UI art (T11a/S11),
                                         Spanish card descriptions (S11.7)
                                         and the official card back
                                         (cards/back[_mini].bmp, T11e)
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from . import cards, dat, fusion, packbuild, yga


def _resolve_bin_dir(path: str) -> Path | None:
    """Accept either the extracted data dir or the ``bin#`` dir itself."""
    base = Path(path)
    if (base / "card_id.bin").is_file():
        return base
    if (base / "bin#" / "card_id.bin").is_file():
        return base / "bin#"
    return None


def _catalog_summary(catalog: list[cards.Card]) -> dict:
    sample = next((c for c in catalog if c.name), None) or (catalog[0] if catalog else None)
    sample_dict = None
    if sample is not None:
        sample_dict = sample.to_dict()
        description = sample_dict["description"]
        if len(description) > 160:
            sample_dict["description"] = description[:160] + "..."
    return {
        "count": len(catalog),
        "in_yugi": sum(1 for c in catalog if c.in_yugi),
        "in_kaiba": sum(1 for c in catalog if c.in_kaiba),
        "in_joey": sum(1 for c in catalog if c.in_joey),
        "sample": sample_dict,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="pocextract")
    sub = parser.add_subparsers(dest="command", required=True)

    p_list = sub.add_parser("list", help="list archive entries")
    p_list.add_argument("archive")

    p_extract = sub.add_parser("extract", help="extract an archive to a directory")
    p_extract.add_argument("archive")
    p_extract.add_argument("-o", "--out", required=True, help="output directory")
    p_extract.add_argument("--report", help="write a JSON report to this path")

    p_yga = sub.add_parser("yga", help="decode a .yga image to a PNG")
    p_yga.add_argument("file", help="path to a .yga file")
    p_yga.add_argument("-o", "--out", required=True, help="output PNG path")

    p_catalog = sub.add_parser("catalog", help="print a JSON summary of the card catalog")
    p_catalog.add_argument(
        "data_dir",
        help="extracted data directory containing bin#\\ (or the bin# directory itself)",
    )

    p_fusion = sub.add_parser(
        "fusion",
        help="read the fusion recipes from the shipped executable (S21.1)",
    )
    p_fusion.add_argument("exe", help="path to the game executable (Yugi_Pc.exe)")
    p_fusion.add_argument("-o", "--out", help="write the JSON here instead of stdout")

    p_pack = sub.add_parser(
        "build-pack",
        help="build a per-game content pack bundle (S8; chrome art + ES text, S11; official card back as cards/back[_mini].bmp, T11e)",
    )
    p_pack.add_argument(
        "--data-dir",
        required=True,
        help="extracted data directory or a Data.dat archive (extracted to scratch first)",
    )
    p_pack.add_argument("--voice", help="Voice.dat archive to bundle *.wav audio from")
    p_pack.add_argument(
        "--game", required=True, choices=packbuild.GAMES, help="which game pack to build"
    )
    p_pack.add_argument("-o", "--out", required=True, help="output bundle directory")

    args = parser.parse_args(argv)

    if args.command == "list":
        for entry in dat.list_entries(args.archive):
            kind = "compressed" if entry.is_compressed else "stored"
            print(
                f"{entry.offset:>10} {entry.uncompressed_size:>9} "
                f"{entry.compressed_size:>9} {kind:<10} {entry.name}"
            )
        return 0

    if args.command == "yga":
        blob = Path(args.file).read_bytes()
        width, height, bgra = yga.decode_yga(blob)
        out = yga.write_png(width, height, bgra, args.out)
        print(
            json.dumps(
                {"file": args.file, "width": width, "height": height, "out": str(out)}
            )
        )
        return 0

    if args.command == "catalog":
        bin_dir = _resolve_bin_dir(args.data_dir)
        if bin_dir is None:
            print(
                f"error: no bin# directory with card_id.bin under {args.data_dir}",
                file=sys.stderr,
            )
            return 2
        catalog = cards.load_catalog(bin_dir)
        print(json.dumps(_catalog_summary(catalog), indent=2))
        return 0

    if args.command == "fusion":
        exe = Path(args.exe)
        try:
            blob = exe.read_bytes()
        except OSError as exc:
            print(f"error: cannot read {exe}: {exc}", file=sys.stderr)
            return 2
        try:
            table = fusion.parse(blob)
        except fusion.FusionFormatError as exc:
            print(f"error: {exc}", file=sys.stderr)
            return 2
        payload = {
            "source": str(exe),
            "size": len(blob),
            "anchor": list(fusion.ANCHOR),
            "anchor_occurrences": fusion.anchor_occurrences(blob),
            **table.to_dict(),
        }
        text = json.dumps(payload, indent=2)
        if args.out:
            Path(args.out).write_text(text + "\n", encoding="utf-8")
            print(json.dumps({k: payload[k] for k in ("source", "count")}, indent=2))
        else:
            print(text)
        return 0

    if args.command == "build-pack":
        try:
            manifest = packbuild.build_pack(
                args.data_dir, args.out, game=args.game, voice=args.voice
            )
        except (ValueError, RuntimeError, FileNotFoundError) as exc:
            print(f"error: {exc}", file=sys.stderr)
            return 2
        print(json.dumps(manifest, indent=2))
        return 0

    report = dat.extract(args.archive, args.out)
    payload = json.dumps(report.as_dict(), indent=2)
    if args.report:
        with open(args.report, "w", encoding="utf-8") as fh:
            fh.write(payload)
    print(payload)
    return 1 if report.failed else 0


if __name__ == "__main__":
    sys.exit(main())
