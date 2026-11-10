"""Spawn the original game under frida and dump its GDI frames.

This is the runtime instrument: it injects ``gdi_hook.js`` into the shipped
executable, lets the game run, and reports the frames the hook wrote. The
frames are the composed surface the player actually saw, before any encoder,
which is the ground truth a parity port needs.

The game is spawned suspended, the script is loaded, then it resumes - so no
blit is missed between launch and injection.

Usage::

    python -m parity.gdi_capture --sandbox <game dir> --out <capture dir> --seconds 12
    python -m parity.gdi_capture --sandbox "<...>\\Yugi The Destiny" --frames 30

Requires frida (``pip install frida``) and writes only inside ``--out``.
"""

from __future__ import annotations

import argparse
import json
import sys
import time
from pathlib import Path

HOOK = Path(__file__).with_name("gdi_hook.js")


def run(sandbox: str | Path, out: str | Path, seconds: float, max_frames: int,
        min_pixels: int, keep_running: bool = False) -> dict:
    import frida

    sandbox = Path(sandbox)
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    exe = sandbox / "Yugi_Pc.exe"
    if not exe.is_file():
        raise SystemExit(f"Yugi_Pc.exe not found under {sandbox}")

    script_src = HOOK.read_text(encoding="utf-8")
    device = frida.get_local_device()
    pid = device.spawn([str(exe)], cwd=str(sandbox))

    report: dict = {
        "pid": pid,
        "out": str(out),
        "frames": 0,
        "errors": [],
        "ready": False,
        "detail": [],
    }
    session = device.attach(pid)
    script = session.create_script(script_src)

    def on_message(message, data):
        if message.get("type") == "error":
            report["errors"].append(message.get("description") or message.get("stack") or "error")
            return
        payload = message.get("payload") or {}
        kind = payload.get("type")
        if kind == "ready":
            report["ready"] = True
        elif kind == "frame":
            report["frames"] += 1
            report["detail"].append(payload)
        elif kind == "error":
            report["errors"].append(payload.get("message", "hook error"))

    script.on("message", on_message)
    script.load()
    # The script is inert until `start`, so nothing is missed between load and
    # resume while the options are still being handed over.
    script.exports_sync.configure({
        "out": out.as_posix(),
        "minPixels": min_pixels,
        "maxFrames": max_frames,
    })
    script.exports_sync.start()
    device.resume(pid)

    deadline = time.time() + seconds
    try:
        while time.time() < deadline:
            time.sleep(0.25)
            if report["frames"] >= max_frames:
                break
    finally:
        if not keep_running:
            try:
                device.kill(pid)
            except Exception:  # noqa: BLE001 - already gone is fine
                pass
    report["files"] = sorted(p.name for p in out.glob("*.bgra"))
    sidecar = out / "capture.json"
    sidecar.write_text(
        json.dumps({
            "exe": str(exe),
            "sha256": _sha256(exe),
            "pid": pid,
            "frames": report["frames"],
            "errors": report["errors"],
            "detail": report["detail"],
        }, indent=2),
        encoding="utf-8",
    )
    report["sidecar"] = str(sidecar)
    return report


def _sha256(path: Path) -> str:
    import hashlib

    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--sandbox", required=True, help="directory holding Yugi_Pc.exe")
    ap.add_argument("--out", required=True, help="capture output directory")
    ap.add_argument("--seconds", type=float, default=12.0)
    ap.add_argument("--frames", type=int, default=60)
    ap.add_argument("--min-pixels", type=int, default=20000)
    ap.add_argument("--keep-running", action="store_true")
    args = ap.parse_args(argv)

    report = run(args.sandbox, args.out, args.seconds, args.frames,
                 args.min_pixels, args.keep_running)
    print(f"pid      : {report['pid']}")
    print(f"hook     : {'ready' if report['ready'] else 'NOT READY'}")
    print(f"frames   : {report['frames']} written to {report['out']}")
    for name in report["files"][:12]:
        print(f"  {name}")
    if len(report["files"]) > 12:
        print(f"  ... {len(report['files']) - 12} more")
    for err in report["errors"][:5]:
        print(f"error    : {err}")
    return 0 if report["frames"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
