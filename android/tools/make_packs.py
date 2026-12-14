"""Build one importable zip per installed game: python make_packs.py [--install DIR]."""

from __future__ import annotations

import argparse
import shutil
import tempfile
from pathlib import Path

from pocextract import packbuild

DEFAULT_INSTALL = r"C:\Program Files (x86)\Konami\Yu-Gi-Oh! Power of Chaos"
FOLDERS = {"yugi": "Yugi The Destiny", "kaiba": "Kaiba The Revenge", "joey": "Joey The Passion"}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--install", default=DEFAULT_INSTALL, help="folder that holds the games")
    parser.add_argument("--out", default="poc-packs", help="where to write the zips")
    args = parser.parse_args()
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    built = 0
    for game, folder in FOLDERS.items():
        source = Path(args.install) / folder
        if not (source / "Data.dat").is_file():
            print(f"{game}: not found in {source}, skipped")
            continue
        with tempfile.TemporaryDirectory() as scratch:
            pack = Path(scratch) / game
            voice = source / "Voice.dat"
            packbuild.build_pack(
                str(source / "Data.dat"), str(pack), game=game,
                voice=str(voice) if voice.is_file() else None,
            )
            if (source / "Deck.ydc").is_file():
                shutil.copyfile(source / "Deck.ydc", pack / "player.ydc")
            archive = shutil.make_archive(str(out / f"poc-{game}"), "zip", scratch, game)
        print(f"{game}: {archive}")
        built += 1
    return 0 if built else 1


if __name__ == "__main__":
    raise SystemExit(main())
