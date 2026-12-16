# Japanese status audit

Scope: the root Godot project (`project.godot` at the repository root). The nested second
project under `godot/` and the TypeScript project under `web/` are mentioned only where they
change the picture. Method: static reading of the code only; Godot was not run and no game
data pack is present in the repository, so rendered text and actual pack contents are
unverified. Japanese is code `j` in this port: `Assets.LANGUAGES` (`autoload/assets.gd:9`) and
`TEXT_LANGUAGES` maps `j -> jpn` (`autoload/assets.gd:11`).

## Summary

| Area | Status | Evidence |
| --- | --- | --- |
| Language plumbing (`Assets` "?" resolution, `pick`, `text_language`) | complete | `autoload/assets.gd:9-11`, `77-81`, `107-108`, `117-150` |
| Launcher UI strings (launcher `_t`/`_pick`, tooltip_texts, import_texts, resource_import_dialog, content_setup, info_dialog, sync_panel) | complete | `ui/launcher/tooltip_texts.gd:3-244`; `ui/launcher/import_texts.gd:5-200`; `ui/launcher/resource_import_dialog.gd:12-37`; `ui/launcher/content_setup.gd:54-70`; `ui/launcher/info_dialog.gd:28-55`; `ui/launcher/sync_panel.gd:25-68`; `ui/launcher/launcher.gd:33-36`, `293-301` |
| Port-owned in-game UI strings (mobile_pointer, cloud dialog, continue duel, launcher_controls) | complete | `core/mobile_pointer.gd:64-85`; `ui/launcher/cloud_dialog.gd:23-99`; `ui/launcher/continue_duel.gd:64-97` |
| Residual hardcoded ES/EN strings | partial | `ui/launcher/release_footer.gd:54-70`; the duel strings now go through `Assets.pick` with `j` (`ui/duel/normal_duel.gd:124-127`) and scenario names also match `jpn` (`ui/duel/duel_scenario.gd:118`) |
| Fonts | complete | `core/native_font.gd:9-29` implemented and tested (`tests/native_font_test.gd:19-37`), applied at every text surface of the game UI and the launcher (section 3); glyph rendering per platform is an assumption, not verified |
| Text assets from the original pack (`dlg_jpn.json`, `menu_j_ani0`, `cursor_j*`, `*_j.txt` layouts) | blocked | Code ready: `autoload/assets.gd:111-113`, `132-139`; needs the Japanese edition data |
| Card names/descriptions (`cards.json` `jpn`) | blocked | `autoload/card_db.gd:55-62`; data is external |
| Card sort tables (`card_sortjpn.bin`) | blocked | `ui/card_list/card_list.gd:31`, `141`; `ui/deck_editor/deck_editor.gd:396-400`; `ui/duel/joey_presentation_adapter.gd:1106-1108` |
| Improved card texts (`card_translations`) | complete | `LOCALES` has `spa`, `por` and `jpn` (`autoload/card_translations.gd:8-27`); `translations/japanese-card-catalog.json` covers 771 cards (`review_description` true, no bulk source, 426 with `errata_description`) and its cache `cards-jpn.json` lives in `PoC Data/translations/`. 771 names and 771 descriptions load (345 hash-verified, 426 current official text marked as errata) |
| Japanese voices | blocked | `autoload/assets.gd:55-65`, `120-128` + external `voice_manifest.json` |
| Tests | partial | `tests/native_font_test.gd:19-37` (faces, weight, Western base); `tests/launcher_ui_test.gd:551-557` (`pick`); `tests/card_translations_test.gd:25-88` (locales, URLs, errata policy, HTML); no test for the fallback chains |

Legend: complete = Japanese covered with no external dependency; partial = implemented
somewhere but with gaps; blocked = cannot progress without external data or a decision.

## 1. Text assets

How `Assets` resolves `j`:

