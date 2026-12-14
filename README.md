# Power of Chaos - Godot port

Unofficial Godot port of the duel engine behind Yu-Gi-Oh! Power of Chaos: Yugi the Destiny,
Kaiba the Revenge and Joey the Passion, for desktop and Android.

This repository contains source code only. It distributes no data from the original games:
no card artwork, voices, music, text or executables. You need your own copies of the games to play.

## Requirements

- Godot 4.7 or newer (GL Compatibility renderer).
- Your own copies of the Power of Chaos games, converted to a local resource folder
  (`PoC Data`). The port reads those resources at runtime; they are never part of this repository.

## Running

1. Put the converted `PoC Data` folder next to this project, or point the launcher to it.
2. Open `project.godot` in Godot and run the project.
3. Pick a game whose resources are available.

On Android the resources come from a content pack (`.pck`) imported once in the launcher;
settings and saves live in the app storage.

## Features

- One launcher for the three games, each with its own theme.
- Duels with the original rules and presentation, deck editor, card list, collection,
  replays and options.
- LAN duels between two instances over ENet.
- Display settings: stretched, original 4:3 or decorative overlay, FPS cap, normal or 2x
  simulation speed, and optional fast play.
- Languages: Spanish, English, German, French, Italian and Japanese.
- Optional Google Drive sync for saves and replays.
- Android touch controls in Hold and Menu modes.

## Project layout

- `autoload/` - global services: paths, assets, audio, card database, save data, launcher
  settings, cloud sync, game flow, platform input, debug tools and LAN.
- `core/` - shared helpers (digit font, native font, dialog, theme, clock).
- `engine/` - the duel engine.
- `ui/` - launcher, title screens, duel scenes, LAN connection, deck editor, card list,
  settings and boot.
- `tests/` - headless tests.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the layers, the scene/engine boundary
and the LAN protocol.

## Tests

Run any test with Godot headless, for example:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
```

`lan_duel_test.gd` plays complete mirrored LAN duels between two in-process engines and
checks for stalls and desyncs; it needs the converted resources installed.

## Legal

Unofficial fan project, not affiliated with or endorsed by Konami. Yu-Gi-Oh! and Power of
Chaos are trademarks of their respective owners. No original game assets are included or
distributed from this repository: you must own the games to use this port.

## Version

0.1.0-alpha.80
