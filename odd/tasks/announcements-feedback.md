# poc-nuevo — Announcements, feedback & error reporting
Objective: integrate the shared ShiniNotify hub (in-app announcements, bug/suggestion feedback, automatic error reporting) into the Godot launcher over the hub's public Firebase RTDB REST API, following the autoload + ConfigFile + HTTPRequest conventions of this project. Branch: `master` · Delivery: `ask-on-risk` · Runner: `godot --headless --path . --script res://tests/<name>_test.gd`.
Skills applied: `encoding-safe` (Windows edits with Spanish accents).

## Specs

- **S1 — User request (verbatim):** "Quiero que integres el sistema de anuncios, reportes de bugs, errores y sugerencias a C:\Users\erosd\OneDrive\Documentos\GitHub\Plantificador, C:\Users\erosd\OneDrive\Documentos\GitHub\poc-nuevo y "C:\Users\erosd\OneDrive\Documentos\GitHub\Banda-Total""
- **S2 — Backend decision (user answered "Centralizado en SN"):** all three apps use the existing public hub `https://shininotify-default-rtdb.firebaseio.com` (Firebase Realtime Database of project `shininotify`). SN stays the admin console; no new backend is created.
- **S3 — App identity:** `APP_SOURCE = 'POC'`.
- **S4 — Data contract (fixed by the SN admin app and the TCGL reference client):**
  - `announcements/{id}`: `{ title, body, titleI18n?: {lang: text}, bodyI18n?: {lang: text}, targetApp: string, active: boolean, createdAt: number }`. Public read was verified (HTTP 200).
  - `feedback/{id}` (write): `{ type: 'bug' | 'suggestion', title, description, app: 'POC', userId: <install id>, status: 'pending', submittedAt: <epoch ms> }`.
  - `errors/{id}` (write): `{ app: 'POC', title, description, deviceInfo, severity, status: 'approved', submittedBy: <install id>, submittedAt: <epoch ms> }`.
  - REST only: `GET {base}/announcements.json`, `POST {base}/feedback.json`, `POST {base}/errors.json`. Reads of `feedback` are admin-only today (HTTP 401 without auth), so the "my reports" list must degrade gracefully instead of failing the dialog.
- **S5 — Install identity:** a UUID generated once and persisted in a `[hub]` section of the launcher ConfigFile (`Paths.settings_path()`), following the `launcher_settings.gd` pattern.
- **S6 — Announcements:** a launcher popup shown once after the update check (`launcher.gd:_ready`, near `_maybe_show_notes`), only for `active` announcements whose comma-separated `targetApp` contains `ALL` or `POC` and whose id is not dismissed; localized through `titleI18n`/`bodyI18n` for the current language with base fallback; dismissing persists the id and shows the next pending one. Network/parse failures are silent and never block the launcher.
- **S7 — Feedback:** a dialog opened from the launcher tools row with a bug/suggestion form (type, title required, description required, length limits) that POSTs to `feedback`, plus a "my reports" list with status and admin reply when the read is permitted. Success and failure are visible. Text follows the launcher `_t(es, en, ...)` convention.
- **S8 — Error reporting:** an autoload `Logger` registered with `OS.add_logger` (Godot 4.7) captures script/engine errors, scrubs absolute paths and user names, enqueues them in the ConfigFile (cap 20, dedupe by message+stack), POSTs at most 5 per launch and removes an entry only after success. The logger never reports its own failures (no recursion) and never blocks.
- **S9 — Privacy truth:** if the info dialog or docs claim that no data leaves the device, they must now state that bug reports, suggestions, errors and an anonymous install id are sent to the developer's Firebase project and that announcements are fetched from it.
- **S10 — Verification:** offline GDScript tests for the announcement parser/filter/dismiss set, the feedback payload builder and the error queue scrub/dedupe, plus the existing affected test scripts; never hit the network in tests. Out of scope: the separate `web/` TypeScript port, `server/` and the legacy `godot/` project.

