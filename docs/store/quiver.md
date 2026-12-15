# Quiver Launcher catalog

Everything known about listing the project in the [Quiver Launcher](https://quiverlauncher.com) catalog.
Nothing has been submitted; the maintainer does that with their own account.

## What Quiver is

Quiver Launcher is a free launcher (the current v4 source is source-available under the Business Source
License 1.1, with older versions MIT) for finding, installing, updating and running community-built PC
ports, recompilations and recreations of classic games. It installs each project from that project's own
GitHub/GitLab releases, keeps it updated, and **never hosts game files**: for apps that support it, the
user provides their own copy of the game (a ROM or disc image) and Quiver places it where the app needs
it. Its catalog lives at https://quiverlauncher.com and the launcher is open source at
https://github.com/QuiverLauncher/quiver-launcher.

## Why this project fits

- It is a **PC recreation/fan project of a PC game**: an unofficial Godot port of the Power of Chaos
  trilogy.
- It has a **public GitHub repository** with **release binaries**: `PowerOfChaos.exe` (Windows),
  `PowerOfChaos.x86_64` (Linux) and `PowerOfChaos-Android.apk` (arm64).
- It **distributes no original game data**: no card artwork, voices, music, text or executables. Users
  supply their own copies of the games and import the converted data with the launcher.
- It is **MIT licensed** (`LICENSE`).

## How to get listed

Verified on 2026-12-15:

- The current submission route is **https://quiverlauncher.com/submit** (a web form; the earlier catalog repository is archived and its README redirects there).
- The catalog at quiverlauncher.com is community-curated; the site describes Quiver as "the community catalog".
- The `QuiverLauncher` GitHub organization has only the `quiver-launcher` repository, for the launcher itself.

**Any user can already add the repository manually.** Quiver can add any repository from GitHub as a provider (see its `docs/providers.md`), so a user can point it at https://github.com/Shinigamy19/power-of-chaos-port and install the releases without waiting for a catalog entry. A catalog entry only makes the project discoverable.

### Fields for the submit form

Following the catalog naming conventions published with the old catalog repository:

| Field | Value |
| --- | --- |
| `name` | `Power of Chaos` (game title only; no `(Port)` suffix) |
| `project` | `Shinigamy19` |
| `folderName` | `PowerOfChaos-Shinigamy19` |
| `repository` | `Shinigamy19/power-of-chaos-port` |
| `tags` | `recreation, pc, yugioh, card game` (type, console acronym, series; the `pc` acronym needs no long form) |

The form may ask for more (platform notes, description, screenshots); use the copy below.

## Ready-to-paste catalog copy

Suggested fields:

| Field | Value |
| --- | --- |
| Name | Power of Chaos |
| Project type | Recreation (Godot fan port) |
| Platform | PC: Windows, Linux; also an Android build |
| License | MIT |
| Repository | https://github.com/Shinigamy19/power-of-chaos-port |
| Developer | Shinigamy19 |

Short description:

> An unofficial Godot fan port of the Power of Chaos trilogy. You bring your own copy of the game and import it in the launcher.

Long description:

```text
Power of Chaos is an unofficial Godot fan port of the Yu-Gi-Oh! Power of Chaos trilogy (Yugi the Destiny,
Kaiba the Revenge and Joey the Passion). It brings the original duel engine and presentation to Godot and
reads the resources of your own copies of the games at runtime.

No original game data is distributed: no card artwork, voices, music, text or executables. You must own
the games to play.

After installing, convert your own copies of the games to a local PoC Data folder and import it in the
launcher. On Android, the launcher imports a content pack (.pck) once. Settings and saves stay in the app
storage.

Features: a launcher for the three games, duels with the original rules and presentation, deck editor,
card list, replays, LAN duels over ENet with UDP session discovery, display settings, optional overlay
art, optional Google Drive sync, and a localized interface in seven languages.

Available for Windows, Linux and Android (arm64). MIT licensed.
```

## The extra step for a Quiver user

Quiver's automatic game-file placement applies only to apps that support it. This project does not
auto-detect a ROM or disc image: after Quiver installs the app, the user opens it and **imports their own
converted game content in the launcher** (or imports a content pack on Android). The catalog description
above says this plainly so nobody expects a one-click playable install.

## Riesgos

- **Unofficial fan project / Konami IP.** Not affiliated with or endorsed by Konami. A catalog entry
  raises visibility and a takedown request is possible. Keep "unofficial" in the copy, include the legal
  notice, and never imply affiliation.
- **Curation is not guaranteed.** The catalog is community-curated and no public submission process was
  found, so the project may not be accepted or may take time.
- **No game data.** Never upload original game assets anywhere, including screenshots. Users provide
  their own copies.
