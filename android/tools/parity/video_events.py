"""Turn a screen recording of the original game into a timeline of visual events.

Why: reading a video frame by frame costs a lot of tokens and is not repeatable.
This tool finds WHEN something happens and WHERE on the 800x600 game frame, so only
one key frame per event needs a human (or model) look. The timeline is plain text
and goes into `odd/analysis/animations.md`; the key frames stay outside the repo
(they are Konami art).

Usage::

    python -m parity.video_events E:/Port/a.mp4 [more.mp4 ...] --out <scratch>/events
    python -m parity.video_events E:/Port --out <scratch>/events --md events.md

Per video it writes `<name>.json` (events) and `<name>/e###_<t>.png` (key frames),
and with --md one Markdown table per video.

How events are found: the recording is cropped to the game window (cropdetect),
decoded at --fps as a small gray image, and compared with the previous sample. A
sample is "active" when the mean absolute difference passes --threshold; nearby
active samples (closer than --gap seconds) merge into one event. Every event lists
the cells of a COLSxROWS grid (default 4x4, column letter + row number, A1 = top
left) that changed, so "the top strip changed" reads as `A1-D1`.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

import numpy as np

SAMPLE_W, SAMPLE_H = 200, 150  # 4:3, like the game frame


def run(cmd: list[str]) -> subprocess.CompletedProcess:
    return subprocess.run(cmd, capture_output=True)


def detect_crop(video: Path, probe_at: float = 4.0) -> str:
    """The game window inside the recording, as ffmpeg `crop=w:h:x:y` (last cropdetect hit)."""
    out = run(
        ["ffmpeg", "-hide_banner", "-ss", str(probe_at), "-i", str(video), "-t", "3",
         "-vf", "cropdetect=24:2:0", "-f", "null", "-"]
    ).stderr.decode("utf-8", "replace")
    hits = re.findall(r"crop=(\d+:\d+:\d+:\d+)", out)
    return "crop=" + hits[-1] if hits else ""


def decode(video: Path, crop: str, fps: float) -> np.ndarray:
    vf = ",".join(p for p in [crop, f"scale={SAMPLE_W}:{SAMPLE_H}", "format=gray", f"fps={fps}"] if p)
    proc = run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-i", str(video), "-vf", vf,
                "-f", "rawvideo", "-pix_fmt", "gray", "-"])
    raw = np.frombuffer(proc.stdout, dtype=np.uint8)
    frames = raw.size // (SAMPLE_W * SAMPLE_H)
    return raw[: frames * SAMPLE_W * SAMPLE_H].reshape(frames, SAMPLE_H, SAMPLE_W)


def cell_name(col: int, row: int) -> str:
    return f"{chr(ord('A') + col)}{row + 1}"


def cells_label(cells: list[str]) -> str:
    return "-".join(cells) if len(cells) <= 6 else f"{cells[0]}..{cells[-1]} ({len(cells)} cells)"


def find_events(frames: np.ndarray, fps: float, threshold: float, gap: float,
                cols: int, rows: int, cell_threshold: float) -> list[dict]:
    if len(frames) < 2:
        return []
    f = frames.astype(np.int16)
    diff = np.abs(f[1:] - f[:-1])  # (n-1, H, W)
    score = diff.mean(axis=(1, 2))
    active = score > threshold
    events: list[dict] = []
    start = None
    last = None
    gap_samples = max(1, int(round(gap * fps)))
    for i, on in enumerate(active):
        if on:
            if start is None:
                start = i
            last = i
        elif start is not None and i - last > gap_samples:
            events.append({"a": start, "b": last})
            start = None
    if start is not None:
        events.append({"a": start, "b": last})
    ch, cw = SAMPLE_H // rows, SAMPLE_W // cols
    out = []
    for n, e in enumerate(events, 1):
        a, b = e["a"], e["b"]
        seg = diff[a : b + 1]
        peak = int(a + np.argmax(score[a : b + 1]))
        cells = []
        for r in range(rows):
            for c in range(cols):
                m = seg[:, r * ch : (r + 1) * ch, c * cw : (c + 1) * cw].mean()
                if m > cell_threshold:
                    cells.append(cell_name(c, r))
        out.append({
            "n": n,
            "start": round((a + 1) / fps, 2),
            "end": round((b + 2) / fps, 2),
            "duration": round((b - a + 1) / fps, 2),
            "peak_t": round((peak + 1) / fps, 2),
            "peak_score": round(float(score[peak]), 2),
            "cells": cells,
        })
    return out


def save_keyframes(video: Path, crop: str, events: list[dict], out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    for e in events:
        t = e["peak_t"]
        png = out_dir / f"e{e['n']:03d}_{t:07.2f}.png"
        vf = ",".join(p for p in [crop, "scale=480:-1"] if p)
        run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-ss", f"{t:.2f}", "-i", str(video),
             "-frames:v", "1", "-vf", vf, str(png)])
        e["frame"] = png.name


def markdown(name: str, duration: float, events: list[dict]) -> str:
    lines = [f"### {name} ({duration:.1f} s, {len(events)} events)", "",
             "| # | start | dur | peak | changed cells |", "| --- | --- | --- | --- | --- |"]
    for e in events:
        lines.append(f"| {e['n']} | {e['start']:.2f} | {e['duration']:.2f} | {e['peak_t']:.2f} "
                     f"({e['peak_score']}) | {cells_label(e['cells'])} |")
    return "\n".join(lines) + "\n"


def video_duration(video: Path) -> float:
    out = run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(video)])
    try:
        return float(out.stdout.decode().strip())
    except ValueError:
        return 0.0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("inputs", nargs="+", help="video files or folders of .mp4")
    ap.add_argument("--out", required=True, help="scratch folder for json + key frames (outside the repo)")
    ap.add_argument("--md", help="also write a Markdown index here")
    ap.add_argument("--fps", type=float, default=10.0)
    ap.add_argument("--threshold", type=float, default=1.2, help="mean abs diff (0-255) that marks activity")
    ap.add_argument("--gap", type=float, default=0.4, help="seconds of calm that end an event")
    ap.add_argument("--grid", default="4x4")
    ap.add_argument("--cell-threshold", type=float, default=2.0)
    ap.add_argument("--no-frames", action="store_true", help="skip key-frame extraction")
    args = ap.parse_args()

    cols, rows = (int(x) for x in args.grid.lower().split("x"))
    videos: list[Path] = []
    for item in args.inputs:
        p = Path(item)
        videos += sorted(p.glob("*.mp4")) if p.is_dir() else [p]
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    md_parts = []
    for video in videos:
        crop = detect_crop(video)
        frames = decode(video, crop, args.fps)
        events = find_events(frames, args.fps, args.threshold, args.gap, cols, rows, args.cell_threshold)
        if not args.no_frames:
            save_keyframes(video, crop, events, out / video.stem)
        duration = video_duration(video)
        (out / f"{video.stem}.json").write_text(
            json.dumps({"video": video.name, "crop": crop, "fps": args.fps, "duration": duration,
                        "events": events}, indent=1), encoding="utf-8")
        md_parts.append(markdown(video.stem, duration, events))
        print(f"{video.name}: {crop or 'no crop'} events={len(events)}", flush=True)
    if args.md:
        Path(args.md).write_text("\n".join(md_parts), encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
