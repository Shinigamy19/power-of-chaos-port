"""Map tutorial replay text ids to the original's Spanish DLG_Text strings.

Extracted from each game's Data.dat (bin#\\dlg_textspa.bin + dlg_indxspa.bin)
into C:\\Users\\erosd\\AppData\\Local\\Temp\\<game>_dlg_*_spa.bin. The replay
dispatcher FUN_0053aca0 case 0xed shows a string-table element by id (ref),
so each tutorial's `0xed` records identify which lines it teaches.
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
    if i < 0 or i + 1 >= len(offs):
        return None
    o, e = offs[i], offs[i + 1]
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