- `lang` defaults to `"s"` (`autoload/assets.gd:27`), is set by `set_language` (`69-73`) and
  persisted by `remember_language` (`95-104`). The launcher cycles every key of
  `Assets.LANGUAGES`, Japanese included (`ui/launcher/launcher.gd:391-399`), and the value is
  restored from `preferred_language` (`autoload/assets.gd:88-92`) or the system locale
  (`84-85`, `ja -> j`).
- `text_language()` returns `TEXT_LANGUAGES[lang]`, i.e. `"jpn"` for `j` (`107-108`).
- `dialog_texts()` reads `common/db/dlg_jpn.json` and falls back to `dlg_eng.json` when the
  read returns null (`111-113`).
- `resolve(rel_path)` (`117-140`) lowercases the path, converts `.bmp`/`.yga` to `.png`
  (`129-131`), and for paths containing `?` tries the active language first, then (for
  Portuguese only) Spanish, then the English fallback `LANG_FALLBACK` (`132-139`). Japanese
  has no special case: missing Japanese resources fall back to English.
- Voice paths (`<game>/voice/<stream|internal>/<file>`, `120-128`) try the active language,
  the pack default, `"e"`, then every language listed in `voice_manifest.json`.
  `voice_language()` (`60-65`) exists but has no callers.

What a pack must contain for Japanese (each item is a code path that asks for it):

- `common/db/dlg_jpn.json` - dialog/native text (`autoload/assets.gd:112`).
- Art and layouts whose `?` becomes `j`: title menus `menu_j_ani0`, `menu_j_ani1..6`,
  `menu_j_duel`, `menu_j_d_ani0/aniN` (`ui/title/title_screen.gd:126-128`), `TITLE_1_j`
  (`ui/title/title_art.gd:32`, `44`), `title_puz_j` (`ui/title/title_screen.gd:136`),
  cursor resources `cursor_j*.yga` and `common/cursor/cursor_j.txt`
  (`ui/duel/duel_cursor_visual.gd:8`, `65`), duel dialog buttons `*_j_*.png`
  (`ui/duel/duel_dialog_window.gd:215-222`, `279`, `651`), deck editor layouts
  `<name>_j.txt` -> `_j.layout.json` (`ui/deck_editor/deck_editor.gd:292`;
  `ui/deck_editor/deck_file_dialog.gd:46-47`), `kabegami/new_anime_j.bmp`
  (`ui/deck_editor/deck_editor.gd:1212`), `wait_j.bmp` (`ui/duel/duel_wait_label.gd:26`).
- `common/bin/card_sortjpn.bin` (`ui/card_list/card_list.gd:141`;
  `ui/deck_editor/deck_editor.gd:398`; `ui/duel/joey_presentation_adapter.gd:1107`).
- Japanese voices under `<game>/voice/j/stream|internal/...` plus their languages entry in
  `voice_manifest.json` (`autoload/assets.gd:55-65`, `120-128`).
- `cards.json` entries with `jpn` names/descriptions (`autoload/card_db.gd:62`).

What happens when the pack has none:

- `resolve` falls back to the English file; if that is missing too it returns `""`
  (`autoload/assets.gd:137-150`).
- `texture()` returns null and logs one warning per missing resource (`157-163`).
- `layout()` logs an error and returns an empty `Layout` (`182-190`).
- `read_json()` returns null, so `dialog_texts()` falls back to English (`193-197`, `111-113`).
- Card text falls back to English, then Spanish (`autoload/card_db.gd:62`).
- A missing sort binary leaves an empty key array, so the sort key is 0 and the list keeps its
  original order instead of failing (`ui/card_list/card_list.gd:140-145`, `172`;
  `ui/deck_editor/deck_editor.gd:397-400`).

Net effect: with no Japanese pack, the launcher UI is still Japanese (port-built strings),
while original art, layouts, dialog text, card text and voices are English/whatever the pack
has.

## 2. UI strings

