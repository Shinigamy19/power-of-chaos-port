"""Golden-capture rig for the port.

Saves a named screenshot from the connected device into a per-game corpus,
next to a JSON sidecar with the provenance needed to trust it later (device,
resolution, density, branch, commit, timestamp).

This exists because the previous workflow shelled ``adb exec-out`` through
PowerShell redirection, which corrupts binary output. Here the device stream
is captured as bytes by Python and written with ``write_bytes``, so the PNG
is byte-exact.

Usage::

    python -m parity.capture --game yugi --name deck_center
    python -m parity.capture --game yugi --name deck_center --note "after add/remove fix"
    python -m parity.capture --list
"""

from __future__ import annotations

import datetime as _dt
import json
import subprocess
import sys
from pathlib import Path

from parity.probe import find_adb

REPO_ROOT = Path(__file__).resolve().parents[3]
CORPUS = REPO_ROOT / "power-of-chaos-android" / "parity"


def _adb(serial: str | None, *args: str) -> bytes:
    exe = find_adb()
    if not exe:
        raise SystemExit("adb not found: set ANDROID_HOME or install platform-tools")
    cmd = [exe]
    if serial:
        cmd += ["-s", serial]
    cmd.extend(args)
    return subprocess.run(cmd, capture_output=True, check=True).stdout


def _shell(serial: str | None, *args: str) -> str:
    return _adb(serial, "shell", *args).decode("utf-8", "replace").strip()


def _git(*args: str) -> str:
    try:
        return subprocess.run(
            ["git", *args], cwd=REPO_ROOT, capture_output=True, check=True, text=True
        ).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return ""


def capture(game: str, name: str, note: str = "", serial: str | None = None) -> Path:
    """Grab one screenshot plus its sidecar and return the PNG path."""
    size = _shell(serial, "wm", "size")
    density = _shell(serial, "wm", "density")
    png = _adb(serial, "exec-out", "screencap", "-p")

    out_dir = CORPUS / game
    out_dir.mkdir(parents=True, exist_ok=True)
    target = out_dir / f"{name}.png"
    target.write_bytes(png)

    meta = {
        "game": game,
        "name": name,
        "note": note,
        "file": target.name,
        "bytes": len(png),
        "captured_at": _dt.datetime.now().isoformat(timespec="seconds"),
        "device_size": size,
        "device_density": density,
        "serial": serial or "default",
        "branch": _git("rev-parse", "--abbrev-ref", "HEAD"),
        "commit": _git("rev-parse", "--short", "HEAD"),
        "dirty": bool(_git("status", "--porcelain")),
    }
    target.with_suffix(".json").write_text(
        json.dumps(meta, indent=2) + "\n", encoding="utf-8"
    )
    return target


def list_captures(game: str | None = None) -> int:
    root = CORPUS / game if game else CORPUS
    if not root.exists():
        print(f"no captures under {root}")
        return 0
    rows = sorted(root.rglob("*.png"))
    for png in rows:
        meta_path = png.with_suffix(".json")
        meta = json.loads(meta_path.read_text(encoding="utf-8")) if meta_path.exists() else {}
        note = f"  {meta['note']}" if meta.get("note") else ""
        print(f"{png.relative_to(CORPUS)}  {png.stat().st_size:>8} B{note}")
    print(f"{len(rows)} capture(s) under {root}")
    return 0


def main(argv: list[str] | None = None) -> int:
    argv = list(sys.argv[1:] if argv is None else argv)
    args: dict[str, str] = {}
    if "--list" in argv:
        game = None
        if "--game" in argv:
            game = argv[argv.index("--game") + 1]
        return list_captures(game)
    i = 0
    while i < len(argv):
        key = argv[i]
        if key.startswith("--") and i + 1 < len(argv):
            args[key[2:]] = argv[i + 1]
            i += 2
        else:
            i += 1
    game = args.get("game")
    name = args.get("name")
    if not game or not name:
        print("usage: python -m parity.capture --game <g> --name <n> [--note text] [--serial s]")
        return 2
    target = capture(game, name, args.get("note", ""), args.get("serial"))
    print(f"saved {target}  ({target.stat().st_size} B)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
