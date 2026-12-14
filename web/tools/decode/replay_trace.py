"""Decode the original's player-saved .ydr replays into a readable action timeline.

Format (REA 2026-11-29, Yugi_Pc.exe):
  0x00 magic 'YGR\0'; 0x04 version byte 1; 0x06 u16 class marker (0x1a or 0);
  0x08 u32 marker: 0x3e87c6c6 in 10 saved replays, 0x6ad99eac in the 3
       Conjuro/Exodia duels. NOT a content CRC - the value is identical across
       files with different decks/lengths; its meaning is UNDECODED.
  0x0c count (100 or 200); 0x10 per-file field; 0x18 deck1 (u16 count + 40 u16 ids);
  0x70 deck2 (u16 count + 40 u16 ids); then 8-byte records:
  (u16 action_code, u16 card_ref_or_0, u16 param, u16 extra).

The old note called the last field `u16 0`, but 187 records across the 13
saved replays carry a NON-ZERO `extra` (e.g. 0x31 BattleResult -> 0x100/0x104,
0x33 AttackDeclare -> 0x2, 0x43 LPChange -> 0x1). It is preserved as the 7th
timeline field; its per-verb meaning is still UNDECODED.

The replay consumer FUN_0053db50 feeds FUN_0053ac40 (queue stride 8) and
FUN_0053aca0 dispatches on (action_code & 0xfff). Bit 0x8000 is the SIDE flag:
  0x8000 clear = player 0, set = player 1.

Proven verb map (live switch 0x53aca0, animations.md:443,460-465):
  0x50 Draw  0x51 Standby 0x52 Main1 0x53 Battle 0x54 Main2 0x55 End
  0x6f NormalSummon  0xc4 SetMonster  0x33/0x34 AttackDeclare
  0x31 BattleResult  0x42/0x43 LPChange  0x91 PositionChange
  0xe6 CutIn  0x01 PerTurn  0x92/0xa8/0x14 UNDECODED
  0x0a/0x3d UNDECODED (card-move slot 0x53f850)
"""
import struct
import sys
from pathlib import Path

VERBS = {
    0x01: "PerTurn", 0x50: "Draw", 0x51: "Standby", 0x52: "Main1",
    0x53: "Battle", 0x54: "Main2", 0x55: "End", 0x6f: "Summon",
    0xc4: "SetMonster", 0x33: "AttackDeclare", 0x34: "AttackDeclare2",
    0x31: "BattleResult", 0x42: "LPChange", 0x43: "LPChange2",
    0x91: "PositionChange", 0xe6: "CutIn", 0x92: "StatusSet", 0xa8: "StatusSet",
    # 0x14 = duelstart.txt opening presentation (FUN_00405190)
    # 0x0a = chain.txt chain animation (FUN_004030b0 -> FUN_004156f0)
    # 0x3d = UNDECODED (absent from FUN_0053aca0's 203-case switch)
    0x14: "DuelStartFx", 0x0a: "Chain", 0x3d: "?3d",
    # REA 2026-11-30: jump table 0x53b0d8, 203 real cases. Names below are
    # either proven or partial (handler decompiled) - see odd/tasks/...
    # battle-phase-parity.md L62. `0xed` is PROVEN: ref indexes the dlg table
    # via FUN_00401080 and param selects a 9-row presentation table.
    0xed: "TutorialText", 0x61: "HandRefresh", 0x56: "CloseDialog",
    0x35: "SetZoneBit", 0x02: "TurnEndCleanup", 0x10: "DuelInit",
    0xf1: "WaitTicks", 0xf2: "PanelState", 0xf3: "WaitState",
    0xeb: "BustWait", 0x0b: "ChainAnim",
    # Proven no-op stubs (body only clears DAT_00a1572c bit 0x10 and returns).
    0x03: "NoOp", 0x30: "NoOp", 0xfa: "NoOp",
}


def decode(path):
    data = Path(path).read_bytes()
    assert data[:4] == b"YGR\0", "bad magic"
    d1n = struct.unpack_from("<H", data, 0x18)[0]
    d1 = list(struct.unpack_from(f"<{d1n}H", data, 0x1a))
    d2n = struct.unpack_from("<H", data, 0x70)[0]
    d2 = list(struct.unpack_from(f"<{d2n}H", data, 0x72))
    # Record start: 0xca for De Campo (count u32@0xc6), 0xcc for others (count u16@0xc8).
    start = 0xca if struct.unpack_from("<I", data, 0xc6)[0] == 0x105 else 0xcc
    count = (len(data) - start) // 8
    timeline = []
    for i in range(count):
        code, ref, param, extra = struct.unpack_from("<4H", data, start + i * 8)
        side = 1 if code & 0x8000 else 0
        verb = code & 0xfff
        name = VERBS.get(verb, f"?{verb:04x}")
        timeline.append((i, side, name, ref, param, code, extra))
    return d1, d2, timeline


def summary(path):
    d1, d2, tl = decode(path)
    print(f"=== {Path(path).name} ===")
    print(f"deck1 ({len(d1)}): {d1[:12]}...")
    print(f"deck2 ({len(d2)}): {d2[:12]}...")
    print(f"records: {len(tl)}")
    from collections import Counter
    c = Counter(v for _, _, v, _, _, _, _ in tl)
    print("verbs:", ", ".join(f"{k}={n}" for k, n in c.most_common()))
    # First 40 records with side
    print("first 40 actions:")
    for i, side, name, ref, param, code, extra in tl[:40]:
        ex = f" extra={extra:#06x}" if extra else ""
        print(f"  {i:4d} p{side} {name:14s} ref={ref:#06x} param={param:#06x} code={code:#06x}{ex}")
    # Acceptance probes
    finds = {
        "rival draw after deal": [(i, s) for i, s, v, _, _, _, _ in tl if v == "Draw" and s == 1],
        "attack declare": [(i, s) for i, s, v, _, _, _, _ in tl if v.startswith("Attack")],
        "set monster": [(i, s) for i, s, v, _, _, _, _ in tl if v == "SetMonster"],
        "normal summon": [(i, s) for i, s, v, _, _, _, _ in tl if v == "Summon"],
        "position change": [(i, s) for i, s, v, _, _, _, _ in tl if v == "PositionChange"],
        "LP change": [(i, s) for i, s, v, _, _, _, _ in tl if v.startswith("LPChange")],
        "cut-in": [(i, s) for i, s, v, _, _, _, _ in tl if v == "CutIn"],
    }
    print("probes:")
    for k, hits in finds.items():
        print(f"  {k}: {len(hits)} (first {hits[:5]})")
    return tl


if __name__ == "__main__":
    for p in sys.argv[1:]:
        summary(p)