All language tables in the task's list contain a Japanese entry:

- `ui/launcher/tooltip_texts.gd:3-244` - `LANGUAGES` order `s,e,g,f,i,j,p` and 26 COPY keys,
  each with 7 strings, Japanese included.
- `ui/launcher/import_texts.gd:5-200` - every TEXT key has `j`; `LOCALES` maps `ja -> j`
  (`203`) and `text()` falls back to English for unknown keys (`206-208`).
- `ui/launcher/resource_import_dialog.gd:12-37` - `LANGUAGES` includes `j`; each LABELS entry
  has key + 7 strings (verified by counting string literals per line).
- `ui/launcher/content_setup.gd:54-70` - `COPY`, `LIBRARY`, `LIBRARY_HINT`, `STORAGE_ERROR`
  all have `j`; `_copy` falls back to English (`82-83`).
- `ui/launcher/info_dialog.gd:28-55` - `TABS`, `ABOUT`, `DONATE_TEXT`, `LABELS` all have `j`
  (Portuguese is the one missing there).
- `ui/launcher/sync_panel.gd:25-68` - `TEXTS` has `es`, `en` and `ja`; the launcher maps
  `j -> ja` (`ui/launcher/launcher.gd:191`) and `_text` selects it (`122-124`).
- `ui/launcher/launcher.gd:33-36`, `293-301` - `LANG_CODES`, `ENTER_TEXT`, `CHOOSE_TEXT`
  have `j`; `_t` falls back to English only when the `ja` argument is empty (`299`), and all
  13 `_t` call sites pass Japanese (`launcher.gd:209`, `407`, `409`, `410`, `413`, `427`,
  `433`, `445`, `510`; `content_setup.gd:272-273`; `launcher_android.gd:34`).
- `Assets.pick(es, en, ja)` (`autoload/assets.gd:77-81`) gives Japanese its own branch (other
  non-Spanish languages fall back to English). There are 64 call sites; the third argument is
  mandatory in GDScript, and a scan found no empty or English-identical Japanese argument.
- `core/mobile_pointer.gd:64-85` - `MENU_TEXT`, `USE_TEXT`, `CANCEL_ATTACK_TEXT`,
  `CANCEL_TEXT` all have `j`.

Surfaces with Japanese gaps:

- `ui/launcher/release_footer.gd:54-70` - update status hints are Spanish or English only
  (`_spanish()` at `54-55`); a Japanese user sees English. The changelog label table does
  have `j` (`20-21`).
- `ui/duel/normal_duel.gd:124-127` - closed: the resume-error dialog now uses
  `Assets.pick(es, en, ja)` with Japanese; the Spanish and English strings are unchanged.
- `ui/duel/duel_scenario.gd:118` - closed: scenario card names also match `jpn`
  (`eng`/`spa` kept).
- `ui/duel/duel_result.gd:524` - card names are drawn for every language except the English
  installation, so Japanese draws them (using `CardDB.name_of`, `529`).
- Secondary project `godot/` (a second `project.godot`): its language list is
  `["es","en","fr","de","it"]` (`godot/scenes/main.gd:241`), and its info/cloud dialogs have
  no Japanese (`godot/scripts/info_dialog.gd:21-46`; `godot/scripts/cloud_dialog.gd:25-26`).
  Its role is undocumented; see Assumptions.

## 3. Fonts

`core/native_font.gd` mirrors the original `FUN_0051b890` font choice:

- `WESTERN` = Arial first (`9`); `JAPANESE` = MS Gothic, MS PGothic, Yu Gothic, Meiryo,
  Noto Sans JP, sans-serif (`10`).
- `faces(lang)` returns `JAPANESE` only when `lang == "j"` (`14-15`); `letters()` builds a
  `SystemFont` with those names and the requested weight (`19-23`); `faces_with_base()`
  keeps a screen's own Western family (monospace for digits or the LAN name field) and
  swaps in `JAPANESE` for Japanese (`26-29`).
