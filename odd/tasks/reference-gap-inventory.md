# Reference gap inventory

Research task, read-only over code; this document is the only file written. Godot was not
run, no duel or launcher was executed, and no code file was edited.

Scope: a feature-level comparison between the external reference implementation and this
repository, so the maintainer can decide what to adapt next. The comparison covers the
launcher, settings, sync, import, duel presentation, effects, animations, audio, network,
save data, tools, tests, and the maintainer documents that ship with each tree.

## Method

- Both trees were walked file by file: the reference's Godot project plus its root
  documentation and Python tools, and this repository's `autoload/`, `core/`, `engine/`,
  `ui/`, `tests/`, `android/`, `godot/`, `server/`, `web/`, `docs/` and `odd/`.
- The reference has no `android/` source tree of its own; its Android support lives in its
  Python tools. This project's `android/` Gradle app therefore has no counterpart to
  compare against and is treated as an addition, not as a gap.
- File inventories were compared first, then functions and behaviour per corresponding
  file. Purely cosmetic renames were ignored, including this project's own restructure
  (`scenes/` to `ui/`, `duel/` to `engine/`), which is already documented in
  `odd/tasks/restructure.md`.
- The reference is an earlier snapshot of the same code lineage and this project is the
  newer restructure, so most areas are supersets. Only behaviour genuinely present in the
  reference and absent here is listed. Where a feature exists here in a different shape,
  it is marked partial and the shape is described.
- The reference implementation is not named in this document by instruction. Reference-side
  evidence is described behaviourally; `path:line` citations are given only for files of
  this project.
- Static evidence only. Counts of ticks, rendered visuals, and tool output were not
  observed at runtime.

## Counts by area

Derived from the summary table: rows marked **missing** or **partial**.

| Area | Missing | Partial |
| --- | --- | --- |
| Launcher | 4 | 0 |
| Settings | 0 | 0 |
| Sync | 0 | 0 |
| Import | 10 | 1 |
| Duel presentation | 0 | 0 |
| Effects | 0 | 0 |
| Animations | 0 | 0 |
| Audio | 1 | 0 |
| Network | 0 | 0 |
| Save data | 0 | 0 |
| Tools | 8 | 3 |
| Tests | 3 | 1 |
| Documentation (shipped with the reference) | 4 | 1 |
| Bundled assets | 0 | 1 |

## Summary table

Effort: S = under a day, M = one to three days, L = a week or more of focused work.
Risk is the chance the adaptation regresses behaviour or creates legal/asset exposure.

