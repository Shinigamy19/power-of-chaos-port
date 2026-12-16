# Mod support: the community fan games on this port

Research task, read-only over code; no code was changed. Targets named by the
maintainer: **Marik the Darkness, Chaos Reborn, Yugi Millennium Destiny, The Ancient
Duel and Jaden the Fusion** - standalone fan games that ship their own executable and
data folder, built on Joey's/Yugi's engine with extra cards and characters.

## Summary

- The port cannot run a mod's executable. The duel engine is a GDScript
  reimplementation of routines ported from the three original binaries
  (`docs/ARCHITECTURE.md:38-52`); a mod's code changes simply are not in it.
- Realistic support means importing a mod's **data** into a variant slot bound to one
  of the three ported engine lineages and serving its own art, voices, decks and text
  on top. A data-only mod is feasible; a mod that changed engine code is only feasible
  if those changes are identified and ported one by one.
- The port is hard-wired to three ids in many small places, but most are string-keyed
  tables that can grow. The genuinely engine-bound parts are the duel image
  (`common/duel/<game>_image.bin`) and the per-game UI flow in `autoload/game.gd`.
- No copy of any of the five mods exists on this machine (section 2), so the first
  step has to be testable with the three originals (section 6).

---

## 1. How a mod maps onto the port

### 1.1 What a mod installation contains

A mod is a complete Power of Chaos installation: one executable (often renamed),
`Data.dat`, `Voice.dat`, `Region.dat`, and a data tree internally prefixed with the
base game's letter (`y/`, `k/` or `j/`). The engine lineage is therefore a property to
detect, not a given: a mod's exe may be Joey's engine with different tables, or a
patched Yugi exe.

### 1.2 Proposed variant descriptor

Every subsystem below currently keys off a game id string. The smallest model that
fits all of them is one descriptor per playable entry:

```
id          "marik"                     # save key, resources/<id>, inventory key
title       "Marik the Darkness"
base        "joey"                      # engine lineage: yugi | kaiba | joey
letter      "j"                         # prefix inside Data.dat
image       "common/duel/marik_image.bin" # optional; base image when tables match
pack_bit    8                           # card_pack bit for the mod's cards
usable_mask ...                         # which packs it can use in duels
theme       {accent, edge, top}          # launcher colours
music       "<id>/voice/stream/menu.wav"
art         title/list/bust/janken resource names
```

### 1.3 Import pipeline today

1. `ui/launcher/content_setup.gd` detects a folder per game (`GAME_FOLDER_TOKENS`,
   line 409) and calls `pocx.import_games` with one `--<game> <path>` argument per
   source (`ui/launcher/content_setup.gd:590-611`).
2. `pocx` (`C:\Users\erosd\OneDrive\Documentos\GitHub\Yu-Gi-Oh-Power-of-Chaos-Remake\tools\pocx`)
   unpacks the ISO, locates a coherent installation (`tools/pocx/import_games.py:91-139`),
   validates the executable against hard-coded engine-table hashes
   (`tools/pocx/executable.py:8-15,102-120`), extracts `Data.dat`/`Voice.dat` and
   writes `resources/<game>/...`, `common/...`, `inventory.json` and
   `voice_manifest.json` (`tools/pocx/__main__.py:115-181`).
3. The port mounts or reads that library (`autoload/paths.gd:39-50`), indexes it
   case-insensitively (`autoload/assets.gd:39-57`) and loads the duel image for the
   current game (`engine/core/duel.gd:22-44`).

### 1.4 Engine variant detection

Today there are exactly three lineages:

- **Yugi** and **Kaiba** share `engine/core/duel.gd` (DuelMem model) with different
  memory images: `common/duel/yugi_image.bin` and `common/duel/kaiba_image.bin`
  (`engine/core/duel.gd:10,31-35`; the local install records 86 KB for each).
- **Joey** has its own native chain under `engine/joey/` with `joey_image.bin`
  (`engine/joey/joey_base.gd:10`, `ui/duel/joey_presentation_adapter.gd:92`;
  the local install records 4.7 MB).
- `rules_game` is a plain string (`engine/core/duel_base.gd:24`) with five
  `"yugi"` and two `"kaiba"` comparisons in `engine/` and no `"joey"` ones.

Detection should happen at import: validate the mod's exe against the base profiles,
or scan for the known engine-table spans when addresses moved, then record
`base` + table-compatibility in `inventory.json`. The engine image is exported from the
mod's exe only when its tables match (`export_duel_image`, `tools/pocx/__main__.py:201-226`);
otherwise the base game's image is reused and the importer must say so.

### 1.5 Card data