## Tasks

| ID | Specs | Task | Route | Status | Evidence |
|----|-------|------|-------|--------|----------|
| T1 | S2, S3, S5 | `Community` autoload: hub config, install id, HTTP GET/POST helpers | delegated | done | `autoload/community.gd` (+ autoload en `project.godot`): `APP_SOURCE='POC'`, base del hub, `[hub] install_id` UUID v4 en `Paths.settings_path()`, helpers GET/POST con el patrón HTTPRequest del proyecto. |
| T2 | S4, S6 | Announcements fetch/filter/dismiss + launcher popup | delegated | done | `autoload/community.gd` (parse/filtro/i18n/descartados), `ui/launcher/announcements_dialog.gd` y popup en `launcher.gd` tras el chequeo de actualización, una ventana por vez. `tests/announcements_test.gd`: 32 checks OK. |
| T3 | S4, S7 | Feedback dialog (form + my reports) opened from the tools row | delegated | done | `ui/launcher/feedback_dialog.gd` y placa en la fila de herramientas: formulario validado, POST a `feedback.json`, lista de mis reportes que degrada si la lectura da 401. `tests/feedback_test.gd`: 24 checks OK. |
| T4 | S8 | `Logger` autoload with scrubbing, capped queue and retry | delegated | done | `autoload/error_logger.gd`: `OS.add_logger`, limpieza de rutas/nombre, dedupe mensaje+stack, tope 20 en `content.cfg`, máximo 5 POST por arranque, borra solo tras éxito y no se autorreporta. `tests/error_logger_test.gd`: 14 checks OK. |
| T5 | S9 | Privacy/info text update | delegated | done | `ui/launcher/info_dialog.gd`: línea de privacidad (7 idiomas) sobre anuncios desde Firebase y envío de reportes e id anónimo al Firebase del desarrollador. |
| T6 | S10 | Tests for parser/payload/queue + run affected existing tests | delegated | done | `godot --headless --path . --script res://tests/announcements_test.gd` OK; `feedback_test.gd` OK; `error_logger_test.gd` OK; `launcher_ui_test.gd` OK (exit 0); `updates_test.gd` OK (exit 0). Sin red en las pruebas. |

Route evidence: one coherent feature per repository; the three repositories are independent units with disjoint edit surfaces, so one bounded writer per repository runs in parallel (Writer trigger: parallelism). Within this repository the unit is a single feature (autoloads + dialogs + tests + docs) and is never split into code/docs/test writers.

## Log

- **L1 (2026-12-23, user, verbatim):** "Quiero que integres el sistema de anuncios, reportes de bugs, errores y sugerencias a C:\Users\erosd\OneDrive\Documentos\GitHub\Plantificador, C:\Users\erosd\OneDrive\Documentos\GitHub\poc-nuevo y "C:\Users\erosd\OneDrive\Documentos\GitHub\Banda-Total""
- **L2 (2026-12-23, decision):** user chose "Centralizado en SN": the three apps connect to the existing ShiniNotify Firebase RTDB and are managed from the SN panel. SN already registered `PLT`, `POC` and `BT` as announcement targets and dashboard filters.
- **L3 (2026-12-23, exploration):** repo mapped read-only. Key facts: Godot 4.7 (GL Compatibility), autoload singletons in `autoload/`, ConfigFile persistence at `Paths.settings_path()`, HTTPRequest created in code with an established GET/POST JSON pattern, launcher dialogs themed with `DialogTheme`, tests run with `godot --headless --path . --script res://tests/<name>_test.gd`, no global error capture yet (Godot 4.7 supports `OS.add_logger`), Spanish doc comments with English identifiers. `web/`, `server/`, `android/` and `godot/` are separate projects and stay out of scope. Existing uncommitted work in the tree belongs to other tasks and must not be reverted or committed. `odd/tasks/announcements-feedback.md` created before the first source write.
