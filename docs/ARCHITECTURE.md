# Architecture

This document describes how this port is organized. It is written for people working on
the code, not for players; the README covers requirements and features.

## Layers

```
autoload/    global services (one instance, registered in project.godot)
core/        small shared helpers, no game state
engine/      the duel engine: game rules and the ported original routines
ui/          scenes and presentation: every screen the player sees
tests/       headless checks
```

### autoload (services)

- `Paths` - where content, saves and settings live (`PoC Data` on desktop, `user://` on
  Android), command-line values and content-pack mounting.
- `Assets` - loading converted resources, layouts and localized strings (`pick`).
- `Audio` - music, voices and sound effects with the original volumes.
- `CardDB` - the card table read from the converted resources.
- `SaveData` - saves, decks and options in the original save format.
- `LauncherSettings` - port preferences (aspect, FPS, simulation speed, fast play).
- `CloudSync` - optional Google Drive sync of saves and replays.
- `CardTranslations` - optional improved Spanish card text.
- `Game` - scene flow (launcher, title, duel, LAN), current game and duel mode.
- `PlatformInput` - mouse/touch differences between desktop and Android.
- `Lan` - ENet transport and UDP session discovery for LAN duels.
- `Debug` - development tools (command-line overrides, traces).

### engine (duel)

The engine reproduces the original executables' logic with the same memory layout
(`DuelMem`), so ported routines keep their original offsets and flags. Split by the
original executable they come from:

- `duel_port_a` .. `duel_port_n` and the per-game files (`duel_port_i` Kaiba,
  `duel_port_k` Joey rules where they differ): ported routines grouped by code region.
- `duel.gd` - the public engine surface: starting a duel, replay, network session,
  scenarios, and the accessors the scenes use.
- `duel_base.gd` - shared state: memory, command dispatch, the UI request contract.
- `joey/` - the native Joey engine chain (`JoeyEngine`), which owns its own memory model.

### ui (presentation)

- `boot/` - the entry scene that routes to the launcher, a title or a dev tool.
- `launcher/` - the game selector, content import, settings, Drive and Info dialogs.
- `title/` - each game's title screen with its original menu, plus the port's LAN plate.
- `duel/` - the duel scene and its presentation: visual effects, dialogs, lists, stats,
  phase panel, wait banner, result screen, replay viewer and tutorials.
- `lan/` - the LAN connection screen.
- `deck_editor/`, `card_list/` - the shared collection screens.

## The scene / engine boundary

Scenes describe engine state with named accessors on `Duel` instead of reading memory
addresses: `turn_player()`, `phase()`, `outcome()`, `session_lost()`, `turn_state()`,
`queue_count()`, `hand_count(p)`, `deck_count(p)`, `lp(p)`, `duel_flags()`,
`pointer_flags()`, `card_at(p, loc, i)`, `zone_index(p, z)`, `zone_flags(p, z)`,
`zone_link_count/target/kind(p, z, l)`, `zone_extra(p, z)` and `pump_network()`.

The rule for new code: a scene may call engine functions with a game meaning, but it does
not decode memory layout itself. When it needs a new piece of state, add an accessor to
`Duel` with its contract in a comment.

## The duel loop

The engine advances one step per native tick (`NativeClock`, 30 Hz), not per rendered
frame: `normal_duel._process` accumulates ticks and calls `Duel.frame()` for each one.
Presentation events are consumed between steps; while an animation is active the engine
input is held. The network session is advanced inside the same loop, and while a dialog
or list owns the screen the session still receives packets at 30 Hz.

## LAN duels

Two instances connect over ENet (host/guest) and discover sessions over UDP. The protocol
is mirrored: each side sees itself as player 0 and the rival as player 1, and the packets
exchange decisions (`0xf041` command, `0xf043` acknowledgement, `0xf051` window info,
`0xf002/0xf003` results...). The engine handles the exchange; the scene only shows the
wait banner and the connection screens.

`tests/lan_duel_test.gd` wires two engines through an in-memory transport and plays
complete mirrored duels, checking for stalls and desyncs.

## Data and content

The port ships no data from the original games. Converted resources, saves and settings
live in the user's storage directory (`PoC Data/resources`, `saves`, `content.cfg`); the
launcher imports them. Card tables, images, voices and music are read at runtime.

## Tests

Headless, one script per check:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`android_bundle_test.gd` and `android_engine_bundle_test.gd` check an exported Android
package: they expect the packaged data and a `-- --report=<path>` argument.

## Conventions

- Comments are Spanish; identifiers and user-facing strings are English (the UI is
  localized through `Assets.pick`).
- When a routine comes from the original executables, the comment cites the address
  (`0x53dbf0`) and what the original does, so the port can be compared against a trace.
- Ported routines keep the original's function names (`f53dbf0`) to make that comparison
  direct.
