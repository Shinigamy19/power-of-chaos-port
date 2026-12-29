"""Completa la biblioteca de un mod a partir de su instalacion original (Data.dat).

Un mod es una instalacion completa de Power of Chaos: su Data.dat trae el arbol de
escena prefijado con la letra propia (`m/` en Marik, `j/` en Joey). El port espera
esa biblioteca con la forma de un juego normal (`<juego>/...` + `common/...`), asi que
este script extrae el archivo, convierte las imagenes con la misma receta que
`pocx` usa para los tres originales y escribe solo los archivos que faltan: nada de
lo que ya funciona (base de cartas, inventario, imagen de duelo) se toca.

Uso:
    python tools/mod_import.py --data "<instalacion>/Data.dat" \
        --out "<PoC Data>/mods/<id>" --prefix m --game joey [--dry-run]

Requiere `pocx` (POC_TOOLS_DIR o un hermano del repositorio) y Pillow.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import tempfile
from collections import Counter
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO_ROOT / "android" / "tools"))

# `pocx` vive fuera de este repositorio (el reference); se busca donde ya lo busca
# el importador del launcher: POC_TOOLS_DIR, luego hermanos del proyecto.
def _pocx_tools_dir() -> Path | None:
    override = os.environ.get("POC_TOOLS_DIR", "")
    if override and (Path(override) / "pocx").is_dir():
        return Path(override)
    base = REPO_ROOT.parent
    for sibling in sorted(p for p in base.iterdir() if p.is_dir()):
        candidate = sibling / "tools"
        if (candidate / "pocx").is_dir():
            return candidate
    return None


def _load_pocx():
    tools = _pocx_tools_dir()
    if tools is None:
        raise SystemExit("no se encontro el paquete `pocx` (define POC_TOOLS_DIR)")
    sys.path.insert(0, str(tools))
    from pocx import __main__ as pocx_main  # noqa: E402

    return pocx_main


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", required=True, type=Path, help="Data.dat de la instalacion")
    parser.add_argument("--out", required=True, type=Path, help="carpeta de datos del mod")
    parser.add_argument("--prefix", required=True, help="letra del arbol dentro del Data.dat (m, j, ...)")
    parser.add_argument("--game", required=True, help="id de linaje del motor (yugi | kaiba | joey)")
    parser.add_argument("--dry-run", action="store_true", help="solo informa, no escribe")
    args = parser.parse_args(argv)

    if not args.data.is_file():
        raise SystemExit(f"no existe {args.data}")

    pocx = _load_pocx()
    from pocextract import dat  # noqa: E402

    prefix = args.prefix.strip("/")
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix="mod-import-") as scratch:
        report = dat.extract(args.data, scratch)
        if report.failed:
            print(f"AVISO: {len(report.failed)} entradas no se pudieron extraer", file=sys.stderr)

        stats: Counter = Counter()
        color_keys: dict = {}
        overrides = pocx._load_overrides()
        added: list[str] = []
        skipped = 0
        failed: list[str] = []

        root = Path(scratch)
        for path in sorted(p for p in root.rglob("*") if p.is_file()):
            name = path.relative_to(root).as_posix()
            if name.lower().endswith(pocx.SKIP_SUFFIXES):
                stats["skip_suffix"] += 1
                continue
            if name.startswith(pocx.SHARED_DIRS):
                dest = out / "common" / name.replace("bin#/", "bin/")
            elif name.startswith(prefix + "/"):
                dest = out / args.game / name[len(prefix) + 1:]
            else:
                stats["outside"] += 1
                continue

            # El destino real no es siempre `dest`: _convert convierte imagenes a .png
            # y los .ydc a .json. Sin esto se reescribiria la biblioteca existente.
            lower = name.lower()
            if lower.endswith((".bmp", ".yga")):
                target = dest.with_suffix(".png")
            elif lower.endswith(".ydc"):
                target = dest.with_suffix(".json")
            else:
                target = dest
            # Solo lo que falta: la biblioteca existente ya esta verificada.
            if target.exists():
                skipped += 1
                continue
            if args.dry_run:
                added.append(target.relative_to(out).as_posix())
                continue
            try:
                pocx._convert(name, path.read_bytes(), out, dest, stats, color_keys, overrides)
                added.append(target.relative_to(out).as_posix())
            except Exception as exc:  # un archivo raro no frena la importacion completa
                failed.append(f"{name}: {exc}")

        # Los layouts se regeneran solo donde falta el .layout.json (los ya escritos
        # corresponden a los mismos .txt).
        layouts = 0
        if not args.dry_run:
            game_dir = out / args.game
            for txt in sorted(game_dir.rglob("*.txt")) if game_dir.is_dir() else []:
                if txt.parent.name == "file":
                    continue
                layout_path = txt.with_suffix(".layout.json")
                if layout_path.exists():
                    continue
                try:
                    layout = pocx.load_layout(txt, out)
                    layout_path.write_text(
                        json.dumps(pocx.layout_to_dict(layout), ensure_ascii=False, indent=1),
                        encoding="utf-8",
                    )
                    layouts += 1
                except Exception as exc:
                    failed.append(f"{txt.name}: {exc}")

        if not args.dry_run and color_keys:
            keys_path = out / "color_keys.json"
            existing = {}
            if keys_path.exists():
                try:
                    existing = json.loads(keys_path.read_text(encoding="utf-8"))
                except Exception:
                    existing = {}
            existing.update(color_keys)
            keys_path.write_text(json.dumps(existing, indent=1), encoding="utf-8")

        mode = "dry-run: se escribirian" if args.dry_run else "escritos"
        print(f"{mode} {len(added)} archivos en {out}")
        print(f"ya existentes (sin tocar): {skipped}")
        print(f"layouts nuevos: {layouts}")
        print(f"fallos: {len(failed)}")
        for line in failed[:10]:
            print(f"  ! {line}")
        if args.dry_run:
            by_dir: Counter = Counter()
            for rel in added:
                parts = rel.split("/")
                by_dir["/".join(parts[:2])] += 1
            for key, count in sorted(by_dir.items()):
                print(f"  + {key}/ -> {count}")
            for rel in added[:10]:
                print(f"    {rel}")
        print(f"stats: {dict(stats)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
