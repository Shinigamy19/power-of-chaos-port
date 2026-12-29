# Changelog

Notable changes to the Power of Chaos Godot port, newest first. The format follows
[Keep a Changelog](https://keepachangelog.com/) and versions use the `0.1.0-alpha.N` series.

Releases ship the application only: no game assets or original game data are distributed.
Downloads and full release notes: [GitHub releases](https://github.com/Shinigamy19/power-of-chaos-port/releases).

## [0.2.10] - 2026-12-29

### Added

- The launcher shows the mod's own logo while a mod is selected in the mods view: mods do
  not paint their name into the background art, so the logo comes from the mod's library.

### Changed

- Leaving a mod returns to the mods tab with that same mod selected, instead of dropping
  back to the three base games.
- Android plates go back to their original height: the 48 dp touch floor is removed.

## [0.2.9] - 2026-12-28

### Added

- Mods install as PCK packs: a mod can be imported as a `.pck` on Android, is mounted at
  boot under its own `res://mods/<id>/` namespace, and the importer accepts `*.pck`
  alongside `*.zip`.
- Inside a mod, the assets the mod does not ship resolve from the base library, so an
  incomplete mod still plays.
- Announcements and an in-app feedback hub (bug or suggestion) on the new Comentarios
  plate, with the list of your reports and the developer's reply.
- The selector previews the selected mod: its own background, menu music and plate
  colours appear in the mods view without entering the game.
- `tools/mod_import.py` completes a mod's library from its original `Data.dat`, using the
  same conversion recipe as the three originals.

### Fixed

- Comentarios: the type dropdown could not be changed. The close-on-title hotspot reached
  into the dialog content and swallowed the clicks on its arrow; below the title bar a
  click now belongs to the control, while the X still wins inside it.
- Comentarios: the fields had placeholder-only labels (they vanished while typing) and the
  "Mis reportes" notice was cut off by the scroll area.
- Android: plates were under the 48 dp touch target the platform guidance asks for; a
  device-aware floor now raises every plate and re-anchors the column so it still fits.

### Changed

- The mods view treats a mod like its engine lineage: plate colours follow the mod's base
  game instead of always using the first one.

## [0.2.8] - 2026-12-22

### Fixed

- Entering a mod opens the title menu directly: the animated intro (and the splash) is
  skipped while a mod is active, because mods do not ship that title art and the screen
  stayed black.

## [0.2.7] - 2026-12-22

### Added

- Timing logs when a mod is entered and when the title screen finishes loading it
  (`adb logcat -s godot`), to find the freeze on Android.

## [0.2.6] - 2026-12-22

### Fixed

- Android launcher: the mods view reports every mod as unavailable because the Android
  subclass overrode the availability check with the base-game inventory. A playable mod can
  now be selected and opened (its engine, data and card base decide).

## [0.2.5] - 2026-12-22

### Changed

- Mods view: the Enter plate stays enabled when the selected mod is not playable and shows
  the exact reason (engine, card base, converted data) when pressed. The selected index and
  the profiles are logged to logcat, so a mod that refuses to open can be diagnosed from
  `adb logcat -s godot`.

## [0.2.4] - 2026-12-22

### Fixed

- Mod import on Android uses the document's display name (for example `marik.zip`) for the
  extracted folder instead of the provider id (`msf:...`), and writes the imported folder and
  every mod profile (engine, card base, data folder) to logcat so a mod that stays
  unplayable explains why.

## [0.2.3] - 2026-12-22

### Fixed

- Mods on Android: the zip is read with the platform separator (Windows returns `\`), so
  the common root folder is stripped and the mod lands with its data at the top. If a zip
  still brings an extra level, the registered folder is the one that actually has the data.
- Mod import runs in a worker thread with a progress line instead of freezing the screen for
  minutes on a large zip, and old entries saved as content URIs display their decoded name.

## [0.2.2] - 2026-12-22

### Added

- Linux AppImage: `linux/AppRun` keeps the portable layout (data next to the AppImage, or
  XDG when that folder is read-only), with a desktop entry, an icon and CI packaging.
- Mods on Android: the picker asks for a **zip** and the app extracts it into its data
  folder, because a folder chosen through SAF is a content URI, not a file path.
- Bundled Liberation Sans and Mono (SIL OFL) for Android text and replay details.
- Duel: Xbox-style gamepad layout with Android D-pad deduplication, touch Special Summons
  with several actions, all 13 Joey action slots, Joey's phase-banner rotation, phase panel
  player-change intro, graveyard window flicker fix, rival hand flip and board/hand hover
  frames in replays. The on-screen pointer is a Game Boy style D-pad.
- Info: a Changelog link that expands the release notes, and the notes open once per
  version after updating.

### Fixed

- Info's changelog stayed collapsed because `popup_centered()` re-runs `_fill()`: the notes
  are now opened after the popup.
- Info's changelog read only `release_notes`, which is empty when you are up to date; it
  now reads the release history.
- Discarding a saved duel no longer races with the confirmation dialog.
- Joey's own deck offers Surrender on the first tap.
- Drive: a 401 on the account check retries once with a cleared token, and unlinking
  clears the cached Play Services token.

### Removed

- Info: the "LAN: share diagnostic" link.

## [0.2.1] - 2026-12-19

### Fixed

- Launcher Info: the changelog now reads from the release history, so it also works when you
  are already on the latest version (right after updating it was empty, which is exactly when
  the notes should appear). The notes open right under the link instead of at the bottom of
  the panel.
- The changelog that opens by itself after an update uses that same history, once per version.

### Removed

- Info: the "LAN: share diagnostic" link.

## [0.2.0] - 2026-12-19

### Added

- Launcher Info: a **Changelog** link that expands the release notes of the current and
  previous versions right inside Info, and the notes open by themselves once per version
  after updating (the version shown is remembered in the settings file).

### Changed

- Gamepad layout now follows the Xbox convention: A confirms (or clicks when the analog
  cursor was used), B/Start go back, X switches the card action and Y opens the right-click
  menu (phase menu). The on-screen pointer is drawn as a Game Boy style D-pad.
- Duplicated D-pad events on Android are dropped (the same arrow can arrive as a joystick
  button and as a raw arrow key).
- Joey reads all 13 slots of his native action table (the shared engine keeps 12).
- Duel presentation: Joey's phase banner keeps its turn-change rotation and the phase panel
  plays the player-change intro again after being hidden.

### Fixed

- Touch Special Summons on cards with several actions (e.g. The Fiend Megacyber) open the
  action menu or run the summon instead of a blind action.
- Graveyard window no longer flickers between open and closed while dragging.
- Rival hand reveal/hide animates with a smooth flip instead of popping.

## [0.1.0-alpha.100] - 2026-12-17

### Fixed

- Android Drive sign-in: a transient `status_8` from Google Play Services is retried once
  before reporting the error, and the message now says what to check (Google account on the
  device, updated Play Services, connectivity) instead of only the status code.

## [0.1.0-alpha.99] - 2026-12-17

### Added

- Launcher settings: the **Translations** row is back. Turning it on downloads the enhanced
  card text pack for the current text language (Portuguese, Japanese or Spanish; Spanish is
  the fallback), and the row shows `Original`, `Enhanced (<locale>)` or `completed/total`
  while the download runs. The panel redraws as progress advances.

### Changed

- The Translations tooltip no longer says the enhanced card text is Spanish-only.
- On mobile, the settings panel uses its full size so the reset row fits below the new option row.
- Launcher Drive sync runs once when the launcher starts instead of again every time the app returns from the background, with a 12 s deadline for that entry sync. If it fails, Drive settings offer **Sync now** (retry) and **Play offline** for the session, so Android can no longer re-download in the middle of a duel.

### Fixed

- Android dialogs: a drag can now start on a button. A short press still taps the button; once
  the finger moves more than 12 px the gesture scrolls the list under it. This matters most in
  *Import resources*, where almost the whole surface is buttons.
- Android dialog scrolling also follows the touch-derived mouse drag (the project does not use
  Godot's touch-to-mouse emulation), so lists scroll by dragging the content instead of only by
  grabbing the scroll bar.
- Android Drive sign-in: the real consent error is surfaced instead of being masked as
  "cancelled" (for example `status_10` when the Android OAuth client is missing or mismatched).
  A genuine user cancel still reports as cancelled.

## [0.1.0-alpha.98] - 2026-12-16

### Added

- Graveyard viewer in duels: tap either graveyard pile at any moment (own turn, rival turn or
  mid-animation) to open a view-only panel over the dimmed board. Contents are read live from
  duel memory, newest first; scroll by drag or wheel with a visible bar, tap a card for its
  preview, and close by tapping outside, the X, right-click or cancel. Input never leaks to the
  duel behind it.

### Changed

- Launcher: removed the drawn heading and subtitle above the game plates; the title background
  already identifies the selected game. The selection halo stays.

### Fixed

- Android dialogs (Info, Drive sync, deck Creator): closing no longer leaks the release to ENTER
  behind the dialog, drag scrolling works inside the list, and scroll bars are always visible
  with a larger grabber. Launcher plate silhouettes removed.
- Google Drive sync: valid consent tokens are delivered instead of being dropped as
  `consent_required`; when account selection leaves a second consent step pending, it is
  relaunched.
- Launcher: the game plates dim and the halo stops pulsing while Drive blocks entry; on Android,
  resuming no longer re-syncs when nothing is pending.
- Duel presentation: corrected Joey's rival fusion voice.

## Earlier releases

Release notes for `0.1.0-alpha.97` and earlier are on the
[GitHub releases page](https://github.com/Shinigamy19/power-of-chaos-port/releases).
