"""Tile the key frames that `video_events` wrote into one labelled sheet.

    python -m parity.contact_sheet <events>/<video> 3 4 5 8 --out sheet.png [--cols 3]

Arguments after the folder are event numbers. Each tile is captioned `e<n> t=<s>`.
Needs Pillow (`pip install pillow`).
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from PIL import Image, ImageDraw


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("folder")
    ap.add_argument("events", nargs="+", type=int)
    ap.add_argument("--out", required=True)
    ap.add_argument("--cols", type=int, default=3)
    ap.add_argument("--width", type=int, default=420)
    args = ap.parse_args()

    folder = Path(args.folder)
    tiles = []
    for n in args.events:
        match = sorted(folder.glob(f"e{n:03d}_*.png"))
        if not match:
            continue
        img = Image.open(match[0]).convert("RGB")
        img = img.resize((args.width, int(img.height * args.width / img.width)))
        t = match[0].stem.split("_", 1)[1]
        ImageDraw.Draw(img).text((6, 4), f"e{n} t={float(t):.2f}", fill=(255, 255, 0))
        tiles.append(img)
    if not tiles:
        print("no key frames found", file=sys.stderr)
        return 1
    rows = (len(tiles) + args.cols - 1) // args.cols
    w, h = tiles[0].size
    sheet = Image.new("RGB", (w * args.cols, h * rows))
    for i, tile in enumerate(tiles):
        sheet.paste(tile, ((i % args.cols) * w, (i // args.cols) * h))
    sheet.save(args.out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
