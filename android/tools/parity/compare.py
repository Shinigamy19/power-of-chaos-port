"""Pixel comparison for golden captures.

The port's visual claims used to be eyeballed from phone screenshots. This
tool turns a claim into a measurement: two images in, one verdict out
(size match, differing pixels, differing ratio, bounding box, worst channel
delta).

The comparison is intentionally dumb and total: every pixel, every channel.
No perceptual metric, no blur, no tolerance magic - a parity port wants the
exact bytes, and `--tol` exists only to absorb JPEG/decode noise from
screenshots taken on different devices.

Usage::

    python -m parity.compare --ref gold.png --got shot.png
    python -m parity.compare --ref gold.png --got shot.png --tol 2 --json
"""

from __future__ import annotations

import json
import sys
from pathlib import Path


def _load(path: str | Path):
    from PIL import Image

    return Image.open(path).convert("RGB")


def diff(ref: str | Path, got: str | Path, tol: int = 0) -> dict[str, object]:
    """Compare two RGB images and report every measurable difference.

    ``tol`` is the largest per-channel delta that still counts as equal.
    """
    from PIL import ImageChops

    a = _load(ref)
    b = _load(got)
    out: dict[str, object] = {
        "ref": str(ref),
        "got": str(got),
        "ref_size": list(a.size),
        "got_size": list(b.size),
        "tol": tol,
    }
    if a.size != b.size:
        out.update(
            {
                "ok": False,
                "reason": "size-mismatch",
                "diff_pixels": None,
                "diff_ratio": None,
                "bbox": None,
                "max_delta": None,
            }
        )
        return out

    d = ImageChops.difference(a, b)
    extrema = d.getextrema()
    max_delta = max(hi for _lo, hi in extrema)

    # A pixel differs when any channel exceeds `tol`.
    mask = d.convert("L")
    if tol > 0:
        mask = mask.point(lambda v: 255 if v > tol else 0)
    else:
        mask = mask.point(lambda v: 255 if v else 0)

    total = a.size[0] * a.size[1]
    hist = mask.histogram()
    diff_pixels = hist[255]
    bbox = mask.getbbox()

    out.update(
        {
            "ok": diff_pixels == 0,
            "reason": "identical" if diff_pixels == 0 else "pixels-differ",
            "diff_pixels": diff_pixels,
            "diff_ratio": round(diff_pixels / total, 6),
            "bbox": list(bbox) if bbox else None,
            "max_delta": max_delta,
            "total_pixels": total,
        }
    )
    return out


def main(argv: list[str] | None = None) -> int:
    argv = list(sys.argv[1:] if argv is None else argv)
    ref = got = None
    tol = 0
    as_json = "--json" in argv
    for i, a in enumerate(argv):
        if a == "--ref" and i + 1 < len(argv):
            ref = argv[i + 1]
        elif a == "--got" and i + 1 < len(argv):
            got = argv[i + 1]
        elif a == "--tol" and i + 1 < len(argv):
            tol = int(argv[i + 1])
    if not ref or not got:
        print("usage: python -m parity.compare --ref <png> --got <png> [--tol N] [--json]")
        return 2

    result = diff(ref, got, tol)
    if as_json:
        print(json.dumps(result, indent=2))
    else:
        print(f"ref  {result['ref']}  {result['ref_size']}")
        print(f"got  {result['got']}  {result['got_size']}")
        if result["diff_pixels"] is None:
            print("verdict: SIZE MISMATCH - no pixel math performed")
        else:
            print(f"differing pixels: {result['diff_pixels']} / {result['total_pixels']}"
                  f"  ({result['diff_ratio'] * 100:.4f}%)")
            print(f"max channel delta: {result['max_delta']}   bbox: {result['bbox']}")
            print(f"verdict: {'IDENTICAL' if result['ok'] else 'DIFFERS'}")
    return 0 if result["ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
