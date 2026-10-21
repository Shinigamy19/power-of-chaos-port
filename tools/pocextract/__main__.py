"""CLI: python -m pocextract {list,extract} <archive.dat> [-o DIR]."""

from __future__ import annotations

import argparse
import json
import sys

from . import dat


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="pocextract")
    sub = parser.add_subparsers(dest="command", required=True)

    p_list = sub.add_parser("list", help="list archive entries")
    p_list.add_argument("archive")

    p_extract = sub.add_parser("extract", help="extract an archive to a directory")
    p_extract.add_argument("archive")
    p_extract.add_argument("-o", "--out", required=True, help="output directory")
    p_extract.add_argument("--report", help="write a JSON report to this path")

    args = parser.parse_args(argv)

    if args.command == "list":
        for entry in dat.list_entries(args.archive):
            kind = "compressed" if entry.is_compressed else "stored"
            print(
                f"{entry.offset:>10} {entry.uncompressed_size:>9} "
                f"{entry.compressed_size:>9} {kind:<10} {entry.name}"
            )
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
