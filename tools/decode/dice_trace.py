"""Replay the dice effect draw routine (Yugi_Pc.exe 0x43aab0) in the emulator.

The earlier failure at 0x43adbd was an emulator setup bug, not a missing
runtime value: the draw is a thiscall with ONE stack argument (the renderer
`R`, same as coin_trace.py), and the blit stubs take 6/7 args because three
of them are still on the stack from the preceding pushes. This script mirrors
coin_trace.py's setup and writes tests/fixtures/dice-trace.json.
"""
import json, math, os, sys
sys.path.insert(0, os.path.dirname(__file__))
from emu import *

THIS = 0x10000000; TAB = 0x11000000; SPR = 0x12000000; SVT = 0x13000000; R = 0x14000000; RVT = 0x14100000
# Dice strips from dice.txt, verified against the shipped BMP widths.
# Exact order from the shipped dice.txt (read from the pack), not a guess.
DIMS = {0: (270, 46), 1: (288, 48), 2: (512, 39), 3: (152, 43), 4: (512, 39),
        5: (152, 43), 6: (41, 44), **{i: (32, 35) for i in range(7, 13)}}
FRAMES = {0: 6, 1: 6, 2: 16, 3: 4, 4: 16, 5: 4, **{i: 1 for i in range(6, 13)}}
NAMES = {0: "random", 1: "shadow", 2: "spin2453", 3: "shadow2", 4: "spin5621",
         5: "shadow2b", 6: "dci_sha", **{i: f"decide{i - 6}" for i in range(7, 13)}}


def make(n):
    e = Emu()
    for i in range(512):
        e.wd(0xa0f2c0 + 4 * i, round(math.cos(i * 2 * math.pi / 512) * 65536) & M32)
    # dice ctor 0x43dcf0: [3]=0x110, [4]=counter start, [5]=arg, [6..7]=position, [8]=sprite vtbl
    for off, v in ((0x0c, 0x110), (0x10, 0xffffff00), (0x14, n), (0x18, 525), (0x1c, 300),
                   (0x20, SPR), (0x28, TAB), (0x30, TAB)):
        e.wd(THIS + off, v)
    for i in range(16):
        e.wd(TAB + 8 * i, 1)
        e.wd(TAB + 8 * i + 4, FRAMES.get(i, 1))
        e.wd(SPR + 0x100 * i, SVT)
    e.wd(SVT + 0x38, 0x7f000001)
    for slot, addr in ((0x48, 0x7f000010), (0x4c, 0x7f000011), (0x94, 0x7f000012), (0xa0, 0x7f000013)):
        e.wd(RVT + slot, addr)
    e.wd(R, RVT)
    e.wd(THIS + 0xc0, 0x14200000)
    e.wd(0x14200000 + 0x94, 0x7f000014)

    def size(e, nm, a):
        idx = (e.r["ecx"] - SPR) // 0x100
        w, h = DIMS.get(idx, (40, 40))
        e.wd(a[0], w); e.wd(a[1], h)

    def blit(e, nm, a):
        blocks = {i: [s32(e.rd(v + 4 * j)) for j in range(6)] for i, v in enumerate(a) if 0x1ffff000 <= v < 0x20001000}
        e.log.append((nm, [s32(v) for v in a], blocks))

    e.stubs = {
        0x4081a0: ("spr", 1, lambda e, nm, a: e.r.__setitem__("eax", SPR + 0x100 * a[0])),
        0x583e10: ("snd", 0, lambda e, nm, a: e.log.append(("sound", [], {}))),
        0x48b730: ("begin", 1, lambda e, nm, a: None),
        0x7f000001: ("size", 2, size),
    }
    for k, (nm, na) in {0x7f000010: ("b48", 7), 0x7f000011: ("b4c", 6),
                        0x7f000012: ("c94", 6), 0x7f000013: ("ca0", 6),
                        0x7f000014: ("mask", 6)}.items():
        e.stubs[k] = (nm, na, blit)
    return e


def run(n=1, ticks=128, start=-256):
    e = make(n)
    out = []
    for t in range(ticks):
        e.wd(THIS + 0x10, (start + 8 * t) & M32)
        e.log = []
        e.r["esp"] = 0x20000000
        try:
            e.call(0x43aab0, [R], ecx=THIS)
        except Exception as ex:
            return out, f"tick {t}: {type(ex).__name__} {str(ex)[:60]}"
        ops = []
        for name, args, blocks in e.log:
            sp = NAMES.get((args[0] - SPR) // 0x100) if args and 0 <= args[0] - SPR < 0x1000 else None
            if name in ("b48", "b4c") and sp:
                blk = blocks.get(4 if name == "b48" else 3, [0] * 6)
                ops.append({"op": name, "sprite": sp, "args": args, "frame_block": blk[:3]})
            elif name == "sound":
                ops.append({"op": "sound"})
        out.append(ops)
    return out, None


if __name__ == "__main__":
    cases = []
    for result in range(1, 7):
        # dice ctor 0x43dcf0: [this+0x14] is the face (1..6); verified by the
        # `decide{result}` sprite selected at the end of the replay.
        ticks, err = run(n=result)
        if err:
            print("FAILED", result, err)
            raise SystemExit(1)
        cases.append({"result": result, "ticks": ticks})
        print("result", result, "blits", sum(len(t) for t in ticks))
    out = os.path.join(os.path.dirname(__file__), "..", "..", "tests", "fixtures", "dice-trace.json")
    json.dump({"source": "Yugi_Pc.exe 0x43aab0 replayed by tools/decode/emu.py",
               "cases": cases}, open(out, "w"), separators=(",", ":"))
    print("wrote", os.path.normpath(out))
