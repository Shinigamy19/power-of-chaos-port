"""Shrink built packs: python compact_packs.py SRC DST (lossless WebP images, Vorbis audio)."""

from __future__ import annotations

import argparse
from pathlib import Path

from pocextract.compact import compact_tree


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("src", help="folder with the built packs (assets-built or one game folder)")
    parser.add_argument("dst", help="empty folder for the compact copy")
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()
    dst = Path(args.dst)
    if dst.exists() and any(dst.iterdir()):
        parser.error(f"{dst} is not empty")
    result = compact_tree(Path(args.src), dst, args.workers)
    print(f"{result['files']} files, {result['converted']} converted, "
          f"{result['before'] / 1e6:.0f} MB -> {result['after'] / 1e6:.0f} MB")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