`pocx` extracts `common/bin/card_{id,intid,prop,pack}.bin` and
`common/db/cards.json` (`engine/core/card_tables.gd:22-27`,
`autoload/card_db.gd:34-43`). Each card carries `internal_id` and a `pack` bitmask
(`tools/pocx/carddb.py:17-19,37-57`). The port maps pack bits to game ids in
`autoload/card_db.gd:22-23` and the collection is shared across games, keyed by
`internal_id` as a string (`autoload/save_data.gd:82-89`).

Consequences for a variant:

- It needs its own pack bit or an explicit alias to an existing one, plus a usable
  mask (`PACK_BITS`/`USABLE_BITS`, `autoload/card_db.gd:22-23`).
- Card ids must not collide with the base games or copies will be shared between the
  mod and the original in the same save.
- `pocx` builds `cards.json` from the **master** game only - the newest selected
  (`tools/pocx/__main__.py:124,158-166`). A mod whose cards differ must be the master
  of its import, or its extra cards are silently lost.

### 1.6 Voices

Voices are per game under `<game>/voice/<lang>/{internal,stream}/...`, resolved
generically through `voice_manifest.json` (`autoload/assets.gd:55-65,120-140`).
The manifest is keyed by game id (`tools/pocx/voices.py:12-50`), and `pocx` rejects a
Voice.dat entry whose first path component is not the game being imported
(`tools/pocx/voices.py:25`). A variant needs its own manifest key and either its own
Voice.dat entries or a deliberate merge into the base game's voice set.

### 1.7 Per-game assets

`Assets` itself is not per-game: it indexes whatever is under the data root. The
convention is the data tree. In the local converted copy (`PoC Data/resources`) each
`<game>/` holds `bust_up, deck_c, duel, file, janken, list, title, try, tutorial,
voice`, and `common/` holds shared `bin, card, cursor, db, duel, mini` plus
`audio_native.json`. The launcher probes `<game>/catalog.json` and
`<game>/duel/field/fie_normal.png` to decide a game has content
(`ui/launcher/launcher.gd:560-565`), and `TitleArt` hard-codes the title files per
game (`ui/title/title_art.gd:19-57`).

### 1.8 Save data

One portable save holds `collection`, `decks`, `stats`, `options`, each keyed by game
id (`autoload/save_data.gd:460-482`), plus a `native_system` block imported from the
original `system.dat`, whose offsets are shared by the three executables
(`core/system_dat.gd:185-203`). A variant built on a modded `system.dat` may not fit
those offsets; importing it blindly would corrupt stats and levels.

---

## 2. Local findings on this machine

Searched `C:\Users\erosd\OneDrive\Documentos\GitHub` and its parent `Documentos` by
folder/file name (`marik|millenn|jaden|reborn|ancient`), pruned of `.git`,
`node_modules`, `.godot`, caches and build folders, bounded depth 6, plus full
recursion of the likely data roots (`PoC Data`, `poc-remake-run`,
`Yu-Gi-Oh-Power-of-Chaos-Remake`, `waifusandtcg`).

- **No copy of any of the five mods was found.** No Marik, Millennium, Jaden or
  Ancient data folder or executable exists on this machine.
- The only name hits are original-game material: `reborn.wav/ogg` voice lines in
  `PoC Data/resources/{yugi,kaiba,joey}/voice/s/internal/` (and the same in
  `poc-remake-run`, `Rea-Projects/power-of-chaos-android` and
  `Rea-Projects/power-of-chaos-web`), and `web/tests/reborn-fx.test.ts`.
- The `pocx` importer source is available outside this repository at
  `C:\Users\erosd\OneDrive\Documentos\GitHub\Yu-Gi-Oh-Power-of-Chaos-Remake\tools\pocx`
  (the launcher finds it through `_tools_dir`, `ui/launcher/content_setup.gd:442-455`).
  Packaged copies exist as
  `C:\Users\erosd\OneDrive\Documentos\GitHub\PoC Data\tools\f5bb388cc1f6d4d2\pocx-import.exe`
  and `C:\Users\erosd\OneDrive\Documentos\GitHub\poc-remake-run\PoC Data\tools\a339b1f5cff1320b\pocx-import.exe`.
- Converted data for the three originals is installed at
  `C:\Users\erosd\OneDrive\Documentos\GitHub\PoC Data\resources`; its
  `inventory.json` lists only yugi/kaiba/joey and `common/duel/` holds the three
  image bins.

---

## 3. Code points that assume exactly three games

### 3.1 Identity and routing

