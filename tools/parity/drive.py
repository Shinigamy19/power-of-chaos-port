"""Interactive driver: spawn the original under the GDI hook, then script clicks.

Actions are given as ``--action 5:click:400:300`` (seconds:verb:args) and
``--action 8:snap``; a snapshot copies the hook's ``latest.bgra`` into
``t<seconds>.bgra`` so the host has a timeline of what the player saw.

Usage::

    python drive.py --out <dir> --seconds 30 --action 12:click:400:300 --action 14:snap
"""

from __future__ import annotations

import argparse
import os
import shutil
import sys
import time
from pathlib import Path

import frida

HOOK = Path(__file__).with_name("gdi_hook.js")
EXE = r"Yugi_Pc.exe"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--sandbox", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--seconds", type=float, default=30.0)
    ap.add_argument("--action", action="append", default=[])
    ap.add_argument("--keep", action="store_true")
    ap.add_argument("--min-pixels", type=int, default=20000,
                    help="smallest blit (w*h) the hook dumps; lower it to catch animation frames")
    args = ap.parse_args()

    sandbox = Path(args.sandbox)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    actions = []
    for raw in args.action:
        parts = raw.split(":")
        actions.append((float(parts[0]), parts[1], parts[2:]))
    actions.sort(key=lambda a: a[0])

    dev = frida.get_local_device()
    pid = dev.spawn([str(sandbox / EXE), "-win"], cwd=str(sandbox))
    session = dev.attach(pid)
    script = session.create_script(HOOK.read_text(encoding="utf-8"))
    events = []

    def on_msg(m, d):
        if m.get("type") == "error":
            events.append({"error": m.get("description")})
        else:
            p = m.get("payload")
            if isinstance(p, dict) and p.get("type") == "frame":
                print(f"frame {p.get('index')}: {p.get('width')}x{p.get('height')}"
                      f" at ({p.get('x')},{p.get('y')}) -> {p.get('file')}")
            events.append(p)

    script.on("message", on_msg)
    script.load()
    script.exports_sync.configure({
        "out": out.as_posix(),
        "minPixels": args.min_pixels,
        "maxFrames": 400,
        "latest": True,
    })
    script.exports_sync.start()
    dev.resume(pid)

    started = time.time()
    ai = 0
    latest = out / "latest.bgra"
    try:
        while time.time() - started < args.seconds:
            el = time.time() - started
            while ai < len(actions) and actions[ai][0] <= el:
                at, verb, rest = actions[ai]
                ai += 1
                if verb == "click":
                    res = script.exports_sync.click(int(rest[0]), int(rest[1]))
                    tries = 0
                    while isinstance(res, dict) and not res.get("foreground") and tries < 4:
                        time.sleep(1.0)
                        res = script.exports_sync.click(int(rest[0]), int(rest[1]))
                        tries += 1
                    print(f"[{at:5.1f}] click({rest[0]},{rest[1]}) -> {res}")
                elif verb == "snap":
                    if latest.is_file():
                        dst = out / f"t{int(at):03d}.bgra"
                        shutil.copy2(latest, dst)
                        meta = latest.stat().st_size
                        print(f"[{at:5.1f}] snap -> {dst.name} ({meta} B)")
                elif verb == "focus":
                    print(f"[{at:5.1f}] focus -> {script.exports_sync.focus()}")
                elif verb == "key":
                    vk = int(rest[0], 0)
                    print(f"[{at:5.1f}] key({vk}) -> {script.exports_sync.key(vk)}")
                elif verb == "wait":
                    target = int(rest[0])
                    t0 = time.time()
                    while True:
                        st = script.exports_sync.status()
                        if st.get("frames", 0) >= target or time.time() - t0 > 20:
                            break
                        time.sleep(0.2)
                    print(f"[{at:5.1f}] wait frames>={target} -> {st}")
                elif verb == "postmove":
                    print(f"[{at:5.1f}] postmove({rest[0]},{rest[1]}) -> {script.exports_sync.postmove(int(rest[0]), int(rest[1]))}")
                elif verb == "press":
                    print(f"[{at:5.1f}] press({rest[0]},{rest[1]},{rest[2]}) -> {script.exports_sync.press(int(rest[0]), int(rest[1]), int(rest[2]))}")
                elif verb == "rclick":
                    print(f"[{at:5.1f}] rclick({rest[0]},{rest[1]}) -> {script.exports_sync.rclick(int(rest[0]), int(rest[1]))}")
                elif verb == "dclick":
                    print(f"[{at:5.1f}] dclick({rest[0]},{rest[1]}) -> {script.exports_sync.dclick(int(rest[0]), int(rest[1]))}")
                elif verb == "modclick":
                    print(f"[{at:5.1f}] modclick({rest[0]},{rest[1]},vk={rest[2]}) -> {script.exports_sync.modclick(int(rest[0]), int(rest[1]), int(rest[2], 0))}")
                elif verb == "iprobe":
                    print(f"[{at:5.1f}] iprobe -> {script.exports_sync.probe_input()}")
                elif verb == "listhook":
                    print(f"[{at:5.1f}] listhook -> {script.exports_sync.hook_list()}")
                elif verb == "listhits":
                    print(f"[{at:5.1f}] listhits -> {script.exports_sync.list_hits()}")
                elif verb == "hookclick":
                    print(f"[{at:5.1f}] hookclick -> {script.exports_sync.hook_click()}")
                elif verb == "clickhits":
                    print(f"[{at:5.1f}] clickhits -> {script.exports_sync.click_hits()}")
                elif verb == "clickclear":
                    print(f"[{at:5.1f}] clickclear -> {script.exports_sync.click_clear()}")
                elif verb == "peek":
                    print(f"[{at:5.1f}] peek({rest[0]},{rest[1]}) -> {script.exports_sync.peek(int(rest[0], 0), int(rest[1], 0))}")
                elif verb == "peekptr":
                    print(f"[{at:5.1f}] peekptr({rest[0]},{rest[1]}) -> {script.exports_sync.peek_ptr(int(rest[0], 0), int(rest[1], 0))}")
                elif verb == "iclear":
                    print(f"[{at:5.1f}] iclear -> {script.exports_sync.input_clear()}")
                elif verb == "ihits":
                    print(f"[{at:5.1f}] ihits -> {script.exports_sync.input_hits()}")
                elif verb == "drag":
                    hold = int(rest[4]) if len(rest) > 4 else 400
                    print(f"[{at:5.1f}] drag({rest[0]},{rest[1]},{rest[2]},{rest[3]},hold={hold}) -> {script.exports_sync.drag(int(rest[0]), int(rest[1]), int(rest[2]), int(rest[3]), hold)}")
                elif verb == "wheel":
                    print(f"[{at:5.1f}] wheel({rest[0]},{rest[1]},{rest[2]}) -> {script.exports_sync.wheel(int(rest[0]), int(rest[1]), int(rest[2]))}")
                elif verb == "shot":
                    name = rest[0] if rest else f"shot{int(at):03d}"
                    path = (out / f"{name}.bgra").as_posix()
                    info = script.exports_sync.shot(path)
                    print(f"[{at:5.1f}] shot -> {info}")
            time.sleep(0.2)
        print("frames:", script.exports_sync.status())
    finally:
        if not args.keep:
            try:
                dev.kill(pid)
            except Exception:  # noqa: BLE001
                pass
    errs = [e for e in events if isinstance(e, dict) and "error" in e]
    for e in errs[:6]:
        print("err:", e["error"])
    # frida keeps a non-daemon reactor thread alive after a kept session, which
    # made scripted runs hang past their deadline. Tear the session down and
    # leave the game running when --keep was requested.
    try:
        script.unload()
    except Exception:  # noqa: BLE001
        pass
    try:
        session.detach()
    except Exception:  # noqa: BLE001
        pass
    sys.stdout.flush()
    os._exit(0)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
