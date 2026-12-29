# Integrar los cambios nuevos del remake en el port

Objetivo: traer al port los cambios del reference (`Yu-Gi-Oh-Power-of-Chaos-Remake`)
que aun no tenemos, sin romper lo que ya funciona.
Reference: `origin/main 9b72946` = **0.1.0-beta.11**; local estaba en `6c63708` (alpha.58),
16 commits detras (ya hecho `git fetch`, el arbol sucio `game/project.godot` quedo intacto).
Nuestro arbol: `master` (`cc169cb`).
Estrategia: commits de unidad sobre `master`; **sin push ni release sin aprobacion**.
Tests: `& "C:\Program Files (x86)\Steam\steamapps\common\Godot Engine\godot.windows.opt.tools.64.exe" --headless --path . --script res://tests/<suite>.gd`
(gui-exe: juzgar por lo impreso, canalizar por `Out-String -Stream`).

Mapeo de rutas: `game/scenes/launcher/X` -> `ui/launcher/X`; `game/scenes/duel/X` ->
`ui/duel/X` o `engine/`; `game/scenes/title/X` -> `ui/title/X`.

## Specs

- **S1** — Peticion original del maintainer, verbatim: "Fijate si el remake tiene nuevos cambios
  y integralos a nuestro port."
- **S2** — El baseline no se puede establecer por historia: el commit `4528f7399d47e3c6bd20a3cc76606794047b63f6`
  del que salio nuestra copia `godot/` **no existe** en el reference. La comparacion es por
  caracteristica/simbolo, nunca por merge-base. (Evidencia: `git cat-file -t 4528f73…` falla en ambos repos.)
- **S3** — No integrar: `tools/pocx/**` (se resuelve afuera en `ui/launcher/content_setup.gd:466-479`),
  plumbing de release/publicacion (ya lo cubren `fastlane/`, `docs/RELEASING.md`, CI),
  ARMv7 (decision deliberada: `export_presets.cfg:32` `armeabi-v7a=false`),
  y el tema del launcher / arte de margen bundleado (politica deliberada en
  `odd/tasks/reference-gap-inventory.md:183,200`).
- **S4** — Ya presente con otro nombre, NO re-integrar: MLAA/alfa binaria
  (`ui/duel/keyed_edge.gdshader:2-3`, `autoload/assets.gd:215`), nivel 1 de Joey
  (`autoload/save_data.gd:529-531`), undo/redo del deck (`ui/deck_editor/deck_editor.gd:239-240,1618-1625`),
  sync unico + "Jugar sin conexion" (`ui/launcher/cloud_dialog.gd:52`, `CHANGELOG.md:152`),
  Drive 401/unlink (`autoload/cloud_sync.gd:503-518,715-738,1248`),
  fondos de duelo custom (`ui/launcher/resource_import_dialog.gd:26`, `ui/duel/duel_margins.gd:27`).
- **S5** — Cada unidad que se integre queda verificada con sus suites antes de pasar a la siguiente;
  si toca un helper compartido, la linea Risk nombra el item 3 y se lanza verificador independiente.

## Tasks

| ID | S# | Que | Ruta | Estado | Commit |
|----|----|-----|------|--------|--------|
| T1 | S1,S5 | beta.10 `c96801f` "Android launcher dialog touch fix" (`resource_import_dialog.gd`, `dialog_theme.gd`) — pisa de cerca nuestro propio arreglo de `_close_from_title`, va primero para no pisarnos | inline | pendiente | |
| T2 | S1,S5 | beta.4 `54ecbdb` ">30 FPS chain freeze and Android modal close" (`normal_duel.gd`, `duel_presentation.gd`) | inline | pendiente | |
| T3 | S1,S5 | alpha.60 `1546d21` "Match continuation after Card Swap/janken" — etiqueta/rama en `ui/launcher/continue_duel.gd`; el plumbing ya existe (`core/duel_checkpoint_store.gd:39`, `autoload/game.gd:332-339`) | inline | pendiente | |
| T4 | S1,S5 | beta.5 `bb6120a` sensor landscape en Android (`android/app/src/main/AndroidManifest.xml:21-77` hoy fijo en `landscape`) | inline | pendiente | |
| T5 | S1,S5 | beta.1 `185ffe1` fidelidad de efectos/dialogos/retratos/timing — los hunks pendientes ya estan listados en `odd/tasks/presentation-parity.md:38-100` | inline | pendiente | |
| T6 | S1,S5 | beta.11 `9b72946` Joey hand shuffle + beta.9/10 escalado HD de texturas (`9004fa9`, `7528b37`) | inline | pendiente | |
| T7 | S1 | Docs que faltan: `docs/PRIVACY.md`, `docs/LAUNCHER_SETTINGS.md`, `docs/CARD_TRANSLATIONS.md`, `docs/images/launcher-*.png` | inline | pendiente | |
| T8 | S1 | Tools que faltan: `tools/build_windows.py` (ref `9106438`) y `tools/tests/test_updater.py` (ref `080757d`) — verificar antes que apliquen a nuestro updater | inline | pendiente | |
| T9 | S1,S5 | **Feature grande**: packs de assets/HD custom en .zip con enable/disable, `texture_scale` 1-4x, import asincrona y "Export save" (ref `f86bfd8`, `d7fd48a`, `c96801f`, `9b72946`; archivos `game/core/asset_packs.gd` +341, `asset_packs_dialog.gd` +284, `launcher_style.gd` +454, `gold_text.gdshader` +33) — entra en `ui/launcher/`, `autoload/assets.gd`, `autoload/save_data.gd` | pendiente de decidir | pendiente | |
| T10 | S1 | Hunks sin verificar: alpha.59 `acdd80f` (Flute of Summoning Dragon), alpha.56 `3cd0ed8` (alineacion de cementerio + Cancel Android), alpha.57 (posiciones nativas de Options) | pendiente | pendiente | |

## Log

- **L1** (2026-12-26, verbatim): "Fijate si el remake tiene nuevos cambios y integralos a nuestro port."
- L2 — El clon local del reference estaba desactualizado (alpha.58, 2026-12-04) frente a GitHub
  (beta.11, 2026-12-23): 16 releases solo arriba. `git fetch origin` trajo `bb30f04..9b72946` y los tags
  `v0.1.0-beta.9/10/11`; el working tree quedo como estaba (`M game/project.godot`).
- L3 — Delta medido: `git diff --stat HEAD..origin/main` = 85 archivos, +3743/-1232. Se leyo con
  `git show origin/main:<ruta>` en vez de checkout para no pisar el arbol sucio del reference.