| Feature | Reference has it | This project | Effort | Risk |
| --- | --- | --- | --- | --- |
| Launcher: game selector, language, settings, info, exit | yes | yes | - | - |
| Launcher: logo contour cards | yes | missing | S-M | low |
| Launcher: selection emphasis + halo/glow | yes | missing | M | low |
| Launcher: card title/subtitle reveal | yes | missing | S | low |
| Launcher: decorated heading title | yes | missing | S | low |
| Settings panel (aspect, FPS, simulation speed, volume) | yes | yes | - | - |
| Cloud sync banner and entry lock | yes | yes | - | - |
| Google Drive save/replay sync | yes | yes | - | - |
| Content import UI (ISO, folder, resources, per game) | yes | yes | - | - |
| Importer tool source | yes | partial | L | medium |
| Import CLI: regenerate layouts | yes | missing | M | low |
| Import CLI: rekey PNG transparency | yes | missing | S | low |
| Import CLI: export duel image | yes | missing | S | low |
| Import CLI: export starter decks | yes | missing | S-M | low |
| Import CLI: export dialog texts | yes | missing | M | low |
| Import CLI: generate GDI font | yes | missing | L | medium |
| Import CLI: crop logo | yes | missing | S | low |
| Import CLI: dump .ydr replay to JSON | yes | missing | S | low |
| Import CLI: import system.dat | yes | missing | S-M | low |
| Import CLI: export system.dat | yes | missing | S-M | low |
| Duel presentation, dialogs, lists, result, replay, tutorials | yes | yes | - | - |
| Effects (field, basic, special, portrait, keyed edge, start shade) | yes | yes | - | - |
| Animations (mailbox, card motion, editor transitions, scene wipe) | yes | yes | - | - |
| Audio: original music, voices, SFX | yes | yes | - | - |
| Audio: dedicated launcher theme | yes | missing | S | medium |
| LAN network (ENet + UDP discovery + connect UI) | yes | yes | - | - |
| Save data, decks, options, system.dat, checkpoints | yes | yes | - | - |
| Windows launcher build script | yes | missing | M | medium |
| Android build from Python | yes | partial | - | - |
| CI workflow (tests, exports, signing, release) | yes | missing | M | low |
| Release notes extraction | yes | missing | S | low |
| Public tree audit/preparation | yes | missing | S-M | low |
| Executable table analysis | yes | missing | M | medium |
| Voice manifest tool | yes | missing | S | low |
| Reviewed card pack builder | yes | missing | M | low |
| Update-disc adaptation | yes | missing | L | high |
| Antialias tool | yes | partial | - | - |
| Card/archive/image extraction | yes | partial | - | - |
| Godot test suite | yes (2) | yes (12 + 5 nested) | - | - |
| Web test suite | no | yes | - | - |
| Tool tests | yes (8 modules) | yes (11 modules) | - | - |
| Updater helper test | yes | missing | M | medium |
| Import pipeline tests | yes | missing | M | low |
| Reviewed pack tests | yes | missing | S | low |
| Card translations tool test | yes | partial | S | low |
| Docs: privacy policy | yes | missing | S | low |
| Docs: launcher settings | yes | missing | S | low |
| Docs: improved card texts | yes | missing | S | low |
| Docs: Android update contract | yes | partial | S | low |
| Docs: launcher screenshots | yes | missing | S | low |
| Assets: bundled duel-margin backgrounds | yes | partial | S | high |

## Gaps

Each section gives the reference behaviour, what this project has today, and an
adaptation proposal for this project's architecture. Sections that touch
`ui/launcher/**` or `core/**` are flagged as **busy surface**: two other agents are
editing those trees right now and the work must be scheduled after they finish. No gap
touches `autoload/cloud_sync.gd`, so the sync surface is free.

### Launcher

#### L1. Logo contour cards

- Status: missing - Effort: S-M - Risk: low - Busy surface: `ui/launcher/**`
- Reference behaviour: the three game logos are drawn as filled silhouettes with a gold
  vector outline behind each one, sitting in a row of fixed slots; the outline brightens
  on the selected entry.
