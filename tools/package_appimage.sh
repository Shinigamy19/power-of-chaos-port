#!/usr/bin/env bash
# Arma el AppImage de Linux. Solo corre en Linux (appimagetool es un binario ELF):
# en este equipo se usa por WSL2 o en el paso de CI.
# Uso: tools/package_appimage.sh [ruta a appimagetool]
#   APPIMAGE_EXTRACT_AND_RUN=1 evita FUSE al ejecutar appimagetool.
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION="$(grep '^config/version' project.godot | cut -d'"' -f2)"
TOOL="${1:-appimagetool}"
BIN="${POWER_OF_CHAOS_BIN:-artifacts/PowerOfChaos.x86_64}"
if [ ! -f "$BIN" ]; then
	echo "falta $BIN: exportá el preset Linux primero" >&2
	exit 1
fi

APPDIR="$(mktemp -d)/AppDir"
mkdir -p "$APPDIR"
cp "$BIN" "$APPDIR/PowerOfChaos.x86_64"
cp linux/AppRun linux/PowerOfChaos.desktop linux/power-of-chaos.png "$APPDIR/"
cp linux/power-of-chaos.png "$APPDIR/.DirIcon"
chmod +x "$APPDIR/AppRun" "$APPDIR/PowerOfChaos.x86_64"

ARCH=x86_64 VERSION="$VERSION" "$TOOL" "$APPDIR" "artifacts/PowerOfChaos-${VERSION}-x86_64.AppImage"
echo "listo: artifacts/PowerOfChaos-${VERSION}-x86_64.AppImage"