| Code point | Assumption | To accept a variant |
|---|---|---|
| `autoload/game.gd:4` | `GAMES := ["yugi", "kaiba", "joey"]` is the whole world | Derive from one registry of descriptors; keep order for the launcher |
| `autoload/game.gd:6` | `TITLES` has exactly three entries | Move title into the descriptor |
| `autoload/game.gd:294` | `game in ["yugi", "kaiba"]` chooses the tutorial lesson scene | Declare per-variant "has native tutorial" / presentation lineage |
| `autoload/game.gd:304-309` | Tutorial branches: yugi, kaiba, else Joey replay | Route by lineage, not by id |
| `autoload/game.gd:346-347` | Joey has its own duel scene (`joey_native_normal.gd`), everyone else `normal_duel.gd` | Choose by lineage |
| `autoload/game.gd:366-369` | Joey's scene constructor takes one arg, the other two take `(game, options)` | Same lineage switch, documented per variant |
| `autoload/game.gd:418` | Bust-up scene: yugi own, else rival | Per-variant UI profile |
| `autoload/game.gd:423` | `{yugi, kaiba, joey}[game]` janken scene dictionary - unknown id errors | Fallback entry (Joey-style) or descriptor field |
| `autoload/game.gd:507-547` | Rival-deck choice: Kaiba and Joey have native branches, Yugi inline | Per-variant strategy |
| `autoload/game.gd:553` | `CardDB.PACK_BITS[game]` - unknown id errors | Pack bit in the descriptor |
| `autoload/game.gd:613` | Overlay key only for the three ids | Accept any id with an overlay folder |

### 3.2 Launcher

| Code point | Assumption | To accept a variant |
|---|---|---|
| `ui/launcher/launcher.gd:19-23` | `THEMES` has three palettes, indexed positionally | Palette in the descriptor; keep clamp as a fallback |
| `ui/launcher/launcher.gd:41-45` | `MUSIC` keyed by the three ids; `:379` indexes it directly | Descriptor field with a fallback |
| `ui/launcher/launcher.gd:169` | One plate per `Game.GAMES` entry | Grows automatically once the registry grows |
| `ui/launcher/launcher.gd:527,536-537` | Remember/restore the selected id via `Game.GAMES` | Same, but tolerate ids that disappeared |
| `ui/launcher/launcher.gd:660` | Kaiba's logo is the special case (`_selected_index == 1`) | Descriptor flag "logo overlays art" |
| `ui/launcher/launcher.gd:723` | Background from `TitleArt` per id | Add art entries per variant |
| `ui/launcher/content_setup.gd:100` | Import rows loop over `Game.GAMES` | Registry |
| `ui/launcher/content_setup.gd:276` | UI copy says "All-games folder"/"3 games" | Rephrase to "game folder" |
| `ui/launcher/content_setup.gd:409` | `GAME_FOLDER_TOKENS` only knows yugi/kaiba/joey/joy | Add tokens per variant; a mod named "Yugi Millennium Destiny" currently matches **yugi** and would then fail exe validation |
| `ui/launcher/content_setup.gd:413-437` | Detection fills `_sources[game]` and plate tooltips | Same with registry ids |
| `ui/launcher/content_setup.gd:472` | Kaiba's US update is wired to the Kaiba title | Per-variant update rule or drop |
| `ui/launcher/launcher_android.gd:23` | Availability = inventory has `Game.GAMES[index]` | Registry |
| `ui/launcher/info_dialog.gd:154-164` | Info lists the three pools | Registry |
| `ui/launcher/resource_import_dialog.gd:175,274-281,298` | Game picker has 3 entries + "all" | Registry |
| `ui/launcher/transfer.gd:7` | `GAMES` for pack transfer | Registry |
| `ui/boot/boot.gd:20-33` | `--start=` routes only known ids | Registry with a clean "unknown id" error |
| `ui/title/title_art.gd:19-57` | Hard-coded title/logo paths per id, `null` otherwise | Descriptor resource names |
| `ui/title/title_screen.gd:107-129` | Presentation branches (kaiba, joey, else yugi) | Lineage switch |
| `ui/title/title_screen.gd:247-248` | Palette from `THEMES` by `Game.GAMES.find` | Descriptor palette |
| `ui/title/title_options.gd:209-229` | Writes options to all three executables' slots | Decide which slots a variant shares |

### 3.3 Importer (`pocx`, outside this repo)

