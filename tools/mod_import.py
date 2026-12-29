"""Completa la biblioteca de un mod a partir de su instalacion original (Data.dat).

Un mod es una instalacion completa de Power of Chaos: su Data.dat trae el arbol de
escena prefijado con la letra propia (`m/` en Marik, `j/` en Joey). El port espera
esa biblioteca con la forma de un juego normal (`<juego>/...` + `common/...`), asi que
este script extrae el archivo, convierte las imagenes con la misma receta que
`pocx` usa para los tres originales y escribe solo los archivos que faltan: nada de
lo que ya funciona (base de cartas, inventario, imagen de duelo) se toca.

Uso:
    python tools/mod_import.py --data "<instalacion>/Data.dat" \
        --out "<PoC Data>/mods/<id>" --prefix m --game joey \
        [--voice "<instalacion>/Voice.dat"] [--dry-run]

`--data` acepta el .dat o una carpeta ya extraida (se usa como raiz directamente,
sin extraer a un scratch). `--voice` acepta un Voice.dat (se exporta con la receta
del port: `spanish` -> `s`, igual que hace `pocx.export_voice`) o la carpeta de voz
ya extraida (se copia con esa misma normalizacion de idioma); en ambos casos escribe
`<out>/voice_manifest.json` con la forma del de Marik.

Requiere `pocx` (POC_TOOLS_DIR o un hermano del repositorio) y Pillow.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import struct
import sys
import tempfile
from collections import Counter
from contextlib import nullcontext
from pathlib import Path

from PIL.Image import DecompressionBombError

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
    parser.add_argument("--data", required=True, type=Path,
                        help="Data.dat de la instalacion, o la carpeta ya extraida")
    parser.add_argument("--out", required=True, type=Path, help="carpeta de datos del mod")
    parser.add_argument("--prefix", required=True, help="letra del arbol dentro del Data.dat (m, j, ...)")
    parser.add_argument("--game", required=True, help="id de linaje del motor (yugi | kaiba | joey)")
    parser.add_argument("--voice", type=Path,
                        help="Voice.dat de la instalacion, o la carpeta de voz ya extraida")
    parser.add_argument("--dry-run", action="store_true", help="solo informa, no escribe")
    args = parser.parse_args(argv)

    if not args.data.is_file() and not args.data.is_dir():
        raise SystemExit(f"no existe {args.data}")
    if args.voice is not None and not args.voice.is_file() and not args.voice.is_dir():
        raise SystemExit(f"no existe {args.voice}")

    pocx = _load_pocx()
    from pocextract import dat  # noqa: E402

    prefix = args.prefix.strip("/")
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)

    # Una carpeta ya extraida es la raiz directa; un .dat se extrae a un scratch temporal.
    scratch_ctx = (nullcontext(None) if args.data.is_dir()
                   else tempfile.TemporaryDirectory(prefix="mod-import-"))
    with scratch_ctx as scratch:
        if scratch is None:
            root = args.data
        else:
            report = dat.extract(args.data, scratch)
            if report.failed:
                print(f"AVISO: {len(report.failed)} entradas no se pudieron extraer", file=sys.stderr)
            root = Path(scratch)

        stats: Counter = Counter()
        color_keys: dict = {}
        overrides = pocx._load_overrides()
        added: list[str] = []
        skipped = 0
        failed: list[str] = []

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
            except DecompressionBombError:
                # Cabecera BMP con dimensiones absurdas (el payload puede estar bien,
                # pero sin las dimensiones reales no hay conversion fiel): se reporta
                # y se queda fuera; en runtime el asset lo sirve la biblioteca base.
                stats["skip_corrupt"] += 1
                print(f"AVISO: {name}: cabecera BMP con dimensiones absurdas, no convertido",
                      file=sys.stderr)
            except struct.error as exc:
                # Fuente con la estructura interna inconsistente (p. ej. un .ydc
                # truncado que declara mas cartas de las que trae): sin datos
                # completos no hay conversion fiel; el runtime usa la base.
                stats["skip_corrupt"] += 1
                print(f"AVISO: {name}: estructura inconsistente ({exc}), no convertido",
                      file=sys.stderr)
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

        # Voces: un Voice.dat se exporta con `pocx.export_voice` (spanish -> s); una
        # carpeta ya extraida se copia con esa misma normalizacion de idioma, para que
        # los archivos queden en <juego>/voice/<letra>/{internal,stream} como en Marik
        # (el runtime solo resuelve por la letra del idioma y la biblioteca base
        # tiene voz propia en "s", que si no gana sobre la del mod).
        voice_written = 0
        voice_existing = 0
        voice_failed = False
        if args.voice is not None:
            manifest_path = out / "voice_manifest.json"
            manifest: dict = {"format": 1, "games": {}}
            if manifest_path.exists():
                try:
                    loaded = json.loads(manifest_path.read_text(encoding="utf-8"))
                    if isinstance(loaded, dict) and isinstance(loaded.get("games"), dict):
                        manifest = loaded
                except Exception:
                    manifest = {"format": 1, "games": {}}
            if args.voice.is_file():
                if args.dry_run:
                    with pocx.Archive(args.voice) as archive:
                        voice_written = sum(1 for entry in archive.entries
                                            if entry.name.lower().endswith(".wav"))
                else:
                    try:
                        voice_written = pocx.export_voice(args.voice, out, args.game, manifest)
                    except Exception as exc:
                        voice_failed = True
                        failed.append(f"voz {args.voice.name}: {exc}")
            else:
                from pocx.voices import LANGUAGES  # spanish -> s, la receta de export_voice

                pack = manifest.setdefault("games", {}).setdefault(
                    args.game, {"languages": [], "sources": []})
                raw_files = pack.setdefault("raw_files", {})
                tree = hashlib.sha256()
                for path in sorted(p for p in args.voice.rglob("*") if p.is_file()):
                    if path.suffix.lower() != ".wav":
                        continue  # igual que export_voice: solo wavs
                    rel = "/".join(LANGUAGES.get(part.lower(), part)
                                   for part in path.relative_to(args.voice).parts)
                    dest = out / args.game / "voice" / rel
                    target = dest.relative_to(out).as_posix()
                    raw = path.read_bytes()
                    raw_hash = hashlib.sha256(raw).hexdigest()
                    tree.update(target.encode("utf-8"))
                    tree.update(b"\0" + raw_hash.encode("ascii") + b"\n")
                    if dest.exists():
                        if dest.read_bytes() != raw:
                            voice_failed = True
                            failed.append(f"voz {target}: distinto del ya importado")
                        else:
                            voice_existing += 1
                            raw_files[target] = raw_hash
                        continue
                    if args.dry_run:
                        voice_written += 1
                        continue
                    dest.parent.mkdir(parents=True, exist_ok=True)
                    dest.write_bytes(raw)
                    raw_files[target] = raw_hash
                    voice_written += 1
                languages = {key.split("/")[2] for key in raw_files
                             if len(key.split("/")) >= 4 and key.split("/")[1] == "voice"
                             and key.split("/")[2] in LANGUAGES.values()}
                if languages:
                    pack["languages"] = sorted(set(pack.get("languages", [])) | languages)
                    pack.setdefault("default", sorted(pack["languages"])[0])
                digest = tree.hexdigest()
                if digest not in pack.setdefault("sources", []):
                    pack["sources"].append(digest)
            if not args.dry_run and not voice_failed:
                manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")

        mode = "dry-run: se escribirian" if args.dry_run else "escritos"
        print(f"{mode} {len(added)} archivos en {out}")
        print(f"ya existentes (sin tocar): {skipped}")
        print(f"layouts nuevos: {layouts}")
        if args.voice is not None:
            voice_mode = "voz (dry-run): se importarian" if args.dry_run else "voz importada"
            print(f"{voice_mode}: {voice_written} escritas, {voice_existing} ya existentes")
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