- Verified by `tests/native_font_test.gd:19-37` (Japanese first face is MS Gothic, others
  stay Arial, weight respected, Western base preserved).

Where it applies: every text surface of the game UI uses the `NativeFont.` helpers:
`ui/title/title_screen.gd:255` (LAN button), `ui/duel/duel_wait_label.gd:27` (wait text),
`ui/card_list/card_list.gd:444-445` (detail text), `ui/deck_editor/deck_editor.gd:294`
(bag text and trunk names), `ui/duel/duel_dialog_window.gd:766` (Joey option text),
`ui/duel/replay_viewer.gd:387-395` (Joey detail text and digits),
`ui/duel/tutorial_overlay.gd:52-53`, `ui/duel/joey_native_quick_messages.gd:15` (LAN
balloons), `ui/lan/lan_connect.gd:72` (title text) and `94` (name field),
`core/poc_dialog.gd:78` (modal text). The launcher UI switches its own fonts in
`ui/launcher/launcher.gd:116`, `562`, `ui/launcher/launcher_controls.gd:74`, `108`,
`ui/launcher/release_footer.gd:59-61`, `ui/launcher/dialog_theme.gd:161` and
`ui/launcher/android_content_setup.gd:124`.

Godot's `SystemFont`/theme fallback normally substitutes a system CJK font for missing
glyphs, so Japanese probably renders, but not with the original's MS Gothic face and not
guaranteed on every platform. That is an assumption: it was not verified in a rendered run.
MS Gothic is a Windows font; on Android/Linux/macOS the JAPANESE list depends on Yu
Gothic/Meiryo/Noto Sans JP being installed.

## 4. Card data

- `CardDB.text` (`autoload/card_db.gd:55-62`): improved translations first (spa/por/jpn),
  then `card[field][language]`, then English, then Spanish. With `language = "jpn"`, a
  missing `jpn` entry yields English.
- `cards.json` is external data generated by pocx (`autoload/card_db.gd:2-3`, `38`), so
  whether it contains `jpn` names/descriptions depends on the pack. Card art has no language
  suffix (`78-82`): it shows whatever image the pack ships.
- `card_translations.gd` is locale-generic: `LOCALES` has `spa`, `por` and `jpn` (`8-27`) and
  `text()` serves the cache of each locale (`205`). The japanese catalog is
  `translations/japanese-card-catalog.json` (771 cards, `review_description` true, no bulk
  source) and its cache `cards-jpn.json` is written in `PoC Data/translations/`, never in the
  repository. The official pages are parsed by `parse_official_html` (`503`), which reads the
  `cardname` header (id or class, dropping the japanese ruby reading) and the
  `item_box_text`/`text_linebreak` block. `_valid_entry` (`126`) accepts a description when
  the official English text matches the pack's legacy hash, or when the catalog marks the
  entry `errata_description` and the cache keeps `description_verified` false (`155-162`):
  the current official text is newer errata than the pack. The download path stores it the
  same way (`284-287`). Spanish and Portuguese catalogs carry no errata marker, so their rule
  is unchanged. Result: 345 hash-verified + 426 marked = 771 descriptions.
- Native sort tables: `card_list.gd:31` maps `j -> jpn` and loads
  `common/bin/card_sortjpn.bin` (`141`); `deck_editor.gd:396-400` does the same through
  `Assets.text_language()`; `joey_presentation_adapter.gd:1106-1108` repeats the mapping for
  Joey's native sort. A missing file degrades to key 0 (see section 1).
- Type labels come from `dlg_jpn.json` when present (`autoload/card_db.gd:101-112`, with
  Spanish hardcoded fallbacks in `TYPE_NAMES`/`KIND_SUFFIX` at `10-16`).

## 5. What is complete vs. what cannot be completed

Already complete, no external data needed:

