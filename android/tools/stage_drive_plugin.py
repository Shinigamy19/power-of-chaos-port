"""Inserta el plugin de Drive en la plantilla de build de Android de Godot.

Uso (desde la raiz del repositorio):
    python android/tools/stage_drive_plugin.py

La plantilla se instala con Godot (Proyecto > Instalar plantilla de compilacion de Android)
en android/build. Este script es idempotente: copia PocDriveAuth.java, agrega la
dependencia de play-services-auth y registra el plugin en el AndroidManifest.
"""
from pathlib import Path
import shutil
import sys

ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / "android" / "build"
PLUGIN = ROOT / "android" / "drive-plugin"
PACKAGE = Path("com/shinigamy19/poc/drive")
JAVA = PACKAGE / "PocDriveAuth.java"
DEPENDENCY = 'implementation "com.google.android.gms:play-services-auth:22.0.0"'
META = ('        <meta-data android:name="org.godotengine.plugin.v2.PocDriveAuth"\n'
        '            android:value="com.shinigamy19.poc.drive.PocDriveAuth" />\n\n')


def patch(path: Path, anchor: str, addition: str, marker: str) -> None:
    """Agrega `addition` despues de `anchor` una sola vez (marcador ya presente = nada)."""
    text = path.read_text(encoding="utf-8")
    if marker in text:
        return
    if text.count(anchor) != 1:
        raise SystemExit(f"{path}: se esperaba un solo {anchor!r}")
    path.write_text(text.replace(anchor, anchor + addition, 1), encoding="utf-8", newline="\n")


def insert_before(path: Path, anchor: str, addition: str, marker: str) -> None:
    """Agrega `addition` antes de `anchor` una sola vez (marcador ya presente = nada)."""
    text = path.read_text(encoding="utf-8")
    if marker in text:
        return
    if text.count(anchor) != 1:
        raise SystemExit(f"{path}: se esperaba un solo {anchor!r}")
    path.write_text(text.replace(anchor, addition + anchor, 1), encoding="utf-8", newline="\n")


def main() -> int:
    if not (BUILD / "build.gradle").is_file():
        print(f"Falta la plantilla de Android en {BUILD}: instalala desde Godot "
              "(Proyecto > Instalar plantilla de compilacion de Android).")
        return 1
    target = BUILD / "src/main/java" / JAVA
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(PLUGIN / "src/main/java" / JAVA, target)
    patch(BUILD / "build.gradle", "\ndependencies {", "\n    " + DEPENDENCY, DEPENDENCY)
    insert_before(BUILD / "src/main/AndroidManifest.xml", "    </application>", META, "PocDriveAuth")
    print("Plugin de Drive listo en", BUILD)
    return 0


if __name__ == "__main__":
    sys.exit(main())
