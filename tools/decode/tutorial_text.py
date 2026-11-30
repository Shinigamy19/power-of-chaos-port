"""Map tutorial replay text ids to the original's Spanish DLG_Text strings.

Extracted from each game's Data.dat (bin#\\dlg_textspa.bin + dlg_indxspa.bin)
into C:\\Users\\erosd\\AppData\\Local\\Temp\\<game>_dlg_*_spa.bin. The replay
dispatcher FUN_0053aca0 case 0xed shows a string-table element by id (ref),
so each tutorial's `0xed` records identify which lines it teaches.

REFERENCE (odd/tasks/battle-phase-parity.md L43): Yugi tutorial2 ids
0x108b-0x108e are the damage-rule examples (ATK 1550 vs ATK 1200 -> 350 to
rival; vs face-up DEF 1500 -> destroy, no damage; vs DEF 2000 -> 450 to
SELF; vs ATK 1600 -> 50 to self + own monster destroyed). Kaiba tutorial1
0x10b8-0x10bb = Tribute-to-the-Doomed + Monster Reborn combo;
tutorial2 0x10bd-0x10be = Big Eye 170 + Pot of Greed deck-top;
tutorial3 0x10c2-0x10c4 = Axe of Despair 303 direct attack;
tutorial4 0x10c7-0x10cf = equip-move 1074 + Maha Vailo 492 (ATK 3050);
tutorial5 0x10d1-0x10d5 = Robbin' Goblin 1045 discard combo;
tutorial6 0x10d6-0x10da = Share the Pain 1059 + Witch 573.
"""
import struct
import sys
from pathlib import Path

TEMP = Path(r"C:\Users\erosd\AppData\Local\Temp")
REPLAYS = Path(__file__).resolve().parents[2] / "tools" / "observe" / "originals" / "replays"

# opcodes decoded from the replay dispatcher (see odd/tasks/battle-phase-parity.md L42)
TEXT_OP = 0xED
BUST_OP = 0xEB


def load_table(game):
    idx = (TEMP / f"{game}_dlg_indx_spa.bin").read_bytes()
    txt = (TEMP / f"{game}_dlg_text_spa.bin").read_bytes()
    n = len(idx) // 4
    offs = struct.unpack_from("<" + str(n) + "I", idx, 0)
    return offs, txt


def text_at(offs, txt, i):
    if i < 0 or i >= len(offs):
        return None
    o = offs[i]
    # The last row (Kaiba 0x10da) has no successor entry at all.
    e = offs[i + 1] if i + 1 < len(offs) else 0
    # Some rows have a ZERO sentinel as the next offset (e.g. Yugi 0x106f,
    # Kaiba 0x10bf). The string is still NUL-terminated at `o`, so scan there
    # instead of returning an empty line.
    if e <= o:
        e = txt.find(b"\x00", o)
        if e < 0:
            e = len(txt)
    return txt[o:e].split(b"\x00")[0].decode("cp1252", "replace").replace("<HR>", " | ").replace("<BR>", " ")


def replay_text_ids(path):
    data = path.read_bytes()
    # Record start detection mirrors replay_trace.py's header logic.
    start = 0xCA if struct.unpack_from("<I", data, 0xC6)[0] == 0x105 else 0xCC
    ids = []
    for pos in range(start, len(data) - 7, 8):
        code, ref, param, _ = struct.unpack_from("<4H", data, pos)
        if (code & 0xFFF) == TEXT_OP:
            ids.append((ref, param))
    return ids


def main():
    for p in sorted(REPLAYS.glob("*tutorial*.ydr")):
        game = "yugi" if not p.name.startswith(("kaiba", "joey")) else p.name.split("-")[0]
        offs, txt = load_table(game)
        ids = replay_text_ids(p)
        print(f"\n=== {p.name} ({len(ids)} text lines) ===")
        for ref, param in ids:
            line = text_at(offs, txt, ref)
            print(f"  id {ref:#06x} p{param}: {(line or '')[:140]}")


if __name__ == "__main__":
    main()
