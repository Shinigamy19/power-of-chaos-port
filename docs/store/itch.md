# itch.io listing

Page copy, upload commands and asset checklist for publishing the project on itch.io. Nothing has been
uploaded; the maintainer publishes with their own account.

Butler reference (checked on 2026-12-15): https://itch.io/docs/butler/pushing.html

## Page setup

| Field | Value |
| --- | --- |
| Project kind | Games |
| Title | Power of Chaos - Unofficial Godot Port |
| Classification | Game |
| Release status | In development (the current build is an alpha) |
| Pricing | Free |
| Download platforms | Windows, Linux, Android |
| Genre | Card game / strategy (adjust to the closest itch genres) |
| Tags | `yugioh`, `fan-game`, `godot`, `card-game`, `trading-card-game`, `duel`, `windows`, `linux`, `android`, `unofficial` |

## Short description (tagline)

> An unofficial fan port of the Power of Chaos trilogy to Godot. Bring your own copies of the games.

## Full description

```text
An unofficial fan port of the Yu-Gi-Oh! Power of Chaos trilogy (Yugi the Destiny, Kaiba the Revenge and
Joey the Passion) to Godot, for Windows, Linux and Android.

This is not a remake with new content: it brings the original duel engine and presentation to Godot and
reads the resources of your own copies of the games at runtime. No game data is distributed with it. No
card artwork, voices, music, text or executables. You need your own copies of the games to play.

WHAT YOU GET

- One launcher for the three games, each with its own theme.
- Duels with the original rules and presentation, plus the deck editor, card list, replays and options.
- LAN duels between two instances over ENet, with UDP session discovery, from any of the three games.
- Display settings: aspect, FPS cap, simulation speed and fast play.
- A localized interface in seven languages (some translations are still in progress).
- Optional overlays: every screen can use your own art placed in the local data folder.
- Optional Google Drive sync for saves and replays.
- Mouse and keyboard on desktop, touch controls on Android.

WHAT YOU NEED BEFORE PLAYING

1. Your own copies of the Power of Chaos games, converted to a local resource folder (PoC Data).
2. Download a build of this port.
3. On Windows/Linux: unpack it, run it, and point the launcher at your converted PoC Data folder.
4. On Android: install the APK (arm64 devices) and import a content pack (.pck) built from your
   converted resources from the launcher. Settings and saves stay in the app storage.

No original game files are included, and none will ever be hosted here.

FEATURES IN DETAIL

- Duel engine with the original rules and presentation.
- Deck editor, card list, replays and options.
- LAN duels between two instances.
- Localized interface, with an optional improved Spanish card text pack.
- Optional Google Drive sync.

BUILDS

- Windows: PowerOfChaos.exe
- Linux: PowerOfChaos.x86_64
- Android: PowerOfChaos-Android.apk (arm64)

LICENSE

MIT. Copyright (c) 2026 Shinigamy19. Source code and releases:
https://github.com/Shinigamy19/power-of-chaos-port

LEGAL

Unofficial fan project, not affiliated with or endorsed by Konami. Yu-Gi-Oh! and Power of Chaos are
trademarks of their respective owners. You must own the games to use this port.
```

Adjust the last sentence of "WHAT YOU NEED" to match what the released Windows/Linux build actually does
on first run: verify by running the build once and describing the exact prompt.

## Butler upload commands

Prerequisites: install butler (https://itch.io/docs/butler/installing.html), run `butler login`, and create
the itch project first. Replace `<itch-user>/<itch-game>` with the slug shown in the project URL
(`https://<itch-user>.itch.io/<itch-game>`). All commands below push version `0.1.0-alpha.93`.

```bash
# Authenticate once.
butler login

# Windows build (PowerOfChaos.exe, or the folder that contains it).
butler push dist/windows/ <itch-user>/<itch-game>:windows --userversion 0.1.0-alpha.93

# Linux build (PowerOfChaos.x86_64, or the folder that contains it).
butler push dist/linux/ <itch-user>/<itch-game>:linux --userversion 0.1.0-alpha.93

# Android build (the signed arm64 APK).
butler push dist/android/ <itch-user>/<itch-game>:android --userversion 0.1.0-alpha.93
```

Notes (verified in the butler docs):

- Channel names are meaningful: a channel containing `windows` is tagged as a Windows build, `linux` as
  Linux, and `android` as an Android application.
- `--userversion` records the project version shown to players; without it itch.io assigns an increasing
  integer.
- `butler push` accepts a directory, a `.zip`, or a single file. A single-file push works and direct
  downloads receive the file as-is:
  `butler push PowerOfChaos-Android.apk <itch-user>/<itch-game>:android --userversion 0.1.0-alpha.93`
- Preview what would change before uploading:
  `butler push-preview <path> <itch-user>/<itch-game>:<channel>`
- Push the final build folder, not the project checkout: `.godot/`, tests and docs must not be uploaded.

## Images the maintainer must supply

These cannot be generated from the repository:

- **Cover image**: shown in the itch grid and on the project page. itch's editor shows the required size;
  630x500 is the commonly used one (unverified as a hard requirement).
- **Screenshots**: at least 3, from the actual running game: launcher, duel, deck editor or card list.
  The game viewport is 800x600 (4:3), so native 4:3 captures are fine.
- **Optional**: a short gameplay video or GIF for the page body.

The app icon source is `assets/icons/launcher.svg`; export it to PNG if itch asks for a raster icon.

## Riesgos

- **Unofficial fan project / Konami IP.** Not affiliated with or endorsed by Konami. Publishing builds
  raises the project's visibility and a takedown request is possible. Keep "unofficial" in the title and
  first line, include the legal notice, and never imply affiliation.
- **No game data.** Never attach original game assets to an itch build, a screenshot or an update. If a
  screenshot shows copyrighted card art from a user-supplied copy, blur or replace it.
- **Android on itch.** The APK is arm64 only and is a plain download; do not describe it as an installable
  app through the itch app unless that is verified.
