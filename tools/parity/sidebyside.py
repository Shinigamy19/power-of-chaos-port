"""Original vs port, measured in the original's own 800x600 frame space.

The original renders a fixed 800x600 surface; the hook (`gdi_hook.js`) dumps it
as raw BGRA. The port draws full-bleed, so comparing a 16:9 phone screenshot
against that frame measures the stretch, not the port. The honest comparison
needs both sides in the same space:

1. force the device to the frame's aspect (``adb shell wm size 1200x1600`` in
   natural portrait gives a 1600x1200 landscape screen) - this CHANGES THE
   DEVICE'S DISPLAY: always finish with ``adb shell wm size reset`` and never do
   it on a device someone is using without asking,
2. screenshot the port,
3. box-average it down to 800x600 and diff it against the hook's frame.

``--allow-stretch`` is the no-side-effects alternative: it takes the native
screenshot and stretches it back to the frame (stretched layers line up,
aspect-locked sprites will not).

A capture whose aspect differs from the frame is REFUSED rather than silently
resized: a wrong-aspect diff looks like a real defect and is not one.

Usage::

    python -m parity.sidebyside --ref f00003_800x600.bgra --got port.png \
        --out sheet.png --grid 4x3 --max-pct 5

Exit status is 0 only when the share of differing pixels is within
``--max-pct`` (default 0: exact), so a step can gate on it.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

FRAME = (800, 600)
_BGRA_NAME = re.compile(r"_(\d+)x(\d+)\.bgra$")


def load_image(path: str | Path, size: tuple[int, int] | None = None):
    """Load a PNG/BMP, or a raw BGRA dump from the hook, as an RGB image.

    A ``.bgra`` file has no header: its size comes from ``size`` or from the
    ``_<w>x<h>.bgra`` suffix the hook writes. A byte count that does not match
    is an error, never reshaped to fit.
    """
    import numpy as np
    from PIL import Image

    path = Path(path)
    if path.suffix.lower() != ".bgra":
        return Image.open(path).convert("RGB")
    if size is None:
        m = _BGRA_NAME.search(path.name)
        if m is None:
            raise ValueError(f"{path.name}: raw BGRA needs an explicit size (name has no _WxH suffix)")
        size = (int(m.group(1)), int(m.group(2)))
    w, h = size
    data = np.fromfile(path, dtype=np.uint8)
    if data.size != w * h * 4:
        raise ValueError(f"{path.name}: {data.size} bytes is not {w}x{h} BGRA ({w * h * 4})")
    rgb = data.reshape(h, w, 4)[:, :, [2, 1, 0]]
    return Image.fromarray(rgb, "RGB")


def to_frame(img, size: tuple[int, int] = FRAME, allow_stretch: bool = False):
    """Bring a port capture to the frame size by box averaging.

    Refuses a capture whose aspect ratio differs from the frame's unless
    ``allow_stretch`` is set. The stretch mode undoes the full-bleed port's own
    (sx, sy) scaling WITHOUT touching the device, so stretched layers
    (backgrounds) line up, but aspect-locked sprites and text will show as
    differences that are not defects: read the heat map with that in mind.
    """
    from PIL import Image

    if img.size == size:
        return img
    if not allow_stretch and img.size[0] * size[1] != img.size[1] * size[0]:
        raise ValueError(
            f"capture is {img.size[0]}x{img.size[1]} but the frame is {size[0]}x{size[1]}: "
            "different aspect, set the device to the frame's aspect first"
        )
    return img.resize(size, Image.Resampling.BOX)


def _delta(a, b):
    import numpy as np

    if a.size != b.size:
        raise ValueError(f"size mismatch: {a.size} vs {b.size}")
    x = np.asarray(a, dtype=np.int16)
    y = np.asarray(b, dtype=np.int16)
    return np.abs(x - y).max(axis=2)  # worst channel per pixel


def diff_stats(a, b, thr: int = 24) -> dict[str, object]:
    """Mean/worst per-pixel delta and the share of pixels over ``thr``."""
    d = _delta(a, b)
    return {
        "size": [a.size[0], a.size[1]],
        "mean_abs": float(d.mean()),
        "pct_over": float((d > thr).mean() * 100.0),
        "max": int(d.max()),
        "thr": thr,
    }


def region_grid(a, b, cols: int = 4, rows: int = 3, thr: int = 24) -> list[list[float]]:
    """Percent of pixels over ``thr`` per cell, row-major: where the diff lives."""
    d = _delta(a, b)
    h, w = d.shape
    out: list[list[float]] = []
    for r in range(rows):
        row = []
        for c in range(cols):
            cell = d[r * h // rows:(r + 1) * h // rows, c * w // cols:(c + 1) * w // cols]
            row.append(float((cell > thr).mean() * 100.0) if cell.size else 0.0)
        out.append(row)
    return out


def sheet(ref, got, thr: int = 24):
    """Three panels in one image: ref | got | heat (red = worst-channel delta)."""
    import numpy as np
    from PIL import Image

    d = _delta(ref, got)
    heat = np.zeros((*d.shape, 3), dtype=np.uint8)
    heat[:, :, 0] = np.clip(d.astype(np.int32) * 3, 0, 255)          # red grows fast
    heat[:, :, 1] = np.where(d > thr, 64, 0).astype(np.uint8)         # over-threshold tint
    out = Image.new("RGB", (ref.size[0] * 3, ref.size[1]))
    out.paste(ref, (0, 0))
    out.paste(got, (ref.size[0], 0))
    out.paste(Image.fromarray(heat, "RGB"), (ref.size[0] * 2, 0))
    return out


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--ref", required=True, help="original frame (.bgra from the hook, or an image)")
    ap.add_argument("--got", required=True, help="port screenshot (same aspect as the frame)")
    ap.add_argument("--out", help="write the ref|got|heat sheet here")
    ap.add_argument("--size", default="800x600", help="frame size (default 800x600)")
    ap.add_argument("--thr", type=int, default=24, help="per-channel delta that counts as different")
    ap.add_argument("--grid", default="4x3", help="COLSxROWS for the region report")
    ap.add_argument("--max-pct", type=float, default=0.0, help="largest differing share to still pass")
    ap.add_argument("--allow-stretch", action="store_true",
                    help="accept a wrong-aspect port capture (native 16:9) and stretch it to the frame; "
                         "no device setting needs to change, but sprites will differ")
    args = ap.parse_args(argv)

    w, h = (int(v) for v in args.size.lower().split("x"))
    ref = to_frame(load_image(args.ref, size=(w, h) if args.ref.lower().endswith(".bgra") else None), (w, h))
    got = to_frame(load_image(args.got), (w, h), allow_stretch=args.allow_stretch)
    stats = diff_stats(ref, got, args.thr)
    cols, rows = (int(v) for v in args.grid.lower().split("x"))
    stats["grid_pct_over"] = region_grid(ref, got, cols, rows, args.thr)
    stats["pass"] = stats["pct_over"] <= args.max_pct
    if args.out:
        sheet(ref, got, args.thr).save(args.out)
        stats["sheet"] = args.out
    print(json.dumps(stats, indent=2))
    return 0 if stats["pass"] else 1


if __name__ == "__main__":
    sys.exit(main())
