# Releasing

How a release is prepared so the in-app updater can see it.

## Versioning plan

- The `0.1.0-alpha.<n>` series runs up to `alpha.100`.
- After that the project moves to `0.2.0` and starts the beta series (`beta.1.0`).

## 1. Bump the version

- `project.godot`: `config/version`.
- `export_presets.cfg`: the Android preset's `version/name` and `version/code`
  (the code must grow on every release; Android refuses to install a lower one).
- Every `README*.md`: the version shown at the end.

Commit it as `chore(release): bump to <version>`. The headless test
`tests/version_sync_test.gd` fails when these places disagree, so the CI
catches a forgotten bump.

## 2. Build identity (`build_info.json`)

The updater reads the identity of the installed build from `res://build_info.json`.
It is generated for each build and never committed (it is in `.gitignore`):

```json
{"version": "v0.1.0-alpha.88", "android_version_code": 88,
 "android_signing_sha256": "<certificate SHA-256 of the release key>", "android_abi": "arm64"}
```

The certificate digest is the one `apksigner verify --print-certs` prints for the
release APK; it must stay the same across releases or Android refuses the update.

## 3. Export

- Android: release export of the `Android Tablet` preset (arm64). The preset uses
  the gradle build, so the Android build template must be installed and the native
  auth plugin staged first (`python android/tools/stage_drive_plugin.py`, see
  `android/drive-plugin/README.md`). The release keystore is configured only while
  exporting (path, alias and password are never committed).
- Windows: `Windows Launcher` preset (single `.exe`, embedded pck).
- Linux: `Linux` preset (single `.x86_64`, embedded pck), then the AppImage:
  `tools/package_appimage.sh ./appimagetool` (Linux only; CI does it after exporting).

Name the Android artifact `PowerOfChaos-Android.apk`, the Windows one
`PowerOfChaos.exe` and the Linux ones `PowerOfChaos.x86_64` and
`PowerOfChaos-<version>-x86_64.AppImage`. The Android and Windows updaters look for
their asset by name; Linux has no in-app updater yet.

## 4. Android update metadata

Each Android release carries `ANDROID_RELEASE.json` next to the APK:

```json
{"package": "com.shinigamy19.poc", "version": "v0.1.0-alpha.89", "version_code": 89,
 "apk": "PowerOfChaos-Android.apk", "abi": "arm64", "original_game_data_included": false,
 "signing_certificate_sha256": "<cert digest>", "sha256": "<APK SHA-256>"}
```

Every field is required by the app's validation (`validate_metadata`): the package,
the version equal to the release tag, the APK asset name, the ABI, the certificate
digest of the release key, and `original_game_data_included` false (the release ships
no game data). The app only offers an update when the release has both the APK and
this file, the metadata's `version_code` is greater than the installed one, the
certificate matches the installed app and the downloaded APK matches the `sha256`.

## 5. Publish

```powershell
gh release create "v0.1.0-alpha.88" --title "0.1.0-alpha.88" --notes "<changelog>" `
  "<android apk>" "<ANDROID_RELEASE.json>" "<PowerOfChaos.exe>" "<PowerOfChaos.x86_64>"
```

The in-app check reads `https://api.github.com/repos/Shinigamy19/power-of-chaos-port/releases`,
so the release must be published (not a draft) on that repository.

## Continuous integration

`.github/workflows/tests.yml` runs on every push and pull request:

- the headless Godot test scripts (`tests/*_test.gd`, except the two that need an
  exported bundle), with the Godot release pinned at the top of the workflow;
- the web suite (`npm ci` and `npm test` in `web/`);
- the extraction tool tests (`python -m unittest discover` in `android/tools`).

A manual run (`gh workflow run tests.yml` or the Actions tab) also exports the three
platform presets as workflow artifacts, with the Android APK as a best-effort debug
build. It never publishes a release: step 5 above stays manual.