- Language selection, persistence and system-locale detection (`autoload/assets.gd:69-104`,
  `84-85`).
- `?`-resource resolution for `j` with English fallback, and voice resolution
  (`autoload/assets.gd:117-140`).
- Every Japanese string table of the root launcher and port UI listed in sections 1-2.
- Japanese-specific text-reveal cadence (four glyphs per tick, the original's Japanese
  variant): `core/card_detail_reveal.gd:2-21`, applied at `ui/card_list/card_list.gd:506`,
  `ui/deck_editor/deck_editor.gd:717`, `ui/duel/replay_viewer.gd:437`.
- Japanese font face selection logic and its application to every text surface
  (`core/native_font.gd:9-29`, section 3).
- Code paths for Japanese sort files and card fields (they already ask for `jpn`).
- Japanese card text catalog and cache (`translations/japanese-card-catalog.json`, 771
  cards and 771 descriptions; `cards-jpn.json` in `PoC Data/translations/`).

Cannot be completed without the original Japanese edition data (or an external card
database):

- Japanese original art, layouts, dialog text and voices: they must come from a Japanese
  edition pack; nothing in the repo can generate them.
- Japanese card names/descriptions: `cards.json` `jpn` entries need the Japanese edition
  data or a Japanese card database, plus a review pipeline that does not exist today.
- `card_sortjpn.bin`: a native binary from the Japanese edition; it cannot be authored.
- Layout-correct Japanese text: the Japanese edition's own `_j.txt` layouts are needed for
  correct glyph placement; otherwise English layouts are reused.

Needs a decision, not data:

- Whether the 426 japanese descriptions marked as official errata (newer than the pack
  text) should be kept enabled or reviewed card by card.
- Whether the `godot/` subproject is shipped. If it is, it has no Japanese at all.

## Next units

1. Verify CJK rendering on Windows and Android in a windowed run: the font chain is
   already applied to every text surface (section 3).
2. Close the last ES/EN-only strings: `ui/launcher/release_footer.gd:58-70` (update status
   hints; the duel dialog in `ui/duel/normal_duel.gd` is done).
3. Add fallback tests: `Assets.resolve` with `?` (j -> e), `dialog_texts` jpn -> eng,
   `CardDB.text` jpn -> eng, and a missing `card_sortjpn.bin` keeps the list stable.
4. If a Japanese edition pack is obtained: import it and inventory which `j` resources are
   missing (currently only `push_warning` in `Assets.texture`, `autoload/assets.gd:157-163`).
5. Decide whether to hand-review the 426 japanese descriptions marked as errata, and the
   `godot/` subproject scope.

## Blockers

- No Japanese edition data is available in the repository or workspace: no pack, no
  `cards.json`, no `dlg_jpn.json` (`PoC Data` exists in the workspace but has no Japanese
  edition data).
- The pocx importer is not in this repository, so it cannot be verified what `--lang`
  (`ui/launcher/content_setup.gd:587`) does to extracted assets; the launcher only documents
  that it localizes importer messages (`ui/launcher/import_texts.gd:2-3`).
- Godot was not run in this task, so Japanese glyph rendering, layout overflow and the
  actual behavior of missing assets are unverified.

## Assumptions

- A Japanese edition (or Japanese asset set) of the original exists and uses `j` as the
  single-letter file code and `jpn` as the data code. Evidence: the port's mappings
  (`autoload/assets.gd:9-11`) and comments about the original engine's Japanese fonts and
  variants (`core/native_font.gd:5-7`, `ui/duel/duel_cursor_visual.gd:4-7`,
  `core/card_detail_reveal.gd:2-3`). Not verified against original files.
- Current installed packs are not Japanese editions, so `jpn` card text is probably absent
  and English is shown. Unverified, because the data is external.
- The `godot/` subproject may be legacy or unshipped; its role is not documented in the
  repository. It was audited as a separate surface, not as part of the main port.