- This project today: the traced silhouette data already exists at
  `ui/launcher/logo_contours.gd:1-3` (the file is byte-identical to the reference's), and
  `ui/launcher/logo_outline.gdshader` is also present, but nothing in the project
  references either one. The launcher draws plates instead and overlays a single logo
  sprite only for one game (`ui/launcher/launcher.gd:74`, `ui/launcher/launcher.gd:659-660`).
- Adaptation proposal: add one drawing helper to `ui/launcher/launcher.gd` that maps each
  contour loop into the rectangle of its plate (`_plates`, laid out at
  `ui/launcher/launcher.gd:335-362`) and paints fill plus outline with the active
  `THEMES` palette, reusing the existing `_time` clock for any pulse instead of adding a
  second animation model. The data and the shader are already in the tree, so this is a
  wiring job, not a port.

#### L2. Selection emphasis and halo

- Status: missing - Effort: M - Risk: low - Busy surface: `ui/launcher/**`
- Reference behaviour: the selected logo scales up with a slow pulse while the others
  shrink and dim; a soft radial halo and a second warm glow sit behind the selected
  entry and follow the selection with an ease.
- This project today: selection only restyles the plate borders and text
  (`ui/launcher/launcher.gd:652-692`); `_draw` paints the background art, a column
  backdrop and the sync banner, with no glow layer (`ui/launcher/launcher.gd:722-733`).
  The title screen has its own unrelated glow animation
  (`ui/title/title_screen.gd:314-336`), which is not reusable as-is.
- Adaptation proposal: generate one radial `GradientTexture2D` per theme colour at
  layout time and draw it centred on the selected plate in `_draw()`, modulating alpha
  with `_time`; drive the scale pulse from the same `_time` value in `_apply()`. Keep it
  inside the existing `Node2D` drawing path so no new node or scene is needed.

#### L3. Card title/subtitle reveal

- Status: missing - Effort: S - Risk: low - Busy surface: `ui/launcher/**`
- Reference behaviour: each logo card shows the game title over a subtitle; when the
  import view reveals a card, the two lines collapse into a single larger title.
- This project today: plates show only `Game.TITLES` (`ui/launcher/launcher.gd:662-680`),
  and the import view's reveal state exists only in the import screen
  (`ui/launcher/content_setup.gd:328-329`), not in the launcher's own drawing.
- Adaptation proposal: extend the plate label to a two-line draw (title + subtitle from a
  small table next to `ENTER_TEXT`/`CHOOSE_TEXT`, `ui/launcher/launcher.gd:34-36`) and let
  the import mode swap to the single-line form. This is text drawing only and can ride
  with L1.

#### L4. Decorated heading title

- Status: missing - Effort: S - Risk: low - Busy surface: `ui/launcher/**`
- Reference behaviour: a large gold title with an outline, a drop shadow, a moving
  highlight and a decorative rule is drawn above the game row.
- This project today: the launcher draws no heading at all (`ui/launcher/launcher.gd:722-733`);
  the import screen has its own plain heading string (`ui/launcher/content_setup.gd:86`).
- Adaptation proposal: draw the port label (`Assets.port_label(0)`) with
  `draw_string_outline` plus a thin rule in `_draw()`, sized against `_screen` like the
  rest of the composition. The font is already loaded at
  `ui/launcher/launcher.gd:107`, so no new dependency is required.

### Audio

#### A1. Dedicated launcher theme

- Status: missing (deliberate) - Effort: S - Risk: medium (asset provenance) - Busy surface: `ui/launcher/**`
- Reference behaviour: the selector has its own looping theme, fading in on the first
  loop and cross-fading on every repetition and on exit; it is not music from the games.
- This project today: the launcher plays each game's original title music instead, and
  the code documents the choice as intentional: `ui/launcher/launcher.gd:38-45`
  ("the reference's own theme is no longer used"). There is no `assets/music/` directory
  in this project.
- Adaptation proposal: only worth doing if an original, project-owned track is produced;
  copying the reference's audio file is not an adaptation. Add it as a fallback track
  when a game pack has no music, reusing the existing fade code at
  `ui/launcher/launcher.gd:394-411`. Treat as blocked until the launcher writers finish.

### Assets

#### B1. Bundled duel-margin backgrounds

- Status: partial - Effort: S - Risk: high - Busy surface: none
- Reference behaviour: three static background images (one per game) fill the area
  around the 4:3 duel viewport when the user has no custom background.
- This project today: no such images are shipped; the margins instead derive from the
  user's own imported data (`ui/duel/duel_margins.gd:20-21`, `ui/duel/duel_margins.gd:35-38`)
  and honour a user-supplied background (`ui/duel/duel_margins.gd:27`). The project ships
  no original game data by policy (`docs/ARCHITECTURE.md:105`).
- Adaptation proposal: none recommended. The runtime-derived approach already covers the
  functional need and does not ship third-party art. If the exact look is wanted, the
  honest route is a user-facing "import a margin image" flow, which already exists.

### Import

#### I1. Importer source package

- Status: partial - Effort: L - Risk: medium - Busy surface: wiring in `ui/launcher/**`
- Reference behaviour: the importer is an in-tree Python package with a CLI, packaging
  metadata and unit tests; it converts the user's own installations into the data tree
  the game reads.
- This project today: the importer is a prebuilt binary bundled inside the executable
  (`bundled/manifest.json`, `pocx-import.exe` entry; materialised by
  `core/bundled_tools.gd:4-7`), detected at `ui/launcher/content_setup.gd:133-134`, or
  found as a Python package through `POC_TOOLS_DIR` (`ui/launcher/content_setup.gd:440-453`);
  the launcher invokes it at `ui/launcher/content_setup.gd:590`.
- Adaptation proposal: make the importer a first-class tool of this repository instead of
  an opaque binary: its own package directory, an explicit CLI contract, its own tests,
  and a release step that produces the bundled executable from it. Keep `BundledTools`
  as the runtime path so the launcher does not change; the `_tools_dir` branch stays for
  development. The tools part is schedulable now; the launcher wiring must wait.

#### I2. Import CLI: regenerate layouts

- Status: missing - Effort: M - Risk: low - Busy surface: none
- Reference behaviour: converts the original positional layout scripts into the
  `.layout.json` files the game reads.
- This project today: the runtime reads those JSON layouts (`core/layout.gd:11-57`) but
  nothing in the repository generates them; `android/tools/pocextract/__main__.py:58-96`
  has no such command.
- Adaptation proposal: add a `layouts` subcommand to `android/tools/pocextract` that
  converts a raw layout script into the same JSON shape `Layout.from_json` accepts, with
  the numbered-line and inherited-position rules documented at `core/layout.gd:24-57`.
  Test it with small fixture scripts.

#### I3. Import CLI: rekey PNG transparency

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: recomputes transparency on already-extracted PNGs using the game's
  colour key.
- This project today: the asset pipeline consumes keyed PNGs but the repository has no
  rekey command (`android/tools/pocextract/__main__.py:58-96`); runtime edge handling is
  separate (`ui/duel/keyed_edge.gd:3`).
- Adaptation proposal: add a `rekey` subcommand that takes a directory, detects the key
  colour per image (corner sampling plus an override map), and rewrites alpha in place
  with a dry-run report. Small and safe.

#### I4. Import CLI: export duel image

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: copies the duel engine image out of a user's executable into the data tree, with a per-game choice.
- This project today: the engine reads `common/duel/<game>_image.bin` at runtime
  (`engine/core/duel.gd:21-42`) but no tool produces it from an installation.
- Adaptation proposal: a `duel-image` subcommand that validates the executable against known table hashes (see T5) and copies the image into the pack layout. It should refuse an unvalidated executable rather than guess.

#### I5. Import CLI: export starter decks

- Status: missing - Effort: S-M - Risk: low - Busy surface: none
- Reference behaviour: exports each game's starter deck to a JSON file.
- This project today: starter decks are consumed at runtime
  (`autoload/save_data.gd:285`, `autoload/save_data.gd:470`, `autoload/save_data.gd:504`)
  but the repository has no producer.
- Adaptation proposal: a `starters` subcommand reading the deck tables from a validated executable and writing `<game>/file/starter_deck.json` with the same schema the save code expects. Reuse `android/tools/pocextract/ydc.py` for deck encoding.

#### I6. Import CLI: export dialog texts

- Status: missing - Effort: M - Risk: low - Busy surface: none
- Reference behaviour: exports the duel message tables to the localized `dlg_*.json` files.
- This project today: `autoload/assets.gd:111-113` reads `common/db/dlg_<lang>.json`
  with an English fallback, but nothing generates them.
- Adaptation proposal: a `dialogs` subcommand that walks the message table in the executable and writes one JSON per language present, matching the keys `Assets.dialog_texts()` consumers already use. Add a fixture test with a synthetic table.

#### I7. Import CLI: generate GDI font

- Status: missing - Effort: L - Risk: medium - Busy surface: `core/**` if the runtime loader changes
- Reference behaviour: on Windows, renders the dialog text font through GDI with the original's exact metrics and saves it as a bitmap font.
- This project today: letters come from system fonts through `core/native_font.gd:3-19`
  (`SystemFont` with Arial or MS Gothic), and digits from the original bitmap strips
  (`core/digit_font.gd:3-16`). No GDI generation exists.
- Adaptation proposal: decide first whether the system-font path is good enough; it avoids a Windows-only build dependency. If exact metrics are wanted, add an optional tool that renders the glyph set to an atlas and a loader branch in `core/native_font.gd` that prefers the atlas when present. Because the loader is in `core/`, schedule after the active writers.

#### I8. Import CLI: crop logo

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: extracts the game logo from the title splash and produces the silhouette geometry used by the launcher.
- This project today: the geometry is committed at `ui/launcher/logo_contours.gd:1-3` but the generator is absent.
- Adaptation proposal: a small `logo` subcommand that traces alpha contours from a title image and rewrites the data file, so the geometry is auditable and can be regenerated for a different pack. It is only useful together with L1.

#### I9. Import CLI: dump .ydr replay to JSON

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: converts a replay file into readable JSON.
- This project today: the runtime parser exists (`engine/core/ydr.gd:28-47`) and the replay viewer consumes it, but there is no dump command.
- Adaptation proposal: add a headless Godot script (not a second Python parser) that loads `Ydr`, prints its structure as JSON, and can be run from `android/tools` as a thin wrapper. Keeping one parser is the point.

#### I10. Import CLI: import system.dat

- Status: missing - Effort: S-M - Risk: low - Busy surface: none
- Reference behaviour: decodes a `system.dat` into a portable JSON save.
- This project today: the codec exists (`core/system_dat.gd:22-52`) and is used by the launcher's save import, but there is no standalone CLI.
- Adaptation proposal: expose the existing codec through a headless Godot CLI script and a `system-import` wrapper in `android/tools`. Do not reimplement the cipher in Python.

#### I11. Import CLI: export system.dat

- Status: missing - Effort: S-M - Risk: low - Busy surface: none
- Reference behaviour: writes a portable JSON save back into a `system.dat` for a chosen game.
- This project today: the runtime export path exists alongside the decode
  (`core/system_dat.gd:52` documents the header-preserving encode) but is only reachable from the UI.
- Adaptation proposal: same as I10, mirrored, with an explicit game argument and a header-preservation test.

### Tools

#### T1. Windows launcher build script

- Status: missing - Effort: M - Risk: medium - Busy surface: none
- Reference behaviour: a Python script drives the Godot export, collects the launcher executable, both APKs and their JSON metadata, and writes a build manifest.
- This project today: releases are exported by hand from the presets in
  `export_presets.cfg:1-3`, `export_presets.cfg:20-22`, `export_presets.cfg:57-60`, following
  the manual steps in `docs/RELEASING.md:1-55`; store metadata is maintained in `fastlane/`.
- Adaptation proposal: a script under `android/tools` (Python, matching the existing toolset) that runs `godot --headless --export-*` for the three presets, signs Android through the existing keystore environment, and assembles the exact asset names the updater resolves (`autoload/updates.gd:7-11`). Keep `docs/RELEASING.md` as the human checklist.

#### T2. CI workflow

- Status: missing - Effort: M - Risk: low - Busy surface: none
- Reference behaviour: GitHub Actions runs the tool tests, installs the Godot engine cache, exports Windows and Android artifacts with signing secrets, and publishes a release on tags.
- This project today: there is no `.github/` directory; everything is manual
  (`docs/RELEASING.md`). The test suites exist but nothing runs them automatically.
- Adaptation proposal: one workflow that runs the headless Godot tests listed in
  `docs/ARCHITECTURE.md` plus the Python and web suites, caches the Godot engine, calls
  the T1 script, and creates a draft release with the same asset names. Mirror the
  reference's secret layout but do not copy its project paths.

#### T3. Release notes extraction

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: a small script extracts one tagged version's section from a release-notes file for the release body.
- This project today: notes are written by hand; `docs/RELEASING.md:55` covers publishing.
- Adaptation proposal: a ten-line script (Godot or Python) that takes a tag and prints the matching section; call it from the T2 workflow.

#### T4. Public tree audit

- Status: missing - Effort: S-M - Risk: low - Busy surface: none
- Reference behaviour: before packaging, a script checks that only publishable sources are present and that no game data leaks into the public tree.
- This project today: the policy exists (`docs/ARCHITECTURE.md:105`) and bundled tool hashes are verified at runtime (`core/bundled_tools.gd:4-7`), but nothing checks the repository itself.
- Adaptation proposal: extend the T1 script with an `--audit` mode that verifies `bundled/manifest.json` hashes, rejects original data extensions under tracked paths, and checks the export presets' exclude filters. Run it in CI.

#### T5. Executable table analysis

- Status: missing - Effort: M - Risk: medium - Busy surface: none
- Reference behaviour: reads PE data tables without executing them, matching engine-table hashes per game to decide whether an installation is compatible.
- This project today: nothing in the repository reads an executable
  (`android/tools/pocextract` has no PE module); the engine ports are static and the mod
  roadmap (`odd/tasks/mod-support.md`) names this as its first step.
- Adaptation proposal: a `probe` subcommand in `android/tools/pocextract` that parses PE
  sections (stdlib only, no execution), matches known table spans by content rather than
  address, and prints a lineage report. Feed the result into I4/I5 and the mod descriptor
  work. This is the single highest-leverage tool for the mod roadmap.

#### T6. Voice manifest tool

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: preserves language identity while packing voice archives and writes the voice manifest.
- This project today: the manifest is consumed at runtime (`autoload/assets.gd:55-56`)
  and `autoload/assets.gd:120-140` resolves voices, but no tool writes it.
- Adaptation proposal: add a `voices` subcommand that packs a `Voice.dat` and emits
  `voice_manifest.json` keyed by game and language, validating paths against the runtime
  resolver's expectations.

#### T7. Reviewed card pack builder

- Status: missing - Effort: M - Risk: low - Busy surface: none
- Reference behaviour: builds a reviewed local translation pack from evidence outside the public tree, emitting only identities, approved text hashes and project-authored adaptations.
- This project today: `autoload/card_translations.gd` downloads and validates packs and
  `translations/spanish-card-catalog.json` is the catalog, but nothing builds a reviewed
  pack from evidence.
- Adaptation proposal: a tool under `android/tools` that takes a reviewed source file, verifies hashes, and writes the catalog format `autoload/card_translations.gd:74-92` already parses. Keep the evidence out of the repository, as the reference does.

#### T8. Update-disc adaptation

- Status: missing - Effort: L - Risk: high - Busy surface: none
- Reference behaviour: reads a specific 2003 US update disc as data and adapts its memory model to the supported port model.
- This project today: no equivalent; the engine ports are fixed.
- Adaptation proposal: not recommended now. It depends on one physical disc, changes engine memory assumptions, and cannot be validated without that media. Revisit only if the maintainer has the disc and a trace oracle for it.

#### T9. Android build from Python

- Status: partial (covered differently) - Effort: - - Risk: low
- Reference behaviour: Python drives the Android SDK/NDK and produces both ABI APKs.
- This project today: a Gradle project (`android/build.gradle.kts`,
  `android/settings.gradle.kts`) plus `fastlane/` metadata replaces it.
- Adaptation proposal: none. The Gradle path is the newer architecture; only T1/T2 need to call it.

#### T10. Antialias tool

- Status: partial (covered differently) - Effort: - - Risk: low
- Reference behaviour: an offline sprite antialiaser (Scale2x plus area downscale) used when building packs.
- This project today: the same runtime reconstruction is done by the keyed-edge shader
  at draw time (`ui/duel/keyed_edge.gd:3`, used from `ui/duel/duel_field_visual.gd:209`
  and `ui/duel/duel_presentation.gd:8`).
- Adaptation proposal: none unless a pack-time pipeline needs it; the runtime path already exists.

#### T11. Card/archive/image extraction

- Status: partial - Effort: - - Risk: low
- Reference behaviour: reads archives, decodes images and card databases, and writes packs.
- This project today: `android/tools/pocextract` covers archives (`dat.py`), images
  (`yga.py`), cards (`cards.py`), decks (`ydc.py`), fusion (`fusion.py`), compression and
  pack building, exposed at `android/tools/pocextract/__main__.py:58-96`, with its own
  test suite.
- Adaptation proposal: fill only the specific missing pieces named above (I2, I3, I4, I5,
  I6, I9, I10, I11, T5, T6); do not port the rest.

### Tests

#### X1. Updater helper test

- Status: missing - Effort: M - Risk: medium - Busy surface: none
- Reference behaviour: a Windows-only test extracts the embedded PowerShell replacement script, runs it against generated executables with spaces and quotes in the path, and asserts that the download is verified, the target is replaced, and portable saves survive byte-for-byte.
- This project today: the embedded script is at `core/update_helper.gd:4-101` and the
  updater API at `autoload/updates.gd:7-11`, but no test in `tests/` references the
  updater (grep for `Updates` over `tests/*.gd` finds nothing).
- Adaptation proposal: port the idea as a headless Godot test that writes a tiny fake executable, extracts `SCRIPT`, runs it with a generated `update.json`, and asserts the replacement and the preserved files. Test-only change, so it can start now.

#### X2. Import pipeline tests

- Status: missing - Effort: M - Risk: low - Busy surface: none
- Reference behaviour: synthetic tests for media import, public import, compaction and the Android builder, using generated fixtures and no game data.
- This project today: tool tests exist for the local extractor and parity tools
  (`android/tools/tests/`, 11 modules) but not for the importer, which is a bundled binary.
- Adaptation proposal: these tests travel with I1; once the importer source is in-tree,
  port the synthetic fixture strategy (generated archives, mocked network) to its test
  suite. The project's existing fixtures (`android/tools/tests/fixtures.py`) are a good
  base.

#### X3. Reviewed pack tests

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: tests that a reviewed translation pack rejects wrong hashes and accepts approved entries.
- This project today: `tests/card_translations_test.gd` covers the runtime pack parser,
  not a builder.
- Adaptation proposal: add builder tests together with T7; the runtime side is already covered.

#### X4. Card translations tool test

- Status: partial - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: unit tests for the Python translation-pack preparation.
- This project today: only the Godot-side parser is tested
  (`tests/card_translations_test.gd`).
- Adaptation proposal: covered by T7/X3 once the builder exists.

### Documentation

#### D1. Privacy policy

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: a bilingual privacy policy covering the on-device-only game and the optional Google Drive sync scope.
- This project today: no privacy document exists (`grep` over `README*` and `docs/*.md`
  finds no privacy mention).
- Adaptation proposal: write a policy for this project's actual surfaces: on-device play, optional Drive sync (`autoload/cloud_sync.gd`), the card-text pack downloads (`autoload/card_translations.gd`), and the optional room relay for network duels (`server/README.md`), which the reference does not have. Host in `docs/`.

#### D2. Launcher settings documentation

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: a document explaining every launcher setting and its effect.
- This project today: settings exist (`autoload/launcher_settings.gd`,
  `ui/launcher/launcher_controls.gd`) but only `docs/ARCHITECTURE.md` mentions them.
- Adaptation proposal: one page in `docs/` mapping each control to its stored key and its effect, including aspect, FPS, simulation speed and custom duel background.

#### D3. Improved card texts documentation

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: a document explaining the optional translation pack, its sources, its scope and its disclaimer.
- This project today: the feature exists (`autoload/card_translations.gd`,
  `translations/spanish-card-catalog.json`) but has no document.
- Adaptation proposal: describe the Spanish and Portuguese packs, the download and cache paths, the review rules, and the non-official disclaimer.

#### D4. Android update contract

- Status: partial - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: a document describing APK architectures, signing continuity, and how updates preserve the imported pack, saves and preferences.
- This project today: `docs/RELEASING.md:13-38` covers the build identity and Android metadata, but not the user-facing update contract.
- Adaptation proposal: extend `docs/RELEASING.md` with the update contract and the in-app update flow (`autoload/updates.gd`, `core/updates_android.gd`).

#### D5. Launcher screenshots

- Status: missing - Effort: S - Risk: low - Busy surface: none
- Reference behaviour: documentation images of the launcher import and library screens.
- This project today: no documentation images.
- Adaptation proposal: capture after the launcher writers finish, so the screenshots match the final layout.

## Areas with no gap

- **Settings**: the reference's panel is a subset of this project's
  (`ui/launcher/launcher_controls.gd` adds theme colours, reset dialog, async font refresh
  and a mobile size). Its decorative medallion helpers were replaced by plates.
- **Sync**: this project is ahead: the Drive sync autoload is larger, and it adds the sync
  panel (`ui/launcher/sync_panel.gd`), the continue-duel gate and the account picker. No
  reference-only function was found.
- **Duel presentation**: every file exists here and is equal or larger. The reference's
  memory reads are replaced by accessors (`docs/ARCHITECTURE.md`, "El límite entre escena
  y motor"), and the maintainer's own parity backlog (`odd/tasks/presentation-parity.md`)
  tracks tick-level items that this snapshot cannot show.
- **Effects**: field, basic, special, portrait, keyed-edge, cursor wave, start shade and
  Konami surfaces all exist here and their shaders are byte-identical.
- **Animations**: animation mailbox, card motion, editor flip/window motion, scene wipe
  and swap-arrow transition all exist here.
- **Network**: LAN autoload, connect UI and the ENet/UDP protocol are present here, with
  two LAN test suites the reference does not have (`tests/lan_duel_test.gd`,
  `tests/lan_presentation_test.gd`).
- **Save data**: save data, decks, options, `system.dat` codec and duel checkpoints are
  all present here and at least as large. Only the standalone `system.dat` CLI is missing
  (I10, I11).
- **Duel/engine core**: all engine and Joey files exist here with equal or more content.

## Top 10 adaptations

Ranked by expected value divided by effort, preferring changes that are testable now.
"Busy" marks work touching `ui/launcher/**` or `core/**`, which two other agents are
editing right now; those items are scheduled after they finish. Nothing listed touches
`autoload/cloud_sync.gd`.

| Rank | Adaptation | Covers | Value | Effort | Busy |
| --- | --- | --- | --- | --- | --- |
| 1 | Updater helper test | X1 | high | M | no |
| 2 | CI workflow (tests, exports, release) | T2 | high | M | no |
| 3 | CLI wrappers over existing codecs (`system.dat`, `.ydr`) | I9, I10, I11 | high | S-M | no |
| 4 | Launcher logo cards, emphasis/halo, heading, reveal | L1-L4 | high | M | **yes** |
| 5 | Importer source package in-tree | I1 | high | L | **partly** (wiring) |
| 6 | Documentation quartet (privacy, settings, card texts, update contract) | D1-D4 | medium | S | no |
| 7 | Windows launcher build script | T1 | medium | M | no |
| 8 | Executable table analysis for mod support | T5 | medium | M | no |
| 9 | Data export tools (layouts, dialogs, starters) | I2, I5, I6 | medium | M-L | no |
| 10 | Voice manifest and reviewed card pack tools | T6, T7 | medium | M | no |

Rationale for the order:

1. The updater replaces the running executable; a regression there breaks every install,
   and the reference already proved the test is cheap. Test-only, so it starts now.
2. Nothing in this repository runs the suites or builds releases automatically. The
   suites exist (`docs/ARCHITECTURE.md`, "Pruebas"), so the workflow has something to run.
3. Two CLI wrappers reuse code that already exists (`core/system_dat.gd:22-52`,
   `engine/core/ydr.gd:28-47`); implementing them as headless Godot scripts keeps one
   parser instead of forking a Python one. Highest value per hour in the list.
4. The launcher's identity is the visible face of the project, and the silhouette data
   and outline shader are already in the tree (`ui/launcher/logo_contours.gd:1`,
   `ui/launcher/logo_outline.gdshader`). It is rank 4 only because it must wait.
5. The importer is the only opaque binary in the pipeline; in-tree source unblocks tests,
   mod support and reproducible builds. Large, so below the cheaper high-value items.
6. Four small documents that already have all the source material in the code.
7. Releases are manual today; a script makes them repeatable and feeds rank 2.
8. The mod roadmap explicitly names engine-lineage detection as its first step
   (`odd/tasks/mod-support.md`), and the analysis must not execute the executable.
9. These close the remaining pack-production gaps once the importer source is being
   worked on.
10. Completes the voice and translation pipelines that already have runtime consumers.

Deferred or not recommended:

- **B1 bundled margin art**: legal risk; the runtime already derives the same visual from
  user data.
- **T8 update-disc adaptation**: depends on one physical 2003 disc and unverifiable memory
  assumptions.
- **I7 GDI font**: only if a fidelity decision says the system-font path is not enough;
  it is the most expensive import tool.
- **I3 rekey, I4 duel image, I8 logo crop**: small and safe, fold them into rank 3 or 9
  when those are touched.

## Assumptions and limits

- The reference snapshot in the workspace predates this project's current version, so
  features added upstream after that snapshot are invisible to this comparison. The
  maintainer's parity backlog (`odd/tasks/presentation-parity.md`) is the place where
  those later items are tracked.
- The comparison is static. No Godot run means the launcher's visual claims and the
  presentation tick claims are read from code, not observed.
- This project's `web/`, `server/` and `godot/` subprojects have no counterpart in the
  reference and were only checked for reference-only features, not evaluated on their own.