| Code point | Assumption | To accept a variant |
|---|---|---|
| `tools/pocx/__main__.py:27` | `GAMES = {"yugi": "y", "kaiba": "k", "joey": "j"}` | Add the variant's id/letter, or parameterize |
| `tools/pocx/__main__.py:121-124` | Sources are `src/<id>/app/Data.dat`; master = newest of the three | Variant source layout and master order |
| `tools/pocx/__main__.py:166` | Card pools per game id | Registry |
| `tools/pocx/__main__.py:201-226` | Per-game exe names/hashes and starter-table addresses | Variant profile (hashes only, never game bytes) |
| `tools/pocx/__main__.py:301,323` | `--game` choices are the three ids | Registry |
| `tools/pocx/import_games.py:76` | Titles dictionary of three | Registry |
| `tools/pocx/import_games.py:91-106` | Locate requires `<base>_pc.exe`, `voice.dat`, `region.dat`, `data.dat`/`data/` | Variant exe names or a content-based probe |
| `tools/pocx/import_games.py:109-131` | Ownership determined by `deck_{letter}.txt` inside Data.dat; otherwise "foreign owner" error | Variant letter/deck rule |
| `tools/pocx/import_games.py:135-138` | Exe must validate against base hashes, else `exe_incompatible` | Variant profile or explicit "unsupported exe" message |
| `tools/pocx/import_games.py:210-235` | Audio native tables at fixed per-game exe addresses | Variant table map or skip voices |
| `tools/pocx/import_games.py:430-437` | CLI only accepts `--yugi/--kaiba/--joey` and reimport choices | Add `--variant`/id list |
| `tools/pocx/executable.py:8-15,102-120` | Engine table hashes per game; mod exe rejected | Add accepted hashes or fall back to a "best match" report |
| `tools/pocx/systemdat.py:51-52` | `GAMES`/`EXE_GAME` for save import/export | Registry; a mod's system.dat offsets must be verified first |
| `tools/pocx/voices.py:25` | Voice entries must start with the game id being imported | Variant id or documented merge |

### 3.4 Duel engine

| Code point | Assumption | To accept a variant |
|---|---|---|
| `engine/core/duel.gd:22-27` | Unknown game id is rejected; Joey goes to the native adapter | Registry: lineage decides the implementation |
| `engine/core/duel.gd:10,31-35` | Image file yugi by default, kaiba special, fallbacks | Descriptor image, base fallback |
| `engine/joey/joey_base.gd:10` | Joey's own image file | Variant image |
| `engine/core/duel_base.gd:24` | `rules_game` defaults to yugi | Set from the descriptor |
| `engine/core/duel_port_a.gd:690`, `duel_cmds.gd:714`, `duel_port_d.gd:133`, `duel_port_f.gd:779,799,1398`, `duel_port_g.gd:828` | Rules branches on `rules_game == "yugi"/"kaiba"` | A variant must map to a lineage value these branches understand, or be reviewed one by one |
| `docs/ARCHITECTURE.md:44-46` | `duel_port_i` is Kaiba, `duel_port_k` Joey rules | Same lineage mapping |
| `ui/duel/joey_presentation_adapter.gd:92,102` | Joey adapter sets `rules_game = "joey"` | Lineage |

### 3.5 Content pack and Android

| Code point | Assumption | To accept a variant |
|---|---|---|
| `autoload/paths.gd:43-50` | Installed games come from `inventory.json`'s `games` dict | Grows automatically |
| `core/android_content_pack.gd:51` | Allowed file extensions (`json,bin,txt,png,webp,ogg,wav,ydr,ydc`) | Add mod-only formats if any |
| `core/android_content_pack.gd:55-56` | Requires `inventory.json` and `common/db/cards.json` | Same |
| `core/android_content_pack.gd:62-66` | Every inventory game must be one of the three | Registry check |
| `core/android_content_pack.gd:67-69` | Each game needs `duel/field/fie_normal.{webp,png}` | Variant must provide it |
| `core/android_content_pack.gd:72-74` | Joey needs `joey_image.bin`; yugi/kaiba accept either yugi or kaiba image | Map variant -> accepted engine files |

### 3.6 Saves, replays, cloud

| Code point | Assumption | To accept a variant |
|---|---|---|
| `autoload/save_data.gd:8` | `GAMES` of three | Registry |
| `autoload/save_data.gd:248-257,273-284` | Startup deck validation split yugi/kaiba vs joey | Lineage switch |
| `autoload/save_data.gd:336,462-467,498,516` | Per-game stats/decks/options initialization | Registry; old saves need migration defaults |
| `autoload/save_data.gd:524-531` | Joey level fix-up | Only for variants that share Joey's stats |
| `core/system_dat.gd:188-203` | Import/export loops over the three; Joey-specific offsets | Variant offset map per lineage |
| `core/duel_checkpoint_store.gd:36` | Checkpoint game must be one of three | Registry |
| `autoload/cloud_sync.gd:758,772` | Replay paths `replays/<game>/...` only for the three | Registry |

