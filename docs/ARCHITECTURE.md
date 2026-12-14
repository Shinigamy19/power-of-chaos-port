# Arquitectura

Este documento describe cómo está organizado este port. Está escrito para quienes
trabajan en el código, no para jugadores; el README cubre requisitos y características.

## Capas

```
autoload/    servicios globales (una instancia, registrados en project.godot)
core/        pequeños auxiliares compartidos, sin estado de juego
engine/      el motor de duelo: reglas de juego y las rutinas originales portadas
ui/          escenas y presentación: todas las pantallas que ve el jugador
tests/       comprobaciones sin interfaz
```

### autoload (servicios)

- `Paths` - dónde viven el contenido, las partidas guardadas y los ajustes (`PoC Data`
  en escritorio, `user://` en Android), valores de línea de comandos y montaje de
  paquetes de contenido.
- `Updates` - actualizador de la plataforma, con la misma API en PC y Android (Windows
  descarga y aplica el ejecutable publicado; Android valida el APK publicado y delega su
  instalación en el sistema).
- `Assets` - carga de recursos convertidos, layouts y cadenas localizadas (`pick`).
- `Audio` - música, voces y efectos de sonido con los volúmenes originales.
- `CardDB` - la tabla de cartas leída de los recursos convertidos.
- `SaveData` - partidas guardadas, mazos y opciones en el formato de guardado original.
- `LauncherSettings` - preferencias del port (aspecto, FPS, velocidad de simulación,
  juego rápido).
- `CloudSync` - sincronización opcional con Google Drive de partidas guardadas y
  repeticiones.
- `CardTranslations` - texto de cartas en español mejorado, opcional.
- `Game` - flujo de escenas (lanzador, título, duelo, LAN), juego actual y modo de duelo.
- `PlatformInput` - diferencias de ratón/táctil entre escritorio y Android.
- `Lan` - transporte ENet y descubrimiento de sesiones por UDP para duelos LAN.
- `Debug` - herramientas de desarrollo (sobrescrituras por línea de comandos, trazas).

### engine (duelo)

El motor reproduce la lógica de los ejecutables originales con la misma disposición de
memoria (`DuelMem`), de modo que las rutinas portadas conservan sus offsets y flags
originales. Está dividido según el ejecutable original del que provienen:

- `duel_port_a` .. `duel_port_n` y los archivos por juego (`duel_port_i` Kaiba,
  `duel_port_k` reglas de Joey donde difieren): rutinas portadas agrupadas por región de
  código.
- `duel.gd` - la superficie pública del motor: iniciar un duelo, repetición, sesión de
  red, escenarios y los accesores que usan las escenas.
- `duel_base.gd` - estado compartido: memoria, despacho de comandos, el contrato de
  peticiones a la interfaz.
- `joey/` - la cadena nativa del motor de Joey (`JoeyEngine`), que tiene su propio modelo
  de memoria.

### ui (presentación)

- `boot/` - la escena de entrada que enruta al lanzador, a un título o a una herramienta
  de desarrollo.
- `launcher/` - el selector de juego, la importación de contenido, los ajustes y los
  diálogos de Drive e Información.
- `title/` - la pantalla de título de cada juego con su menú original, más la placa LAN
  del port.
- `duel/` - la escena de duelo y su presentación: efectos visuales, diálogos, listas,
  estadísticas, panel de fases, banner de espera, pantalla de resultado, visor de
  repeticiones y tutoriales.
- `lan/` - la pantalla de conexión LAN.
- `deck_editor/`, `card_list/` - las pantallas de colección compartidas.

## El límite entre escena y motor

Las escenas describen el estado del motor con accesores con nombre en `Duel` en lugar de
leer direcciones de memoria: `turn_player()`, `phase()`, `outcome()`, `session_lost()`,
`turn_state()`, `queue_count()`, `hand_count(p)`, `deck_count(p)`, `lp(p)`,
`duel_flags()`, `pointer_flags()`, `card_at(p, loc, i)`, `zone_index(p, z)`,
`zone_flags(p, z)`, `zone_link_count/target/kind(p, z, l)`, `zone_extra(p, z)` y
`pump_network()`.

La regla para código nuevo: una escena puede llamar funciones del motor con un
significado de juego, pero no decodifica la disposición de memoria por sí misma. Cuando
necesita un nuevo dato de estado, se añade un accesor a `Duel` con su contrato en un
comentario.

## El bucle de duelo

El motor avanza un paso por tick nativo (`NativeClock`, 30 Hz), no por fotograma
renderizado: `normal_duel._process` acumula ticks y llama a `Duel.frame()` por cada uno.
Los eventos de presentación se consumen entre pasos; mientras hay una animación activa,
la entrada del motor queda retenida. La sesión de red avanza dentro del mismo bucle, y
mientras un diálogo o una lista ocupan la pantalla la sesión sigue recibiendo paquetes a
30 Hz.

## Duelos LAN

Dos instancias se conectan sobre ENet (anfitrión/invitado) y descubren sesiones por UDP.
El protocolo es espejado: cada lado se ve a sí mismo como jugador 0 y al rival como
jugador 1, y los paquetes intercambian decisiones (comando `0xf041`, acuse de recibo
`0xf043`, información de ventana `0xf051`, resultados `0xf002/0xf003`...). El motor
gestiona el intercambio; la escena solo muestra el banner de espera y las pantallas de
conexión.

`tests/lan_duel_test.gd` conecta dos motores mediante un transporte en memoria y juega
duelos espejados completos, comprobando que no haya bloqueos ni desincronizaciones.

## Datos y contenido

El port no incluye datos de los juegos originales. Los recursos convertidos, las partidas
guardadas y los ajustes viven en el directorio de almacenamiento del usuario
(`PoC Data/resources`, `saves`, `content.cfg`); el lanzador los importa. Las tablas de
cartas, las imágenes, las voces y la música se leen en tiempo de ejecución.

## Pruebas

Sin interfaz, un script por comprobación:

```
godot --headless --path . --script res://tests/launcher_ui_test.gd
godot --headless --path . --script res://tests/native_font_test.gd
godot --headless --path . --script res://tests/lan_duel_test.gd
godot --headless --path . --script res://tests/transfer_test.gd
```

`android_bundle_test.gd` y `android_engine_bundle_test.gd` comprueban un paquete Android
exportado: esperan los datos empaquetados y un argumento `-- --report=<path>`.

## Convenciones

- Los comentarios están en español; los identificadores y las cadenas visibles para el
  usuario están en inglés (la interfaz se localiza mediante `Assets.pick`).
- Cuando una rutina proviene de los ejecutables originales, el comentario cita la
  dirección (`0x53dbf0`) y lo que hace el original, para que el port pueda compararse
  contra una traza.
- Las rutinas portadas conservan los nombres de función del original (`f53dbf0`) para
  que esa comparación sea directa.

---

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
- `Updates` - platform updater with the same API on PC and Android (Windows downloads
  and applies the published executable; Android validates the published APK and
  delegates installation to the system).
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
