"""Eyes on the WEB port (power-of-chaos-web) through Playwright.

Playwright drives browsers, so it sees the web port only. The original game
(a Win32/GDI executable) is read through the frida hook (`drive.py shot`) and
the Android port through adb; this tool is the third pair of eyes and feeds the
same comparator (`parity.sidebyside`).

It reads the canvas BACKING BUFFER (`toDataURL`), i.e. the exact 1280x720
image the game drew, independent of the browser window size or CSS scaling.
Clicks are given in the original's 800x600 frame coordinates and mapped
through the web port's full-bleed scale (sx = 1.6, sy = 1.2) and the canvas'
on-page box.

Usage::

    python -m parity.webcap --url http://localhost:8093/index.html --out <dir> \
        --steps "click:400:312,wait:800,click:400:482,wait:1500,shot:title_menu"

    python -m parity.sidebyside --ref title_menu.bgra --got <dir>/title_menu.png \
        --allow-stretch --out sheet.png --max-pct 100
"""

from __future__ import annotations

import argparse
import base64
import sys
from pathlib import Path

CANVAS_W, CANVAS_H = 1280, 720
SX, SY = 1.6, 1.2  # web port: frame (800x600) -> canvas (1280x720)
_VERBS = {"click": 2, "wait": 1, "shot": 1, "key": 1}


def frame_to_page(fx: float, fy: float, box: dict[str, float]) -> tuple[float, float]:
    """Map 800x600 frame coordinates to page coordinates of the canvas box."""
    cx = fx * SX * box["width"] / CANVAS_W
    cy = fy * SY * box["height"] / CANVAS_H
    return box["x"] + cx, box["y"] + cy


def parse_steps(text: str) -> list[tuple[str, list[str]]]:
    """Parse ``verb:arg[:arg],...``; every verb and arity is checked up front."""
    steps: list[tuple[str, list[str]]] = []
    for raw in text.split(","):
        raw = raw.strip()
        if not raw:
            continue
        verb, *args = raw.split(":")
        if verb not in _VERBS:
            raise ValueError(f"unknown step '{verb}' (known: {', '.join(sorted(_VERBS))})")
        if len(args) != _VERBS[verb]:
            raise ValueError(f"step '{raw}': '{verb}' takes {_VERBS[verb]} argument(s)")
        steps.append((verb, args))
    return steps


def run(url: str, out: Path, steps: list[tuple[str, list[str]]], headed: bool = False) -> list[dict]:
    from playwright.sync_api import sync_playwright

    out.mkdir(parents=True, exist_ok=True)
    log: list[dict] = []
    with sync_playwright() as pw:
        browser = pw.chromium.launch(headless=not headed)
        page = browser.new_page(viewport={"width": CANVAS_W, "height": CANVAS_H}, device_scale_factor=1)
        page.goto(url)
        page.wait_for_selector("canvas")
        page.wait_for_timeout(1500)
        for verb, args in steps:
            box = page.locator("canvas").first.bounding_box()
            if verb == "click":
                x, y = frame_to_page(float(args[0]), float(args[1]), box)
                page.mouse.click(x, y)
                log.append({"click": [float(args[0]), float(args[1])], "page": [round(x, 1), round(y, 1)]})
            elif verb == "wait":
                page.wait_for_timeout(int(args[0]))
            elif verb == "key":
                page.keyboard.press(args[0])
                log.append({"key": args[0]})
            elif verb == "shot":
                data_url = page.evaluate("() => document.querySelector('canvas').toDataURL('image/png')")
                path = out / f"{args[0]}.png"
                path.write_bytes(base64.b64decode(data_url.split(",", 1)[1]))
                log.append({"shot": str(path)})
        browser.close()
    return log


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--url", default="http://localhost:8093/index.html")
    ap.add_argument("--out", required=True)
    ap.add_argument("--steps", required=True)
    ap.add_argument("--headed", action="store_true", help="show the browser window")
    args = ap.parse_args(argv)
    for entry in run(args.url, Path(args.out), parse_steps(args.steps), args.headed):
        print(entry)
    return 0


if __name__ == "__main__":
    sys.exit(main())