### 3.7 Legacy tree

The standalone older port under `godot/` (its own `project.godot`, "Power of Chaos
Godot Port") repeats the same constants: `godot/scenes/main.gd:18`,
`godot/scripts/info_dialog.gd:157`, `godot/autoload/cloud_sync.gd:581,595`. It is not
the runtime of this port but should be kept consistent or explicitly declared frozen.

---

## 4. What the maintainer must provide

For each mod to support, **from their own copy only**:

1. The mod installation (exe, `Data.dat`, `Voice.dat`, `Region.dat`) or an already
   unpacked folder with `data/` - the same input the launcher takes for the originals.
2. The mod's exact name, version and author, for the descriptor and the Info screen.
3. Which base game the mod was built on, if known (the probe in section 6 can decide).
4. Whether the mod expects its cards to share the collection with the base game or to
   be separate, and whether it changed rules/effects (this decides feasibility).
5. Optionally its `system.dat`/starter deck if the maintainer wants save import.

**Nothing of this goes into the repository.** The project ships no game data
(`docs/ARCHITECTURE.md:103-108`); the importer reads the user's files at runtime and the
repository may only hold metadata (ids, titles, engine-table hashes, offsets) - the
same policy `pocx` already follows ("Only hashes/addresses, never original game
bytes", `tools/pocx/executable.py:7`).

---

## 5. Minimal first step (testable without mod data)

**Recommendation: add a lineage probe to `pocx` and test it against the three
originals.**

Because the mods are not available here, the first question that must be answered
before any port change is: *does a mod share the engine tables of a ported lineage?*
A small `pocx` command that:

1. reads a candidate installation's exe (no execution, as `PE.read` already does);
2. matches its engine-table spans against the known profiles by content, not by fixed
   address (the tables can move);
3. prints a report: best-matching lineage, matching/mismatching spans, card-table
   sizes, and whether the duel image can be exported.

Acceptance without mod data: run it on the three original installations and require
yugi, kaiba and joey each to classify as themselves with all spans matching (the
current `validate`, `tools/pocx/executable.py:102-120`, is the oracle). The report is
also what the maintainer would paste here for each mod as soon as they have one.

Second step, once a mod is classified: introduce the descriptor registry in section
1.2 and make `Game.GAMES`, `Game.TITLES`, `SaveData.GAMES`, `CardDB.PACK_BITS`,
`GAME_FOLDER_TOKENS` and the Android whitelist derive from it. That step is also fully
testable without mod data: the existing headless suites must pass unchanged and one
new test asserts the registry is exactly the three legacy ids/titles in order, and
that an unknown id fails cleanly in `Game.open_janken`, `launcher._track_stream` and
`Duel.create` instead of erroring on a dictionary index.

---

## 6. Risks

1. **Unknown engine differences.** The port is tied to specific memory layouts, table
   addresses and flags of the three originals. A mod that changed code, table layout
   or card ids may be impossible to support without porting its changes - and its exe
   is not redistributable, so that porting can only be validated with the maintainer's
   own copy.
2. **Card ids and pack bits.** The collection is shared by internal id across games
   (`autoload/save_data.gd:82-89`) and pack bits are only three today
   (`autoload/card_db.gd:22-23`). Collisions silently share copies between a mod and
   an original; new bits must also be understood by `card_pack.bin` readers.
3. **Save compatibility.** `system.dat` offsets are shared by the three executables
   (`core/system_dat.gd:185-203`). A mod's save may have different offsets; importing
   it could corrupt stats/levels.
4. **Master-game extraction.** `pocx` builds `cards.json` from the newest selected
   game (`tools/pocx/__main__.py:124,158-166`); a mod imported alongside its base can
   lose its extra cards unless it is the master.
5. **Legal.** The mods are fan content of Konami IP, themselves derivative works;
   some may bundle Konami assets. The port must not distribute mod files or converted
   data, and support must stay import-from-user-copy only. Mod authors' own art and
   characters may carry separate licenses that should be credited.
6. **False positives in folder detection.** `GAME_FOLDER_TOKENS` uses substring
   matching (`ui/launcher/content_setup.gd:409-437`), so a mod named after a base game
   is detected as that game and then fails executable validation with a confusing
   error.
7. **Android pack validation** rejects any inventory game outside the three
   (`core/android_content_pack.gd:64-66`), so mods would need a new client-side
   registry before they can be packed.

---

## 7. Primera rebanada: registro de mods en el selector

- **Registro**: `content.cfg` del perfil portable (nunca `res://`), seccion `[mods]`,
  clave `entries`, un arreglo ordenado de `{"name": ..., "source": ...}`. El orden es
  el de instalacion; los helpers viven en `core/mods.gd` (`load_entries`,
  `save_entries`, `add_entry`, `remove_entry`).
- **Selector**: la placa `Mods` aparece junto a `Info` solo con mods registrados y pasa
  a decir `Base` mientras la lista de titulos muestra los mods (en su orden). Las
  placas de mods quedan deshabilitadas con el motivo: su motor no esta portado.
- **Importar mas recursos**: seccion de mods para elegir una carpeta (el nombre sale de
  la carpeta), listarla y quitarla.

### Marik the Darkness con datos reales

- Lineage: **Joey**. La primera tabla de motor de `Marik_Pc.exe` (0x5DA000, 69632
  bytes) coincide byte a byte con el perfil de Joey; la segunda (0x5EB000) y los
  recursos de memoria difieren, y el arbol de `Data.dat` usa prefijo `m/`.
- `pocx` tal cual lo rechaza: `locate` busca `Joey_Pc.exe` y `j/file/deck_j.txt`
  (Marik trae `m/file/deck_j.txt`), y `validate` falla en 0x5EB000.
- Conversion parcial en scratch (fuera del repositorio): usando el `Joey_Pc.exe`
  original como perfil de motor y un alias del mazo, se extrajeron 3978 PNG, 167 TXT,
  58 mazos, 125 WAV, 158 layouts y 4315 dialogos. La base de cartas no se pudo armar
  en esa conversion: `card_pack.bin` es mas corto que `card_id.bin` (ver la seccion
  de la base de cartas, ya resuelta).
- Reproduccion: **no** en esa conversion. El slot de variante y la lectura de la base
  de cartas ya estan resueltos (ver las secciones siguientes); falta convertir el mod
  completo (el importador rechaza su ejecutable) y mapear su arte.

### Slot de variante y ruteo (implementado)

- Una entrada del registro puede declarar `base` (linaje: `yugi | kaiba | joey`) y
  `data` (carpeta de datos **convertida** que lee el port). `core/mods.gd` las
  conserva al guardar y las descarta si son invalidas.
- `Mods.base_of(entry)`: gana la declaracion explicita; si falta, se detecta por el
  `inventory.json` de la carpeta convertida o por la letra del mazo del rival dentro
  de `Data.dat` (`m/file/deck_j.txt` en Marik conserva la `j` de Joey).
- `Mods.profile(entry)`: nombre, motor, carpeta de datos, si esta convertida, estado
  de la base de cartas y `playable` (motor + datos convertidos con el juego base
  instalado + base de cartas completa).
- `Mods.route(entry)`: `{game: <motor base>, data_dir: <carpeta del mod>}` solo si es
  jugable. `Mods.enter(entry)` cambia `Paths.data_dir` y reindexa `Assets`;
  `Mods.leave()` la devuelve al abrir de nuevo el selector.
- En el selector, una placa de mod jugable se habilita y `ENTRAR` abre el flujo de su
  motor base con la carpeta del mod; una placa bloqueada muestra en el tooltip el
  motor detectado y el motivo exacto. Las de los tres originales no cambian.
- Limite de esta rebanada: el guardado sigue siendo el del juego base (no hay id de
  guardado por variante), y el arte propio del mod bajo su nombre no se muestra
  todavia porque las pantallas del flujo base buscan `<base>/...`.

### Base de cartas de Marik: modelo de 16 bits (resuelto)

Con los datos reales (`Data.dat` de la instalacion del usuario, solo lectura):

- `bin#/card_id.bin` = 2230 B (1115 palabras u16) y `bin#/card_pack.bin` = 2229 B:
  falta el ultimo byte (el byte alto de la ultima carta).
- `card_id.bin` coincide con el maestro instalado en 2214 de 2230 bytes: solo
  difieren las ultimas 8 entradas; el conjunto de Marik es casi el mismo que el de
  los tres originales juntos.

**Modelo decodificado.** `CARD_Pack.bin` es UNA PALABRA DE 16 BITS por carta:

- el motor la lee entera, sin enmascarar: `FUN_004024e0` devuelve
  `*(u16 *)(tabla + indice * 2)`;
- el reparto por juego se decide aparte con una mascara ACUMULATIVA
  (`FUN_00540430`): `((1 << (juego + 1)) - 1)`, o sea juego 0 -> bit 0 (Yugi),
  juego 1 -> bits 0-1 (Kaiba), juego 2 -> bits 0-2 (Joey);
- el indice de juego es un global que en Marik vale **2** (Joey): el .data del
  ejecutable lo inicializa en 2;
- los bits 3..15 son ranuras para mas juegos de la familia que ese ejecutable nunca
  consulta. No se truncan: se conservan tal cual.

Valores de Marik (1114 palabras): `0xffff` x486, `0x7fff` x210, `0xfff3` x209,
`0x7ff3` x184, `0x00f3` x7, `0x7f00` x5, `0xff00` x5, `0x00ff` x4, `0x0000` x3 y
`0x7f7f` x1 (la entrada 0, centinela). Con la mascara del motor (0x7) entran 1100
de las 1114 cartas; las 13 restantes son los 3 tokens (`0x0000`) y 10 entradas de
arte alternativo (id+2000, `card_max` 0) cuya mascara solo tiene el byte alto.

**Relleno de la tabla corta.** El motor lee la palabra completa aunque el archivo
termine en el byte bajo: el byte que falta vale 0. La ultima carta es
`Slime Token` (id 0x783) y en los originales tambien tiene pack 0, asi que el
relleno en 0 reproduce el dato original. Regla: completar con 0 hasta la cantidad
de entradas de `card_id.bin`.

**En el port.**

- `engine/core/card_tables.gd`: `_load_u16` completa la ultima palabra y rellena
  hasta `card_id`; `packs` conserva la mascara ancha entera.
- `core/mods.gd`: `card_status` acepta hasta un byte menos (`padded: true`); con dos
  o mas bytes menos sigue incompleta.
- `autoload/card_db.gd`: `variant_engine` (lo fijan `Mods.enter`/`Mods.leave`). Con
  una variante, `obtainable_in` usa la mascara acumulativa del motor base; los
  originales siguen con su bit unico.

**Verificacion headless** (datos reales, scratch fuera del repositorio):

- Originales: 1115 palabras identicas al archivo y las 1114 cartas de `cards.json`
  con 0 diferencias de pack (muestras: 0x5e0 = 4, 0x25 = 1, 0x7f5 = 0, 0x783 = 0);
  obtenibles/usables: Yugi 155/155, Kaiba 315/466, Joey 350/771.
- Marik: 1115 palabras (la ultima en 0), 1114 cartas cargadas, 0 sin nombre,
  `obtainable_in("joey")` = 1100 con la mascara del motor frente a 700 con el bit
  unico, y el perfil del mod queda jugable.

**Limites.** `has_previous_cards` (`autoload/game.gd`) sigue mirando el bit unico
porque no es parte de esta rebanada.

### Arte de Marik: list_card.txt de otro formato (resuelto)

Dos formatos del mismo archivo (`card/list_card.txt`), una entrada por indice de carta:

- original: `//\t0001:[1504] Earthbound Spirit` y en la linea siguiente `LON055.bmp`
  (el comentario numera la entrada);
- Marik: `//\tEarthbound Spirit`, `//\t` y `5226.bmp`, sin indice: el orden es el
  indice de carta y la entrada 0 es la centinela.

Evidencia: el nombre del comentario coincide con `card_nameeng.bin` en la misma
posicion en 1105 de 1115 entradas (las 10 diferencias son variantes de escritura del
propio mod: "Impachi"/"Inpachi", "Queen's Knigth"/"Queen's Knight"...), y las ultimas
tres entradas son los tokens (Kuriboh, Sheep, Slime). El arte esta en
`card/<numero>.bmp` (200x290 RGB opaco, igual que el de los originales) y `mini/` en
50x72; el nombre del archivo no deriva del id, asi que la unica correspondencia es el
orden.

En el port: `Assets.parse_card_images()` acepta los dos formatos (indice explicito si
esta; si no, posicion), `Assets.card_images()` lo lee de `card/list_card.txt` y lo
cachea por `reindex()`, y `CardDB.load_db()` completa `image` solo cuando cards.json
la trae nula. La biblioteca convertida de los originales no trae ese archivo, asi que
su indexado no cambia.

### Por que el importador rechaza a Marik

`locate()` exige, para el juego pedido, `<letra>/file/deck_<letra>.txt`
(`j/file/deck_j.txt` para Joey) como prueba de pertenencia; Marik trae
`m/file/deck_j.txt`: el mazo sigue siendo el de Joey pero el prefijo es el del
personaje. Si no lo encuentra, `_is_original_yugi` solo perdona el caso de Yugi y el
error es `foreign_unknown` nombrando ese archivo. Es una SUPOSICION de identidad, no
una validacion del mazo: el archivo no se usa para nada mas en ese punto.

Que habria que cambiar alli (fuera de este repositorio; no se toco):

- `locate()`: aceptar `<cualquier prefijo>/file/deck_<letra>.txt` o un descriptor de
  variante (`id`, `letra`, `base`, `titulo`);
- propagar esa letra a las rutas por juego del resto del pipeline, a `voices.py`
  (valida que la voz empiece con el juego importado) y a `systemdat.py`;
- `validate()`: perfilar el ejecutable por contenido o con hashes de variante (el de
  Marik no coincide con Joey en 0x5EB000).

El port ya tolera el prefijo (`Mods.base_of` lo detecta por `m/file/deck_j.txt`), asi
que la conversion se hizo con un driver en scratch sobre los datos, sin tocar el
importador.

### Carpeta convertida y registro

- `C:\Users\erosd\OneDrive\Documentos\GitHub\PoC Data\mods\marik` (fuera del
  repositorio, 206,2 MB, 2687 archivos):
  - `inventory.json` (`games: joey`) y `voice_manifest.json` (`joey: ["s"]`);
  - `common/bin`: card_id, card_intid, card_prop, card_pass y card_pack (2229 B);
  - `common/db`: cards.json (1114 cartas, `image` nula) y
    `dlg_{spa,eng,fra,ger,ita,jpn}.json` (4315 mensajes cada uno);
  - `common/card` y `common/mini`: 1115 PNG cada una; `card/list_card.txt`;
  - `common/duel/joey_image.bin`: la imagen de Joey (ver abajo);
  - `joey/voice/s/{internal,stream}`: 125 WAV;
  - `joey/...`: 158 scripts de maquetacion con su `.layout.json`.
- Registrada en el perfil real (`PoC Data/content.cfg`, `[mods] entries`) como
  `Marik The Darkness` con `base: joey` y `data` a esa carpeta; el perfil anterior
  quedo respaldado en scratch.

### Clases de recurso convertidas

- **Voces**: convertidas. `Voice.dat` ya usa el prefijo `joey` y el idioma
  `spanish`, asi que `export_voice` del importador las exporto sin cambios (125 WAV)
  y el manifiesto declara `joey: ["s"]`.
- **Textos/dialogos**: convertidos. `dlg_indx*.bin` + `dlg_text*.bin` de los seis
  idiomas, leidos con `parse_dialogs` a `common/db/dlg_<idioma>.json` (4315
  mensajes por idioma).
- **Layouts**: convertidos. Los 158 `m/**/*.txt` (salvo `file/`) se extrajeron como
  `joey/**` y se convirtieron con `load_layout`: 72 en UTF-8 y 86 en Shift-JIS
  (comentarios japoneses de los desarrolladores; se decodificaron como cp932).
- **Imagen de duelo**: NO se puede exportar; se usa la de Joey (abajo).

**Imagen de duelo.** `duel_image(Marik_Pc.exe, "joey")` se rechaza en `validate`:
`joey: tablas del motor no compatibles en 0x5eb000`. Contra `joey_image.bin`, el
`.rdata` de Marik (69632 B) es identico al 100% y en `.data` solo difieren 5 bytes,
todos `0x6d` ("m") donde Joey tiene `0x4a` ("J"): el prefijo de su carpeta de datos
dentro de cadenas, no logica del motor. Como las rutinas portadas leen las tablas de
Joey en direcciones fijas, la carpeta lleva la imagen de Joey y no la de Marik.

**Verificacion headless** (perfil real, `Mods.enter` / `Mods.leave`):

- perfil jugable; al entrar: 1114 cartas con 0 sin nombre, arte grande y mini OK;
- voz `joey/voice/s/internal/attack.wav` resuelta (idioma `s`);
- layouts `joey/title/title.txt` = 37 entradas y `joey/deck_c/kabegami.txt` = 25;
- textos: 4315 mensajes, 4279 con texto (idioma `spa`);
- `common/duel/joey_image.bin` resuelto; al salir vuelve la biblioteca real.

Suites: `mods_test` OK y `transfer_test` OK. `launcher_ui_test` falla 3 chequeos de
la silueta del logo en `logo_marks.gd`/`logo_contours.gd`, archivos sin seguimiento
de otro trabajo en curso: la mascara da 0 de tinta aun ejecutada aislada, sin cargar
nada de esta rebanada.

**Limites.** El arte propio del mod fuera de las cartas sigue sin mostrarse: las
pantallas del flujo base buscan `<base>/...` y los recursos que nombran los layouts de
Marik (imagenes bajo `m/...`) no se extrajeron. Los `.layout.json` si resuelven por
ruta; sus imagenes son la siguiente rebanada.
