# Power of Chaos - Godot port

Languages: [Español](README.md) · **English** · [Deutsch](README.de.md) · [Français](README.fr.md) · [Italiano](README.it.md) · [日本語](README.ja.md) · [Português (Brasil)](README.pt.md)

Unofficial Godot port of the Yu-Gi-Oh! Power of Chaos trilogy (Yugi the Destiny, Kaiba the Revenge and Joey the Passion) for desktop and Android. It brings the original duel engine and presentation to Godot and reads the resources of your own copies of the games at runtime.

This repository distributes no data from the original games: no card artwork, voices, music, text or executables. You need your own copies of the games to play.

## What is in this repository

| Path | What it is |
| --- | --- |
| `.` (root) | The playable port: launcher, duel engine, LAN duels, deck editor, card list and headless tests. |
| `android/` | Native Android port: Kotlin app with a C++ core, built with Gradle. Its history starts on 2026-10-21. |
| `web/` | TypeScript browser port, in development. |
| `server/` | WebSocket room relay that pairs two clients. |
| `godot/` | An earlier Godot desktop project. |

The root is the playable project. The four folders are separate projects kept as reference and decoding evidence; each has its own build and toolchain (Gradle for `android/`, npm for `web/` and `server/`, and the Godot editor for `godot/`). You do not need them to play or develop the root port.

## Requirements

- Godot 4.7 or newer (GL Compatibility renderer).
- Your own copies of the Power of Chaos games, converted to a local resource folder (`PoC Data`). The port reads those resources at runtime; they are never part of this repository.

## Running

1. Put the converted `PoC Data` folder next to this project, or point the launcher to it.
2. Open `project.godot` in Godot and run the project.
3. Pick a game whose resources are available.

## Android export

The Android build ships the app, not the game data: the launcher imports a content pack (`.pck`) built from your converted resources once, and settings and saves live in the app storage. `export_presets.cfg` contains the Windows launcher and Android tablet presets.

## Features

- One launcher for the three games, each with its own theme.
- Duels with the original rules and presentation, plus the deck editor, card list, replays and options.
- LAN duels between two instances over ENet, with UDP session discovery; available from any of the three games.
- Display settings: aspect, FPS cap, simulation speed and fast play.
- Localized UI through `Assets.pick` in seven languages; some translations are still in progress. Optional improved Spanish card text.
- Optional overlays: every screen (duels, decks, card list, results, tutorial, LAN) can use your own art placed in the local data folder; the repository distributes none of those images.
- Optional Google Drive sync for saves and replays.
- Mouse on desktop and touch controls on Android.

## Project layout

- `autoload/` - global services registered in `project.godot`: paths, updates, assets, audio, card database, save data, launcher settings, cloud sync, card translations, game flow, platform input, debug and LAN.
- `core/` - small shared helpers with no game state.
- `engine/` - the duel engine: game rules and the ported original routines.
- `ui/` - every screen the player sees: boot, launcher, titles, duel, LAN, deck editor and card list.
- `tests/` - headless checks.

`docs/ARCHITECTURE.md` describes the layers, the scene/engine boundary and the LAN protocol.

## Tests

Headless, one script per check, for example:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`tests/duel_trace.gd` is the deterministic oracle: it plays a seeded duel with automatic answers and writes a fingerprint of engine memory every few frames. Run it before and after a refactor and diff the two traces; equal traces mean the change preserved exact behavior.

The Android bundle tests (`android_bundle_test.gd`, `android_engine_bundle_test.gd`) check an exported package and expect a `-- --report=<path>` argument.

## Next steps

- Bring the Joey mods (Marik and other characters).
- Open rooms for online play at a distance.
- Give the LAN mode its own visual style.

## License

MIT. Anyone can use, copy, modify and distribute this project as long as they keep the copyright notice. Copyright (c) 2026 Shinigamy19. The full text is in [LICENSE](LICENSE).

## Legal notice

Unofficial fan project, not affiliated with or endorsed by Konami. Yu-Gi-Oh! and Power of Chaos are trademarks of their respective owners. This repository distributes no original game data: no artwork, voices, music, text or executables. You must own the games to use this port.

## Version

0.1.0-alpha.100
