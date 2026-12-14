"""Replays the coin effect draw routine (Yugi_Pc.exe 0x43afb0) and writes tests/fixtures/coin-trace.json.

Usage: python tools/decode/coin_trace.py
The fixture is what src/coin-fx.ts and the Android CoinFxModel are tested against.
"""
import json, math, os, sys
sys.path.insert(0, os.path.dirname(__file__))
from emu import *

THIS = 0x10000000; TAB = 0x11000000; SPR = 0x12000000; SVT = 0x13000000; R = 0x14000000; RVT = 0x14100000
DIMS = {0: (560, 40), 1: (168, 42), 2: (64, 64), 3: (40, 40), 4: (69, 40), 5: (56, 14)}
FRAMES = {0: 14, 1: 4, 5: 4}
NAMES = {0: "rot", 1: "sha", 2: "rip", 3: "mask", 4: "ref", 5: "kir"}


def make(x, y, n, mask, res):
    e = Emu()
    for i in range(512):
        e.wd(0xa0f2c0 + 4 * i, round(math.cos(i * 2 * math.pi / 512) * 65536) & M32)
    for off, v in ((0x14, n), (0x18, mask), (0x1c, res), (0x20, x), (0x24, y), (0x30, TAB)):
        e.wd(THIS + off, v)
    for i in range(8):
        e.wd(TAB + 8 * i + 4, FRAMES.get(i, 1))
        e.wd(SPR + 0x100 * i, SVT)
    e.wd(SVT + 0x38, 0x7f000001)
    for slot, addr in ((0x48, 0x7f000010), (0x4c, 0x7f000011), (0x94, 0x7f000012), (0xa0, 0x7f000013)):
        e.wd(RVT + slot, addr)
    e.wd(R, RVT)
    e.wd(THIS + 0xc0, 0x14200000)
    e.wd(0x14200000 + 0x94, 0x7f000014)

    def size(e, n, a):
        w, h = DIMS[(e.r["ecx"] - SPR) // 0x100]
        e.wd(a[0], w); e.wd(a[1], h)

    def blit(e, n, a):
        blocks = {i: [s32(e.rd(v + 4 * j)) for j in range(6)] for i, v in enumerate(a) if 0x1ffff000 <= v < 0x20001000}
        e.log.append((n, [s32(v) for v in a], blocks))

    e.stubs = {
        0x4081a0: ("spr", 1, lambda e, n, a: e.r.__setitem__("eax", SPR + 0x100 * a[0])),
        0x583e10: ("snd", 0, lambda e, n, a: e.log.append(("sound", [], {}))),
        0x48b730: ("begin", 1, lambda e, n, a: None),
        0x49c770: ("ref", 6, lambda e, n, a: e.log.append(("ref_make", [s32(v) for v in a], {}))),
        0x7f000001: ("size", 2, size),
    }
    for k, (n, na) in {0x7f000010: ("b48", 7), 0x7f000011: ("b4c", 6), 0x7f000012: ("c94", 6), 0x7f000013: ("ca0", 6), 0x7f000014: ("mask", 6)}.items():
        e.stubs[k] = (n, na, blit)
    return e


def ops_of(log):
    out, ofs = [], 0
    for n, a, b in log:
        sp = NAMES.get((a[0] - SPR) // 0x100) if a and 0 <= a[0] - SPR < 0x1000 else None
        if n == "ref_make":
            ofs = a[1]
        elif n == "ca0":
            out.append({"sprite": "glint", "x": a[1], "y": a[2], "w": 40, "h": 40, "frame": ofs, "alpha": 1})
        elif n in ("b48", "b4c") and sp:
            blk = b.get(4 if n == "b48" else 3)
            if sp == "rip":
                w = b[5][0]
                out.append({"sprite": sp, "x": a[1], "y": a[2], "w": w, "h": w, "frame": 0, "alpha": a[3] / 256})
                continue
            fw = {"rot": 40, "sha": 42, "kir": 14}[sp]
            w = b[4][0] if (n == "b4c" and sp == "rot") else fw
            out.append({"sprite": sp, "x": a[1], "y": a[2], "w": w, "h": w, "frame": blk[0] // fw,
                        "alpha": a[3] / 256 if n == "b48" else 1})
    return out


def run(x, y, faces, res):
    n = len(faces)
    e = make(x, y, n, sum(int(f) << k for k, f in enumerate(faces)), res)
    ticks = []
    for t in range(16 * (n + 5)):
        e.wd(THIS + 0x10, -128 + 8 * t); e.log = []; e.r["esp"] = 0x20000000
        e.call(0x43afb0, [R], ecx=THIS)
        ticks.append(ops_of(e.log))
    return ticks


if __name__ == "__main__":
    cases = []
    for (x, y, faces, res) in [(525, 460, [1], 1), (525, 460, [0], 1), (525, 460, [0], 0), (525, 460, [1], 0), (300, 100, [1], 1), (770, 140, [0], 0),
                               (770, 140, [1, 0, 1], 1), (300, 460, [0, 0, 1], 0)]:
        cases.append({"from": [x, y], "to": [525, 300], "faces": [bool(f) for f in faces], "calledHeads": bool(res), "ticks": run(x, y, faces, res)})
    out = os.path.join(os.path.dirname(__file__), "..", "..", "tests", "fixtures", "coin-trace.json")
    json.dump({"source": "Yugi_Pc.exe 0x43afb0 replayed by tools/decode/emu.py", "cases": cases}, open(out, "w"), separators=(",", ":"))
    print("wrote", os.path.normpath(out), sum(len(t) for c in cases for t in c["ticks"]), "blits")
